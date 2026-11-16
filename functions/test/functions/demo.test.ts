/**
 * Sprint-review demo tests (backlog 3.5 and 35.6), end to end against the emulators.
 *
 * Each test follows the manual demo in docs/demo/3.5.md and docs/demo/35.6.md: a survivor
 * calls the real callables, then the trusted contact, an admin and a stranger read the
 * results with the CLIENT SDK, so the deployed Security Rules decide what each one sees.
 * Accounts use fake example.test addresses only.
 */
import { deleteApp, FirebaseApp, initializeApp } from "firebase/app";
import { Auth, connectAuthEmulator, getAuth, signInWithEmailAndPassword } from "firebase/auth";
import {
  collection,
  connectFirestoreEmulator,
  doc,
  Firestore,
  getDoc,
  getDocs,
  getFirestore,
  query,
  Timestamp,
  where,
} from "firebase/firestore";
import { connectFunctionsEmulator, Functions, getFunctions, httpsCallable } from "firebase/functions";
import {
  adminDb,
  callWithSecondFactor,
  clearEmulators,
  Client,
  createAccount,
  PROJECT_ID,
  REGION,
  setAdminMfaRequired,
  TEST_PASSWORD,
} from "../support/emulator";

const AUTH_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST ?? "127.0.0.1:9099";
const FIRESTORE_HOST = process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080";
const FUNCTIONS_PORT = Number(process.env.FUNCTIONS_PORT ?? 15001);

// The two demo points from the manual steps (Edmonton downtown, then near the university).
const FIRST_FIX = { latitude: 53.5461, longitude: -113.4938, accuracyMeters: 10 };
const SECOND_FIX = { latitude: 53.5232, longitude: -113.5263, accuracyMeters: 8 };

/** One person in the demo: their own app instance with Auth, Functions and Firestore. */
interface Person extends Client {
  uid: string;
  db: Firestore;
}

let appCounter = 0;
const people: FirebaseApp[] = [];

async function person(label: string, role: string): Promise<Person> {
  appCounter += 1;
  const app = initializeApp({ projectId: PROJECT_ID, apiKey: "fake-api-key" }, `demo-${label}-${appCounter}`);
  people.push(app);
  const auth: Auth = getAuth(app);
  connectAuthEmulator(auth, `http://${AUTH_HOST}`, { disableWarnings: true });
  const functions: Functions = getFunctions(app, REGION);
  connectFunctionsEmulator(functions, "127.0.0.1", FUNCTIONS_PORT);
  const db = getFirestore(app);
  const [host, port] = FIRESTORE_HOST.split(":");
  connectFirestoreEmulator(db, host, Number(port));

  const { uid, email } = await createAccount(`demo-${label}`, role);
  await signInWithEmailAndPassword(auth, email, TEST_PASSWORD);
  return { app, auth, functions, db, uid };
}

const call = (p: Person, name: string, data?: unknown) => httpsCallable(p.functions, name)(data);

/** Same document the trusted contact's app writes when an invite code is accepted. */
async function pair(survivorUid: string, trustedUid: string): Promise<void> {
  await adminDb().collection("pairings").doc(`demo-${survivorUid}-${trustedUid}`).set({
    survivorUid,
    trustedUid,
    status: "accepted",
  });
}

async function read(p: Person, path: string) {
  const snapshot = await getDoc(doc(p.db, path));
  return snapshot.data();
}

async function expectDenied(p: Person, path: string): Promise<void> {
  await expect(getDoc(doc(p.db, path))).rejects.toMatchObject({ code: "permission-denied" });
}

const pause = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

beforeEach(async () => {
  await clearEmulators();
  // What `npm run seed-demo` sets on the emulators: the demo admin has no second factor.
  await setAdminMfaRequired(false);
});

afterEach(async () => {
  await Promise.all(people.splice(0).map((app) => deleteApp(app)));
});

describe("3.5 demo: the survivor's location on the trusted and admin views at different times", () => {
  it("shows the newer fix with a later updatedAt to the trusted contact and the admin, never to a stranger", async () => {
    const survivor = await person("survivor", "survivor");
    const trusted = await person("trusted", "trusted");
    const admin = await person("admin", "admin");
    const stranger = await person("stranger", "trusted");
    await pair(survivor.uid, trusted.uid);
    const path = `liveLocations/${survivor.uid}`;

    // Time T1: "Update my location" at the first point.
    expect((await call(survivor, "updateLiveLocation", FIRST_FIX)).data).toEqual({ viewerCount: 1, adminsCanView: true });
    const atT1 = await read(trusted, path);
    expect(atT1).toMatchObject({ ...FIRST_FIX, viewers: [trusted.uid] });
    expect(await read(admin, path)).toMatchObject(FIRST_FIX);
    const t1 = (atT1?.updatedAt as Timestamp).toMillis();

    await pause(50);

    // Time T2: the survivor has moved and taps "Update my location" again.
    await call(survivor, "updateLiveLocation", SECOND_FIX);
    for (const viewer of [trusted, admin, survivor]) {
      const atT2 = await read(viewer, path);
      expect(atT2).toMatchObject({ ...SECOND_FIX, viewers: [trusted.uid] });
      expect((atT2?.updatedAt as Timestamp).toMillis()).toBeGreaterThan(t1);
    }

    // The admin's user row "Last seen" moves too, and the survivor stays safe.
    const status = await read(admin, `userStatus/${survivor.uid}`);
    expect(status).toMatchObject({ status: "safe" });
    expect((status?.lastSeenAt as Timestamp).toMillis()).toBeGreaterThan(t1);

    // Someone who is not paired with the survivor sees nothing.
    await expectDenied(stranger, path);
    await expectDenied(stranger, `userStatus/${survivor.uid}`);
    // The trusted contact sees the location, but not the admin-only status.
    await expectDenied(trusted, `userStatus/${survivor.uid}`);
  });

  it("lets the admin read the location only with a second factor once MFA is required", async () => {
    const survivor = await person("survivor", "survivor");
    const admin = await person("admin", "admin");
    await call(survivor, "updateLiveLocation", FIRST_FIX);

    await setAdminMfaRequired(null);

    // A password-only admin session is not an admin for the rules.
    await expectDenied(admin, `liveLocations/${survivor.uid}`);
  });
});

describe("35.6 demo: a distress alert turns the user 'In danger' on the admin dashboard", () => {
  it("marks the survivor in_danger with an active alert, then safe again when the admin resolves it", async () => {
    const survivor = await person("survivor", "survivor");
    const trusted = await person("trusted", "trusted");
    const admin = await person("admin", "admin");
    const stranger = await person("stranger", "survivor");
    await pair(survivor.uid, trusted.uid);

    // Before the alert: the survivor has shared a location and is safe.
    await call(survivor, "updateLiveLocation", FIRST_FIX);
    expect(await read(admin, `userStatus/${survivor.uid}`)).toMatchObject({ status: "safe" });

    // "Send emergency alert" > "Send alert" (the app sends its last saved location).
    const sent = await call(survivor, "sendDistressAlert", { clientAlertId: "demo-alert-0001", ...SECOND_FIX });
    const { alertId } = sent.data as { alertId: string };

    // Users tab: the chip reads "In danger".
    const status = await read(admin, `userStatus/${survivor.uid}`);
    expect(status).toMatchObject({ status: "in_danger", activeAlertId: alertId });

    // Active alerts tab: the same query the dashboard listens to.
    const active = await getDocs(query(collection(admin.db, "alerts"), where("status", "==", "active")));
    expect(active.docs.map((d) => d.id)).toEqual([alertId]);
    expect(active.docs[0].data()).toMatchObject({
      survivorUid: survivor.uid,
      status: "active",
      recipientUids: [trusted.uid],
      ...SECOND_FIX,
    });

    // The alert's fix also becomes the live location shown on the user detail.
    expect(await read(admin, `liveLocations/${survivor.uid}`)).toMatchObject(SECOND_FIX);
    // The trusted recipient can read the alert; a stranger cannot read the alert or the status.
    expect(await read(trusted, `alerts/${alertId}`)).toMatchObject({ status: "active" });
    await expectDenied(stranger, `alerts/${alertId}`);
    await expectDenied(stranger, `userStatus/${survivor.uid}`);

    // "Resolve" on the dashboard: status back to "Safe" and the alert leaves the active list.
    expect((await call(admin, "resolveAlert", { alertId })).data).toEqual({ alertId, status: "resolved" });
    expect(await read(admin, `userStatus/${survivor.uid}`)).toMatchObject({ status: "safe", activeAlertId: null });
    expect(await read(admin, `alerts/${alertId}`)).toMatchObject({ status: "resolved", resolvedBy: admin.uid });
    const stillActive = await getDocs(query(collection(admin.db, "alerts"), where("status", "==", "active")));
    expect(stillActive.empty).toBe(true);
  });

  it("lets an admin with a second factor resolve the alert when MFA is required", async () => {
    const survivor = await person("survivor", "survivor");
    const admin = await person("admin", "admin");
    const sent = await call(survivor, "sendDistressAlert", { clientAlertId: "demo-alert-0002" });
    const { alertId } = sent.data as { alertId: string };

    await setAdminMfaRequired(null);

    await expect(call(admin, "resolveAlert", { alertId })).rejects.toMatchObject({ code: "functions/permission-denied" });
    await expect(callWithSecondFactor(admin, "resolveAlert", { alertId })).resolves.toEqual({ alertId, status: "resolved" });
    expect((await adminDb().doc(`userStatus/${survivor.uid}`).get()).data()).toMatchObject({ status: "safe" });
  });
});
