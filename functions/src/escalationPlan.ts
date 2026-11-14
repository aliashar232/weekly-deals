import { FieldValue, Firestore, getFirestore, Timestamp, Transaction } from "firebase-admin/firestore";

// Kept free of firebase-functions imports so Jest can load these helpers directly.

/**
 * Escalation to the next contact (backlog 45.2).
 *
 * The survivor ranks trusted contacts on the phone (45.1). That ranking lives only in the encrypted
 * local database, so the phone sends the ranked list of paired contacts to `setEscalationOrder`,
 * which stores it in escalationOrders/{survivorUid}. Clients can never read or write that
 * collection: a contact must not learn where they are ranked.
 *
 * When an alert starts and an order is saved, only the first contact in it gets the alert. Each
 * later contact is added to `recipientUids` (which lets them read it) and notified
 * [ESCALATION_STEP_MS] after the previous one, until somebody acknowledges, the alert is cancelled
 * or resolved, or the list runs out. Accepted contacts missing from the saved order come last, so
 * nobody is ever left out. With no saved order everyone gets the alert at once, as before.
 *
 * The remaining queue sits in alertEscalations/{alertId}, also server-only, and is deleted as soon
 * as escalation stops. A scheduled function runs [escalateDueAlerts] every minute.
 */
export const ESCALATION_ORDERS = "escalationOrders";
export const ALERT_ESCALATIONS = "alertEscalations";
export const ESCALATION_STEP_MS = 3 * 60 * 1000;
export const MAX_ESCALATION_ORDER = 50;

const ALERTS = "alerts";
const PAIRINGS = "pairings";
const OPEN_STATUSES = ["active", "acknowledged"];
const BATCH = 100;

const isNonEmptyString = (value: unknown): value is string => typeof value === "string" && value.length > 0;

export function isOpenAlertStatus(status: unknown): boolean {
  return typeof status === "string" && OPEN_STATUSES.includes(status);
}

/** True once any recipient has acknowledged the alert (44.1). */
export function hasAcknowledgement(acknowledgements: unknown): boolean {
  return typeof acknowledgements === "object" && acknowledgements !== null && Object.keys(acknowledgements).length > 0;
}

/**
 * The order in which [accepted] contacts get a new alert, or null to alert them all at once
 * (no saved order, or none of it is still paired). Must run before any write in [tx].
 */
export async function escalationQueue(
  db: Firestore,
  tx: Transaction,
  survivorUid: string,
  accepted: string[],
): Promise<string[] | null> {
  if (accepted.length === 0) return null;
  const saved = await tx.get(db.collection(ESCALATION_ORDERS).doc(survivorUid));
  const order: unknown = saved.exists ? saved.get("order") : undefined;
  if (!Array.isArray(order)) return null;
  const paired = new Set(accepted);
  const ranked = [...new Set(order.filter(isNonEmptyString))].filter((uid) => paired.has(uid));
  if (ranked.length === 0) return null;
  const rest = accepted.filter((uid) => !ranked.includes(uid));
  return [...ranked, ...rest];
}

/** The server-only escalation state for a new alert whose first contact is already alerted. */
export function escalationState(survivorUid: string, waiting: string[], nowMs: number) {
  return {
    survivorUid,
    queue: waiting,
    nextEscalationAt: Timestamp.fromMillis(nowMs + ESCALATION_STEP_MS),
    createdAt: FieldValue.serverTimestamp(),
  };
}

/**
 * Adds the next waiting contact to every alert whose escalation is due at [nowMs] and calls
 * [notify] for each one after its transaction commits. Returns how many contacts were added.
 */
export async function escalateDueAlerts(
  nowMs: number,
  notify: (recipientUid: string, alertId: string) => Promise<void>,
): Promise<number> {
  const db = getFirestore();
  const due = await db.collection(ALERT_ESCALATIONS)
    .where("nextEscalationAt", "<=", Timestamp.fromMillis(nowMs))
    .limit(BATCH)
    .get();
  let added = 0;
  for (const state of due.docs) {
    const next = await escalateOne(db, state.id, nowMs);
    if (next === null) continue;
    added += 1;
    try {
      await notify(next, state.id);
    } catch {
      // The contact can already read the alert on their dashboard; a failed push must not stop
      // the other alerts from escalating.
    }
  }
  return added;
}

async function escalateOne(db: Firestore, alertId: string, nowMs: number): Promise<string | null> {
  const stateRef = db.collection(ALERT_ESCALATIONS).doc(alertId);
  const alertRef = db.collection(ALERTS).doc(alertId);
  return db.runTransaction(async (tx) => {
    const state = await tx.get(stateRef);
    if (!state.exists) return null;
    const dueAt: unknown = state.get("nextEscalationAt");
    if (dueAt instanceof Timestamp && dueAt.toMillis() > nowMs) return null; // another run got here first
    const alert = await tx.get(alertRef);
    const survivorUid: unknown = state.get("survivorUid");
    if (!alert.exists || !isNonEmptyString(survivorUid) || alert.get("survivorUid") !== survivorUid
      || !isOpenAlertStatus(alert.get("status")) || hasAcknowledgement(alert.get("acknowledgements"))) {
      tx.delete(stateRef);
      return null;
    }
    const pairings = await tx.get(
      db.collection(PAIRINGS).where("survivorUid", "==", survivorUid).where("status", "==", "accepted"),
    );
    const stillPaired = new Set(pairings.docs.map((doc) => doc.get("trustedUid")).filter(isNonEmptyString));
    const recipients: unknown = alert.get("recipientUids");
    const alerted = new Set(Array.isArray(recipients) ? recipients.filter(isNonEmptyString) : []);
    const queued: unknown = state.get("queue");
    const waiting = Array.isArray(queued) ? queued.filter(isNonEmptyString) : [];

    // Skip anyone unpaired since the alert started, or already alerted.
    let next: string | null = null;
    while (waiting.length > 0 && next === null) {
      const candidate = waiting.shift() as string;
      if (stillPaired.has(candidate) && !alerted.has(candidate)) next = candidate;
    }
    if (next === null) {
      tx.delete(stateRef);
      return null;
    }
    tx.update(alertRef, { recipientUids: FieldValue.arrayUnion(next), lastEscalatedAt: Timestamp.fromMillis(nowMs) });
    if (waiting.length > 0) {
      tx.update(stateRef, { queue: waiting, nextEscalationAt: Timestamp.fromMillis(nowMs + ESCALATION_STEP_MS) });
    } else {
      tx.delete(stateRef);
    }
    return next;
  });
}
