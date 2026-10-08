import { deleteApp } from "firebase/app";
import { createUserWithEmailAndPassword, signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import {
  adminDb,
  clearEmulators,
  Client,
  client,
  expectCallableError,
  fakeEmail,
  getClaims,
  signInAs,
  TEST_PASSWORD,
} from "../support/emulator";

let c: Client;
const completeSignUp = (data: unknown) => httpsCallable(c.functions, "completeSignUp")(data);

async function signUpNewUser(): Promise<string> {
  const credential = await createUserWithEmailAndPassword(c.auth, fakeEmail("new"), TEST_PASSWORD);
  return credential.user.uid;
}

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

describe("completeSignUp", () => {
  it.each(["survivor", "trusted"])("gives a new account the %s role", async (role) => {
    const uid = await signUpNewUser();

    const result = await completeSignUp({ role });

    expect(result.data).toEqual({ role });
    const claims = await getClaims(uid);
    expect(claims).toEqual({ role });
    const doc = await adminDb().collection("users").doc(uid).get();
    expect(doc.data()?.role).toBe(role);
    expect(doc.data()?.createdAt).toBeInstanceOf(Timestamp);
  });

  it("stores no email or other personal data in the users doc", async () => {
    const uid = await signUpNewUser();

    await completeSignUp({ role: "survivor" });

    const doc = await adminDb().collection("users").doc(uid).get();
    expect(Object.keys(doc.data() ?? {}).sort()).toEqual(["createdAt", "role"]);
  });

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(completeSignUp({ role: "survivor" }), "unauthenticated");
  });

  it.each([
    ["an unknown role", { role: "superuser" }],
    ["a role with different case", { role: "Survivor" }],
    ["a missing role", {}],
    ["a non-string role", { role: 1 }],
    ["no data", null],
  ])("rejects %s", async (_label, data) => {
    const uid = await signUpNewUser();

    await expectCallableError(completeSignUp(data), "invalid-argument");

    expect(await getClaims(uid)).toBeUndefined();
    expect((await adminDb().collection("users").doc(uid).get()).exists).toBe(false);
  });

  it("refuses to grant the admin role", async () => {
    const uid = await signUpNewUser();

    await expectCallableError(completeSignUp({ role: "admin" }), "invalid-argument");

    expect(await getClaims(uid)).toBeUndefined();
    expect((await adminDb().collection("users").doc(uid).get()).exists).toBe(false);
  });

  it("refuses a second call while the token is still stale", async () => {
    const uid = await signUpNewUser();
    await completeSignUp({ role: "survivor" });

    await expectCallableError(completeSignUp({ role: "trusted" }), "already-exists");

    expect(await getClaims(uid)).toEqual({ role: "survivor" });
  });

  it("refuses a second call after the token is refreshed", async () => {
    const uid = await signUpNewUser();
    await completeSignUp({ role: "trusted" });
    await c.auth.currentUser?.getIdToken(true);

    await expectCallableError(completeSignUp({ role: "survivor" }), "already-exists");

    expect(await getClaims(uid)).toEqual({ role: "trusted" });
    const doc = await adminDb().collection("users").doc(uid).get();
    expect(doc.data()?.role).toBe("trusted");
  });

  it("refuses an account that already has the admin role", async () => {
    const uid = await signInAs(c, "admin", "admin");

    await expectCallableError(completeSignUp({ role: "survivor" }), "already-exists");

    expect(await getClaims(uid)).toEqual({ role: "admin" });
  });
});
