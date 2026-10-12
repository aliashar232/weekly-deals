import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import {
  adminDb,
  clearEmulators,
  Client,
  client,
  createAccount,
  expectCallableError,
  getClaims,
  setAdminMfaRequired,
  signInAs,
} from "../support/emulator";

let c: Client;
const setAdminRole = (data: unknown) => httpsCallable(c.functions, "setAdminRole")(data);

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
  // These tests cover roles and arguments; the MFA gate has its own tests below.
  await setAdminMfaRequired(false);
});

afterAll(async () => {
  await deleteApp(c.app);
});

describe("setAdminRole", () => {
  it("rejects a caller who is not signed in", async () => {
    const target = await createAccount("target", "trusted");

    await expectCallableError(setAdminRole({ uid: target.uid }), "unauthenticated");

    expect(await getClaims(target.uid)).toEqual({ role: "trusted" });
  });

  it.each(["survivor", "trusted"])("rejects a %s caller", async (role) => {
    await signInAs(c, role, role);
    const target = await createAccount("target", "trusted");

    await expectCallableError(setAdminRole({ uid: target.uid }), "permission-denied");

    expect(await getClaims(target.uid)).toEqual({ role: "trusted" });
    expect(await auditEntries()).toEqual([]);
  });

  it("rejects a caller with no role", async () => {
    await signInAs(c, "norole");
    const target = await createAccount("target");

    await expectCallableError(setAdminRole({ uid: target.uid }), "permission-denied");
  });

  it("rejects a non-admin trying to promote themselves", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    await expectCallableError(setAdminRole({ uid }), "permission-denied");

    expect(await getClaims(uid)).toEqual({ role: "survivor" });
  });

  it.each([
    ["a missing uid", {}],
    ["an empty uid", { uid: "" }],
    ["a non-string uid", { uid: 42 }],
    ["an over-long uid", { uid: "x".repeat(129) }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(setAdminRole(data), "invalid-argument");
  });

  it("reports an unknown uid as not-found", async () => {
    await signInAs(c, "admin", "admin");

    await expectCallableError(setAdminRole({ uid: "no-such-user" }), "not-found");

    expect(await auditEntries()).toEqual([]);
  });

  it("promotes an existing user, keeps createdAt and writes the audit log", async () => {
    const actorUid = await signInAs(c, "admin", "admin");
    const target = await createAccount("target", "trusted");
    const createdAt = Timestamp.fromMillis(1_700_000_000_000);
    const userRef = adminDb().collection("users").doc(target.uid);
    await userRef.set({ role: "trusted", createdAt });

    const result = await setAdminRole({ uid: target.uid });

    expect(result.data).toEqual({ uid: target.uid, role: "admin" });
    expect(await getClaims(target.uid)).toEqual({ role: "admin" });
    expect((await userRef.get()).data()).toEqual({ role: "admin", createdAt });
    const entries = await auditEntries();
    expect(entries).toHaveLength(1);
    expect(entries[0]).toEqual({
      action: "setAdminRole",
      actorUid,
      targetUid: target.uid,
      at: expect.any(Timestamp),
    });
  });

  it("creates the users doc when the target has none", async () => {
    await signInAs(c, "admin", "admin");
    const target = await createAccount("target");

    await setAdminRole({ uid: target.uid });

    expect(await getClaims(target.uid)).toEqual({ role: "admin" });
    const doc = await adminDb().collection("users").doc(target.uid).get();
    expect(Object.keys(doc.data() ?? {}).sort()).toEqual(["createdAt", "role"]);
    expect(doc.data()?.role).toBe("admin");
  });

  it("rejects an admin without a second factor when MFA is required (no config doc)", async () => {
    await setAdminMfaRequired(null);
    await signInAs(c, "admin", "admin");
    const target = await createAccount("target", "trusted");

    await expectCallableError(setAdminRole({ uid: target.uid }), "permission-denied");

    expect(await getClaims(target.uid)).toEqual({ role: "trusted" });
    expect(await auditEntries()).toEqual([]);
  });
});
