import { onDocumentDeleted } from "firebase-functions/v2/firestore";
import { deleteMessageAudio } from "./voiceCleanup";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { onSchedule } from "firebase-functions/scheduler";
import { deleteExpiredMessages } from "./messageExpiry";

/**
 * Deletes expired disappearing messages every 15 minutes, so a message is gone from the server
 * soon after its timer rather than whenever the TTL policy gets to it (backlog 18.2).
 */
export const expireMessages = onSchedule("every 15 minutes", async () => {
  const deleted = await deleteExpiredMessages();
  // A count only: conversation, message and user IDs stay out of the logs.
  logger.info("Expired messages deleted", { deleted });
  const db = getFirestore();
  const rooms = await db.collection("receiptRooms").where("startedAt", "<=",
    Timestamp.fromMillis(Date.now() - 2 * 60 * 60 * 1000)).limit(50).get();
  for (const room of rooms.docs) await db.recursiveDelete(room.ref);
});

// Firestore TTL can delete a message before the scheduled sweep sees it.
export const deleteExpiredVoiceAudio = onDocumentDeleted({
  document: "conversations/{conversationId}/messages/{messageId}",
  retry: true,
}, async (event) => {
  if (!event.data?.get("expiresAt")) return;
  await deleteMessageAudio(event.params.conversationId, event.params.messageId, event.data.get("senderUid"));
});
