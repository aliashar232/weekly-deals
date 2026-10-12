import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import { adminDb, clearEmulators, Client, client, expectCallableError, signInAs } from "../support/emulator";

let c: Client;
const lastSeenSharing = (data?: unknown) => httpsCallable(c.functions, "lastSeenSharing")(data);
const recordLastSeen = () => httpsCallable(c.functions, "recordLastSeen")({});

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

describe("lastSeenSharing", () => {
  it("is off by default and stores nothing when only read", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    expect((await lastSeenSharing()).data).toEqual({ enabled: false });
    expect((await lastSeenSharing(null)).data).toEqual({ enabled: false });
    expect((await lastSeenSharing({})).data).toEqual({ enabled: false });

    expect((await adminDb().collection("presence").doc(uid).get()).exists).toBe(false);
  });

  it("turns sharing on and off", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    expect((await lastSeenSharing({ enabled: true })).data).toEqual({ enabled: true });
    expect((await lastSeenSharing()).data).toEqual({ enabled: true });
    expect((await adminDb().collection("presence").doc(uid).get()).data()).toEqual({ shareLastSeen: true });

    expect((await lastSeenSharing({ enabled: false })).data).toEqual({ enabled: false });
    expect((await lastSeenSharing()).data).toEqual({ enabled: false });
  });

  it("deletes the stored last-seen time when sharing is turned off", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await lastSeenSharing({ enabled: true });
    await recordLastSeen();
    const presence = adminDb().collection("presence").doc(uid);
    expect((await presence.get()).get("lastSeenAt")).toBeInstanceOf(Timestamp);

    await lastSeenSharing({ enabled: false });

    expect((await presence.get()).data()).toEqual({ shareLastSeen: false });
  });

  it("keeps the recorded time when sharing is turned on again", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await lastSeenSharing({ enabled: true });
    await recordLastSeen();

    await lastSeenSharing({ enabled: true });

    expect((await adminDb().collection("presence").doc(uid).get()).get("lastSeenAt")).toBeInstanceOf(Timestamp);
  });

  it("rejects a value that is not true or false", async () => {
    await signInAs(c, "survivor", "survivor");

    await expectCallableError(lastSeenSharing({ enabled: "yes" }), "invalid-argument");
  });

  it.each(["trusted", "admin"])("rejects a %s caller", async (role) => {
    await signInAs(c, role, role);

    await expectCallableError(lastSeenSharing({ enabled: true }), "permission-denied");
    await expectCallableError(recordLastSeen(), "permission-denied");
  });

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(lastSeenSharing(), "unauthenticated");
    await expectCallableError(recordLastSeen(), "unauthenticated");
  });
});

describe("recordLastSeen", () => {
  it("records nothing while sharing has never been turned on", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    expect((await recordLastSeen()).data).toEqual({ recorded: false });

    expect((await adminDb().collection("presence").doc(uid).get()).exists).toBe(false);
  });

  it("records nothing while sharing is off", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await lastSeenSharing({ enabled: false });

    expect((await recordLastSeen()).data).toEqual({ recorded: false });

    expect((await adminDb().collection("presence").doc(uid).get()).data()).toEqual({ shareLastSeen: false });
  });

  it("records the server time while sharing is on", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await lastSeenSharing({ enabled: true });
    const before = Date.now() - 60_000;

    expect((await recordLastSeen()).data).toEqual({ recorded: true });

    const lastSeenAt = (await adminDb().collection("presence").doc(uid).get()).get("lastSeenAt") as Timestamp;
    expect(lastSeenAt).toBeInstanceOf(Timestamp);
    expect(lastSeenAt.toMillis()).toBeGreaterThan(before);
  });
});
