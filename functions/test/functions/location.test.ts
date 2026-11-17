import { createHash } from "node:crypto";
import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import { adminDb, clearEmulators, Client, client, expectCallableError, signInAs } from "../support/emulator";

let c: Client;
const call = (name: string, data?: unknown) => httpsCallable(c.functions, name)(data);
const updateLiveLocation = (data: unknown) => call("updateLiveLocation", data);
const stopLiveLocation = () => call("stopLiveLocation");
const setLocationViewers = (data: unknown) => call("setLocationViewers", data);
const sendDistressAlert = (data: unknown) => call("sendDistressAlert", data);
const relaySatelliteSos = (data: unknown) => call("relaySatelliteSos", data);

const HERE = { latitude: 53.5461, longitude: -113.4938, accuracyMeters: 12.5 };

async function seedPairings(survivorUid: string): Promise<void> {
  const db = adminDb();
  await db.collection("pairings").doc("p1").set({ survivorUid, trustedUid: "trusted-b", status: "accepted" });
  await db.collection("pairings").doc("p2").set({ survivorUid, trustedUid: "trusted-a", status: "accepted" });
  await db.collection("pairings").doc("p3").set({ survivorUid, trustedUid: "trusted-pending", status: "pending" });
  await db.collection("pairings").doc("p4").set({ survivorUid: "someone-else", trustedUid: "trusted-other", status: "accepted" });
}

const doc = async (path: string) => (await adminDb().doc(path).get()).data();

beforeAll(() => {
  c = client();
});

beforeEach(async () => {
  await signOut(c.auth);
  await clearEmulators();
});

afterAll(async () => {
  await deleteApp(c.app);
});

describe("updateLiveLocation", () => {
  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(updateLiveLocation(HERE), "unauthenticated");
  });

  it.each(["trusted", "admin"])("rejects a %s caller", async (role) => {
    const uid = await signInAs(c, role, role);

    await expectCallableError(updateLiveLocation(HERE), "permission-denied");

    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });

  it.each([
    ["no arguments", undefined],
    ["a missing latitude", { longitude: 1, accuracyMeters: 1 }],
    ["a latitude above 90", { ...HERE, latitude: 90.0001 }],
    ["a latitude below -90", { ...HERE, latitude: -91 }],
    ["a longitude above 180", { ...HERE, longitude: 181 }],
    ["a longitude below -180", { ...HERE, longitude: -180.5 }],
    ["a negative accuracy", { ...HERE, accuracyMeters: -1 }],
    ["an accuracy above 100 km", { ...HERE, accuracyMeters: 100_001 }],
    ["a string coordinate", { ...HERE, latitude: "53.5" }],
    ["a null accuracy", { ...HERE, accuracyMeters: null }],
  ])("rejects %s", async (_label, data) => {
    const uid = await signInAs(c, "survivor", "survivor");

    await expectCallableError(updateLiveLocation(data), "invalid-argument");

    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });

  it("writes exactly the contract fields with viewers from accepted pairings, and creates a safe status", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    const result = await updateLiveLocation({ ...HERE, viewers: ["attacker"], extra: "ignored" });

    expect(result.data).toEqual({ viewerCount: 2, adminsCanView: true });
    expect(await doc(`liveLocations/${uid}`)).toEqual({
      ...HERE,
      viewers: ["trusted-a", "trusted-b"],
      adminsCanView: true,
      updatedAt: expect.any(Timestamp),
    });
    expect(await doc(`userStatus/${uid}`)).toEqual({
      status: "safe",
      lastSeenAt: expect.any(Timestamp),
      updatedAt: expect.any(Timestamp),
    });
  });

  it("accepts the boundary values", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    await updateLiveLocation({ latitude: -90, longitude: 180, accuracyMeters: 0 });

    expect(await doc(`liveLocations/${uid}`)).toMatchObject({ latitude: -90, longitude: 180, accuracyMeters: 0, viewers: [] });
  });

  it("never overwrites an in_danger status or other status fields", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    const old = Timestamp.fromMillis(1_700_000_000_000);
    await adminDb().doc(`userStatus/${uid}`).set({
      status: "in_danger",
      activeAlertId: "alert-1",
      assignedStaffUid: "staff-1",
      lastSeenAt: old,
      updatedAt: old,
    });

    await updateLiveLocation(HERE);

    const status = await doc(`userStatus/${uid}`);
    expect(status).toMatchObject({ status: "in_danger", activeAlertId: "alert-1", assignedStaffUid: "staff-1" });
    expect((status?.lastSeenAt as Timestamp).toMillis()).toBeGreaterThan(old.toMillis());
  });

  it("drops a viewer whose pairing is no longer accepted on the next update", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await updateLiveLocation(HERE);
    await adminDb().doc("pairings/p1").update({ status: "removed" });

    await updateLiveLocation(HERE);

    expect((await doc(`liveLocations/${uid}`))?.viewers).toEqual(["trusted-a"]);
  });
});

describe("updateLiveLocation with a chosen audience (#57)", () => {
  it("shares only with the chosen accepted contacts and never with a stranger or a pending pairing", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    const result = await updateLiveLocation({ ...HERE, trustedUids: ["trusted-a", "trusted-pending", "stranger"], admins: false });

    expect(result.data).toEqual({ viewerCount: 1, adminsCanView: false });
    expect(await doc(`liveLocations/${uid}`)).toEqual({
      ...HERE,
      viewers: ["trusted-a"],
      adminsCanView: false,
      updatedAt: expect.any(Timestamp),
    });
  });

  it("can share with the support staff only", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    await updateLiveLocation({ ...HERE, trustedUids: [], admins: true });

    expect(await doc(`liveLocations/${uid}`)).toMatchObject({ viewers: [], adminsCanView: true });
  });

  it("an omitted admins choice means no support staff", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    await updateLiveLocation({ ...HERE, trustedUids: ["trusted-b"] });

    expect(await doc(`liveLocations/${uid}`)).toMatchObject({ viewers: ["trusted-b"], adminsCanView: false });
  });

  it("sharing with nobody deletes the position instead of storing it", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await updateLiveLocation(HERE);

    const result = await updateLiveLocation({ ...HERE, trustedUids: [], admins: false });

    expect(result.data).toEqual({ viewerCount: 0, adminsCanView: false });
    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });

  it.each([
    ["not a list", { trustedUids: "trusted-a" }],
    ["a non-string entry", { trustedUids: [42] }],
    ["a malformed uid", { trustedUids: ["../users/x"] }],
    ["too many contacts", { trustedUids: Array.from({ length: 51 }, (_, i) => `t${i}`) }],
    ["a non-boolean admins choice", { trustedUids: [], admins: "yes" }],
  ])("rejects an audience with %s", async (_label, audience) => {
    const uid = await signInAs(c, "survivor", "survivor");

    await expectCallableError(updateLiveLocation({ ...HERE, ...audience }), "invalid-argument");

    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });
});

describe("setLocationViewers (#57.2)", () => {
  it("rejects a caller who is not a survivor, or no audience", async () => {
    await signInAs(c, "trusted", "trusted");
    await expectCallableError(setLocationViewers({ trustedUids: [], admins: true }), "permission-denied");

    await signInAs(c, "survivor", "survivor");
    await expectCallableError(setLocationViewers({}), "invalid-argument");
  });

  it("revokes a contact and the staff at once, keeping the position and its time", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await updateLiveLocation({ ...HERE, trustedUids: ["trusted-a", "trusted-b"], admins: true });
    const before = await doc(`liveLocations/${uid}`);

    const result = await setLocationViewers({ trustedUids: ["trusted-b"], admins: false });

    expect(result.data).toEqual({ sharing: true, viewerCount: 1, adminsCanView: false });
    expect(await doc(`liveLocations/${uid}`)).toEqual({ ...before, viewers: ["trusted-b"], adminsCanView: false });
  });

  it("can add an accepted contact but never a stranger", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await updateLiveLocation({ ...HERE, trustedUids: [], admins: true });

    await setLocationViewers({ trustedUids: ["trusted-a", "trusted-other"], admins: true });

    expect(await doc(`liveLocations/${uid}`)).toMatchObject({ viewers: ["trusted-a"], adminsCanView: true });
  });

  it("choosing nobody deletes the position", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await updateLiveLocation(HERE);

    const result = await setLocationViewers({ trustedUids: [], admins: false });

    expect(result.data).toEqual({ sharing: false, viewerCount: 0, adminsCanView: false });
    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });

  it("does nothing when the survivor is not sharing", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    const result = await setLocationViewers({ trustedUids: ["trusted-a"], admins: true });

    expect(result.data).toEqual({ sharing: false, viewerCount: 0, adminsCanView: false });
    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });
});

describe("stopLiveLocation", () => {
  it("rejects a caller who is not signed in or not a survivor", async () => {
    await expectCallableError(stopLiveLocation(), "unauthenticated");
    await signInAs(c, "trusted", "trusted");
    await expectCallableError(stopLiveLocation(), "permission-denied");
  });

  it("deletes only the caller's live location", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await updateLiveLocation(HERE);
    await adminDb().doc("liveLocations/other-survivor").set({ ...HERE, viewers: [] });

    expect((await stopLiveLocation()).data).toEqual({ stopped: true });

    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
    expect(await doc("liveLocations/other-survivor")).toBeDefined();
  });

  it("succeeds when nothing is being shared", async () => {
    await signInAs(c, "survivor", "survivor");

    await expect(stopLiveLocation()).resolves.toBeDefined();
  });
});

describe("sendDistressAlert", () => {
  const alertIdFor = (uid: string, clientAlertId: string) =>
    createHash("sha256").update(`alert:${uid}:${clientAlertId}`).digest("hex");

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(sendDistressAlert({ clientAlertId: "client-alert-1" }), "unauthenticated");
  });

  it.each(["trusted", "admin"])("rejects a %s caller", async (role) => {
    await signInAs(c, role, role);

    await expectCallableError(sendDistressAlert({ clientAlertId: "client-alert-1" }), "permission-denied");

    expect((await adminDb().collection("alerts").get()).empty).toBe(true);
  });

  it.each([
    ["a missing id", {}],
    ["a short id", { clientAlertId: "short" }],
    ["an id with a slash", { clientAlertId: "client/alert-1" }],
    ["an over-long id", { clientAlertId: "x".repeat(65) }],
    ["a latitude without a longitude", { clientAlertId: "client-alert-1", latitude: 1 }],
    ["an out-of-range latitude", { clientAlertId: "client-alert-1", latitude: 91, longitude: 0 }],
    ["a negative accuracy", { clientAlertId: "client-alert-1", latitude: 1, longitude: 1, accuracyMeters: -2 }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(c, "survivor", "survivor");

    await expectCallableError(sendDistressAlert(data), "invalid-argument");

    expect((await adminDb().collection("alerts").get()).empty).toBe(true);
  });

  it("creates the alert, marks the survivor in danger and updates the live location", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    const before = Date.now();

    const result = await sendDistressAlert({ clientAlertId: "client-alert-1", ...HERE });

    const alertId = alertIdFor(uid, "client-alert-1");
    expect(result.data).toEqual({ alertId });
    const alert = await doc(`alerts/${alertId}`);
    expect(alert).toEqual({
      survivorUid: uid,
      ...HERE,
      status: "active",
      recipientUids: ["trusted-a", "trusted-b"],
      acknowledgements: {},
      mapLinkToken: "",
      mapLinkExpiresAt: expect.any(Timestamp),
      createdAt: expect.any(Timestamp),
    });
    const expiresAt = (alert?.mapLinkExpiresAt as Timestamp).toMillis();
    expect(expiresAt).toBeGreaterThanOrEqual(before + 24 * 60 * 60 * 1000 - 60_000);
    expect(expiresAt).toBeLessThanOrEqual(Date.now() + 24 * 60 * 60 * 1000 + 60_000);
    expect(await doc(`userStatus/${uid}`)).toEqual({
      status: "in_danger",
      activeAlertId: alertId,
      lastSeenAt: expect.any(Timestamp),
      updatedAt: expect.any(Timestamp),
    });
    expect(await doc(`liveLocations/${uid}`)).toEqual({
      ...HERE,
      viewers: ["trusted-a", "trusted-b"],
      adminsCanView: true,
      updatedAt: expect.any(Timestamp),
    });
  });

  it("keeps the audience the survivor chose when they were already sharing (#57)", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await updateLiveLocation({ latitude: 1, longitude: 2, accuracyMeters: 3, trustedUids: ["trusted-a"], admins: false });

    await sendDistressAlert({ clientAlertId: "client-alert-57", ...HERE });

    expect(await doc(`liveLocations/${uid}`)).toEqual({
      ...HERE,
      viewers: ["trusted-a"],
      adminsCanView: false,
      updatedAt: expect.any(Timestamp),
    });
  });

  it("works without a location, leaving latitude and longitude out and accuracy 0", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    const result = await sendDistressAlert({ clientAlertId: "client-alert-2" });

    const alert = await doc(`alerts/${(result.data as { alertId: string }).alertId}`);
    expect(alert).toMatchObject({ survivorUid: uid, accuracyMeters: 0, status: "active", recipientUids: [] });
    expect(alert).not.toHaveProperty("latitude");
    expect(alert).not.toHaveProperty("longitude");
    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });

  it("is idempotent per clientAlertId", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    const first = await sendDistressAlert({ clientAlertId: "client-alert-3", ...HERE });
    const alertId = (first.data as { alertId: string }).alertId;
    const createdAt = (await doc(`alerts/${alertId}`))?.createdAt;
    await adminDb().doc(`alerts/${alertId}`).update({ status: "resolved" });
    await adminDb().doc(`userStatus/${uid}`).update({ status: "safe", activeAlertId: null });

    const second = await sendDistressAlert({ clientAlertId: "client-alert-3", ...HERE });

    expect(second.data).toEqual({ alertId });
    expect((await adminDb().collection("alerts").get()).size).toBe(1);
    expect(await doc(`alerts/${alertId}`)).toMatchObject({ status: "resolved", createdAt });
    expect(await doc(`userStatus/${uid}`)).toMatchObject({ status: "safe", activeAlertId: null });
  });

  it("keeps an existing assigned staff member", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await adminDb().doc(`userStatus/${uid}`).set({ status: "safe", assignedStaffUid: "staff-1", updatedAt: Timestamp.now() });

    await sendDistressAlert({ clientAlertId: "client-alert-4" });

    expect(await doc(`userStatus/${uid}`)).toMatchObject({ status: "in_danger", assignedStaffUid: "staff-1" });
  });
});


describe("sendDistressAlert notifies trusted contacts and falls back to the last shared location (12.3)", () => {
  const inbox = async (uid: string) => (await adminDb().collection(`users/${uid}/inbox`).get()).docs.map((d) => ({ id: d.id, ...d.data() }));

  it("gives every accepted trusted contact one inbox entry, and none to anyone else", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    const result = await sendDistressAlert({ clientAlertId: "client-alert-n1", ...HERE });
    const { alertId } = result.data as { alertId: string };

    for (const trusted of ["trusted-a", "trusted-b"]) {
      expect(await inbox(trusted)).toEqual([{
        id: `alert_${alertId}`,
        type: "alert_raised",
        alertId,
        createdAt: expect.any(Timestamp),
        read: false,
      }]);
    }
    expect(await inbox("trusted-pending")).toEqual([]);
    expect(await inbox("trusted-other")).toEqual([]);
    expect(await inbox(uid)).toEqual([]);
  });

  it("does not notify again when the same alert is retried", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    await sendDistressAlert({ clientAlertId: "client-alert-n2" });
    await sendDistressAlert({ clientAlertId: "client-alert-n2" });

    expect(await inbox("trusted-a")).toHaveLength(1);
  });

  it("uses the last shared location, marked as such, when the phone sent none", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    const sharedAt = Timestamp.fromMillis(Date.now() - 10 * 60_000);
    const lastShared = { ...HERE, viewers: ["trusted-a", "trusted-b"], updatedAt: sharedAt };
    await adminDb().doc(`liveLocations/${uid}`).set(lastShared);

    const result = await sendDistressAlert({ clientAlertId: "client-alert-n3" });

    const alert = await doc(`alerts/${(result.data as { alertId: string }).alertId}`);
    expect(alert).toMatchObject({ ...HERE, locationSource: "last_shared", locationRecordedAt: sharedAt });
    // The shared location itself is left exactly as it was.
    expect(await doc(`liveLocations/${uid}`)).toEqual(lastShared);
  });

  it("prefers the phone's own fix and then does not mark the source", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await adminDb().doc(`liveLocations/${uid}`).set({ latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [], updatedAt: Timestamp.now() });

    const result = await sendDistressAlert({ clientAlertId: "client-alert-n4", ...HERE });

    const alert = await doc(`alerts/${(result.data as { alertId: string }).alertId}`);
    expect(alert).toMatchObject(HERE);
    expect(alert).not.toHaveProperty("locationSource");
    expect(alert).not.toHaveProperty("locationRecordedAt");
  });
});

describe("sendDistressAlert with the phone's last known fix and its age (design doc 3.1.1)", () => {
  const alertOf = async (result: { data: unknown }) => doc(`alerts/${(result.data as { alertId: string }).alertId}`);

  it("marks a last known fix with the time it was taken, and stamps the live location with it too", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    const takenAt = Date.now() - 12 * 60_000;

    const alert = await alertOf(await sendDistressAlert({ clientAlertId: "client-alert-k1", ...HERE, recordedAt: takenAt }));

    expect(alert).toMatchObject({ ...HERE, locationSource: "last_known", locationRecordedAt: Timestamp.fromMillis(takenAt) });
    expect(await doc(`liveLocations/${uid}`)).toMatchObject({ ...HERE, updatedAt: Timestamp.fromMillis(takenAt) });
  });

  it("keeps the chosen audience and stamps the old time when the survivor was already sharing an older position", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    const takenAt = Date.now() - 5 * 60_000;
    await adminDb().doc(`liveLocations/${uid}`).set({
      latitude: 1, longitude: 2, accuracyMeters: 3, viewers: ["trusted-a"], adminsCanView: false,
      updatedAt: Timestamp.fromMillis(takenAt - 60_000),
    });

    const alert = await alertOf(await sendDistressAlert({ clientAlertId: "client-alert-k2", ...HERE, recordedAt: takenAt }));

    expect(alert).toMatchObject({ ...HERE, locationSource: "last_known" });
    expect(await doc(`liveLocations/${uid}`)).toEqual({
      ...HERE, viewers: ["trusted-a"], adminsCanView: false, updatedAt: Timestamp.fromMillis(takenAt),
    });
  });

  it("uses the last shared position instead when it is newer than the phone's last known fix", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    const sharedAt = Timestamp.fromMillis(Date.now() - 60_000);
    const shared = { latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [], updatedAt: sharedAt };
    await adminDb().doc(`liveLocations/${uid}`).set(shared);

    const alert = await alertOf(await sendDistressAlert({ clientAlertId: "client-alert-k3", ...HERE, recordedAt: Date.now() - 20 * 60_000 }));

    expect(alert).toMatchObject({ latitude: 1, longitude: 2, locationSource: "last_shared", locationRecordedAt: sharedAt });
    expect(await doc(`liveLocations/${uid}`)).toEqual(shared);
  });

  it("caps a time ahead of the server's clock at now instead of refusing the SOS", async () => {
    await signInAs(c, "survivor", "survivor");
    const before = Date.now();

    const alert = await alertOf(await sendDistressAlert({ clientAlertId: "client-alert-k4", ...HERE, recordedAt: Date.now() + 10 * 60_000 }));

    expect(alert?.locationSource).toBe("last_known");
    const recorded = (alert?.locationRecordedAt as Timestamp).toMillis();
    expect(recorded).toBeGreaterThanOrEqual(before);
    expect(recorded).toBeLessThanOrEqual(Date.now());
  });

  it("drops a fix whose time is not believable instead of showing it as current, and still raises the alert", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    for (const [id, recordedAt] of [["client-alert-k5", "yesterday"], ["client-alert-k6", 1_700_000_000]] as const) {
      const alert = await alertOf(await sendDistressAlert({ clientAlertId: id, ...HERE, recordedAt }));
      expect(alert).toMatchObject({ status: "active", accuracyMeters: 0 });
      expect(alert).not.toHaveProperty("latitude");
    }
    expect(await doc(`liveLocations/${uid}`)).toBeUndefined();
  });
});

describe("cancelAlert (15.2)", () => {
  const cancelAlert = (data: unknown) => call("cancelAlert", data);
  const inbox = async (uid: string) => (await adminDb().collection(`users/${uid}/inbox`).get()).docs.map((d) => ({ id: d.id, ...d.data() }));
  const raise = async (clientAlertId: string) =>
    ((await sendDistressAlert({ clientAlertId, ...HERE })).data as { alertId: string }).alertId;

  it("marks the alert a cancelled false alarm, makes the survivor safe, audits it and tells the contacts", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    const alertId = await raise("client-alert-c1");

    const result = await cancelAlert({ alertId });

    expect(result.data).toEqual({ alertId, status: "cancelled" });
    expect(await doc(`alerts/${alertId}`)).toMatchObject({
      status: "cancelled", falseAlarm: true, cancelledAt: expect.any(Timestamp), survivorUid: uid,
    });
    expect(await doc(`userStatus/${uid}`)).toMatchObject({ status: "safe", activeAlertId: null });
    const audit = (await adminDb().collection("auditLog").get()).docs.map((d) => d.data());
    expect(audit).toEqual([{ action: "cancelAlert", actorUid: uid, targetUid: uid, alertId, at: expect.any(Timestamp) }]);
    for (const trusted of ["trusted-a", "trusted-b"]) {
      expect(await inbox(trusted)).toEqual(expect.arrayContaining([{
        id: `alert_${alertId}_alert_cancelled`,
        type: "alert_cancelled",
        alertId,
        createdAt: expect.any(Timestamp),
        read: false,
      }]));
    }
  });

  it("is idempotent: a second cancel succeeds without a second audit entry or notification", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    const alertId = await raise("client-alert-c2");

    await cancelAlert({ alertId });
    await cancelAlert({ alertId });

    expect((await adminDb().collection("auditLog").get()).size).toBe(1);
    expect(await inbox("trusted-a")).toHaveLength(2); // the raised entry and one cancellation
  });

  it("keeps the survivor in danger while another of their alerts is still open", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    const first = await raise("client-alert-c3");
    const second = await raise("client-alert-c4");

    await cancelAlert({ alertId: second });

    expect(await doc(`userStatus/${uid}`)).toMatchObject({ status: "in_danger", activeAlertId: first });
  });

  it("removes alert-scoped medical info", async () => {
    await signInAs(c, "survivor", "survivor");
    const alertId = await raise("client-alert-c5");
    await adminDb().doc(`alerts/${alertId}/medical/info`).set({ allergies: "none" });

    await cancelAlert({ alertId });

    expect(await doc(`alerts/${alertId}/medical/info`)).toBeUndefined();
  });

  it("tells a queued SOS retry with medical details that the alert is closed, and attaches nothing", async () => {
    await signInAs(c, "survivor", "survivor");
    const alertId = await raise("client-alert-c7");
    await cancelAlert({ alertId });

    const retry = await sendDistressAlert({ clientAlertId: "client-alert-c7", ...HERE, medicalInfo: { notes: "Test note" } });

    expect(retry.data).toEqual({ alertId, medicalAttached: false, alertStatus: "cancelled" });
    expect(await doc(`alerts/${alertId}/medical/info`)).toBeUndefined();
    expect(await doc(`alerts/${alertId}`)).toMatchObject({ status: "cancelled" });
  });

  it("will not cancel another survivor's alert or a resolved one", async () => {
    await signInAs(c, "owner", "survivor");
    const alertId = await raise("client-alert-c6");
    await signOut(c.auth);
    await signInAs(c, "other", "survivor");

    await expectCallableError(cancelAlert({ alertId }), "not-found");
    expect(await doc(`alerts/${alertId}`)).toMatchObject({ status: "active" });

    await adminDb().doc(`alerts/${alertId}`).update({ survivorUid: (c.auth.currentUser as { uid: string }).uid, status: "resolved" });
    await expectCallableError(cancelAlert({ alertId }), "failed-precondition");
  });

  it("rejects bad input and non-survivors", async () => {
    await expectCallableError(cancelAlert({ alertId: "a".repeat(64) }), "unauthenticated");
    await signInAs(c, "trusted", "trusted");
    await expectCallableError(cancelAlert({ alertId: "a".repeat(64) }), "permission-denied");
    await signOut(c.auth);
    await signInAs(c, "survivor", "survivor");
    await expectCallableError(cancelAlert({}), "invalid-argument");
    await expectCallableError(cancelAlert({ alertId: "bad/id" }), "invalid-argument");
  });
});

describe("Story 38 alert-scoped medical data", () => {
  it("stores only explicitly submitted medical fields separately and removes them on resolution", async () => {
    await signInAs(c, "medical-owner", "survivor");
    const result = await sendDistressAlert({ clientAlertId: "medical-alert-test", medicalInfo: { allergies: "Test allergy", medications: "Test medicine" } });
    const id = (result.data as { alertId: string }).alertId;
    expect((result.data as { medicalAttached: boolean }).medicalAttached).toBe(true);
    expect(await doc(`alerts/${id}/medical/info`)).toEqual({ allergies: "Test allergy", medications: "Test medicine" });
    expect((await doc(`alerts/${id}`))?.medicalInfo).toBeUndefined();
    await signInAs(c, "medical-admin", "admin");
    await adminDb().doc("config/adminSecurity").set({ mfaRequired: false });
    await call("resolveAlert", { alertId: id });
    expect(await doc(`alerts/${id}/medical/info`)).toBeUndefined();
  });
  it("does not implicitly copy medical data from a profile", async () => {
    const uid = await signInAs(c, "private-medical-owner", "survivor");
    await adminDb().doc(`sharedProfiles/${uid}`).set({ fields: { medicalInfo: "Private test" } });
    const result = await sendDistressAlert({ clientAlertId: "private-medical-test" });
    expect(await doc(`alerts/${(result.data as { alertId: string }).alertId}/medical/info`)).toBeUndefined();
  });
  it.each([{ secret: "extra" }, { notes: "x".repeat(1001) }, { allergies: 123 }, ["invalid"]])("rejects invalid medical payloads without creating an alert", async (medicalInfo) => {
    await signInAs(c, "bad-medical-owner", "survivor");
    await expectCallableError(sendDistressAlert({ clientAlertId: "invalid-medical-test", medicalInfo }), "invalid-argument");
    expect((await adminDb().collection("alerts").get()).empty).toBe(true);
  });
});


describe("medical alert Firestore-role compatibility", () => {
  it("accepts a stored survivor role without custom claims", async () => {
    const uid = await signInAs(c, "new-role-survivor");
    await adminDb().doc(`users/${uid}`).set({ role: "survivor" });
    const result = await sendDistressAlert({ clientAlertId: "new-role-medical", medicalInfo: { allergies: "Test allergy" } });
    expect((result.data as { medicalAttached: boolean }).medicalAttached).toBe(true);
  });
  it("rejects stale survivor claims after the stored role changes", async () => {
    const uid = await signInAs(c, "downgraded-survivor", "survivor");
    await adminDb().doc(`users/${uid}`).set({ role: "trusted" });
    await expectCallableError(sendDistressAlert({ clientAlertId: "stale-role-medical", medicalInfo: { notes: "Test note" } }), "permission-denied");
  });
});


describe("relaySatelliteSos, the simulated satellite channel (47.2)", () => {
  const alertIdFor = (uid: string, clientAlertId: string) =>
    createHash("sha256").update(`alert:${uid}:${clientAlertId}`).digest("hex");
  const inbox = async (uid: string) => (await adminDb().collection(`users/${uid}/inbox`).get()).docs.map((d) => d.data());
  const COMPACT = { clientAlertId: "client-alert-s1", lat: 53.546123456, lng: -113.493849999, msg: "SOS" };

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(relaySatelliteSos(COMPACT), "unauthenticated");
  });

  it.each(["trusted", "admin"])("rejects a %s caller", async (role) => {
    await signInAs(c, role, role);

    await expectCallableError(relaySatelliteSos(COMPACT), "permission-denied");

    expect((await adminDb().collection("alerts").get()).empty).toBe(true);
  });

  it("rejects stale survivor claims after the stored role changes", async () => {
    const uid = await signInAs(c, "downgraded-relay", "survivor");
    await adminDb().doc(`users/${uid}`).set({ role: "trusted" });

    await expectCallableError(relaySatelliteSos(COMPACT), "permission-denied");
  });

  it.each([
    ["a missing id", { msg: "SOS" }],
    ["a short id", { ...COMPACT, clientAlertId: "short" }],
    ["a latitude without a longitude", { clientAlertId: "client-alert-s1", lat: 1 }],
    ["an out-of-range longitude", { ...COMPACT, lng: 181 }],
    ["a string coordinate", { ...COMPACT, lat: "53.5" }],
    ["an empty message", { ...COMPACT, msg: "" }],
    ["a message over 100 characters", { ...COMPACT, msg: "S".repeat(101) }],
    ["a message with a newline", { ...COMPACT, msg: "SOS\nhelp" }],
    ["a message with markup", { ...COMPACT, msg: "<b>SOS</b>" }],
    ["a non-text message", { ...COMPACT, msg: 5 }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(c, "survivor", "survivor");

    await expectCallableError(relaySatelliteSos(data), "invalid-argument");

    expect((await adminDb().collection("alerts").get()).empty).toBe(true);
  });

  it("creates the same alert as sendDistressAlert, marked as simulated satellite, with rounded coordinates", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);

    const result = await relaySatelliteSos(COMPACT);

    const alertId = alertIdFor(uid, "client-alert-s1");
    expect(result.data).toEqual({ alertId, via: "satellite_simulated" });
    expect(await doc(`alerts/${alertId}`)).toEqual({
      survivorUid: uid,
      latitude: 53.54612,
      longitude: -113.49385,
      accuracyMeters: 0,
      status: "active",
      recipientUids: ["trusted-a", "trusted-b"],
      acknowledgements: {},
      mapLinkToken: "",
      mapLinkExpiresAt: expect.any(Timestamp),
      createdAt: expect.any(Timestamp),
      via: "satellite_simulated",
      satelliteRelayedAt: expect.any(Timestamp),
      shortMessage: "SOS",
    });
    expect(await doc(`userStatus/${uid}`)).toMatchObject({ status: "in_danger", activeAlertId: alertId });
    expect(await doc(`liveLocations/${uid}`)).toMatchObject({ latitude: 53.54612, longitude: -113.49385, viewers: ["trusted-a", "trusted-b"] });
    expect(await inbox("trusted-a")).toEqual([expect.objectContaining({ type: "alert_raised", alertId })]);
    expect(await inbox("trusted-b")).toHaveLength(1);
  });

  it("works without a location or message, falling back to the last shared location", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    const sharedAt = Timestamp.fromMillis(Date.now() - 60_000);
    await adminDb().doc(`liveLocations/${uid}`).set({ ...HERE, viewers: [], updatedAt: sharedAt });

    const result = await relaySatelliteSos({ clientAlertId: "client-alert-s2" });

    const alert = await doc(`alerts/${(result.data as { alertId: string }).alertId}`);
    expect(alert).toMatchObject({ ...HERE, locationSource: "last_shared", via: "satellite_simulated" });
    expect(alert).not.toHaveProperty("shortMessage");
  });

  it("marks a last known position from `at` (epoch seconds) with its age", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    const takenAtSeconds = Math.floor((Date.now() - 8 * 60_000) / 1000);

    const result = await relaySatelliteSos({ ...COMPACT, clientAlertId: "client-alert-s9", at: takenAtSeconds });

    const alert = await doc(`alerts/${(result.data as { alertId: string }).alertId}`);
    expect(alert).toMatchObject({
      latitude: 53.54612,
      longitude: -113.49385,
      locationSource: "last_known",
      locationRecordedAt: Timestamp.fromMillis(takenAtSeconds * 1000),
      via: "satellite_simulated",
    });
    expect(await doc(`liveLocations/${uid}`)).toMatchObject({ updatedAt: Timestamp.fromMillis(takenAtSeconds * 1000) });
  });

  it("then sendDistressAlert: one alert, notified once, and medical details still attach", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await relaySatelliteSos(COMPACT);

    const second = await sendDistressAlert({ clientAlertId: "client-alert-s1", ...HERE, medicalInfo: { allergies: "Test allergy" } });

    const alertId = alertIdFor(uid, "client-alert-s1");
    expect(second.data).toEqual({ alertId, medicalAttached: true });
    expect((await adminDb().collection("alerts").get()).size).toBe(1);
    expect(await doc(`alerts/${alertId}`)).toMatchObject({ via: "satellite_simulated", shortMessage: "SOS", latitude: 53.54612 });
    expect(await doc(`alerts/${alertId}/medical/info`)).toEqual({ allergies: "Test allergy" });
    expect(await inbox("trusted-a")).toHaveLength(1);
    expect(await inbox("trusted-b")).toHaveLength(1);
  });

  it("after sendDistressAlert: keeps the alert, adds only the marker and message, and notifies nobody again", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await sendDistressAlert({ clientAlertId: "client-alert-s1", ...HERE });
    const alertId = alertIdFor(uid, "client-alert-s1");
    const before = await doc(`alerts/${alertId}`);

    const result = await relaySatelliteSos(COMPACT);

    expect(result.data).toEqual({ alertId, via: "satellite_simulated" });
    expect((await adminDb().collection("alerts").get()).size).toBe(1);
    expect(await doc(`alerts/${alertId}`)).toEqual({
      ...before,
      via: "satellite_simulated",
      satelliteRelayedAt: expect.any(Timestamp),
      shortMessage: "SOS",
    });
    expect(await inbox("trusted-a")).toHaveLength(1);
    expect(await inbox("trusted-b")).toHaveLength(1);
  });

  it("is idempotent itself: a repeated relay changes nothing and notifies nobody again", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await seedPairings(uid);
    await relaySatelliteSos(COMPACT);
    const alertId = alertIdFor(uid, "client-alert-s1");
    const first = await doc(`alerts/${alertId}`);

    await relaySatelliteSos({ ...COMPACT, msg: "Different" });

    expect(await doc(`alerts/${alertId}`)).toEqual(first);
    expect(await inbox("trusted-a")).toHaveLength(1);
  });

  it("does not attach medical details to an alert the normal path created without them", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await sendDistressAlert({ clientAlertId: "client-alert-s3" });

    const retry = await sendDistressAlert({ clientAlertId: "client-alert-s3", medicalInfo: { notes: "Test note" } });

    expect(retry.data).toMatchObject({ medicalAttached: false });
    expect(retry.data).not.toHaveProperty("alertStatus");
    expect(await doc(`alerts/${alertIdFor(uid, "client-alert-s3")}/medical/info`)).toBeUndefined();
  });
});
