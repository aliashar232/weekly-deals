import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { FieldValue } from "firebase-admin/firestore";
import { adminDb, clearEmulators, Client, client, expectCallableError, signInAs } from "../support/emulator";

/**
 * Accounts created in the app store their role only in users/{uid} (FirebaseAuthRepository.signUp)
 * and never get a role claim. Survivor and trusted callables must accept that stored role, and a
 * stored role must win over a stale claim.
 */
let c: Client;
const call = (name: string, data?: unknown) => httpsCallable(c.functions, name)(data);

/** Signs in as an account with no role claim whose users doc says [role], as the app's sign-up does. */
async function signInAsAppAccount(label: string, role: string, claim?: string): Promise<string> {
  const uid = await signInAs(c, label, claim);
  await adminDb().doc(`users/${uid}`).set({ role, createdAt: FieldValue.serverTimestamp() });
  return uid;
}

const location = { latitude: 53.5461, longitude: -113.4938, accuracyMeters: 12 };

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

describe("roles stored only in users/{uid}", () => {
  it("lets an app-created survivor share location, last seen and support messages", async () => {
    await signInAsAppAccount("survivor", "survivor");

    expect((await call("updateLiveLocation", location)).data).toEqual({ viewerCount: 0, adminsCanView: true });
    expect((await call("stopLiveLocation")).data).toEqual({ stopped: true });
    expect((await call("lastSeenSharing", { enabled: true })).data).toEqual({ enabled: true });
    expect((await call("recordLastSeen", {})).data).toEqual({ recorded: true });
    expect((await call("listTrustedContactPairings")).data).toEqual({ pairings: [] });
    const support = await call("sendSupportMessage", {
      caseId: null, clientMessageId: "m-1", text: "Help", anonymous: true,
    });
    expect(support.data).toEqual(expect.objectContaining({ caseId: expect.any(String) }));
  });

  it("lets an app-created trusted account list its pairings but not act as a survivor", async () => {
    await signInAsAppAccount("trusted", "trusted");

    expect((await call("listTrustedContactPairings")).data).toEqual({ pairings: [] });
    await expectCallableError(call("updateLiveLocation", location), "permission-denied");
    await expectCallableError(call("lastSeenSharing"), "permission-denied");
  });

  it("uses the stored role over a stale claim", async () => {
    await signInAsAppAccount("downgraded", "trusted", "survivor");

    await expectCallableError(call("updateLiveLocation", location), "permission-denied");
    await expectCallableError(call("sendSupportMessage", {
      caseId: null, clientMessageId: "m-1", text: "Help", anonymous: true,
    }), "permission-denied");
  });

  it("still accepts a claim-only account and still refuses an account with no role at all", async () => {
    await signInAs(c, "claim-only", "survivor");
    expect((await call("updateLiveLocation", location)).data).toEqual({ viewerCount: 0, adminsCanView: true });

    await signOut(c.auth);
    await signInAs(c, "no-role");
    await expectCallableError(call("updateLiveLocation", location), "permission-denied");
    await expectCallableError(call("listTrustedContactPairings"), "permission-denied");
  });
});
