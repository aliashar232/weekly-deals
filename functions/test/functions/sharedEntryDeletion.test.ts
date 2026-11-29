import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { connectFirestoreEmulator, doc, getFirestore, serverTimestamp, setDoc } from "firebase/firestore";
import { httpsCallable } from "firebase/functions";
import { deleteEntryCopies } from "../../src/sharedEntryDeletionCore";
import { adminDb, clearEmulators, client, expectCallableError, signInAs } from "../support/emulator";

const owner = client();
const trusted = client();
const otherOwner = client();
const callers = [owner, trusted, otherOwner];
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:18080").split(":");
for (const account of callers) connectFirestoreEmulator(getFirestore(account.app), host, Number(port));

const entryId = "shared-note";
const deleteAs = (account: typeof owner, payload: unknown = { entryId }) =>
  httpsCallable(account.functions, "deleteSharedJournalEntry")(payload);
let ownerUid: string;
let trustedUid: string;
let otherUid: string;
const copyPath = (from: string, to: string, id = entryId) =>
  `conversations/${from}:${to}/sharedEntries/${from}/entries/${id}`;
const markerPath = () => `users/${ownerUid}/journalEntryDeletions/${entryId}`;
const body = "A".repeat(64);

beforeEach(async () => {
  await Promise.all(callers.map((account) => signOut(account.auth)));
  await clearEmulators();
  ownerUid = await signInAs(owner, "deletion-owner");
  trustedUid = await signInAs(trusted, "deletion-trusted");
  otherUid = await signInAs(otherOwner, "deletion-other");
  const db = adminDb();
  await Promise.all([
    db.doc(`users/${ownerUid}`).set({ role: "survivor" }),
    db.doc(`users/${trustedUid}`).set({ role: "trusted" }),
    db.doc(`users/${otherUid}`).set({ role: "survivor" }),
    db.doc(`pairings/${ownerUid}:${trustedUid}`).set({ survivorUid: ownerUid, trustedUid, status: "accepted" }),
    db.doc(`conversations/${ownerUid}:${trustedUid}`).set({ members: [ownerUid, trustedUid] }),
  ]);
});

afterAll(async () => { await Promise.all(callers.map((account) => deleteApp(account.app))); });

function writeAsOwner(id = entryId) {
  return setDoc(doc(getFirestore(owner.app), copyPath(ownerUid, trustedUid, id)), {
    ownerUid, entryId: id, recipientUid: trustedUid, body, sharedAt: serverTimestamp(),
  });
}

it("deletes every recipient copy, including an indexed copy without a parent, and is idempotent", async () => {
  const db = adminDb();
  await writeAsOwner();
  await writeAsOwner("other-note");
  await db.doc(copyPath(ownerUid, "old-pair")).set({
    ownerUid, entryId, recipientUid: "old-pair", body,
  });
  await db.doc(copyPath(otherUid, trustedUid)).set({
    ownerUid: otherUid, entryId, recipientUid: trustedUid, body,
  });
  await expect(deleteAs(owner)).resolves.toMatchObject({ data: { cleaned: true } });
  await expect(deleteAs(owner)).resolves.toMatchObject({ data: { cleaned: true } });
  expect((await db.doc(copyPath(ownerUid, trustedUid)).get()).exists).toBe(false);
  expect((await db.doc(copyPath(ownerUid, "old-pair")).get()).exists).toBe(false);
  expect((await db.doc(copyPath(ownerUid, trustedUid, "other-note")).get()).exists).toBe(true);
  expect((await db.doc(copyPath(otherUid, trustedUid)).get()).exists).toBe(true);
  await expect(writeAsOwner()).rejects.toMatchObject({ code: "permission-denied" });
});

it("rejects recipients, signed-out callers, and attempts to pass another owner's UID", async () => {
  await writeAsOwner();
  await expectCallableError(deleteAs(trusted), "permission-denied");
  await expectCallableError(deleteAs(otherOwner, { entryId, ownerUid }), "invalid-argument");
  await signOut(trusted.auth);
  await expectCallableError(deleteAs(trusted), "unauthenticated");
  expect((await adminDb().doc(copyPath(ownerUid, trustedUid)).get()).exists).toBe(true);
  expect((await adminDb().doc(markerPath()).get()).exists).toBe(false);
});

it("blocks another share after the marker commits and retries safely after a partial failure", async () => {
  const db = adminDb();
  await writeAsOwner();
  const second = copyPath(ownerUid, "second-pair");
  await db.doc(second).set({ ownerUid, entryId, recipientUid: "second-pair", body });
  await expect(deleteEntryCopies(ownerUid, entryId, async (refs) => {
    await expect(writeAsOwner()).rejects.toMatchObject({ code: "permission-denied" });
    await refs[0].delete();
    throw new Error("Simulated partial failure");
  })).rejects.toThrow("Simulated partial failure");
  expect((await db.doc(markerPath()).get()).get("complete")).toBeUndefined();
  expect((await db.collectionGroup("entries").where("ownerUid", "==", ownerUid)
    .where("entryId", "==", entryId).get()).size).toBe(1);
  await expect(deleteAs(owner)).resolves.toMatchObject({ data: { cleaned: true } });
  expect((await db.doc(markerPath()).get()).get("complete")).toBe(true);
  expect((await db.collectionGroup("entries").where("ownerUid", "==", ownerUid)
    .where("entryId", "==", entryId).get()).empty).toBe(true);
});

it("removes legacy copies for an existing conversation", async () => {
  const reference = adminDb().doc(copyPath(ownerUid, trustedUid));
  await reference.set({ recipientUid: trustedUid, body });
  await expect(deleteAs(owner)).resolves.toMatchObject({ data: { cleaned: true } });
  expect((await reference.get()).exists).toBe(false);
});

it("leaves no copy when another device tries to share during cleanup", async () => {
  await writeAsOwner();
  const results = await Promise.allSettled([deleteAs(owner), writeAsOwner()]);
  expect(results[0]).toMatchObject({ status: "fulfilled", value: { data: { cleaned: true } } });
  expect((await adminDb().doc(copyPath(ownerUid, trustedUid)).get()).exists).toBe(false);
  expect((await adminDb().doc(markerPath()).get()).get("complete")).toBe(true);
});
