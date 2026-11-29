import { HttpsError, onCall } from "firebase-functions/https";
import { field, requireRole } from "./auth";
import { deleteEntryCopies } from "./sharedEntryDeletionCore";

export { deleteEntryCopies } from "./sharedEntryDeletionCore";

const entryIdPattern = /^[A-Za-z0-9_-]{1,128}$/;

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
