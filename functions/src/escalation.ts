import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { HttpsError, onCall } from "firebase-functions/https";
import { onSchedule } from "firebase-functions/scheduler";
import { field, isUid, requireRole } from "./auth";
import {
  ESCALATION_ORDERS,
  escalateDueAlerts,
  MAX_ESCALATION_ORDER,
} from "./escalationPlan";
import { NotificationType } from "./notificationPayloads";
import { addAlertInboxEntry, pushTo } from "./notifications";


/**
 * Saves the survivor's ranked list of paired trusted contacts (45.2). The phone sends it whenever
 * the ranking or a pairing changes. An empty list means "no ranking": alerts go to everyone at
 * once. The list is checked against accepted pairings only when an alert starts, so a contact who
 * is still pending can already be listed. Only the server ever reads it.
 */
export const setEscalationOrder = onCall(async (request): Promise<{ saved: number }> => {
  const uid = await requireRole(request, "survivor");
  const order = field(request.data, "order");
  if (!Array.isArray(order) || order.length > MAX_ESCALATION_ORDER || !order.every(isUid)) {
    throw new HttpsError("invalid-argument", "A list of contact ids is required.");
  }
  const unique = [...new Set(order as string[])].filter((contact) => contact !== uid);
  await getFirestore().collection(ESCALATION_ORDERS).doc(uid).set({
    order: unique,
    updatedAt: FieldValue.serverTimestamp(),
  });
  return { saved: unique.length };
});

/** Moves unacknowledged alerts to their next contact (45.2). Runs every minute. */
export const escalateAlerts = onSchedule("every 1 minutes", async () => {
  const added = await escalateDueAlerts(Date.now(), async (recipientUid, alertId) => {
    if (await addAlertInboxEntry(recipientUid, alertId)) {
      await pushTo([recipientUid], NotificationType.ALERT_RAISED);
    }
  });
  // A count only: alert and user IDs stay out of the logs.
  if (added > 0) logger.info("Alerts escalated", { added });
});
