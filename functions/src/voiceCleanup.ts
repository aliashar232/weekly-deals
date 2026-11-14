import { getStorage } from "firebase-admin/storage";

const segment = /^[a-zA-Z0-9_:-]{1,256}$/;
const voiceId = /^voice-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/;

/** Never accepts a client-supplied object path. The sender is bound by Firestore rules. */
export async function deleteMessageAudio(conversationId: string, messageId: string, senderUid: unknown): Promise<void> {
  if (!voiceId.test(messageId)) return;
  if (!segment.test(conversationId) || typeof senderUid !== "string" || !segment.test(senderUid)) {
    throw new Error("Invalid voice message identity.");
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
