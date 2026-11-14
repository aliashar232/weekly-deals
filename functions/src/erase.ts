import { getAuth } from "firebase-admin/auth";
import { DocumentReference, FieldValue, getFirestore } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/https";
import { AUDIT_LOG, field } from "./auth";
import { requireAlertSurvivor } from "./medical";
import { deleteConversationAudio } from "./voiceCleanup";

/**
 * Erase my data, cloud half (backlog 13.3, design doc 3.3.3.e). The app calls this before it wipes
 * the phone (13.2), while the survivor is still signed in. Only the caller's own data is touched.
 *
 * DELETED (everything keyed by, or owned by, the caller):
 * - users/{uid} with its devices (push tokens) and inbox subcollections
 * - liveLocations/{uid}, userStatus/{uid}, presence/{uid}, sharedProfiles/{uid}, pairingRateLimits/{uid}
 * - escalationOrders/{uid}, the ranked contact list (45.2)
 * - wallets/{uid} with its transactions (the 46.2 sandbox ledger: test money, not evidence)
 * - sharedDocs where ownerUid == uid, and every Storage object under shared/{uid}/
 * - conversations the caller is a member of, with their messages (trusted-contact chats)
 * - pairings where survivorUid == uid, and invites where survivorUid == uid
 * - the Firebase Auth account, only when `deleteAccount: true` is sent (default false)
 *
 * KEPT as evidence or staff records. NEEDS TEAM AGREEMENT (backlog conflict 7):
 * - alerts/{id} (and an active alert's medical/info, which resolveAlert deletes on resolution):
 *   proof that an alert was raised and who it went to.
 * - auditLog: the staff accountability trail; it never holds message text or coordinates.
 * - supportCases/{id} with their messages, caseLinks/{id}, supportCaseNumbers and
 *   documentCaseInvites: support-staff case records. caseLinks still joins a case to the uid.
 * Nothing in them is stripped or anonymised yet; if the team agrees, that belongs here.
 * - alertEscalations/{alertId}: an alert that is still open keeps escalating to the next contact.
 *   Erase may be forced on the survivor, so it must not quietly stop help that is on its way; the
 *   entry deletes itself when escalation ends.
 * Other people's data is never touched, e.g. a trusted contact's inbox entries for a deleted chat.
 *
 * Idempotent: every step deletes what is still there, so a retry after a failure (or a timeout on
 * the phone) finishes the job. users/{uid} goes last, because the role check reads it.
 * Never log uids, counts per user or any content from here.
 */

const USERS = "users";
const SHARED_DOCS = "sharedDocs";
const CONVERSATIONS = "conversations";
const PAIRINGS = "pairings";
const INVITES = "invites";
/** Single documents whose id is the caller's uid. */
const WALLETS = "wallets";
const PER_USER_DOCS = ["liveLocations", "userStatus", "presence", "sharedProfiles", "pairingRateLimits", "escalationOrders"];
const BATCH_LIMIT = 500;

/**
 * Survivors only, with the Firestore-aware role check app-created accounts need. An account with
 * neither a users doc nor a role claim is let through: that is a retry after users/{uid} was
 * already erased, and the caller can only erase what is still keyed to its own uid.
 */
async function requireEraseCaller(request: CallableRequest): Promise<string> {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign-in required.");
  const uid = request.auth.uid;
  const user = await getFirestore().collection(USERS).doc(uid).get();
  if (!user.exists && request.auth.token.role === undefined) return uid;
  return requireAlertSurvivor(request);
}

function requireDeleteAccount(data: unknown): boolean {
  const value = field(data, "deleteAccount");
  if (value === undefined || value === null) return false;
  if (typeof value !== "boolean") throw new HttpsError("invalid-argument", "deleteAccount must be true or false.");
  return value;
}

async function deleteDocs(refs: DocumentReference[]): Promise<void> {
  const db = getFirestore();
  for (let start = 0; start < refs.length; start += BATCH_LIMIT) {
    const batch = db.batch();
    refs.slice(start, start + BATCH_LIMIT).forEach((ref) => batch.delete(ref));
    await batch.commit();
  }
}

/** The status code of a Google Cloud Storage error, if it has one. */
function storageStatus(error: unknown): unknown {
  return (error as { code?: unknown }).code;
}

/**
 * Deletes the caller's cloud data (see the file comment for what is kept).
 * `{ deleteAccount?: boolean }`; returns `{ erased: true, accountDeleted }`.
 * deleteAccount also removes the Firebase Auth account, which signs the survivor out everywhere
 * and means the same account can never sign in again. Off by default: the app wipes the phone
 * and signs out anyway, and a kept account can sign in later to repeat a failed erase.
 */
export const eraseMyCloudData = onCall(async (request): Promise<{ erased: true; accountDeleted: boolean }> => {
  const uid = await requireEraseCaller(request);
  const deleteAccount = requireDeleteAccount(request.data);
  const db = getFirestore();

  // Shared documents: the authorization docs first, then the ciphertext (as revokeSharedDocument).
  const sharedDocs = await db.collection(SHARED_DOCS).where("ownerUid", "==", uid).get();
  await deleteDocs(sharedDocs.docs.map((doc) => doc.ref));
  await getStorage().bucket().deleteFiles({ prefix: `shared/${uid}/` }).catch((error: unknown) => {
    // 404: no document bucket is configured, so there is nothing to delete.
    if (storageStatus(error) !== 404) throw error;
  });

  // Chats before the pairings that point at them, so a retry can still find any that are left.
  const conversations = await db.collection(CONVERSATIONS).where("members", "array-contains", uid).get();
  for (const conversation of conversations.docs) {
    const authorized = await db.runTransaction(async (tx) => {
      const current = await tx.get(conversation.ref);
      const members: unknown = current.get("members");
      if (!Array.isArray(members) || !members.includes(uid)) return false;
      tx.update(conversation.ref, { cloudErasePending: true });
      return true;
    });
    if (!authorized) continue;
    await deleteConversationAudio(conversation.id);
    await db.recursiveDelete(conversation.ref);
  }
  const [pairings, invites] = await Promise.all([
    db.collection(PAIRINGS).where("survivorUid", "==", uid).get(),
    db.collection(INVITES).where("survivorUid", "==", uid).get(),
  ]);
  await deleteDocs([...pairings.docs, ...invites.docs].map((doc) => doc.ref));

  await deleteDocs(PER_USER_DOCS.map((collection) => db.collection(collection).doc(uid)));
  await db.recursiveDelete(db.collection(WALLETS).doc(uid));

  // One entry per attempt, with no personal data: no target, counts or content.
  await db.collection(AUDIT_LOG).add({ action: "eraseCloudData", actorUid: uid, at: FieldValue.serverTimestamp() });

  await db.recursiveDelete(db.collection(USERS).doc(uid));

  if (deleteAccount) {
    await getAuth().deleteUser(uid).catch((error: unknown) => {
      if ((error as { code?: unknown }).code !== "auth/user-not-found") throw error;
    });
  }
  return { erased: true, accountDeleted: deleteAccount };
});
