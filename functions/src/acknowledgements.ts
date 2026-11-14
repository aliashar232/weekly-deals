import { getFirestore, FieldValue } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/https";
import { field } from "./auth";
import { ALERT_ESCALATIONS } from "./escalationPlan";
import { NotificationType } from "./notificationPayloads";
import { addAlertAcknowledgedEntry, pushTo } from "./notifications";

/**
 * Recipient-only, first-write-wins acknowledgment. Never accepts names, times or other uids from a client.
 * The first acknowledgment also stops escalation to further ranked contacts (45.2) and gives the survivor
 * the hidden "has seen your alert" update with a cover-worded push.
 */
export const acknowledgeAlert = onCall(async (request) => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign in first.");
  const uid = request.auth.uid;
  const id = field(request.data, "alertId");
  if (typeof id !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(id)) throw new HttpsError("invalid-argument", "Invalid alert.");
  const db = getFirestore();
  const user = await db.doc(`users/${uid}`).get();
  if ((user.exists ? user.get("role") : request.auth.token.role) !== "trusted") throw new HttpsError("permission-denied", "Trusted account required.");
  const suppliedName = user.get("displayName") ?? request.auth.token.name;
  const name = typeof suppliedName === "string" && suppliedName.trim() ? suppliedName.trim().slice(0, 80) : "Trusted contact";
  const ref = db.doc(`alerts/${id}`);
  const survivorToTell = await db.runTransaction(async (tx): Promise<string | null> => {
    const alert = await tx.get(ref);
    if (!alert.exists || !alert.get("recipientUids")?.includes(uid)) throw new HttpsError("permission-denied", "Not a recipient.");
    if (alert.get("status") !== "active") throw new HttpsError("failed-precondition", "Alert is no longer active.");
    const pairs = await tx.get(db.collection("pairings").where("survivorUid", "==", alert.get("survivorUid")).where("trustedUid", "==", uid).where("status", "==", "accepted"));
    if (pairs.empty) throw new HttpsError("permission-denied", "An accepted pairing is required.");
    const acknowledgements = alert.get("acknowledgements") ?? {};
    if (acknowledgements[uid]) return null;
    const at = FieldValue.serverTimestamp();
    tx.update(ref, {
      acknowledgements: { ...acknowledgements, [uid]: at },
      acknowledgementDetails: { ...(alert.get("acknowledgementDetails") ?? {}), [uid]: { name, at } },
    });
    tx.delete(db.collection(ALERT_ESCALATIONS).doc(id));
    const survivor: unknown = alert.get("survivorUid");
    return typeof survivor === "string" && survivor.length > 0 ? survivor : null;
  });
  // After the commit: best effort, never failing the acknowledgment.
  if (survivorToTell !== null) {
    try {
      if (await addAlertAcknowledgedEntry(survivorToTell, id, uid)) {
        await pushTo([survivorToTell], NotificationType.ALERT_ACKNOWLEDGED);
      }
    } catch {
      // The acknowledgment is saved; the survivor's app still shows it from the alert.
    }
  }
  return { acknowledged: true, alertId: id };
});
