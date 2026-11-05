import { logger } from "firebase-functions";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { onDocumentCreated } from "firebase-functions/firestore";
import { deadTokens, NotificationType, pushPayload, recipientsOf } from "./notificationPayloads";

const USERS = "users";
const DEVICES = "devices";
const INBOX = "inbox";
const CONVERSATIONS = "conversations";

/**
 * Stores an inbox entry for [uid] and reports whether it is new. The entry ID comes from the
 * message, so a retried trigger or callable cannot create a second entry or a second push.
 * Also used by support replies, with the case id as [conversationId] (#34).
 * A disappearing message's [expiresAt] is copied, so the TTL policy also removes the entry (18.2).
 */
export async function addInboxEntry(
  uid: string,
  conversationId: string,
  messageId: string,
  expiresAt?: Timestamp,
): Promise<boolean> {
  const ref = getFirestore().collection(USERS).doc(uid).collection(INBOX).doc(`${conversationId}_${messageId}`);
  try {
    await ref.create({
      type: NotificationType.NEW_MESSAGE,
      conversationId,
      createdAt: FieldValue.serverTimestamp(),
      read: false,
      ...(expiresAt ? { expiresAt } : {}),
    });
    return true;
  } catch (error) {
    if ((error as { code?: unknown }).code === 6) return false; // ALREADY_EXISTS: a retry
    throw error;
  }
}

/**
 * Gives a trusted contact an inbox entry for a new alert (12.3). Like [addInboxEntry], the ID comes
 * from the alert, so a retried alert never adds a second entry or sends a second push.
 */
export async function addAlertInboxEntry(
  uid: string,
  alertId: string,
  type: string = NotificationType.ALERT_RAISED,
): Promise<boolean> {
  // A cancellation gets its own entry next to the raised one.
  const suffix = type === NotificationType.ALERT_RAISED ? "" : `_${type}`;
  const ref = getFirestore().collection(USERS).doc(uid).collection(INBOX).doc(`alert_${alertId}${suffix}`);
  try {
    await ref.create({
      type,
      alertId,
      createdAt: FieldValue.serverTimestamp(),
      read: false,
    });
    return true;
  } catch (error) {
    if ((error as { code?: unknown }).code === 6) return false; // ALREADY_EXISTS: a retry
    throw error;
  }
}

/**
 * Tells the survivor that [trustedUid] has seen their alert (44.1/45.2). The app shows it as
 * "<name> has seen your alert" in the hidden Updates list, finding the name from the pairing's
 * conversation id. One entry per contact and alert, so a retry adds nothing.
 */
export async function addAlertAcknowledgedEntry(survivorUid: string, alertId: string, trustedUid: string): Promise<boolean> {
  const ref = getFirestore().collection(USERS).doc(survivorUid).collection(INBOX).doc(`alert_${alertId}_ack_${trustedUid}`);
  try {
    await ref.create({
      type: NotificationType.ALERT_ACKNOWLEDGED,
      alertId,
      conversationId: `${survivorUid}:${trustedUid}`,
      createdAt: FieldValue.serverTimestamp(),
      read: false,
    });
    return true;
  } catch (error) {
    if ((error as { code?: unknown }).code === 6) return false; // ALREADY_EXISTS: a retry
    throw error;
  }
}

/** Sends a data-only push of [type] to every device of [uids] and removes dead tokens. */
export async function pushTo(uids: string[], type: string): Promise<void> {
  // FCM is not emulated; the local emulator suite has no device to deliver to.
  if (uids.length === 0 || process.env.FUNCTIONS_EMULATOR === "true") return;
  const db = getFirestore();
  const devices = (await Promise.all(uids.map((uid) => db.collection(USERS).doc(uid).collection(DEVICES).get())))
    .flatMap((snapshot) => snapshot.docs);
  const tokens = devices.map((device) => device.get("token")).filter((token): token is string => typeof token === "string");
  if (tokens.length === 0) return;

  const response = await getMessaging().sendEachForMulticast({ tokens, ...pushPayload(type) });
  const dead = new Set(deadTokens(tokens, response));
  await Promise.all(devices.filter((device) => dead.has(device.get("token"))).map((device) => device.ref.delete()));
  // Counts only: tokens and user IDs stay out of the logs.
  logger.info("Push sent", { sent: response.successCount, failed: response.failureCount, removed: dead.size });
}

/**
 * When a chat message is written, gives every other member an inbox entry for the unlocked
 * app (#7) and a data-only push that the app shows as "New deal found!" (#28). The message
 * body is ciphertext and is never read here.
 */
export const onMessageCreated = onDocumentCreated(
  `${CONVERSATIONS}/{conversationId}/messages/{messageId}`,
  async (event) => {
    const { conversationId, messageId } = event.params;
    const senderUid = event.data?.get("senderUid");
    if (typeof senderUid !== "string") return;
    const expiresAt: unknown = event.data?.get("expiresAt");

    const conversation = await getFirestore().collection(CONVERSATIONS).doc(conversationId).get();
    const members: unknown = conversation.get("members");
    // Rules already require the sender to be a member; checked again so nothing else can trigger pushes.
    if (!Array.isArray(members) || !members.includes(senderUid)) return;
    const recipients = recipientsOf(members, senderUid);

    const added = await Promise.all(recipients.map((uid) =>
      addInboxEntry(uid, conversationId, messageId, expiresAt instanceof Timestamp ? expiresAt : undefined)));
    await pushTo(recipients.filter((_, index) => added[index]), NotificationType.NEW_MESSAGE);
  },
);
