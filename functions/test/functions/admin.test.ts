import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import {
  adminDb,
  callWithSecondFactor,
  clearEmulators,
  Client,
  client,
  expectCallableError,
  setAdminMfaRequired,
  signInAs,
} from "../support/emulator";

let c: Client;
const call = (name: string, data?: unknown) => httpsCallable(c.functions, name)(data);
const doc = async (path: string) => (await adminDb().doc(path).get()).data();

async function auditEntries() {
  const snapshot = await adminDb().collection("auditLog").get();
  return snapshot.docs.map((d) => d.data());
}

const SURVIVOR = "survivor-uid";
const ALERT = "a".repeat(64);
const PROFILE = { displayName: "Dana Staff", title: "Case worker", phone: "+1 555 0100", email: "dana@example.test" };

async function seedAlert(activeAlertId: string | null = ALERT): Promise<void> {
  const db = adminDb();
  await db.doc(`alerts/${ALERT}`).set({ survivorUid: SURVIVOR, status: "active", recipientUids: [], createdAt: Timestamp.now() });
  await db.doc(`userStatus/${SURVIVOR}`).set({ status: "in_danger", activeAlertId, updatedAt: Timestamp.now() });
}

beforeAll(() => {
  c = client();
});

beforeEach(async () => {
  await signOut(c.auth);
  await clearEmulators();
  await setAdminMfaRequired(false);
});

afterAll(async () => {
  await deleteApp(c.app);
});

describe("resolveAlert", () => {
  it("rejects a caller who is not signed in", async () => {
    await seedAlert();

    await expectCallableError(call("resolveAlert", { alertId: ALERT }), "unauthenticated");
  });

  it.each(["survivor", "trusted"])("rejects a %s caller", async (role) => {
    await seedAlert();
    await signInAs(c, role, role);

    await expectCallableError(call("resolveAlert", { alertId: ALERT }), "permission-denied");

    expect((await doc(`alerts/${ALERT}`))?.status).toBe("active");
  });

  it.each([
    ["a missing id", {}],
    ["an id with a slash", { alertId: "a/b" }],
    ["a non-string id", { alertId: 7 }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("resolveAlert", data), "invalid-argument");
  });

  it("reports an unknown alert as not-found", async () => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("resolveAlert", { alertId: ALERT }), "not-found");
  });

  it("resolves the alert, makes the survivor safe and writes the audit log", async () => {
    await seedAlert();
    const actorUid = await signInAs(c, "admin", "admin");

    const result = await call("resolveAlert", { alertId: ALERT });

    expect(result.data).toEqual({ alertId: ALERT, status: "resolved" });
    expect(await doc(`alerts/${ALERT}`)).toMatchObject({
      status: "resolved",
      resolvedBy: actorUid,
      resolvedAt: expect.any(Timestamp),
    });
    expect(await doc(`userStatus/${SURVIVOR}`)).toMatchObject({ status: "safe", activeAlertId: null });
    expect(await auditEntries()).toEqual([
      { action: "resolveAlert", actorUid, targetUid: SURVIVOR, alertId: ALERT, at: expect.any(Timestamp) },
    ]);
  });

  it("leaves the status alone when a different alert is active", async () => {
    await seedAlert("other-alert");
    await signInAs(c, "admin", "admin");

    await call("resolveAlert", { alertId: ALERT });

    expect(await doc(`userStatus/${SURVIVOR}`)).toMatchObject({ status: "in_danger", activeAlertId: "other-alert" });
  });

  it("keeps the survivor in danger while another of their alerts is still active", async () => {
    const OLDER = "b".repeat(64);
    await adminDb().doc(`alerts/${OLDER}`).set({
      survivorUid: SURVIVOR, status: "active", recipientUids: [], createdAt: Timestamp.now(),
    });
    await seedAlert();
    await signInAs(c, "admin", "admin");

    await call("resolveAlert", { alertId: ALERT });
    expect(await doc(`userStatus/${SURVIVOR}`)).toMatchObject({ status: "in_danger", activeAlertId: OLDER });

    await call("resolveAlert", { alertId: OLDER });
    expect(await doc(`userStatus/${SURVIVOR}`)).toMatchObject({ status: "safe", activeAlertId: null });
  });

  it("is a no-op for an already resolved alert", async () => {
    await seedAlert();
    await signInAs(c, "admin", "admin");
    await call("resolveAlert", { alertId: ALERT });

    await call("resolveAlert", { alertId: ALERT });

    expect(await auditEntries()).toHaveLength(1);
  });

  it("denies an admin without a second factor when MFA is required, and allows one with it", async () => {
    await seedAlert();
    await setAdminMfaRequired(null);
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("resolveAlert", { alertId: ALERT }), "permission-denied");
    expect((await doc(`alerts/${ALERT}`))?.status).toBe("active");

    await expect(callWithSecondFactor(c, "resolveAlert", { alertId: ALERT }))
      .resolves.toEqual({ alertId: ALERT, status: "resolved" });
  });
});

describe("upsertStaffProfile", () => {
  it("rejects a caller who is not signed in or not an admin", async () => {
    await expectCallableError(call("upsertStaffProfile", PROFILE), "unauthenticated");
    await signInAs(c, "survivor", "survivor");
    await expectCallableError(call("upsertStaffProfile", PROFILE), "permission-denied");
    expect((await adminDb().collection("staffProfiles").get()).empty).toBe(true);
  });

  it.each([
    ["a missing display name", { ...PROFILE, displayName: undefined }],
    ["a blank display name", { ...PROFILE, displayName: "   " }],
    ["a display name over 100 characters", { ...PROFILE, displayName: "x".repeat(101) }],
    ["a title over 100 characters", { ...PROFILE, title: "x".repeat(101) }],
    ["a phone over 32 characters", { ...PROFILE, phone: "1".repeat(33) }],
    ["an email over 254 characters", { ...PROFILE, email: `${"x".repeat(250)}@example.test` }],
    ["a malformed email", { ...PROFILE, email: "not-an-email" }],
    ["a non-string title", { ...PROFILE, title: 5 }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("upsertStaffProfile", data), "invalid-argument");
  });

  it("writes the caller's own profile and replaces it on the next call", async () => {
    const uid = await signInAs(c, "admin", "admin");

    expect((await call("upsertStaffProfile", PROFILE)).data).toEqual({ uid });
    expect(await doc(`staffProfiles/${uid}`)).toEqual({ ...PROFILE, updatedAt: expect.any(Timestamp) });

    await call("upsertStaffProfile", { displayName: "Dana S." });
    expect(await doc(`staffProfiles/${uid}`)).toEqual({
      displayName: "Dana S.",
      title: "",
      phone: "",
      email: "",
      updatedAt: expect.any(Timestamp),
    });
  });

  it("denies an admin without a second factor when MFA is required", async () => {
    await setAdminMfaRequired(null);
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("upsertStaffProfile", PROFILE), "permission-denied");
  });
});

describe("assignSupportStaff", () => {
  const STAFF = "staff-uid";

  async function seedPeople(): Promise<void> {
    const db = adminDb();
    await db.doc(`users/${SURVIVOR}`).set({ role: "survivor", createdAt: Timestamp.now() });
    await db.doc("users/trusted-uid").set({ role: "trusted", createdAt: Timestamp.now() });
    await db.doc(`users/${STAFF}`).set({ role: "admin", createdAt: Timestamp.now() });
    await db.doc(`staffProfiles/${STAFF}`).set({ ...PROFILE, updatedAt: Timestamp.now() });
    await db.doc("users/admin-without-profile").set({ role: "admin", createdAt: Timestamp.now() });
  }

  it("rejects a caller who is not signed in or not an admin", async () => {
    await seedPeople();
    await expectCallableError(call("assignSupportStaff", { survivorUid: SURVIVOR, staffUid: STAFF }), "unauthenticated");
    await signInAs(c, "trusted", "trusted");
    await expectCallableError(call("assignSupportStaff", { survivorUid: SURVIVOR, staffUid: STAFF }), "permission-denied");
    expect(await doc(`userStatus/${SURVIVOR}`)).toBeUndefined();
  });

  it.each([
    ["a missing survivor", { staffUid: STAFF }],
    ["a missing staff uid", { survivorUid: SURVIVOR }],
    ["an over-long uid", { survivorUid: "x".repeat(129), staffUid: STAFF }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("assignSupportStaff", data), "invalid-argument");
  });

  it("checks that the target is a survivor and the staff member an admin with a profile", async () => {
    await seedPeople();
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("assignSupportStaff", { survivorUid: "nobody", staffUid: STAFF }), "not-found");
    await expectCallableError(call("assignSupportStaff", { survivorUid: "trusted-uid", staffUid: STAFF }), "failed-precondition");
    await expectCallableError(call("assignSupportStaff", { survivorUid: SURVIVOR, staffUid: "trusted-uid" }), "failed-precondition");
    await expectCallableError(
      call("assignSupportStaff", { survivorUid: SURVIVOR, staffUid: "admin-without-profile" }),
      "failed-precondition",
    );
    expect(await auditEntries()).toEqual([]);
  });

  it("creates a safe status with the assignment when none exists, and audits it", async () => {
    await seedPeople();
    const actorUid = await signInAs(c, "admin", "admin");

    const result = await call("assignSupportStaff", { survivorUid: SURVIVOR, staffUid: STAFF });

    expect(result.data).toEqual({ survivorUid: SURVIVOR, staffUid: STAFF });
    expect(await doc(`userStatus/${SURVIVOR}`)).toEqual({
      status: "safe",
      assignedStaffUid: STAFF,
      updatedAt: expect.any(Timestamp),
    });
    expect(await auditEntries()).toEqual([
      { action: "assignSupportStaff", actorUid, targetUid: SURVIVOR, staffUid: STAFF, at: expect.any(Timestamp) },
    ]);
  });

  it("merges into an existing status without changing it", async () => {
    await seedPeople();
    await adminDb().doc(`userStatus/${SURVIVOR}`).set({ status: "in_danger", activeAlertId: ALERT, updatedAt: Timestamp.now() });
    await signInAs(c, "admin", "admin");

    await call("assignSupportStaff", { survivorUid: SURVIVOR, staffUid: STAFF });

    expect(await doc(`userStatus/${SURVIVOR}`)).toMatchObject({
      status: "in_danger",
      activeAlertId: ALERT,
      assignedStaffUid: STAFF,
    });
  });

  it("denies an admin without a second factor when MFA is required", async () => {
    await seedPeople();
    await setAdminMfaRequired(null);
    await signInAs(c, "admin", "admin");

    await expectCallableError(call("assignSupportStaff", { survivorUid: SURVIVOR, staffUid: STAFF }), "permission-denied");
  });
});
