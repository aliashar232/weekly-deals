import { DocumentReference, getFirestore, QueryDocumentSnapshot, Timestamp } from "firebase-admin/firestore";

import { deleteMessageAudio } from "./voiceCleanup";

const CONVERSATIONS = "conversations";
const MESSAGES = "messages";
const USERS = "users";
const INBOX = "inbox";
const PAGE_SIZE = 100;
const MAX_BATCH_WRITES = 500;

// Admin SDK only, no firebase-functions import, so the emulator tests can call it directly;
// expireMessages.ts schedules it.

/**
 * Deletes chat messages whose `expiresAt` is at or before [now], with the recipients' inbox
 * entries for them, and returns how many messages were deleted (backlog 18.2).
 *
 * Chat messages are evidence and stay append-only. Only a message its sender timed with the
 * disappearing-message option (#18) has `expiresAt`, so an ordinary message never matches. The
 * field is the plain copy of the expiry that is also encrypted in the body for the phones.
 *
 * The `messages` collection group also holds support case messages; only those under
 * `conversations/` are deleted. Bodies are never read: the query returns only expiry and sender metadata.
 * The TTL policy on the same field (firestore.indexes.json) is a backstop, but Firestore TTL
 * can lag a day and is not emulated, hence this sweep.
 */
export async function deleteExpiredMessages(now: Date = new Date()): Promise<number> {
  const db = getFirestore();
  const cutoff = Timestamp.fromDate(now);
  const membersByConversation = new Map<string, string[]>();
  let deleted = 0;
  let after: QueryDocumentSnapshot | undefined;

  for (;;) {
    let query = db.collectionGroup(MESSAGES)
      .where("expiresAt", "<=", cutoff)
      .orderBy("expiresAt")
      .select("expiresAt", "senderUid")
      .limit(PAGE_SIZE);
    if (after) query = query.startAfter(after);
    const page = await query.get();
    if (page.empty) break;
    after = page.docs[page.docs.length - 1];

    const deletes: DocumentReference[] = [];
    for (const message of page.docs) {
      const conversation = message.ref.parent.parent;
      if (!conversation || conversation.parent.id !== CONVERSATIONS || conversation.parent.parent !== null) continue;
      await deleteMessageAudio(conversation.id, message.id, message.get("senderUid"));
      // Inbox entry IDs come from the message (notifications.addInboxEntry). They go before the
      // message, so a sweep cut short never leaves an entry whose message is already gone.
      for (const uid of await membersOf(conversation, membersByConversation)) {
        deletes.push(db.collection(USERS).doc(uid).collection(INBOX).doc(`${conversation.id}_${message.id}`));
      }
      deletes.push(message.ref);
      deleted += 1;
    }
    for (let start = 0; start < deletes.length; start += MAX_BATCH_WRITES) {
      const batch = db.batch();
      deletes.slice(start, start + MAX_BATCH_WRITES).forEach((ref) => batch.delete(ref));
      await batch.commit();
    }
    if (page.size < PAGE_SIZE) break;
  }
  return deleted;
}

/** The conversation's member UIDs, read once per sweep; none when it is missing or malformed. */
async function membersOf(conversation: DocumentReference, cache: Map<string, string[]>): Promise<string[]> {
  const cached = cache.get(conversation.id);
  if (cached) return cached;
  const members: unknown = (await conversation.get()).get("members");
  const uids = Array.isArray(members)
    ? [...new Set(members.filter((uid): uid is string => typeof uid === "string" && uid.length > 0))]
    : [];
  cache.set(conversation.id, uids);
  return uids;
}
