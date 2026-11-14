import { deleteApp } from "firebase/app";
import { signInWithEmailAndPassword, signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import { ESCALATION_STEP_MS, escalateDueAlerts } from "../../src/escalationPlan";
import {
  adminDb, clearEmulators, Client, client, createAccount, expectCallableError, signInAs, TEST_PASSWORD,
} from "../support/emulator";

/** Escalation to the next contact (45.2) and the acknowledgement it waits for (44.1). */
let c: Client;
const call = (name: string, data?: unknown) => httpsCallable(c.functions, name)(data);
const setEscalationOrder = (order: unknown) => call("setEscalationOrder", { order });
const sendDistressAlert = (clientAlertId: string) => call("sendDistressAlert", { clientAlertId });
const acknowledgeAlert = (alertId: string) => call("acknowledgeAlert", { alertId });
const cancelAlert = (alertId: string) => call("cancelAlert", { alertId });

const doc = async (path: string) => (await adminDb().doc(path).get()).data();
const inbox = async (uid: string) => (await adminDb().collection(`users/${uid}/inbox`).get()).docs.map((d) => ({ id: d.id, ...d.data() }));
const recipientsOf = async (alertId: string) => (await doc(`alerts/${alertId}`))?.recipientUids as string[];

/** Records each escalation the way the scheduled function would notify it. */
let notified: Array<[string, string]>;
const escalate = (atMs: number) => escalateDueAlerts(atMs, async (uid, alertId) => {
  notified.push([uid, alertId]);
});

async function pair(survivorUid: string, trustedUid: string, status = "accepted"): Promise<void> {
  await adminDb().doc(`pairings/${survivorUid}:${trustedUid}`).set({ survivorUid, trustedUid, status });
}

/** Emails of the trusted accounts made by [setUp], by uid, so a test can sign in as one. */
let emails: Map<string, string>;

/** A survivor paired with three trusted accounts (created, so they can sign in), plus one pending. */
async function setUp(): Promise<{ survivor: string; first: string; second: string; third: string }> {
  const accounts = [];
  for (const label of ["trusted-first", "trusted-second", "trusted-third"]) accounts.push(await createAccount(label, "trusted"));
  emails = new Map(accounts.map((account) => [account.uid, account.email]));
  const [first, second, third] = accounts.map((account) => account.uid);
  const survivor = await signInAs(c, "survivor", "survivor");
  for (const trusted of [first, second, third]) await pair(survivor, trusted);
  await pair(survivor, "trusted-pending", "pending");
  return { survivor, first, second, third };
}

async function raise(clientAlertId: string): Promise<string> {
  return ((await sendDistressAlert(clientAlertId)).data as { alertId: string }).alertId;
}

/** Signs in as a trusted account from [setUp], or as a new unpaired one for any other label. */
async function signInAsTrusted(uid: string): Promise<void> {
  await signOut(c.auth);
  const email = emails.get(uid);
  if (email === undefined) await signInAs(c, uid, "trusted");
  else await signInWithEmailAndPassword(c.auth, email, TEST_PASSWORD);
}

beforeAll(() => {
  c = client();
});

beforeEach(async () => {
  notified = [];
  await signOut(c.auth);
  await clearEmulators();
});

afterAll(async () => {
  await deleteApp(c.app);
});

describe("setEscalationOrder", () => {
  it("rejects a caller who is not signed in or not a survivor", async () => {
    await expectCallableError(setEscalationOrder([]), "unauthenticated");
    await signInAs(c, "trusted", "trusted");
    await expectCallableError(setEscalationOrder([]), "permission-denied");
  });

  it.each([
    ["no list", undefined],
    ["a non-string entry", ["trusted-a", 7]],
    ["an id with a slash", ["a/b"]],
    ["too many entries", Array.from({ length: 51 }, (_, i) => `trusted-${i}`)],
  ])("rejects %s", async (_label, order) => {
    await signInAs(c, "survivor", "survivor");
    await expectCallableError(setEscalationOrder(order), "invalid-argument");
  });

  it("saves the ranking without duplicates or the survivor themself, readable by no client", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    const result = await setEscalationOrder(["trusted-b", "trusted-a", "trusted-b", uid]);

    expect(result.data).toEqual({ saved: 2 });
    expect(await doc(`escalationOrders/${uid}`)).toEqual({ order: ["trusted-b", "trusted-a"], updatedAt: expect.any(Timestamp) });
  });
});

describe("a new alert with a saved ranking (45.2)", () => {
  it("goes to the first contact only and queues the rest, unranked contacts last", async () => {
    const { first, second, third } = await setUp();
    await setEscalationOrder([second, first, "never-paired"]);

    const alertId = await raise("client-alert-e1");

    expect(await recipientsOf(alertId)).toEqual([second]);
    expect(await inbox(second)).toHaveLength(1);
    expect(await inbox(first)).toEqual([]);
    expect(await inbox(third)).toEqual([]);
    const state = await doc(`alertEscalations/${alertId}`);
    expect(state?.queue).toEqual([first, third]);
    const dueIn = (state?.nextEscalationAt as Timestamp).toMillis() - Date.now();
    expect(dueIn).toBeGreaterThan(ESCALATION_STEP_MS - 60_000);
    expect(dueIn).toBeLessThanOrEqual(ESCALATION_STEP_MS);
  });

  it("goes to everyone at once without a ranking, or when nobody ranked is still paired", async () => {
    const { first, second, third } = await setUp();

    const unranked = await raise("client-alert-e2");
    await setEscalationOrder(["never-paired"]);
    const stale = await raise("client-alert-e3");

    for (const alertId of [unranked, stale]) {
      expect(await recipientsOf(alertId)).toEqual([first, second, third].sort());
      expect(await doc(`alertEscalations/${alertId}`)).toBeUndefined();
    }
  });

  it("needs no queue when the ranking has a single paired contact", async () => {
    const survivor = await signInAs(c, "survivor", "survivor");
    await pair(survivor, "trusted-only");
    await setEscalationOrder(["trusted-only"]);

    const alertId = await raise("client-alert-e4");

    expect(await recipientsOf(alertId)).toEqual(["trusted-only"]);
    expect(await doc(`alertEscalations/${alertId}`)).toBeUndefined();
  });

  it("also applies to the simulated satellite channel (47.2)", async () => {
    const { first, second } = await setUp();
    await setEscalationOrder([second, first]);

    await call("relaySatelliteSos", { clientAlertId: "client-alert-e5", lat: 53.5461, lng: -113.4938, msg: "SOS" });
    const alerts = (await adminDb().collection("alerts").get()).docs;

    expect(alerts).toHaveLength(1);
    expect(alerts[0].get("recipientUids")).toEqual([second]);
  });
});

describe("escalateDueAlerts", () => {
  it("adds the next contact only once the wait is over, then the next, then stops", async () => {
    const { first, second, third } = await setUp();
    await setEscalationOrder([first, second, third]);
    const alertId = await raise("client-alert-e6");
    const startedAt = Date.now();

    expect(await escalate(startedAt + ESCALATION_STEP_MS - 61_000)).toBe(0);
    expect(await recipientsOf(alertId)).toEqual([first]);

    expect(await escalate(startedAt + ESCALATION_STEP_MS + 1_000)).toBe(1);
    expect(await recipientsOf(alertId)).toEqual([first, second]);
    // Running again straight away does nothing: the next step is a full wait later.
    expect(await escalate(startedAt + ESCALATION_STEP_MS + 2_000)).toBe(0);

    expect(await escalate(startedAt + 2 * ESCALATION_STEP_MS + 2_000)).toBe(1);
    expect(await recipientsOf(alertId)).toEqual([first, second, third]);
    expect(await doc(`alertEscalations/${alertId}`)).toBeUndefined();
    expect(await escalate(startedAt + 10 * ESCALATION_STEP_MS)).toBe(0);

    expect(notified).toEqual([[second, alertId], [third, alertId]]);
  });

  it("skips a contact who was unpaired after the alert started", async () => {
    const { survivor, first, second, third } = await setUp();
    await setEscalationOrder([first, second, third]);
    const alertId = await raise("client-alert-e7");
    await pair(survivor, second, "revoked");

    await escalate(Date.now() + ESCALATION_STEP_MS + 1_000);

    expect(await recipientsOf(alertId)).toEqual([first, third]);
  });

  it.each(["cancelled", "resolved"])("stops for an alert that was %s", async (status) => {
    const { first, second } = await setUp();
    await setEscalationOrder([first, second]);
    const alertId = await raise("client-alert-e8");
    await adminDb().doc(`alerts/${alertId}`).update({ status });

    expect(await escalate(Date.now() + ESCALATION_STEP_MS + 1_000)).toBe(0);

    expect(await recipientsOf(alertId)).toEqual([first]);
    expect(await doc(`alertEscalations/${alertId}`)).toBeUndefined();
  });

  it("stops when the survivor cancels the alert as a false alarm (15.2)", async () => {
    const { first, second } = await setUp();
    await setEscalationOrder([first, second]);
    const alertId = await raise("client-alert-e9");
    await cancelAlert(alertId);

    expect(await escalate(Date.now() + ESCALATION_STEP_MS + 1_000)).toBe(0);
    expect(await inbox(second)).toEqual([]);
  });
});

describe("acknowledgeAlert (44.1) stops escalation and tells the survivor (45.2)", () => {
  it("records the contact, keeps the alert active, stops escalation and tells the survivor", async () => {
    const { survivor, first, second } = await setUp();
    await setEscalationOrder([first, second]);
    const alertId = await raise("client-alert-a1");
    await signInAsTrusted(first);

    const result = await acknowledgeAlert(alertId);

    expect(result.data).toEqual({ alertId, acknowledged: true });
    const alert = await doc(`alerts/${alertId}`);
    expect(alert?.status).toBe("active");
    expect(Object.keys(alert?.acknowledgements)).toEqual([first]);
    expect(alert?.acknowledgements[first]).toBeInstanceOf(Timestamp);
    expect(await doc(`alertEscalations/${alertId}`)).toBeUndefined();
    expect(await escalate(Date.now() + ESCALATION_STEP_MS + 1_000)).toBe(0);
    expect(await inbox(survivor)).toEqual([{
      id: `alert_${alertId}_ack_${first}`,
      type: "alert_acknowledged",
      alertId,
      conversationId: `${survivor}:${first}`,
      createdAt: expect.any(Timestamp),
      read: false,
    }]);
  });

  it("is idempotent: a second acknowledgement keeps the first time and tells the survivor once", async () => {
    const { survivor, first } = await setUp();
    const alertId = await raise("client-alert-a2");
    await signInAsTrusted(first);
    await acknowledgeAlert(alertId);
    const firstTime = (await doc(`alerts/${alertId}`))?.acknowledgements;

    await acknowledgeAlert(alertId);

    expect((await doc(`alerts/${alertId}`))?.acknowledgements).toEqual(firstTime);
    expect(await inbox(survivor)).toHaveLength(1);
  });

  it("lets a contact acknowledge once the alert has escalated to them", async () => {
    const { first, second } = await setUp();
    await setEscalationOrder([first, second]);
    const alertId = await raise("client-alert-a3");
    await signInAsTrusted(second);

    await expectCallableError(acknowledgeAlert(alertId), "permission-denied");
    await escalate(Date.now() + ESCALATION_STEP_MS + 1_000);
    await acknowledgeAlert(alertId);

    expect(Object.keys((await doc(`alerts/${alertId}`))?.acknowledgements)).toEqual([second]);
  });

  it("refuses a closed alert, another survivor's alert, a survivor caller and bad input", async () => {
    const { first } = await setUp();
    const alertId = await raise("client-alert-a4");
    await expectCallableError(acknowledgeAlert(alertId), "permission-denied");
    await cancelAlert(alertId);
    await signInAsTrusted(first);

    await expectCallableError(acknowledgeAlert(alertId), "failed-precondition");
    await expectCallableError(acknowledgeAlert("does-not-exist"), "permission-denied");
    await expectCallableError(acknowledgeAlert("a/b"), "invalid-argument");
    await signInAsTrusted("trusted-stranger");
    await expectCallableError(acknowledgeAlert(alertId), "permission-denied");
  });
});
