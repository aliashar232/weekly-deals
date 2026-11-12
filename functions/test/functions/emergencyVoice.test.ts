import { randomBytes, randomUUID, createCipheriv, createDecipheriv } from "node:crypto";
import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { getStorage, connectStorageEmulator, ref, uploadBytes, getBytes, deleteObject } from "firebase/storage";
import { getFirestore, connectFirestoreEmulator, doc, getDocFromServer, setDoc, serverTimestamp } from "firebase/firestore";
import { client, Client, adminDb, clearEmulators, signInAs, expectCallableError } from "../support/emulator";

let owner: Client, trusted: Client, stranger: Client;
let ownerUid: string, trustedUid: string;
const storageRef = (c: Client, path: string) => ref(getStorage(c.app, "gs://demo-deals.appspot.com"), path);
beforeAll(() => {
  owner = client(); trusted = client(); stranger = client();
  const sh = (process.env.FIREBASE_STORAGE_EMULATOR_HOST ?? "127.0.0.1:19199").split(":");
  const fh = (process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:18080").split(":");
  for (const c of [owner, trusted, stranger]) {
    connectStorageEmulator(getStorage(c.app, "gs://demo-deals.appspot.com"), sh[0], Number(sh[1]));
    connectFirestoreEmulator(getFirestore(c.app), fh[0], Number(fh[1]));
  }
});
beforeEach(async () => {
  await Promise.all([owner, trusted, stranger].map(c => signOut(c.auth)));
  await clearEmulators();
  ownerUid = await signInAs(owner, "emergency-owner");
  trustedUid = await signInAs(trusted, "emergency-trusted");
  const unrelated = await signInAs(stranger, "emergency-stranger", "trusted");
  await adminDb().doc(`users/${ownerUid}`).set({ role: "survivor" });
  await adminDb().doc(`users/${trustedUid}`).set({ role: "trusted", displayName: "Test trusted name" });
  await adminDb().doc(`users/${unrelated}`).set({ role: "trusted" });
  await adminDb().doc(`pairings/${ownerUid}:${trustedUid}`).set({ survivorUid: ownerUid, trustedUid: trustedUid, status: "accepted" });
});
afterAll(async () => { await Promise.all([owner, trusted, stranger].map(c => deleteApp(c.app))); });

it("43: replaces only selected emergency fields and removes a deselected address", async () => {
  const target = doc(getFirestore(owner.app), "sharedProfiles", ownerUid);
  const read = () => getDocFromServer(doc(getFirestore(trusted.app), "sharedProfiles", ownerUid));
  await setDoc(target, { fields: { emergencyAddress: "Test address", medicalInfo: "Shared test medical" }, updatedAt: serverTimestamp() });
  expect((await read()).get("fields")).toEqual({ emergencyAddress: "Test address", medicalInfo: "Shared test medical" });
  await setDoc(target, { fields: { medicalInfo: "Updated test medical" }, updatedAt: serverTimestamp() });
  expect((await read()).get("fields")).toEqual({ medicalInfo: "Updated test medical" });
  await expect(getDocFromServer(doc(getFirestore(stranger.app), "sharedProfiles", ownerUid))).rejects.toBeDefined();
  await expect(setDoc(target, { fields: { emergencyAddress: "x".repeat(4001) }, updatedAt: serverTimestamp() })).rejects.toBeDefined();
  await adminDb().doc(`pairings/${ownerUid}:${trustedUid}`).delete();
  await expect(read()).rejects.toBeDefined();
});

async function seedAlert() {
  const id = randomUUID();
  await adminDb().doc(`alerts/${id}`).set({ survivorUid: ownerUid, recipientUids: [trustedUid], status: "active", acknowledgements: {}, createdAt: new Date() });
  return id;
}
it("44: stores an authoritative name/time once and the survivor can read it", async () => {
  const id = await seedAlert();
  const call = () => httpsCallable(trusted.functions, "acknowledgeAlert")({ alertId: id, name: "Forged", at: 1 });
  expect((await call()).data).toEqual({ acknowledged: true, alertId: id });
  const first = (await adminDb().doc(`alerts/${id}`).get()).get("acknowledgements")[trustedUid];
  await call();
  const saved = await getDocFromServer(doc(getFirestore(owner.app), "alerts", id));
  expect(saved.get("acknowledgements")[trustedUid].toMillis()).toBe(first.toMillis());
  expect(saved.get("acknowledgementDetails")[trustedUid].name).toBe("Test trusted name");
  expect(saved.get("status")).toBe("active");
  await expect(setDoc(doc(getFirestore(trusted.app), "alerts", id), { acknowledgements: {} })).rejects.toBeDefined();
});
it("44: rejects nonrecipients, removed pairings, stale roles and inactive alerts", async () => {
  const id = await seedAlert();
  await expectCallableError(httpsCallable(stranger.functions, "acknowledgeAlert")({ alertId: id }), "permission-denied");
  await adminDb().doc(`pairings/${ownerUid}:${trustedUid}`).delete();
  await expectCallableError(httpsCallable(trusted.functions, "acknowledgeAlert")({ alertId: id }), "permission-denied");
  await adminDb().doc(`pairings/${ownerUid}:${trustedUid}`).set({ survivorUid: ownerUid, trustedUid: trustedUid, status: "accepted" });
  await adminDb().doc(`alerts/${id}`).update({ status: "resolved" });
  await expectCallableError(httpsCallable(trusted.functions, "acknowledgeAlert")({ alertId: id }), "failed-precondition");
});

it("44: handles simultaneous acknowledgments without losing either recipient", async () => {
  const second = client();
  try {
    const secondUid = await signInAs(second, "second-recipient", "trusted");
    const id = await seedAlert();
    await adminDb().doc(`pairings/${ownerUid}:${secondUid}`).set({ survivorUid: ownerUid, trustedUid: secondUid, status: "accepted" });
    await adminDb().doc(`alerts/${id}`).update({ recipientUids: [trustedUid, secondUid] });
    await Promise.all([httpsCallable(trusted.functions, "acknowledgeAlert")({ alertId: id }), httpsCallable(second.functions, "acknowledgeAlert")({ alertId: id })]);
    expect(Object.keys((await adminDb().doc(`alerts/${id}`).get()).get("acknowledgements")).sort()).toEqual([trustedUid, secondUid].sort());
  } finally { await deleteApp(second.app); }
});
it("44: rejects unauthenticated calls and a stored trusted-role downgrade", async () => {
  const id = await seedAlert();
  await signOut(stranger.auth);
  await expectCallableError(httpsCallable(stranger.functions, "acknowledgeAlert")({ alertId: id }), "unauthenticated");
  await adminDb().doc(`users/${trustedUid}`).update({ role: "survivor" });
  await expectCallableError(httpsCallable(trusted.functions, "acknowledgeAlert")({ alertId: id }), "permission-denied");
});

async function conversation() {
  const id = randomUUID();
  await adminDb().doc(`conversations/${id}`).set({ members: [ownerUid, trustedUid], kind: "TRUSTED", archived: false });
  return id;
}
it("50: the paired member downloads ciphertext and can decrypt it; outsiders cannot read it", async () => {
  const conversationId = await conversation(); const id = randomUUID();
  const key = randomBytes(32), nonce = randomBytes(12), plain = Buffer.from("fake AAC voice bytes");
  const cipher = createCipheriv("aes-256-gcm", key, nonce); cipher.setAAD(Buffer.from(`voice:${conversationId}:${id}`));
  const packet = Buffer.concat([nonce, cipher.update(plain), cipher.final(), cipher.getAuthTag()]);
  const path = `voiceNotes/${conversationId}/${ownerUid}/${id}`;
  await uploadBytes(storageRef(owner, path), packet, { contentType: "application/octet-stream" });
  const loaded = Buffer.from(await getBytes(storageRef(trusted, path)));
  expect(loaded.includes(plain)).toBe(false);
  const decipher = createDecipheriv("aes-256-gcm", key, loaded.subarray(0, 12));
  decipher.setAAD(Buffer.from(`voice:${conversationId}:${id}`)); decipher.setAuthTag(loaded.subarray(-16));
  expect(Buffer.concat([decipher.update(loaded.subarray(12, -16)), decipher.final()])).toEqual(plain);
  await expect(getBytes(storageRef(stranger, path))).rejects.toMatchObject({ code: "storage/unauthorized" });
  await expect(deleteObject(storageRef(trusted, path))).rejects.toMatchObject({ code: "storage/unauthorized" });
  await adminDb().doc(`conversations/${conversationId}`).update({ members: [ownerUid] });
  await expect(getBytes(storageRef(trusted, path))).rejects.toMatchObject({ code: "storage/unauthorized" });
});
it("50: rejects cross-conversation uploads, impersonation, overwrites and plaintext MIME", async () => {
  const conversationId = await conversation(), id = randomUUID();
  const path = `voiceNotes/${conversationId}/${ownerUid}/${id}`;
  const encrypted = randomBytes(100);
  await expect(uploadBytes(storageRef(stranger, path), encrypted, { contentType: "application/octet-stream" })).rejects.toMatchObject({ code: "storage/unauthorized" });
  await expect(uploadBytes(storageRef(trusted, path), encrypted, { contentType: "application/octet-stream" })).rejects.toMatchObject({ code: "storage/unauthorized" });
  await expect(uploadBytes(storageRef(owner, path), encrypted, { contentType: "audio/mp4" })).rejects.toMatchObject({ code: "storage/unauthorized" });
  await uploadBytes(storageRef(owner, path), encrypted, { contentType: "application/octet-stream" });
  await expect(uploadBytes(storageRef(owner, path), randomBytes(100), { contentType: "application/octet-stream" })).rejects.toMatchObject({ code: "storage/unauthorized" });
  await expect(uploadBytes(storageRef(owner, `voiceNotes/${conversationId}/${ownerUid}/${randomUUID()}`), randomBytes(2 * 1024 * 1024 + 1), { contentType: "application/octet-stream" })).rejects.toMatchObject({ code: "storage/unauthorized" });
});
