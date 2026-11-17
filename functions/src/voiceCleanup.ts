import { getStorage } from "firebase-admin/storage";
import { warn } from "firebase-functions/logger";

const segment = /^[a-zA-Z0-9_:-]{1,256}$/;
const voiceId = /^voice-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/;

/**
 * Never accepts a client-supplied object path. The sender is bound by Firestore rules.
 *
 * A message whose IDs don't fit a Storage path can't have audio there, so it is skipped rather
 * than thrown: throwing would make the delete trigger retry for days and stop the expiry sweep
 * at that message every run, leaving every later expired message on the server.
 */
export async function deleteMessageAudio(conversationId: string, messageId: string, senderUid: unknown): Promise<void> {
  if (!voiceId.test(messageId)) return;
  if (!segment.test(conversationId) || typeof senderUid !== "string" || !segment.test(senderUid)) {
    // No IDs in the log: they identify a conversation and a user.
    warn("Skipped voice audio cleanup for a message with an invalid identity");
    return;
  }
  await getStorage().bucket().file(`voiceNotes/${conversationId}/${senderUid}/${messageId}`)
    .delete({ ignoreNotFound: true });
}

/** The caller must first authorize and freeze this exact conversation. */
export async function deleteConversationAudio(conversationId: string): Promise<void> {
  if (!segment.test(conversationId)) throw new Error("Invalid conversation identity.");
  const bucket = getStorage().bucket();
  const prefix = `voiceNotes/${conversationId}/`;
  await bucket.deleteFiles({ prefix });
  const [remaining] = await bucket.getFiles({ prefix, maxResults: 1, autoPaginate: false });
  if (remaining.length !== 0) throw new Error("Voice audio cleanup incomplete.");
}
