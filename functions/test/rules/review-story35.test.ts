import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  RulesTestEnvironment,
} from "@firebase/rules-unit-testing";
import { PROJECT_ID } from "../support/emulator";

/**
 * Reviewer attack tests for Story 35 (admin dashboard). Each case tries to get at admin-only
 * data, or to switch the admin second factor off, from a client.
 */
const RULES_FILE = "../../../firebase/firestore.rules";

let testEnv: RulesTestEnvironment;

const SURV = "surv-uid";
const SURV2 = "surv2-uid";
const TRUSTED = "trusted-uid";
const ADMIN = "admin-uid";

const SECOND_FACTOR = { sign_in_provider: "password", sign_in_second_factor: "totp" } as const;
const PASSWORD_ONLY = { sign_in_provider: "password" } as const;

const ctx = (uid: string, claims: Record<string, unknown>) =>
  testEnv.authenticatedContext(uid, claims as never).firestore();
const asSurvivor = (uid = SURV) => ctx(uid, { role: "survivor" });
const asTrusted = () => ctx(TRUSTED, { role: "trusted" });
const asMfaAdmin = () => ctx(ADMIN, { role: "admin", firebase: SECOND_FACTOR });
const asPasswordAdmin = () => ctx(ADMIN, { role: "admin", firebase: PASSWORD_ONLY });

async function seed(config?: Record<string, unknown>): Promise<void> {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    if (config) await db.doc("config/adminSecurity").set(config);
    await db.doc(`users/${SURV}`).set({ role: "survivor" });
    await db.doc(`users/${SURV2}`).set({ role: "survivor" });
    await db.doc(`users/${TRUSTED}`).set({ role: "trusted" });
    await db.doc(`users/${ADMIN}`).set({ role: "admin" });
    await db.doc(`userStatus/${SURV}`).set({ status: "in_danger", activeAlertId: "a1", assignedStaffUid: ADMIN });
    await db.doc(`userStatus/${SURV2}`).set({ status: "safe" });
    await db.doc(`staffProfiles/${ADMIN}`).set({ displayName: "Staff", phone: "+1 555 0100", email: "s@example.test" });
    await db.doc("alerts/a1").set({ survivorUid: SURV, recipientUids: [TRUSTED], status: "active", latitude: 1, longitude: 2 });
    await db.doc("alerts/a2").set({ survivorUid: SURV2, recipientUids: [], status: "active" });
    await db.doc(`liveLocations/${SURV}`).set({ latitude: 1, longitude: 2, accuracyMeters: 5, viewers: [TRUSTED], adminsCanView: true });
    await db.doc("auditLog/e1").set({ action: "setRole", actorUid: ADMIN, targetUid: SURV });
  });
}

beforeAll(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(__dirname, RULES_FILE), "utf8") },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

afterAll(async () => {
  await testEnv.cleanup();
});

describe("review 35: non-admins cannot run dashboard queries", () => {
  beforeEach(() => seed());

  it("survivor cannot list the userStatus collection", async () => {
    await assertFails(asSurvivor().collection("userStatus").get());
    await assertFails(asSurvivor().collection("userStatus").where("status", "==", "in_danger").get());
  });

  it("survivor cannot read another survivor's status", async () => {
    await assertFails(asSurvivor(SURV2).doc(`userStatus/${SURV}`).get());
  });

  it("survivor and trusted cannot list survivors from users", async () => {
    await assertFails(asSurvivor().collection("users").where("role", "==", "survivor").get());
    await assertFails(asTrusted().collection("users").where("role", "==", "survivor").get());
  });

  it("trusted cannot read staffProfiles (doc or list) nor the survivor's status", async () => {
    await assertFails(asTrusted().doc(`staffProfiles/${ADMIN}`).get());
    await assertFails(asTrusted().collection("staffProfiles").get());
    await assertFails(asTrusted().doc(`userStatus/${SURV}`).get());
  });

  it("survivor cannot read staffProfiles even of their assigned staff", async () => {
    await assertFails(asSurvivor().doc(`staffProfiles/${ADMIN}`).get());
  });

  it("trusted cannot run the admin active-alerts query (only their own recipient query)", async () => {
    await assertFails(asTrusted().collection("alerts").where("status", "==", "active").get());
    await assertSucceeds(asTrusted().collection("alerts").where("recipientUids", "array-contains", TRUSTED).get());
  });

  it("survivor cannot read another survivor's alert or live location", async () => {
    await assertFails(asSurvivor(SURV2).doc("alerts/a1").get());
    await assertFails(asSurvivor(SURV2).doc(`liveLocations/${SURV}`).get());
  });
});

describe("review 35: admin without second factor, config missing", () => {
  beforeEach(() => seed());

  it("is denied every admin read", async () => {
    const db = asPasswordAdmin();
    await assertFails(db.collection("alerts").where("status", "==", "active").get());
    await assertFails(db.doc("alerts/a2").get());
    await assertFails(db.collection("staffProfiles").get());
    await assertFails(db.doc(`staffProfiles/${ADMIN}`).get());
    await assertFails(db.collection("userStatus").get());
    await assertFails(db.collection("users").where("role", "==", "survivor").get());
    await assertFails(db.doc(`liveLocations/${SURV}`).get());
    await assertFails(db.doc("auditLog/e1").get());
  });

  it("the same admin with a second factor is allowed (control)", async () => {
    const db = asMfaAdmin();
    await assertSucceeds(db.collection("alerts").where("status", "==", "active").get());
    await assertSucceeds(db.collection("staffProfiles").get());
    await assertSucceeds(db.collection("userStatus").get());
    await assertSucceeds(db.collection("users").where("role", "==", "survivor").get());
    await assertSucceeds(db.doc(`liveLocations/${SURV}`).get());
  });
});

describe("review 35: config/adminSecurity values that are not exactly false keep MFA on", () => {
  const values: Array<[string, Record<string, unknown>]> = [
    ["string 'false'", { mfaRequired: "false" }],
    ["number 0", { mfaRequired: 0 }],
    ["null", { mfaRequired: null }],
    ["empty doc", {}],
    ["true", { mfaRequired: true }],
    ["wrong field name", { mfaRequire: false }],
  ];
  for (const [name, config] of values) {
    it(`denies a password-only admin when mfaRequired is ${name}`, async () => {
      await seed(config);
      await assertFails(asPasswordAdmin().collection("staffProfiles").get());
      await assertFails(asPasswordAdmin().doc("alerts/a1").get());
    });
  }
});

describe("review 35: no client can write config", () => {
  beforeEach(() => seed({ mfaRequired: true }));

  const writers: Array<[string, () => ReturnType<typeof asSurvivor>]> = [
    ["survivor", () => asSurvivor()],
    ["trusted", () => asTrusted()],
    ["password-only admin", () => asPasswordAdmin()],
    ["admin with second factor", () => asMfaAdmin()],
    ["signed-out", () => testEnv.unauthenticatedContext().firestore()],
  ];
  for (const [name, db] of writers) {
    it(`${name} cannot set, update, create or delete config docs`, async () => {
      await assertFails(db().doc("config/adminSecurity").set({ mfaRequired: false }));
      await assertFails(db().doc("config/adminSecurity").update({ mfaRequired: false }));
      await assertFails(db().doc("config/adminSecurity").delete());
      await assertFails(db().doc("config/other").set({ mfaRequired: false }));
    });
  }

  it("deleting config is impossible, so MFA stays required for the password-only admin", async () => {
    await assertFails(asMfaAdmin().doc("config/adminSecurity").delete());
    await assertFails(asPasswordAdmin().collection("userStatus").get());
  });
});

describe("review 35: token spoofing variations", () => {
  beforeEach(() => seed());

  const spoofs: Array<[string, Record<string, unknown>]> = [
    ["role 'Admin' (case)", { role: "Admin", firebase: SECOND_FACTOR }],
    ["role 'admin ' (trailing space)", { role: "admin ", firebase: SECOND_FACTOR }],
    ["role as list", { role: ["admin"], firebase: SECOND_FACTOR }],
    ["admin: true flag without role", { admin: true, firebase: SECOND_FACTOR }],
    ["roles map", { roles: { admin: true }, firebase: SECOND_FACTOR }],
    ["top-level sign_in_second_factor claim", { role: "admin", sign_in_second_factor: "totp", firebase: PASSWORD_ONLY }],
    ["second factor explicitly null", { role: "admin", firebase: { sign_in_provider: "password", sign_in_second_factor: null } }],
    ["survivor with second factor", { role: "survivor", firebase: SECOND_FACTOR }],
  ];
  for (const [name, claims] of spoofs) {
    it(`denies ${name}`, async () => {
      const db = ctx("spoof-uid", claims);
      await assertFails(db.collection("userStatus").get());
      await assertFails(db.collection("staffProfiles").get());
      await assertFails(db.collection("alerts").where("status", "==", "active").get());
    });
  }
});

describe("review 35: even a real admin cannot write dashboard data directly", () => {
  beforeEach(() => seed());

  it("admin with MFA cannot flip a status, resolve an alert or edit a staff profile client-side", async () => {
    const db = asMfaAdmin();
    await assertFails(db.doc(`userStatus/${SURV}`).update({ status: "safe" }));
    await assertFails(db.doc("alerts/a1").update({ status: "resolved" }));
    await assertFails(db.doc(`staffProfiles/${ADMIN}`).set({ displayName: "x" }));
    await assertFails(db.doc(`users/${SURV}`).set({ role: "admin" }));
  });

  it("survivor cannot mark themselves safe or forge an alert", async () => {
    const db = asSurvivor();
    await assertFails(db.doc(`userStatus/${SURV}`).update({ status: "safe" }));
    await assertFails(db.doc(`userStatus/${SURV}`).set({ status: "safe" }));
    await assertFails(db.doc("alerts/forged").set({ survivorUid: SURV, recipientUids: [], status: "active" }));
  });
});

describe("#62: recent-alerts query behind the admin case priority", () => {
  beforeEach(() => seed());
  const since = () => new Date(Date.now() - 7 * 24 * 60 * 60 * 1000);

  it("an admin with a second factor can list alerts of any status from the last seven days", async () => {
    await assertSucceeds(asMfaAdmin().collection("alerts").where("createdAt", ">=", since()).get());
  });

  it("no one else can run it", async () => {
    await assertFails(asPasswordAdmin().collection("alerts").where("createdAt", ">=", since()).get());
    await assertFails(asTrusted().collection("alerts").where("createdAt", ">=", since()).get());
    await assertFails(asSurvivor().collection("alerts").where("createdAt", ">=", since()).get());
  });
});
