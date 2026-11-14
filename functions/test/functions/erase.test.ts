import { getStorage as getAdminStorage } from "firebase-admin/storage";
import { randomBytes } from "node:crypto";
import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { connectStorageEmulator, getBytes, getStorage, ref, uploadBytes } from "firebase/storage";
import {
  accountExists, adminDb, clearEmulators, Client, client, expectCallableError, signInAs,
} from "../support/emulator";

/** Erase my data, cloud half (backlog 13.3). Fictional data only. */

let owner: Client;
let other: Client;
const BUCKET = "gs://demo-deals.appspot.com";
const erase = (c: Client, data?: unknown) => httpsCallable(c.functions, "eraseMyCloudData")(data);
const exists = async (path: string) => (await adminDb().doc(path).get()).exists;
const storageRef = (c: Client, path: string) => ref(getStorage(c.app, BUCKET), path);

beforeAll(() => {
  owner = client();
  other = client();
  const [host, port] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST ?? "127.0.0.1:19199").split(":");
  for (const c of [owner, other]) connectStorageEmulator(getStorage(c.app, BUCKET), host, Number(port));
});

beforeEach(async () => {
  await Promise.all([owner, other].map((c) => signOut(c.auth)));
  await clearEmulators();
});

afterAll(async () => {
  await Promise.all([owner, other].map((c) => deleteApp(c.app)));
});

/** A survivor as the app creates one: role in users/{uid}, no custom claim. */
async function survivor(c: Client, label: string): Promise<string> {
  const uid = await signInAs(c, label);
  await adminDb().doc(`users/${uid}`).set({ role: "survivor", createdAt: new Date() });
  return uid;
}

/** Every per-user document the erase deletes, for [uid] paired with the trusted account [trustedUid]. */
function personalPaths(uid: string, trustedUid: string): string[] {
  const chat = `${uid}:${trustedUid}`;
  return [
    `users/${uid}`, `users/${uid}/devices/device-1`, `users/${uid}/inbox/entry-1`,
    `liveLocations/${uid}`, `userStatus/${uid}`, `presence/${uid}`, `sharedProfiles/${uid}`, `pairingRateLimits/${uid}`,
    `sharedDocs/doc-${uid}`, `pairings/${chat}`, `conversations/${chat}`, `conversations/${chat}/messages/m1`,
    `invites/invite-${uid}`, `wallets/${uid}`, `wallets/${uid}/transactions/t1`, `escalationOrders/${uid}`,
  ];
}

/** Records kept as evidence (conflict 7), all about [uid]. */
function evidencePaths(uid: string): string[] {
  return [
    `alerts/alert-${uid}`, `alerts/alert-${uid}/medical/info`, `alertEscalations/alert-${uid}`, `auditLog/staff-entry-${uid}`,
    `supportCases/case-${uid}`, `supportCases/case-${uid}/messages/s1`, `caseLinks/case-${uid}`,
    `supportCaseNumbers/CASE-${uid.slice(0, 6)}`, `documentCaseInvites/invite-hash-${uid}`,
  ];
}

async function seed(uid: string, trustedUid: string): Promise<void> {
  const db = adminDb();
  const chat = `${uid}:${trustedUid}`;
  const now = new Date();
  await Promise.all([
    db.doc(`users/${uid}/devices/device-1`).set({ token: "fake-token", updatedAt: now }),
    db.doc(`users/${uid}/inbox/entry-1`).set({ type: "NEW_MESSAGE", conversationId: chat, read: false }),
    db.doc(`liveLocations/${uid}`).set({ latitude: 53.5, longitude: -113.5, accuracyMeters: 10, viewers: [trustedUid] }),
    db.doc(`userStatus/${uid}`).set({ status: "in_danger", activeAlertId: `alert-${uid}` }),
    db.doc(`presence/${uid}`).set({ shareLastSeen: true, lastSeenAt: now }),
    db.doc(`sharedProfiles/${uid}`).set({ fields: { situationSummary: "FICTIONAL" }, updatedAt: now }),
    db.doc(`pairingRateLimits/${uid}`).set({ attempts: 1, windowStartedAt: now }),
    db.doc(`sharedDocs/doc-${uid}`).set({ ownerUid: uid, allowedUids: ["staff-1"], storagePath: `shared/${uid}/blob-1` }),
    db.doc(`pairings/${chat}`).set({ survivorUid: uid, trustedUid, status: "accepted", conversationId: chat }),
    db.doc(`conversations/${chat}`).set({ members: [uid, trustedUid], kind: "TRUSTED", pairingId: chat, archived: false }),
    db.doc(`conversations/${chat}/messages/m1`).set({ senderUid: uid, body: "RklDVElPTkFM", sentAt: now }),
    db.doc(`invites/invite-${uid}`).set({ survivorUid: uid, trustedUid: "", status: "pending" }),
    db.doc(`wallets/${uid}`).set({ balanceCents: 500, currency: "CAD", updatedAt: now }),
    db.doc(`escalationOrders/${uid}`).set({ order: [trustedUid], updatedAt: now }),
    db.doc(`wallets/${uid}/transactions/t1`).set({ amountCents: 500, type: "sandbox_topup", createdAt: now, clientTxId: "client-tx-1" }),
    // The trusted contact's own inbox entry for that chat is their data, not the survivor's.
    db.doc(`users/${trustedUid}/inbox/${chat}_m1`).set({ type: "NEW_MESSAGE", conversationId: chat, read: false }),
    db.doc(`alerts/alert-${uid}`).set({ survivorUid: uid, status: "active", recipientUids: [trustedUid] }),
    db.doc(`alerts/alert-${uid}/medical/info`).set({ allergies: "FICTIONAL" }),
    db.doc(`alertEscalations/alert-${uid}`).set({ survivorUid: uid, queue: ["trusted-next"], nextEscalationAt: now }),
    db.doc(`auditLog/staff-entry-${uid}`).set({ action: "assignSupportStaff", actorUid: "staff-1", targetUid: uid }),
    db.doc(`supportCases/case-${uid}`).set({ caseNumber: "CASE-1", status: "open" }),
    db.doc(`supportCases/case-${uid}/messages/s1`).set({ body: "FICTIONAL", fromStaff: false }),
    db.doc(`caseLinks/case-${uid}`).set({ survivorUid: uid }),
    db.doc(`supportCaseNumbers/CASE-${uid.slice(0, 6)}`).set({ caseId: `case-${uid}` }),
    db.doc(`documentCaseInvites/invite-hash-${uid}`).set({ caseId: `case-${uid}`, used: true }),
  ]);
}

/** Uploads an encrypted-looking blob as the signed-in owner; the rules need the survivor role first. */
async function upload(c: Client, path: string): Promise<void> {
  await uploadBytes(storageRef(c, path), randomBytes(64), { contentType: "application/octet-stream" });
}

describe("eraseMyCloudData", () => {
  it("erases voice files for the caller's conversation only", async () => {
    const uid = await survivor(owner, "voice-owner");
    const otherUid = await survivor(other, "voice-unrelated");
    const chat = `${uid}:trusted`;
    const unrelatedChat = `${otherUid}:trusted`;
    await Promise.all([
      adminDb().doc(`conversations/${chat}`).set({ members: [uid, "trusted"] }),
      adminDb().doc(`conversations/${unrelatedChat}`).set({ members: [otherUid, "trusted"] }),
    ]);
    const path = `voiceNotes/${chat}/${uid}/voice-test-1`;
    const unrelated = `voiceNotes/${unrelatedChat}/${otherUid}/voice-test-1`;
    await Promise.all([upload(owner, path), upload(other, unrelated)]);

    await expect(erase(owner, { conversationId: unrelatedChat })).resolves.toMatchObject({ data: { erased: true } });
    expect(await exists(`conversations/${chat}`)).toBe(false);
    expect(await exists(`conversations/${unrelatedChat}`)).toBe(true);
    expect((await getBytes(storageRef(other, unrelated))).byteLength).toBe(64);
    expect((await getAdminStorage().bucket().file(path).exists())[0]).toBe(false);
  });

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(erase(owner), "unauthenticated");
  });

  it.each([
    ["a trusted account", { role: "trusted" }, undefined],
    ["an admin account", { role: "admin" }, undefined],
    ["a legacy trusted claim", undefined, "trusted"],
  ])("rejects %s and erases nothing", async (_label, userDoc, claim) => {
    const uid = await signInAs(owner, "not-survivor", claim);
    if (userDoc) await adminDb().doc(`users/${uid}`).set({ ...userDoc, createdAt: new Date() });
    await seed(uid, "trusted-x");

    await expectCallableError(erase(owner), "permission-denied");

    for (const path of [...personalPaths(uid, "trusted-x").filter((p) => userDoc || p !== `users/${uid}`), ...evidencePaths(uid)]) {
      expect([path, await exists(path)]).toEqual([path, true]);
    }
  });

  it("rejects a non-boolean deleteAccount", async () => {
    await survivor(owner, "survivor");
    await expectCallableError(erase(owner, { deleteAccount: "yes" }), "invalid-argument");
  });

  it("deletes the survivor's cloud data and files, keeps evidence and leaves other users alone", async () => {
    const uid = await survivor(owner, "survivor");
    const otherUid = await survivor(other, "other-survivor");
    await seed(uid, "trusted-a");
    await seed(otherUid, "trusted-a");
    await upload(owner, `shared/${uid}/blob-1`);
    await upload(owner, `shared/${uid}/blob-2`);
    await upload(other, `shared/${otherUid}/blob-1`);

    const result = (await erase(owner)).data;

    expect(result).toEqual({ erased: true, accountDeleted: false });
    for (const path of personalPaths(uid, "trusted-a")) {
      expect([path, await exists(path)]).toEqual([path, false]);
    }
    for (const path of [...evidencePaths(uid), ...personalPaths(otherUid, "trusted-a"), ...evidencePaths(otherUid),
      `users/trusted-a/inbox/${uid}:trusted-a_m1`]) {
      expect([path, await exists(path)]).toEqual([path, true]);
    }
    for (const name of ["blob-1", "blob-2"]) {
      await expect(getBytes(storageRef(owner, `shared/${uid}/${name}`))).rejects.toMatchObject({ code: "storage/object-not-found" });
    }
    expect((await getBytes(storageRef(other, `shared/${otherUid}/blob-1`))).byteLength).toBe(64);
    // The account stays by default, so the survivor can sign in again later.
    expect(await accountExists(uid)).toBe(true);

    const audit = await adminDb().collection("auditLog").where("action", "==", "eraseCloudData").get();
    expect(audit.docs.map((doc) => Object.keys(doc.data()).sort())).toEqual([["action", "actorUid", "at"]]);
    expect(audit.docs[0].get("actorUid")).toBe(uid);
  });

  it("is safe to retry, including after users/{uid} is already gone", async () => {
    const uid = await survivor(owner, "survivor");
    await seed(uid, "trusted-a");

    await erase(owner);
    // A retry finds nothing left, still succeeds and still keeps the evidence.
    expect((await erase(owner)).data).toEqual({ erased: true, accountDeleted: false });
    // Data written again after a partial run (e.g. a late location update) is removed by the retry.
    await adminDb().doc(`liveLocations/${uid}`).set({ latitude: 1, longitude: 1, accuracyMeters: 1, viewers: [] });
    await erase(owner);

    for (const path of personalPaths(uid, "trusted-a")) {
      expect([path, await exists(path)]).toEqual([path, false]);
    }
    for (const path of evidencePaths(uid)) {
      expect([path, await exists(path)]).toEqual([path, true]);
    }
    expect((await adminDb().collection("auditLog").where("action", "==", "eraseCloudData").get()).size).toBe(3);
  });

  it("also accepts a legacy survivor claim", async () => {
    const uid = await signInAs(owner, "legacy-survivor", "survivor");
    await seed(uid, "trusted-a");

    await erase(owner);

    expect(await exists(`liveLocations/${uid}`)).toBe(false);
    expect(await exists(`alerts/alert-${uid}`)).toBe(true);
  });

  it("deletes the Firebase Auth account only when asked", async () => {
    const uid = await survivor(owner, "survivor");
    await seed(uid, "trusted-a");

    expect((await erase(owner, { deleteAccount: true })).data).toEqual({ erased: true, accountDeleted: true });

    expect(await accountExists(uid)).toBe(false);
    expect(await exists(`users/${uid}`)).toBe(false);
    expect(await exists(`alerts/alert-${uid}`)).toBe(true);
  });
});
