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
  createAccount,
  expectCallableError,
  getClaims,
  setAdminMfaRequired,
  setClaims,
  signInAs,
} from "../support/emulator";

let c: Client;
const setRole = (data: unknown) => httpsCallable(c.functions, "setRole")(data);

async function auditEntries() {
  const snapshot = await adminDb().collection("auditLog").get();
  return snapshot.docs.map((doc) => doc.data());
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

describe("setRole", () => {
  it("rejects a caller who is not signed in", async () => {
    const target = await createAccount("target", "trusted");

    await expectCallableError(setRole({ uid: target.uid, role: "admin" }), "unauthenticated");
  });

  it.each(["survivor", "trusted"])("rejects a %s caller", async (role) => {
    await signInAs(c, role, role);
    const target = await createAccount("target", "trusted");

    await expectCallableError(setRole({ uid: target.uid, role: "admin" }), "permission-denied");

    expect(await getClaims(target.uid)).toEqual({ role: "trusted" });
    expect(await auditEntries()).toEqual([]);
  });

  it.each([
    ["a missing uid", { role: "trusted" }],
    ["an over-long uid", { uid: "x".repeat(129), role: "trusted" }],
    ["a missing role", { uid: "someone" }],
    ["an unknown role", { uid: "someone", role: "superuser" }],
    ["a non-string role", { uid: "someone", role: 1 }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(setRole(data), "invalid-argument");
  });

  it("stops an admin changing their own role", async () => {
    const uid = await signInAs(c, "admin", "admin");

    await expectCallableError(setRole({ uid, role: "survivor" }), "failed-precondition");

    expect(await getClaims(uid)).toEqual({ role: "admin" });
    expect(await auditEntries()).toEqual([]);
  });

  it("reports an unknown uid as not-found", async () => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(setRole({ uid: "no-such-user", role: "trusted" }), "not-found");

    expect(await auditEntries()).toEqual([]);
  });

  it("changes the role, keeps other claims and createdAt, and writes the audit log", async () => {
    const actorUid = await signInAs(c, "admin", "admin");
    const target = await createAccount("target");
    await setClaims(target.uid, { role: "survivor", other: "kept" });
    const createdAt = Timestamp.fromMillis(1_700_000_000_000);
    const userRef = adminDb().collection("users").doc(target.uid);
    await userRef.set({ role: "survivor", createdAt });

    const result = await setRole({ uid: target.uid, role: "trusted" });

    expect(result.data).toEqual({ uid: target.uid, role: "trusted" });
    expect(await getClaims(target.uid)).toEqual({ role: "trusted", other: "kept" });
    expect((await userRef.get()).data()).toEqual({ role: "trusted", createdAt });
    expect(await auditEntries()).toEqual([
      { action: "setRole", actorUid, targetUid: target.uid, role: "trusted", at: expect.any(Timestamp) },
    ]);
  });

  it("creates the users doc when the target has none", async () => {
    await signInAs(c, "admin", "admin");
    const target = await createAccount("target");

    await setRole({ uid: target.uid, role: "admin" });

    expect(await getClaims(target.uid)).toEqual({ role: "admin" });
    const doc = await adminDb().collection("users").doc(target.uid).get();
    expect(Object.keys(doc.data() ?? {}).sort()).toEqual(["createdAt", "role"]);
    expect(doc.data()?.role).toBe("admin");
  });

  describe("admin MFA gate", () => {
    it("denies an admin without a second factor when config/adminSecurity is missing", async () => {
      await setAdminMfaRequired(null);
      await signInAs(c, "admin", "admin");
      const target = await createAccount("target", "trusted");

      await expectCallableError(setRole({ uid: target.uid, role: "survivor" }), "permission-denied");

      expect(await getClaims(target.uid)).toEqual({ role: "trusted" });
    });

    it("denies an admin without a second factor when mfaRequired is true", async () => {
      await setAdminMfaRequired(true);
      await signInAs(c, "admin", "admin");
      const target = await createAccount("target", "trusted");

      await expectCallableError(setRole({ uid: target.uid, role: "survivor" }), "permission-denied");
    });

    it("allows an admin whose token carries a second factor while MFA is required", async () => {
      await setAdminMfaRequired(null);
      await signInAs(c, "admin", "admin");
      const target = await createAccount("target", "trusted");

      await expect(callWithSecondFactor(c, "setRole", { uid: target.uid, role: "survivor" }))
        .resolves.toEqual({ uid: target.uid, role: "survivor" });

      expect(await getClaims(target.uid)).toEqual({ role: "survivor" });
    });

    it("does not let a second factor make a non-admin an admin", async () => {
      await setAdminMfaRequired(null);
      await signInAs(c, "survivor", "survivor");
      const target = await createAccount("target", "trusted");

      await expectCallableError(callWithSecondFactor(c, "setRole", { uid: target.uid, role: "admin" }), "permission-denied");
    });
  });
});
