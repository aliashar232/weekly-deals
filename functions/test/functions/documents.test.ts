import { generateKeyPairSync, randomBytes, randomUUID, createCipheriv, createDecipheriv } from "node:crypto";
import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { getStorage, connectStorageEmulator, ref, uploadBytes, getBytes } from "firebase/storage";
import { getFirestore, connectFirestoreEmulator, doc, getDoc, collection, query, where, getDocs, setDoc, serverTimestamp } from "firebase/firestore";
import { client, Client, adminDb, clearEmulators, signInAs, expectCallableError, setClaims, setAdminMfaRequired } from "../support/emulator";

let owner: Client;
let admin: Client;
let stranger: Client;
function publicKey() { return generateKeyPairSync("ec", { namedCurve: "prime256v1" }).publicKey.export({ type: "spki", format: "der" }).toString("base64"); }
beforeAll(() => {
  owner = client(); admin = client(); stranger = client();
  const storageHost = (process.env.FIREBASE_STORAGE_EMULATOR_HOST ?? "127.0.0.1:19199").split(":");
  const firestoreHost = (process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:18080").split(":");
  for (const c of [owner, admin, stranger]) {
    connectStorageEmulator(getStorage(c.app, "gs://demo-deals.appspot.com"), storageHost[0], Number(storageHost[1]));
    connectFirestoreEmulator(getFirestore(c.app), firestoreHost[0], Number(firestoreHost[1]));
  }
});
beforeEach(async () => {
  await Promise.all([owner, admin, stranger].map((c) => signOut(c.auth)));
  await clearEmulators();
  // Admin document access needs the admin second factor (backlog 35.1/35.5); off here like the emulator demo.
  await setAdminMfaRequired(false);
});
afterAll(async () => { await Promise.all([owner, admin, stranger].map((c) => deleteApp(c.app))); });

async function pair(firestoreRoles = false) {
  const uid = await signInAs(owner, "document-owner", firestoreRoles ? undefined : "survivor");
  const adminUid = await signInAs(admin, "document-admin", firestoreRoles ? undefined : "admin");
  if (firestoreRoles) {
    // Actual new-account flow: self-service owner role, with no callable or custom claim.
    await setDoc(doc(getFirestore(owner.app), "users", uid), { role: "survivor", createdAt: serverTimestamp() });
    // Admins can only be granted by a trusted server/admin process, never by the client.
    await adminDb().doc(`users/${adminUid}`).set({ role: "admin", createdAt: new Date() });
    expect((await owner.auth.currentUser!.getIdTokenResult()).claims.role).toBeUndefined();
    expect((await admin.auth.currentUser!.getIdTokenResult()).claims.role).toBeUndefined();
  }
  const invite = (await httpsCallable(owner.functions, "createDocumentCaseInvite")({ publicKey: publicKey() })).data as { code: string };
  await httpsCallable(admin.functions, "acceptDocumentCaseInvite")({ code: invite.code, publicKey: publicKey() });
  const cases = (await httpsCallable(owner.functions, "listDocumentCases")()).data as { cases: { caseId: string; partnerUid: string }[] };
  expect(cases.cases[0].partnerUid).toBe(adminUid);
  return { uid, adminUid, caseId: cases.cases[0].caseId, code: invite.code };
}
const storageRef = (c: Client, path: string) => ref(getStorage(c.app, "gs://demo-deals.appspot.com"), path);
const metadata = (docId: string, caseId: string) => ({ docId, caseId, wrappedKey: randomBytes(64).toString("base64"),
  fileName: "fictional.txt", mimeType: "text/plain", category: "LEGAL" });

describe("documents shared with paired trusted contacts (29.3)", () => {
  async function upload(uid: string) {
    const docId = randomUUID();
    await uploadBytes(storageRef(owner, `shared/${uid}/${docId}`), randomBytes(64), { contentType: "application/octet-stream" });
    return docId;
  }
  const wrapped = () => randomBytes(64).toString("base64");
  const trustedMeta = (docId: string, trustedKeys: Record<string, string>) =>
    ({ docId, trustedKeys, fileName: "fictional.txt", mimeType: "text/plain", category: "LEGAL" });
  async function pairTrusted(uid: string) {
    const trustedUid = await signInAs(stranger, "document-trusted", "trusted");
    await adminDb().doc(`pairings/${uid}:${trustedUid}`).set({ survivorUid: uid, trustedUid, status: "accepted" });
    return trustedUid;
  }

  it("lets a paired trusted contact and the admin open the same document", async () => {
    const pairing = await pair();
    const trustedUid = await pairTrusted(pairing.uid);
    const docId = await upload(pairing.uid);
    await httpsCallable(owner.functions, "publishSharedDocument")({ ...metadata(docId, pairing.caseId), trustedKeys: { [trustedUid]: wrapped() } });
    const row = (await getDoc(doc(getFirestore(stranger.app), "sharedDocs", docId))).data()!;
    expect(row.allowedUids).toEqual([pairing.adminUid, trustedUid]);
    await expect(getBytes(storageRef(stranger, `shared/${pairing.uid}/${docId}`))).resolves.toBeDefined();
    await expect(getBytes(storageRef(admin, `shared/${pairing.uid}/${docId}`))).resolves.toBeDefined();
  });

  it("shares with a trusted contact without any support case, and revoking ends access", async () => {
    const uid = await signInAs(owner, "document-owner", "survivor");
    const trustedUid = await pairTrusted(uid);
    const docId = await upload(uid);
    await httpsCallable(owner.functions, "publishSharedDocument")(trustedMeta(docId, { [trustedUid]: wrapped() }));
    await expect(getBytes(storageRef(stranger, `shared/${uid}/${docId}`))).resolves.toBeDefined();
    await httpsCallable(owner.functions, "revokeSharedDocument")({ docId });
    await expect(getDoc(doc(getFirestore(stranger.app), "sharedDocs", docId))).rejects.toMatchObject({ code: "permission-denied" });
  });

  it("refuses an unpaired uid and a share with no recipient", async () => {
    const uid = await signInAs(owner, "document-owner", "survivor");
    const unpaired = await signInAs(stranger, "document-stranger", "trusted");
    const docId = await upload(uid);
    await expectCallableError(httpsCallable(owner.functions, "publishSharedDocument")(trustedMeta(docId, { [unpaired]: wrapped() })), "permission-denied");
    await expectCallableError(httpsCallable(owner.functions, "publishSharedDocument")(trustedMeta(docId, {})), "invalid-argument");
    await expect(getBytes(storageRef(stranger, `shared/${uid}/${docId}`))).rejects.toMatchObject({ code: "storage/unauthorized" });
  });
});

describe("encrypted documents and owner-approved support-case access", () => {
  it("lets a paired admin access only an explicitly shared encrypted document and revokes access", async () => {
    const pairing = await pair(true);
    await signInAs(stranger, "unpaired-admin", "admin");
    const docId = randomUUID();
    const path = `shared/${pairing.uid}/${docId}`;
    const key = randomBytes(32), nonce = randomBytes(12);
    const cipher = createCipheriv("aes-256-gcm", key, nonce);
    cipher.setAAD(Buffer.from(docId));
    const plaintext = Buffer.from("FICTIONAL SHARED DOCUMENT");
    const encrypted = Buffer.concat([Buffer.from([1]), nonce, cipher.update(plaintext), cipher.final(), cipher.getAuthTag()]);
    await uploadBytes(storageRef(owner, path), encrypted, { contentType: "application/octet-stream" });
    // Pairing alone does not authorize access to a private upload or private metadata.
    await expect(getBytes(storageRef(admin, path))).rejects.toMatchObject({ code: "storage/unauthorized" });
    await expect(getDoc(doc(getFirestore(admin.app), "sharedDocs", docId))).rejects.toMatchObject({ code: "permission-denied" });
    await httpsCallable(owner.functions, "publishSharedDocument")({ ...metadata(docId, pairing.caseId), allowedUids: ["ignored-forged-viewer"] });
    const row = (await getDoc(doc(getFirestore(admin.app), "sharedDocs", docId))).data()!;
    expect(row.allowedUids).toEqual([pairing.adminUid]);
    expect(row.ownerUid).toBe(pairing.uid);
    const received = Buffer.from(await getBytes(storageRef(admin, path)));
    expect(received.equals(plaintext)).toBe(false);
    const decrypt = createDecipheriv("aes-256-gcm", key, received.subarray(1, 13));
    decrypt.setAAD(Buffer.from(docId)); decrypt.setAuthTag(received.subarray(received.length - 16));
    expect(Buffer.concat([decrypt.update(received.subarray(13, received.length - 16)), decrypt.final()])).toEqual(plaintext);
    const listed = await getDocs(query(collection(getFirestore(admin.app), "sharedDocs"), where("allowedUids", "array-contains", pairing.adminUid)));
    expect(listed.docs.map((d) => d.id)).toContain(docId);
    await expect(getBytes(storageRef(stranger, path))).rejects.toMatchObject({ code: "storage/unauthorized" });
    await expect(getDoc(doc(getFirestore(stranger.app), "sharedDocs", docId))).rejects.toMatchObject({ code: "permission-denied" });
    await adminDb().doc("notes/private-note").set({ body: "FICTIONAL PRIVATE NOTE" });
    await adminDb().doc("documents/private-document").set({ encryptedPath: "LOCAL-ONLY-TEST-FIXTURE" });
    await expect(getDoc(doc(getFirestore(admin.app), "notes", "private-note"))).rejects.toMatchObject({ code: "permission-denied" });
    await expect(getDoc(doc(getFirestore(admin.app), "documents", "private-document"))).rejects.toMatchObject({ code: "permission-denied" });
    // Firestore is authoritative: a stale admin claim must not bypass a role downgrade.
    await adminDb().doc(`users/${pairing.adminUid}`).update({ role: "trusted" });
    await setClaims(pairing.adminUid, { role: "admin" });
    await admin.auth.currentUser!.getIdToken(true);
    await expect(getBytes(storageRef(admin, path))).rejects.toMatchObject({ code: "storage/unauthorized" });
    await expect(getDoc(doc(getFirestore(admin.app), "sharedDocs", docId))).rejects.toMatchObject({ code: "permission-denied" });
    await expectCallableError(httpsCallable(admin.functions, "listDocumentCases")(), "permission-denied");
    await adminDb().doc(`users/${pairing.adminUid}`).update({ role: "admin" });
    await setClaims(pairing.adminUid, { role: "admin" });
    await admin.auth.currentUser!.getIdToken(true);
    await httpsCallable(owner.functions, "revokeSharedDocument")({ docId });
    await expect(getBytes(storageRef(admin, path))).rejects.toBeDefined();
    await expect(getDoc(doc(getFirestore(admin.app), "sharedDocs", docId))).rejects.toMatchObject({ code: "permission-denied" });
    key.fill(0);
  });

  it("prevents invite replay, non-admin acceptance, and unpaired document publication", async () => {
    const pairing = await pair();
    await expectCallableError(httpsCallable(admin.functions, "acceptDocumentCaseInvite")({ code: pairing.code, publicKey: publicKey() }), "not-found");
    await signInAs(stranger, "trusted-not-admin", "trusted");
    await expectCallableError(httpsCallable(stranger.functions, "acceptDocumentCaseInvite")({ code: pairing.code, publicKey: publicKey() }), "permission-denied");
    const docId = randomUUID();
    await uploadBytes(storageRef(owner, `shared/${pairing.uid}/${docId}`), randomBytes(100), { contentType: "application/octet-stream" });
    await expectCallableError(httpsCallable(owner.functions, "publishSharedDocument")(metadata(docId, "wrong-case")), "permission-denied");
    expect((await adminDb().doc(`sharedDocs/${docId}`).get()).exists).toBe(false);
    await expectCallableError(httpsCallable(admin.functions, "publishSharedDocument")(metadata(docId, pairing.caseId)), "permission-denied");
  });

  it("refuses a password-only admin once two-step verification is required", async () => {
    await signInAs(owner, "document-owner", "survivor");
    await signInAs(admin, "document-admin", "admin");
    const invite = (await httpsCallable(owner.functions, "createDocumentCaseInvite")({ publicKey: publicKey() })).data as { code: string };
    await setAdminMfaRequired(null);
    await expectCallableError(
      httpsCallable(admin.functions, "acceptDocumentCaseInvite")({ code: invite.code, publicKey: publicKey() }),
      "permission-denied",
    );
    await setAdminMfaRequired(false);
    await httpsCallable(admin.functions, "acceptDocumentCaseInvite")({ code: invite.code, publicKey: publicKey() });
  });

  it("does not let stale survivor claims bypass the authoritative Firestore role", async () => {
    const pairing = await pair(true);
    await adminDb().doc(`users/${pairing.uid}`).update({ role: "trusted" });
    await setClaims(pairing.uid, { role: "survivor" });
    await owner.auth.currentUser!.getIdToken(true);
    await expectCallableError(httpsCallable(owner.functions, "createDocumentCaseInvite")({ publicKey: publicKey() }), "permission-denied");
    await expect(uploadBytes(storageRef(owner, `shared/${pairing.uid}/${randomUUID()}`), randomBytes(100),
      { contentType: "application/octet-stream" })).rejects.toMatchObject({ code: "storage/unauthorized" });
  });

  it("rejects plain uploads and prevents cross-owner storage-path authorization", async () => {
    const pairing = await pair();
    const docId = randomUUID();
    const path = `shared/${pairing.uid}/${docId}`;
    await expect(uploadBytes(storageRef(owner, path), Buffer.from("plaintext"), { contentType: "text/plain" })).rejects.toMatchObject({ code: "storage/unauthorized" });
    await uploadBytes(storageRef(owner, path), randomBytes(100), { contentType: "application/octet-stream" });
    await adminDb().doc(`sharedDocs/${docId}`).set({ ownerUid: "different-owner", allowedUids: [pairing.adminUid] });
    await expect(getBytes(storageRef(admin, path))).rejects.toMatchObject({ code: "storage/unauthorized" });
    await expectCallableError(httpsCallable(owner.functions, "publishSharedDocument")(metadata(docId, pairing.caseId)), "permission-denied");
  });
});
