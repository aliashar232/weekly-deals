import { FieldPath, FieldValue, getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { HttpsError, onCall } from "firebase-functions/https";
import { onSchedule } from "firebase-functions/scheduler";
import { field, isUid, requireRole } from "./auth";
import {
  ALERT_ESCALATIONS,
  ESCALATION_ORDERS,
  escalateDueAlerts,
  isOpenAlertStatus,
  MAX_ESCALATION_ORDER,
} from "./escalationPlan";
import { NotificationType } from "./notificationPayloads";
import { addAlertAcknowledgedEntry, addAlertInboxEntry, pushTo } from "./notifications";

const ALERTS = "alerts";
const ALERT_ID = /^[A-Za-z0-9_-]{1,128}$/;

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

/**
 * A trusted contact acknowledges an alert they received (44.1, needed by 45.2). The time is stored
 * under the contact's uid in `acknowledgements`, escalation stops, and the survivor gets the
 * hidden "has seen your alert" update with a cover-worded push.
 *
 * The status stays `active`: medical details are readable only while an alert is active, and the
 * other contacts must still be able to help.
 *
 * Idempotent: acknowledging twice succeeds without telling the survivor again. An alert the
 * caller did not receive reads as not found; a cancelled or resolved one can't be acknowledged.
 */
export const acknowledgeAlert = onCall(async (request): Promise<{ alertId: string; acknowledged: true }> => {
  const uid = await requireRole(request, "trusted");
  const alertId = field(request.data, "alertId");
  if (typeof alertId !== "string" || !ALERT_ID.test(alertId)) {
    throw new HttpsError("invalid-argument", "A valid alert id is required.");
  }

  const db = getFirestore();
  const alertRef = db.collection(ALERTS).doc(alertId);
  const survivorUid = await db.runTransaction(async (tx) => {
    const alert = await tx.get(alertRef);
    const recipients: unknown = alert.get("recipientUids");
    if (!alert.exists || !Array.isArray(recipients) || !recipients.includes(uid)) {
      throw new HttpsError("not-found", "No such alert.");
    }
    if (!isOpenAlertStatus(alert.get("status"))) {
      throw new HttpsError("failed-precondition", "This alert is no longer open.");
    }
    const acknowledgements: unknown = alert.get("acknowledgements");
    if (typeof acknowledgements === "object" && acknowledgements !== null && uid in acknowledgements) {
      return null;
    }
    tx.update(alertRef, new FieldPath("acknowledgements", uid), FieldValue.serverTimestamp());
    tx.delete(db.collection(ALERT_ESCALATIONS).doc(alertId));
    const survivor: unknown = alert.get("survivorUid");
    return typeof survivor === "string" && survivor.length > 0 ? survivor : null;
  });
  // After the commit, like sendDistressAlert: best effort, never failing the acknowledgement.
  if (survivorUid !== null) {
    try {
      if (await addAlertAcknowledgedEntry(survivorUid, alertId, uid)) {
        await pushTo([survivorUid], NotificationType.ALERT_ACKNOWLEDGED);
      }
    } catch {
      // The acknowledgement is saved; the survivor's app still shows it from the alert.
    }
  }
  return { alertId, acknowledged: true };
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
