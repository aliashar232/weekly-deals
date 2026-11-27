import { medicalPayload, requireAlertSurvivor } from "./medical";
import { createHash } from "node:crypto";
import {
  DocumentReference,
  DocumentSnapshot,
  FieldValue,
  Firestore,
  getFirestore,
  Timestamp,
  Transaction,
} from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/https";
import { AUDIT_LOG, field, requireAdmin, requireNumberInRange, requireRole } from "./auth";
import { NotificationType } from "./notificationPayloads";
import { addAlertInboxEntry, pushTo } from "./notifications";
import { ALERT_ESCALATIONS, escalationQueue, escalationState } from "./escalationPlan";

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

/** A phone position for an alert; [recordedAtMs] is set only for the phone's last known (cached) fix. */
interface AlertLocation extends Location {
  recordedAtMs?: number;
}

/** Marks an alert position that came from the server's liveLocations copy (12.3). */
export const LOCATION_LAST_SHARED = "last_shared";
/** Marks an alert position that was the phone's last known (cached) fix, not a fresh one. */
export const LOCATION_LAST_KNOWN = "last_known";
/** Earliest believable fix time (2024-01-01), which also catches seconds sent as milliseconds. */
const MIN_RECORDED_AT_MS = Date.UTC(2024, 0, 1);

/**
 * When the phone's last known fix was taken (epoch ms): undefined when none was sent (a fresh
 * fix), null when it is not a believable time. A time ahead of the server's clock is capped at
 * now. Never throws: an SOS must not be refused over the age of its position.
 */
function recordedAtOf(value: unknown, now: number): number | null | undefined {
  if (value === undefined || value === null) return undefined;
  if (typeof value !== "number" || !Number.isFinite(value) || value < MIN_RECORDED_AT_MS) return null;
  return Math.min(Math.floor(value), now);
}

/**
 * The phone's position for an alert. A position whose time is not believable is dropped rather
 * than shown as current, so the alert falls back to the last shared position.
 */
function alertLocation(fix: Location | null, recordedAtMs: number | null | undefined): AlertLocation | null {
  if (!fix || recordedAtMs === null) return null;
  return recordedAtMs === undefined ? fix : { ...fix, recordedAtMs };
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
function liveLocationDoc(location: Location, viewers: string[], adminsCanView: boolean) {
  return {
    latitude: location.latitude,
    longitude: location.longitude,
    accuracyMeters: location.accuracyMeters,
    viewers,
    adminsCanView,
    updatedAt: FieldValue.serverTimestamp(),
  };
}

/** Who the survivor chose to share their location with (#57, design doc 2.7.3). */
interface LocationAudience {
  trustedUids: string[];
  admins: boolean;
}

const MAX_AUDIENCE = 50;
const AUDIENCE_UID = /^[A-Za-z0-9_-]{1,128}$/;

/**
 * The audience in [data], or null when the caller sent none (an app from before #57, which keeps
 * sharing with every accepted contact and the admins). [required] rejects a missing audience.
 */
function optionalAudience(data: unknown, required = false): LocationAudience | null {
  const trustedUids = field(data, "trustedUids");
  const admins = field(data, "admins");
  if (trustedUids === undefined && admins === undefined) {
    if (required) throw new HttpsError("invalid-argument", "Choose who can see the location.");
    return null;
  }
  if (trustedUids !== undefined && (!Array.isArray(trustedUids) || trustedUids.length > MAX_AUDIENCE ||
      !trustedUids.every((uid) => typeof uid === "string" && AUDIENCE_UID.test(uid)))) {
    throw new HttpsError("invalid-argument", "Invalid trusted contacts.");
  }
  if (admins !== undefined && typeof admins !== "boolean") {
    throw new HttpsError("invalid-argument", "Invalid support staff choice.");
  }
  return { trustedUids: (trustedUids as string[] | undefined) ?? [], admins: admins === true };
}

/**
 * The viewers the server allows for [audience]: only accepted pairings, so a tampered app cannot
 * add strangers. Without an audience, every accepted contact and the admins (before #57).
 */
async function allowedViewers(
  db: Firestore,
  tx: Transaction,
  uid: string,
  audience: LocationAudience | null,
): Promise<{ viewers: string[]; adminsCanView: boolean }> {
  const accepted = await acceptedTrustedUids(db, tx, uid);
  if (audience === null) return { viewers: accepted, adminsCanView: true };
  const chosen = new Set(audience.trustedUids);
  return { viewers: accepted.filter((trustedUid) => chosen.has(trustedUid)), adminsCanView: audience.admins };
}

/**
 * Publishes the survivor's position to liveLocations/{uid}, visible to the people they chose
 * (#57). The viewers are recomputed from accepted pairings on every update, so a removed contact
 * loses access. Sharing with nobody deletes the position instead.
 */
export const updateLiveLocation = onCall(async (request): Promise<{ viewerCount: number; adminsCanView: boolean }> => {
  const uid = await requireRole(request, "survivor");
  const location = requireLocation(request.data);
  const audience = optionalAudience(request.data);

  const db = getFirestore();
  const locationRef = db.collection(LIVE_LOCATIONS).doc(uid);
  const statusRef = db.collection(USER_STATUS).doc(uid);
  return db.runTransaction(async (tx) => {
    const { viewers, adminsCanView } = await allowedViewers(db, tx, uid, audience);
    const status = await tx.get(statusRef);
    const nobody = audience !== null && viewers.length === 0 && !adminsCanView;
    if (nobody) {
      tx.delete(locationRef);
    } else {
      tx.set(locationRef, liveLocationDoc(location, viewers, adminsCanView));
    }
    touchLastSeen(tx, statusRef, status.exists);
    return { viewerCount: viewers.length, adminsCanView };
  });
});

/**
 * Changes who can see the shared location straight away, without a new position (#57.2): a
 * revoked contact or the admins lose access at once. Choosing nobody deletes the position. Does
 * nothing when the survivor is not sharing.
 */
export const setLocationViewers = onCall(async (request): Promise<{ sharing: boolean; viewerCount: number; adminsCanView: boolean }> => {
  const uid = await requireRole(request, "survivor");
  const audience = optionalAudience(request.data, true) as LocationAudience;

  const db = getFirestore();
  const locationRef = db.collection(LIVE_LOCATIONS).doc(uid);
  return db.runTransaction(async (tx) => {
    const current = await tx.get(locationRef);
    const { viewers, adminsCanView } = await allowedViewers(db, tx, uid, audience);
    if (!current.exists) return { sharing: false, viewerCount: 0, adminsCanView: false };
    if (viewers.length === 0 && !adminsCanView) {
      tx.delete(locationRef);
      return { sharing: false, viewerCount: 0, adminsCanView: false };
    }
    tx.update(locationRef, { viewers, adminsCanView });
    return { sharing: true, viewerCount: viewers.length, adminsCanView };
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

/** Marks an alert first or also delivered by the simulated satellite channel (47.2). */
export const VIA_SATELLITE_SIMULATED = "satellite_simulated";

/**
 * The compact SOS's short message (47.2/47.3): a plain-text code such as "SOS". Letters, digits,
 * spaces and a little punctuation only, so its size on a satellite link is predictable.
 */
const SATELLITE_MESSAGE = /^[A-Za-z0-9 .,!?'():-]{1,100}$/;

function requireClientAlertId(data: unknown): string {
  const clientAlertId = field(data, "clientAlertId");
  if (typeof clientAlertId !== "string" || !CLIENT_ALERT_ID.test(clientAlertId)) {
    throw new HttpsError("invalid-argument", "A valid client alert id is required.");
  }
  return clientAlertId;
}

interface RaiseAlert {
  uid: string;
  clientAlertId: string;
  location: AlertLocation | null;
  medical: Record<string, string> | null;
  /** Extra fields for a new alert only, such as the satellite marker. */
  extraFields?: Record<string, unknown>;
  /**
   * Runs inside the transaction when the alert already exists. It may update the alert, and
   * returns whether medical details are attached. Nobody is notified again either way.
   */
  onExisting: (tx: Transaction, existing: DocumentSnapshot, alertRef: DocumentReference) => Promise<boolean>;
}

/**
 * Creates alerts/{alertIdFor(uid, clientAlertId)} once, shared by `sendDistressAlert` and
 * `relaySatelliteSos` so both channels make exactly the same alert under the same id: a
 * survivor in danger, the accepted trusted contacts as recipients (each notified once, after
 * the commit), and the last shared position when the phone sent none (12.3).
 */
async function raiseAlert(request: RaiseAlert): Promise<{ alertId: string; medicalAttached: boolean }> {
  const { uid, location, medical } = request;
  const db = getFirestore();
  const alertId = alertIdFor(uid, request.clientAlertId);
  const alertRef = db.collection(ALERTS).doc(alertId);
  const statusRef = db.collection(USER_STATUS).doc(uid);
  const locationRef = db.collection(LIVE_LOCATIONS).doc(uid);
  const { medicalAttached, notify } = await db.runTransaction(async (tx) => {
    const existing = await tx.get(alertRef);
    if (existing.exists) {
      return { medicalAttached: await request.onExisting(tx, existing, alertRef), notify: [] as string[] };
    }
    const accepted = await acceptedTrustedUids(db, tx, uid);
    // With a saved ranking only the first contact gets it now; the rest follow one by one (45.2).
    const queue = await escalationQueue(db, tx, uid, accepted);
    const recipients = queue ? [queue[0]] : accepted;
    // Read even when the phone sent a position: it tells whether the survivor is already sharing (#57).
    const lastShared = await tx.get(locationRef);
    const sharedAt = lastShared.get("updatedAt") instanceof Timestamp ? (lastShared.get("updatedAt") as Timestamp).toMillis() : undefined;
    const hasShared = lastShared.exists && typeof lastShared.get("latitude") === "number" && typeof lastShared.get("longitude") === "number";
    // The phone's last known fix only beats a shared position that is older (design doc 3.1.1).
    const phone = location && !(location.recordedAtMs !== undefined && hasShared && sharedAt !== undefined && sharedAt > location.recordedAtMs)
      ? location
      : null;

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
      ...request.extraFields,
    };
    if (phone) {
      alert.latitude = phone.latitude;
      alert.longitude = phone.longitude;
      alert.accuracyMeters = phone.accuracyMeters;
      if (phone.recordedAtMs !== undefined) {
        alert.locationSource = LOCATION_LAST_KNOWN;
        alert.locationRecordedAt = Timestamp.fromMillis(phone.recordedAtMs);
      }
    } else if (hasShared) {
      alert.latitude = lastShared.get("latitude");
      alert.longitude = lastShared.get("longitude");
      alert.accuracyMeters = typeof lastShared.get("accuracyMeters") === "number" ? lastShared.get("accuracyMeters") : 0;
      alert.locationSource = LOCATION_LAST_SHARED;
      alert.locationRecordedAt = lastShared.get("updatedAt") ?? null;
    }
    tx.create(alertRef, alert);
    if (queue && queue.length > 1) {
      tx.create(db.collection(ALERT_ESCALATIONS).doc(alertId), escalationState(uid, queue.slice(1), Date.now()));
    }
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
    // A last known fix keeps the time it was taken, so the live view shows its age too.
    const takenAt = phone?.recordedAtMs !== undefined ? Timestamp.fromMillis(phone.recordedAtMs) : FieldValue.serverTimestamp();
    if (phone && lastShared.exists) {
      // Already sharing: update the position but keep the audience the survivor chose (#57).
      tx.update(locationRef, {
        latitude: phone.latitude,
        longitude: phone.longitude,
        accuracyMeters: phone.accuracyMeters,
        updatedAt: takenAt,
      });
    } else if (phone) {
      // Not sharing: every accepted contact may see the SOS position, including the ones escalation
      // reaches later (45.2), and support staff, as before #57.
      tx.set(locationRef, { ...liveLocationDoc(phone, accepted, true), updatedAt: takenAt });
    }
    return { medicalAttached: medical !== null, notify: recipients };
  });
  // After the commit, so a retried transaction never notifies twice. Best effort: the alert itself
  // is already saved, and recipients still see it on their dashboard if a push fails.
  if (notify.length > 0) {
    try {
      const added = await Promise.all(notify.map((recipient) => addAlertInboxEntry(recipient, alertId)));
      await pushTo(notify.filter((_, index) => added[index]), NotificationType.ALERT_RAISED);
    } catch {
      // Never fail the alert because a notification could not be sent.
    }
  }
  return { alertId, medicalAttached };
}

/**
 * Starts a distress alert for the signed-in survivor.
 *
 * The alert goes to the survivor's accepted trusted contacts (`recipientUids`), and each of them
 * gets an inbox entry and a cover-worded push (12.3). When the survivor has ranked their contacts,
 * only the first gets it now and the others follow one by one until someone acknowledges (45.2,
 * see escalationPlan.ts). Map links and cancel/acknowledge are
 * separate stories.
 *
 * Location: the fix the phone sent, if any. A fix sent with `recordedAt` (epoch ms) is the phone's
 * last known position rather than a fresh one: it is marked `locationSource: "last_known"` with
 * `locationRecordedAt`, so recipients see its age (design doc 3.1.1), unless the last shared
 * position is newer. Without a phone fix (no permission, no fix in time), the survivor's last
 * shared position from liveLocations is used, marked `locationSource: "last_shared"` with
 * `locationRecordedAt`; with neither, latitude and longitude are left out.
 *
 * Idempotent per clientAlertId: a retry returns the same alertId, changes nothing and notifies
 * nobody again. One exception: when the simulated satellite channel (47.2) got there first, its
 * compact SOS carried no medical details, so they are attached now if the alert is still active.
 */
export const sendDistressAlert = onCall(async (request): Promise<{ alertId: string; medicalAttached?: boolean; alertStatus?: string }> => {
  const uid = await requireAlertSurvivor(request);
  const clientAlertId = requireClientAlertId(request.data);
  const location = alertLocation(optionalLocation(request.data), recordedAtOf(field(request.data, "recordedAt"), Date.now()));
  const medical = medicalPayload(field(request.data, "medicalInfo"));

  // Set when the alert already exists but is closed (cancelled or resolved): medical details are
  // alert-scoped and removed on close, so they can never be attached and the phone must not retry.
  let closedStatus: string | undefined;
  const { alertId, medicalAttached } = await raiseAlert({
    uid,
    clientAlertId,
    location,
    medical,
    // A low-battery update from an active check-in is labelled so it is not read as a full crisis SOS.
    extraFields: field(request.data, "lowBattery") === true ? { alertKind: "low_battery" } : undefined,
    onExisting: async (tx, existing, alertRef) => {
      closedStatus = undefined; // the transaction may run this more than once
      const status = existing.get("status");
      if (!medical) return false;
      if (status !== "active" && status !== "acknowledged") {
        closedStatus = typeof status === "string" ? status : "closed";
        return false;
      }
      const medicalRef = alertRef.collection("medical").doc("info");
      if ((await tx.get(medicalRef)).exists) return true;
      if (existing.get("via") !== VIA_SATELLITE_SIMULATED) return false;
      tx.create(medicalRef, medical);
      return true;
    },
  });
  return { alertId, ...(medical ? { medicalAttached } : {}), ...(closedStatus ? { alertStatus: closedStatus } : {}) };
});

/** Rounds a coordinate to 5 decimals (about 1 m), the precision the compact SOS carries. */
function roundCoordinate(value: number): number {
  return Math.round(value * 100_000) / 100_000;
}

/**
 * The receiving end of the SIMULATED satellite channel (47.2). There is no public Android API
 * to send by satellite (47.1 research), so when the phone has no cell network the app also sends
 * a compact SOS `{ clientAlertId, lat?, lng?, msg?, at? }` here over whatever internet path it has
 * (Wi-Fi in the demo). It stands in for a satellite gateway; nothing here is a real satellite link.
 *
 * Survivors only. It raises the same alert as `sendDistressAlert` for the same clientAlertId,
 * marked `via: "satellite_simulated"` with the short message as `shortMessage`. If the alert
 * already exists (the normal path was first), only the marker, the message if it had none, and
 * `satelliteRelayedAt` are added: one alert, and nobody is notified twice, in either order.
 */
export const relaySatelliteSos = onCall(async (request): Promise<{ alertId: string; via: string }> => {
  const uid = await requireAlertSurvivor(request);
  const clientAlertId = requireClientAlertId(request.data);
  const lat = field(request.data, "lat");
  const lng = field(request.data, "lng");
  const located = optionalLocation({ latitude: lat, longitude: lng });
  // `at` (epoch seconds) marks the position as the phone's last known fix.
  const at = field(request.data, "at");
  const location = alertLocation(
    located ? { latitude: roundCoordinate(located.latitude), longitude: roundCoordinate(located.longitude), accuracyMeters: 0 } : null,
    recordedAtOf(typeof at === "number" ? at * 1000 : at, Date.now()),
  );
  const msg = field(request.data, "msg");
  if (msg !== undefined && msg !== null && (typeof msg !== "string" || !SATELLITE_MESSAGE.test(msg))) {
    throw new HttpsError("invalid-argument", "The short message must be 1 to 100 plain characters.");
  }
  const shortMessage = typeof msg === "string" ? msg : null;

  const { alertId } = await raiseAlert({
    uid,
    clientAlertId,
    location,
    medical: null,
    extraFields: {
      via: VIA_SATELLITE_SIMULATED,
      satelliteRelayedAt: FieldValue.serverTimestamp(),
      ...(shortMessage ? { shortMessage } : {}),
    },
    onExisting: async (tx, existing, alertRef) => {
      if (existing.get("via") !== VIA_SATELLITE_SIMULATED) {
        tx.update(alertRef, {
          via: VIA_SATELLITE_SIMULATED,
          satelliteRelayedAt: FieldValue.serverTimestamp(),
          ...(shortMessage && typeof existing.get("shortMessage") !== "string" ? { shortMessage } : {}),
        });
      }
      return false;
    },
  });
  return { alertId, via: VIA_SATELLITE_SIMULATED };
});

/**
 * The survivor cancels one of their own alerts as a false alarm (15.2). The alert stays as a
 * record but is marked `cancelled` with `falseAlarm: true`; the survivor goes back to safe on the
 * admin dashboard unless another of their alerts is still active (which then becomes the active
 * one); alert-scoped medical info is removed as on resolution; the admin audit log records it;
 * and every recipient gets an inbox entry and a cover-worded push.
 *
 * Idempotent: cancelling an already-cancelled alert succeeds without notifying again. A
 * resolved alert can no longer be cancelled. Another survivor's alert reads as not found.
 */
export const cancelAlert = onCall(async (request): Promise<{ alertId: string; status: "cancelled" }> => {
  const uid = await requireAlertSurvivor(request);
  const alertId = field(request.data, "alertId");
  if (typeof alertId !== "string" || !ALERT_ID.test(alertId)) {
    throw new HttpsError("invalid-argument", "A valid alert id is required.");
  }

  const db = getFirestore();
  const alertRef = db.collection(ALERTS).doc(alertId);
  const statusRef = db.collection(USER_STATUS).doc(uid);
  const notify = await db.runTransaction(async (tx) => {
    const alert = await tx.get(alertRef);
    if (!alert.exists || alert.get("survivorUid") !== uid) {
      throw new HttpsError("not-found", "No such alert.");
    }
    const current = alert.get("status");
    if (current === "cancelled") return [] as string[];
    if (current !== "active" && current !== "acknowledged") {
      throw new HttpsError("failed-precondition", "This alert can no longer be cancelled.");
    }
    const status = await tx.get(statusRef);
    const othersActive = (await tx.get(
      db.collection(ALERTS).where("survivorUid", "==", uid).where("status", "in", ["active", "acknowledged"]),
    )).docs.filter((doc) => doc.id !== alertId);

    const now = FieldValue.serverTimestamp();
    tx.delete(alertRef.collection("medical").doc("info"));
    tx.update(alertRef, { status: "cancelled", falseAlarm: true, cancelledAt: now });
    if (status.exists && status.get("activeAlertId") === alertId) {
      if (othersActive.length > 0) {
        tx.update(statusRef, { status: "in_danger", activeAlertId: othersActive[0].id, updatedAt: now });
      } else {
        tx.update(statusRef, { status: "safe", activeAlertId: null, updatedAt: now });
      }
    }
    tx.create(db.collection(AUDIT_LOG).doc(), {
      action: "cancelAlert",
      actorUid: uid,
      targetUid: uid,
      alertId,
      at: now,
    });
    const recipients: unknown = alert.get("recipientUids");
    return Array.isArray(recipients) ? recipients.filter((r): r is string => typeof r === "string" && r.length > 0) : [];
  });
  // After the commit, like sendDistressAlert: best effort, never failing the cancellation.
  if (notify.length > 0) {
    try {
      const added = await Promise.all(
        notify.map((recipient) => addAlertInboxEntry(recipient, alertId, NotificationType.ALERT_CANCELLED)),
      );
      await pushTo(notify.filter((_, index) => added[index]), NotificationType.ALERT_CANCELLED);
    } catch {
      // The alert is already marked cancelled; recipients see it on their dashboard.
    }
  }
  return { alertId, status: "cancelled" };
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
