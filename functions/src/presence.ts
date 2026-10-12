import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/https";

/**
 * Last-seen sharing (#10, design doc 3.2.5). presence/{survivorUid} holds
 * `{ shareLastSeen, lastSeenAt? }`; no client can read or write it. Sharing is off by default,
 * and while it is off no last-seen time is stored at all.
 */
const PRESENCE = "presence";

function requireSurvivor(request: CallableRequest): string {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
  if (request.auth?.token.role !== "survivor") {
    throw new HttpsError("permission-denied", "A survivor account is required.");
  }
  return uid;
}

/** The survivor's last-seen time in epoch ms, or null unless they share it and one is recorded. */
export async function sharedLastSeenAt(survivorUid: string): Promise<number | null> {
  const snapshot = await getFirestore().collection(PRESENCE).doc(survivorUid).get();
  const lastSeenAt = snapshot.get("lastSeenAt") as unknown;
  if (snapshot.get("shareLastSeen") !== true || !(lastSeenAt instanceof Timestamp)) return null;
  return lastSeenAt.toMillis();
}

/** Reads (no `enabled`) or changes the caller's last-seen sharing choice. */
export const lastSeenSharing = onCall(async (request): Promise<{ enabled: boolean }> => {
  const uid = requireSurvivor(request);
  const data: unknown = request.data;
  const enabled = typeof data === "object" && data !== null ? (data as Record<string, unknown>).enabled : undefined;
  const ref = getFirestore().collection(PRESENCE).doc(uid);
  if (enabled === undefined || enabled === null) {
    return { enabled: (await ref.get()).get("shareLastSeen") === true };
  }
  if (typeof enabled !== "boolean") {
    throw new HttpsError("invalid-argument", "enabled must be true or false.");
  }
  if (enabled) {
    // merge keeps a time already recorded while sharing was on.
    await ref.set({ shareLastSeen: true }, { merge: true });
  } else {
    // Replacing the whole document deletes any stored last-seen time.
    await ref.set({ shareLastSeen: false });
  }
  return { enabled };
});

/** Records "last seen now" after a survivor unlock, only while sharing is on. */
export const recordLastSeen = onCall(async (request): Promise<{ recorded: boolean }> => {
  const uid = requireSurvivor(request);
  const db = getFirestore();
  const ref = db.collection(PRESENCE).doc(uid);
  // A transaction, so a time can never be written after a concurrent switch-off.
  const recorded = await db.runTransaction(async (transaction) => {
    const snapshot = await transaction.get(ref);
    if (snapshot.get("shareLastSeen") !== true) return false;
    transaction.update(ref, { lastSeenAt: FieldValue.serverTimestamp() });
    return true;
  });
  return { recorded };
});
