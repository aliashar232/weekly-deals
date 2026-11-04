import { medicalPayload, requireAlertSurvivor } from "./medical";
import { createHash } from "node:crypto";
import { DocumentReference, FieldValue, Firestore, getFirestore, Timestamp, Transaction } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/https";
import { AUDIT_LOG, field, requireAdmin, requireNumberInRange, requireRole } from "./auth";

/**
 * Live location (backlog 3.4) and the admin side of alerts (35.3). All of these
 * documents are server-written: the rules deny client writes, so the server alone
 * decides the field set and who the viewers are (audit SEC-3).
 * Never log coordinates, uids of viewers or alert contents from here.
 */

export const LIVE_LOCATIONS = "liveLocations";
export const USER_STATUS = "userStatus";
export const ALERTS = "alerts";
const PAIRINGS = "pairings";

const MAX_ACCURACY_METERS = 100_000;
const MAP_LINK_TTL_MS = 24 * 60 * 60 * 1000;
const CLIENT_ALERT_ID = /^[A-Za-z0-9_-]{8,64}$/;
const ALERT_ID = /^[A-Za-z0-9_-]{1,128}$/;

interface Location {
  latitude: number;
  longitude: number;
  accuracyMeters: number;
}

function requireLocation(data: unknown): Location {
  return {
    latitude: requireNumberInRange(field(data, "latitude"), -90, 90, "Latitude must be between -90 and 90."),
    longitude: requireNumberInRange(field(data, "longitude"), -180, 180, "Longitude must be between -180 and 180."),
    accuracyMeters: requireNumberInRange(
      field(data, "accuracyMeters"),
      0,
      MAX_ACCURACY_METERS,
      `Accuracy must be between 0 and ${MAX_ACCURACY_METERS} meters.`,
    ),
  };
}

/** The location is optional for an alert, but if latitude or longitude is sent, both must be valid. */
function optionalLocation(data: unknown): Location | null {
  const latitude = field(data, "latitude");
  const longitude = field(data, "longitude");
  if ((latitude === undefined || latitude === null) && (longitude === undefined || longitude === null)) {
    return null;
  }
  const accuracy = field(data, "accuracyMeters");
  return requireLocation({
    latitude,
    longitude,
    accuracyMeters: accuracy === undefined || accuracy === null ? 0 : accuracy,
  });
}

/** Trusted uids of the survivor's accepted pairings, read inside the transaction. */
async function acceptedTrustedUids(db: Firestore, tx: Transaction, survivorUid: string): Promise<string[]> {
  const pairings = await tx.get(
    db.collection(PAIRINGS).where("survivorUid", "==", survivorUid).where("status", "==", "accepted"),
  );
  const uids = pairings.docs.map((doc) => doc.get("trustedUid")).filter((uid): uid is string => typeof uid === "string" && uid.length > 0);
  return [...new Set(uids)].sort();
}

/** The exact liveLocations field set; nothing else is ever written there. */
function liveLocationDoc(location: Location, viewers: string[]) {
  return {
    latitude: location.latitude,
    longitude: location.longitude,
    accuracyMeters: location.accuracyMeters,
    viewers,
    updatedAt: FieldValue.serverTimestamp(),
  };
}

/**
 * Publishes the survivor's position to liveLocations/{uid}. The viewers are always
 * recomputed from accepted pairings, so a removed contact loses access on the next update.
 */
export const updateLiveLocation = onCall(async (request): Promise<{ viewerCount: number }> => {
  const uid = await requireRole(request, "survivor");
  const location = requireLocation(request.data);

  const db = getFirestore();
  const locationRef = db.collection(LIVE_LOCATIONS).doc(uid);
  const statusRef = db.collection(USER_STATUS).doc(uid);
  return db.runTransaction(async (tx) => {
    const viewers = await acceptedTrustedUids(db, tx, uid);
    const status = await tx.get(statusRef);
    tx.set(locationRef, liveLocationDoc(location, viewers));
    touchLastSeen(tx, statusRef, status.exists);
    return { viewerCount: viewers.length };
  });
});

/** Upserts lastSeenAt; never changes an existing status (an in_danger survivor stays in_danger). */
function touchLastSeen(tx: Transaction, statusRef: DocumentReference, exists: boolean): void {
  const now = FieldValue.serverTimestamp();
  if (exists) {
    tx.update(statusRef, { lastSeenAt: now, updatedAt: now });
  } else {
    tx.create(statusRef, { status: "safe", lastSeenAt: now, updatedAt: now });
  }
}

/** Stops sharing: deletes liveLocations/{uid}, so nobody can read the last position. */
export const stopLiveLocation = onCall(async (request): Promise<{ stopped: true }> => {
  const uid = await requireRole(request, "survivor");
  await getFirestore().collection(LIVE_LOCATIONS).doc(uid).delete();
  return { stopped: true };
});

export function alertIdFor(uid: string, clientAlertId: string): string {
  return createHash("sha256").update(`alert:${uid}:${clientAlertId}`, "utf8").digest("hex");
}

/**
 * Starts a distress alert for the signed-in survivor.
 *
 * FLAG: this is only the minimal piece the 35.6 admin-dashboard demo needs (an
 * active alert and an in_danger status). The full SOS flow (notifying recipients,
 * map links, cancel/acknowledge) belongs to its own story and should replace or
 * extend this callable.
 *
 * Idempotent per clientAlertId: a retry returns the same alertId and changes nothing.
 * Latitude and longitude are omitted from the alert when the caller sent no location.
 */
export const sendDistressAlert = onCall(async (request): Promise<{ alertId: string; medicalAttached?: boolean }> => {
  const uid = await requireAlertSurvivor(request);
  const clientAlertId = field(request.data, "clientAlertId");
  if (typeof clientAlertId !== "string" || !CLIENT_ALERT_ID.test(clientAlertId)) {
    throw new HttpsError("invalid-argument", "A valid client alert id is required.");
  }
  const location = optionalLocation(request.data);
  const medical = medicalPayload(field(request.data, "medicalInfo"));

  const db = getFirestore();
  const alertId = alertIdFor(uid, clientAlertId);
  const alertRef = db.collection(ALERTS).doc(alertId);
  const statusRef = db.collection(USER_STATUS).doc(uid);
  const locationRef = db.collection(LIVE_LOCATIONS).doc(uid);
  const medicalAttached = await db.runTransaction(async (tx) => {
    const existing = await tx.get(alertRef);
    if (existing.exists) {
      if (!medical || existing.get("status") !== "active") return false;
      return (await tx.get(alertRef.collection("medical").doc("info"))).exists;
    }
    const recipients = await acceptedTrustedUids(db, tx, uid);

    const now = FieldValue.serverTimestamp();
    const alert: Record<string, unknown> = {
      survivorUid: uid,
      accuracyMeters: location?.accuracyMeters ?? 0,
      status: "active",
      recipientUids: recipients,
      acknowledgements: {},
      mapLinkToken: "",
      mapLinkExpiresAt: Timestamp.fromMillis(Date.now() + MAP_LINK_TTL_MS),
      createdAt: now,
    };
    if (location) {
      alert.latitude = location.latitude;
      alert.longitude = location.longitude;
    }
    tx.create(alertRef, alert);
    if (medical) tx.create(alertRef.collection("medical").doc("info"), medical);
    tx.set(
      statusRef,
      {
        status: "in_danger",
        activeAlertId: alertId,
        lastSeenAt: now,
        updatedAt: now,
      },
      { merge: true },
    );
    if (location) {
      tx.set(locationRef, liveLocationDoc(location, recipients));
    }
    return medical !== null;
  });
  return { alertId, ...(medical ? { medicalAttached } : {}) };
});

/**
 * Marks an alert resolved (backlog 35.3). Admins with a second factor only. If it was
 * the survivor's active alert, the survivor's status goes back to safe, unless another of their
 * alerts is still active, which then becomes the active one. Audited.
 * Resolving an already-resolved alert is a no-op success.
 */
export const resolveAlert = onCall(async (request): Promise<{ alertId: string; status: "resolved" }> => {
  const actorUid = await requireAdmin(request);
  const alertId = field(request.data, "alertId");
  if (typeof alertId !== "string" || !ALERT_ID.test(alertId)) {
    throw new HttpsError("invalid-argument", "A valid alert id is required.");
  }

  const db = getFirestore();
  const alertRef = db.collection(ALERTS).doc(alertId);
  await db.runTransaction(async (tx) => {
    const alert = await tx.get(alertRef);
    if (!alert.exists) {
      throw new HttpsError("not-found", "No such alert.");
    }
    if (alert.get("status") === "resolved") return;
    const survivorUid = alert.get("survivorUid");
    const statusRef = typeof survivorUid === "string" && survivorUid.length > 0
      ? db.collection(USER_STATUS).doc(survivorUid)
      : null;
    const status = statusRef ? await tx.get(statusRef) : null;
    // Each alert overwrites activeAlertId, so other alerts may still be active. The survivor
    // only becomes safe once none is left; otherwise the status points at a remaining one.
    const othersActive = statusRef
      ? (await tx.get(
        db.collection(ALERTS).where("survivorUid", "==", survivorUid).where("status", "==", "active"),
      )).docs.filter((doc) => doc.id !== alertId)
      : [];

    const now = FieldValue.serverTimestamp();
    tx.delete(alertRef.collection("medical").doc("info"));
    tx.update(alertRef, { status: "resolved", resolvedAt: now, resolvedBy: actorUid });
    if (statusRef && status?.exists && status.get("activeAlertId") === alertId) {
      if (othersActive.length > 0) {
        tx.update(statusRef, { status: "in_danger", activeAlertId: othersActive[0].id, updatedAt: now });
      } else {
        tx.update(statusRef, { status: "safe", activeAlertId: null, updatedAt: now });
      }
    }
    tx.create(db.collection(AUDIT_LOG).doc(), {
      action: "resolveAlert",
      actorUid,
      targetUid: typeof survivorUid === "string" ? survivorUid : null,
      alertId,
      at: now,
    });
  });
  return { alertId, status: "resolved" };
});
