import { DocumentReference, FieldValue, getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/https";
import { field, requireRole } from "./auth";

const batchSize = 200;
const entryIdPattern = /^[A-Za-z0-9_-]{1,128}$/;

async function deleteBatch(references: DocumentReference[]): Promise<void> {
  const batch = getFirestore().batch();
  for (const reference of references) batch.delete(reference);
  await batch.commit();
}

/**
 * A per-owner marker blocks fresh shares before the first delete.
 * An interrupted invocation leaves the marker in place and can safely be called again.
 */
export async function deleteEntryCopies(
  ownerUid: string,
  entryId: string,
  removeBatch = deleteBatch,
): Promise<void> {
  const db = getFirestore();
  const marker = db.doc(`users/${ownerUid}/journalEntryDeletions/${entryId}`);
  const complete = await db.runTransaction(async (tx) => {
    const current = await tx.get(marker);
    if (!current.exists) tx.create(marker, { startedAt: FieldValue.serverTimestamp() });
    return current.get("complete") === true;
  });
  if (complete) return;

  // The owner/entry index reaches copies even if the parent conversation no longer exists.
  // Validate the canonical document path again because the Admin SDK bypasses rules.
  for (;;) {
    const page = await db.collectionGroup("entries")
      .where("ownerUid", "==", ownerUid).where("entryId", "==", entryId)
      .limit(batchSize).get();
    if (page.empty) break;
    const references = page.docs.map((doc) => {
      const parts = doc.ref.path.split("/");
      if (parts.length !== 6 || parts[0] !== "conversations" || !parts[1].startsWith(`${ownerUid}:`)
        || parts[2] !== "sharedEntries" || parts[3] !== ownerUid || parts[4] !== "entries" || parts[5] !== entryId) {
        throw new Error("Unexpected shared entry path.");
      }
      return doc.ref;
    });
    await removeBatch(references);
  }

  // Also handle copies made by an earlier emulator build, before lookup fields were added.
  const conversations = await db.collection("conversations").where("members", "array-contains", ownerUid).get();
  const legacy = conversations.docs.filter((doc) => doc.id.startsWith(`${ownerUid}:`)).map((doc) =>
    doc.ref.collection("sharedEntries").doc(ownerUid).collection("entries").doc(entryId),
  );
  for (let index = 0; index < legacy.length; index += batchSize) {
    const candidates = await db.getAll(...legacy.slice(index, index + batchSize));
    const remaining = candidates.filter((doc) => doc.exists).map((doc) => doc.ref);
    if (remaining.length !== 0) await removeBatch(remaining);
  }
  await marker.update({ complete: true });
}

export const deleteSharedJournalEntry = onCall(async (request) => {
  const ownerUid = await requireRole(request, "survivor");
  const entryId = field(request.data, "entryId");
  if (typeof entryId !== "string" || !entryIdPattern.test(entryId)
    || Object.keys(request.data as object).some((key) => key !== "entryId")) {
    throw new HttpsError("invalid-argument", "Invalid entry deletion request.");
  }
  try {
    await deleteEntryCopies(ownerUid, entryId);
    return { cleaned: true };
  } catch {
    // Do not return or log IDs, paths, or entry contents.
    throw new HttpsError("unavailable", "Shared entry cleanup could not be confirmed. Retry when connected.");
  }
});
