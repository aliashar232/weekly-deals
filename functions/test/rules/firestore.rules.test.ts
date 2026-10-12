import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  RulesTestEnvironment,
} from "@firebase/rules-unit-testing";
import { serverTimestamp } from "firebase/firestore";
import { PROJECT_ID } from "../support/emulator";

/**
 * Tests for firebase/firestore.rules, including admin MFA, server-only liveLocations and the
 * dashboard collections (backlog 3.4, 35.1-35.5; audit SEC-3, SEC-5).
 */
const RULES_FILE = "../../../firebase/firestore.rules";

let testEnv: RulesTestEnvironment;

const ALICE = "alice-uid";
const BOB = "bob-uid";
const ADMIN = "admin-uid";
const CAROL = "carol-uid";

const asSurvivor = (uid: string) => testEnv.authenticatedContext(uid, { role: "survivor" }).firestore();
// Token claims after a password + TOTP sign-in (Identity Platform). A variable, not a literal,
// because the library's token type does not list sign_in_second_factor.
const SECOND_FACTOR = { sign_in_provider: "password", sign_in_second_factor: "totp" } as const;
// An admin who signed in with a second factor.
const asAdmin = () =>
  testEnv.authenticatedContext(ADMIN, { role: "admin", firebase: SECOND_FACTOR }).firestore();
// An admin with only a password sign-in: not an admin unless config/adminSecurity.mfaRequired is false.
const asAdminWithoutMfa = () =>
  testEnv.authenticatedContext(ADMIN, { role: "admin", firebase: { sign_in_provider: "password" } }).firestore();
const asSignedOut = () => testEnv.unauthenticatedContext().firestore();
const asTrusted = (uid: string) => testEnv.authenticatedContext(uid, { role: "trusted" }).firestore();

beforeAll(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(__dirname, RULES_FILE), "utf8") },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.doc(`users/${ALICE}`).set({ role: "survivor", createdAt: new Date(0) });
    await db.doc(`users/${BOB}`).set({ role: "trusted", createdAt: new Date(0) });
    await db.doc(`users/${ADMIN}`).set({ role: "admin", createdAt: new Date(0) });
    await db.doc("auditLog/entry-1").set({ action: "setAdminRole", actorUid: ADMIN, targetUid: BOB, at: new Date(0) });
    await db.doc("sharedDocs/doc-1").set({ ownerUid: ALICE, allowedUids: [BOB], category: "ID", createdAt: new Date(0) });
    await db.doc("conversations/conv-1").set({ members: [ALICE, BOB], kind: "TRUSTED", archived: false });
    await db.doc("conversations/conv-1/messages/msg-1").set({ senderUid: ALICE, body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", sentAt: new Date(0) });
    await db.doc(`liveLocations/${ALICE}`).set({
      latitude: 53.5,
      longitude: -113.5,
      accuracyMeters: 10,
      viewers: [BOB],
      updatedAt: new Date(0),
    });
    await db.doc(`userStatus/${ALICE}`).set({ status: "safe", lastSeenAt: new Date(0), updatedAt: new Date(0) });
    await db.doc(`staffProfiles/${ADMIN}`).set({ displayName: "Staff", title: "", phone: "", email: "", updatedAt: new Date(0) });
    await db.doc("alerts/alert-1").set({ survivorUid: ALICE, recipientUids: [BOB], at: new Date(0) });
  });
});

afterAll(async () => {
  await testEnv.cleanup();
});

describe("users/{uid}", () => {
  it("lets a user read their own doc", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc(`users/${ALICE}`).get());
  });

  it("stops a user reading another user's doc", async () => {
    await assertFails(asSurvivor(ALICE).doc(`users/${BOB}`).get());
  });

  it("stops a user listing the users collection", async () => {
    await assertFails(asSurvivor(ALICE).collection("users").get());
  });

  it("stops a signed-out caller reading any doc", async () => {
    await assertFails(asSignedOut().doc(`users/${ALICE}`).get());
  });

  it("lets an admin read any user doc and list them all", async () => {
    await assertSucceeds(asAdmin().doc(`users/${ALICE}`).get());
    await assertSucceeds(asAdmin().collection("users").get());
  });

  it("stops a user creating their own doc", async () => {
    const db = testEnv.authenticatedContext("new-uid").firestore();
    await assertFails(db.doc("users/new-uid").set({ role: "survivor", createdAt: new Date() }));
  });

  it("stops a user writing their own role", async () => {
    const db = asSurvivor(ALICE);
    await assertFails(db.doc(`users/${ALICE}`).update({ role: "admin" }));
    await assertFails(db.doc(`users/${ALICE}`).set({ role: "admin", createdAt: new Date(0) }));
  });

  it("stops a user deleting their own doc", async () => {
    await assertFails(asSurvivor(ALICE).doc(`users/${ALICE}`).delete());
  });

  it("stops a user writing another user's doc", async () => {
    await assertFails(asSurvivor(ALICE).doc(`users/${BOB}`).update({ role: "survivor" }));
  });

  it("stops an admin writing user docs directly", async () => {
    const db = asAdmin();
    await assertFails(db.doc(`users/${BOB}`).update({ role: "admin" }));
    await assertFails(db.doc("users/other-uid").set({ role: "admin", createdAt: new Date() }));
    await assertFails(db.doc(`users/${ALICE}`).delete());
  });

  it("stops a signed-out caller writing", async () => {
    await assertFails(asSignedOut().doc("users/anyone").set({ role: "admin" }));
  });
});

describe("auditLog", () => {
  it("lets an admin read the audit log", async () => {
    await assertSucceeds(asAdmin().collection("auditLog").get());
  });

  it("stops non-admins reading the audit log", async () => {
    await assertFails(asSurvivor(ALICE).collection("auditLog").get());
    await assertFails(testEnv.authenticatedContext(BOB, { role: "trusted" }).firestore().doc("auditLog/entry-1").get());
    await assertFails(asSignedOut().doc("auditLog/entry-1").get());
  });

  it("stops everyone writing the audit log", async () => {
    await assertFails(asAdmin().collection("auditLog").add({ action: "fake" }));
    await assertFails(asAdmin().doc("auditLog/entry-1").delete());
    await assertFails(asSurvivor(ALICE).collection("auditLog").add({ action: "fake" }));
  });
});

describe("default deny", () => {
  it("denies reads and writes to collections without rules", async () => {
    for (const db of [asSurvivor(ALICE), asAdmin(), asSignedOut()]) {
      await assertFails(db.doc("notACollection/any").get());
      await assertFails(db.doc("notACollection/any").set({ survivorUid: ALICE }));
      await assertFails(db.doc(`users/${ALICE}/private/profile`).get());
    }
  });
});

describe("sharedDocs", () => {
  it("lets the owner and an allowed uid read a shared doc", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc("sharedDocs/doc-1").get());
    await assertSucceeds(asTrusted(BOB).doc("sharedDocs/doc-1").get());
  });

  it("stops a stranger or signed-out caller reading a shared doc", async () => {
    await assertFails(asSignedOut().doc("sharedDocs/doc-1").get());
    await assertFails(asSurvivor(CAROL).doc("sharedDocs/doc-1").get());
  });

  it("stops an allowed uid updating or deleting a shared doc", async () => {
    await assertFails(asTrusted(BOB).doc("sharedDocs/doc-1").update({ allowedUids: [BOB, CAROL] }));
    await assertFails(asTrusted(BOB).doc("sharedDocs/doc-1").delete());
  });

  it("lets the owner update and delete a shared doc", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc("sharedDocs/doc-1").update({ allowedUids: [] }));
    await assertSucceeds(asSurvivor(ALICE).doc("sharedDocs/doc-1").delete());
  });

  it("stops the owner handing a shared doc to someone else", async () => {
    await assertFails(asSurvivor(ALICE).doc("sharedDocs/doc-1").update({ ownerUid: BOB }));
  });

  it("lets a survivor create a doc they own", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc("sharedDocs/doc-2").set({ ownerUid: ALICE, allowedUids: [] }));
  });

  it("stops creating a doc owned by someone else or by a non-survivor", async () => {
    await assertFails(asSurvivor(ALICE).doc("sharedDocs/doc-2").set({ ownerUid: BOB, allowedUids: [] }));
    await assertFails(asTrusted(BOB).doc("sharedDocs/doc-2").set({ ownerUid: BOB, allowedUids: [] }));
  });
});

describe("conversations", () => {
  it("lets a member read the conversation and its messages", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc("conversations/conv-1").get());
    await assertSucceeds(asTrusted(BOB).doc("conversations/conv-1/messages/msg-1").get());
  });

  it("stops a non-member reading the conversation or its messages", async () => {
    await assertFails(asSurvivor(CAROL).doc("conversations/conv-1").get());
    await assertFails(asSurvivor(CAROL).doc("conversations/conv-1/messages/msg-1").get());
    await assertFails(asAdmin().doc("conversations/conv-1/messages/msg-1").get());
    await assertFails(asSignedOut().doc("conversations/conv-1/messages/msg-1").get());
  });

  it("stops clients writing the conversation header", async () => {
    await assertFails(asSurvivor(ALICE).doc("conversations/conv-1").update({ archived: true }));
    await assertFails(asSurvivor(ALICE).doc("conversations/conv-2").set({ members: [ALICE] }));
  });

  it("lets a member send a message as themselves", async () => {
    await assertSucceeds(
      asTrusted(BOB).doc("conversations/conv-1/messages/msg-2").set({ senderUid: BOB, body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", sentAt: serverTimestamp() }),
    );
  });

  it("stops a member sending as someone else and a non-member sending at all", async () => {
    await assertFails(
      asTrusted(BOB).doc("conversations/conv-1/messages/msg-2").set({ senderUid: ALICE, body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", sentAt: serverTimestamp() }),
    );
    await assertFails(
      asSurvivor(CAROL).doc("conversations/conv-1/messages/msg-2").set({ senderUid: CAROL, body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", sentAt: serverTimestamp() }),
    );
  });

  it("stops a member updating or deleting a message", async () => {
    await assertFails(asSurvivor(ALICE).doc("conversations/conv-1/messages/msg-1").update({ body: "ZWRpdA==" }));
    await assertFails(asSurvivor(ALICE).doc("conversations/conv-1/messages/msg-1").delete());
    await assertFails(asTrusted(BOB).doc("conversations/conv-1/messages/msg-1").delete());
  });
});

describe("liveLocations", () => {
  const valid = { latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [BOB], updatedAt: serverTimestamp() };

  it("stops the owner writing their own location at all (server-only, audit SEC-3)", async () => {
    const db = asSurvivor(ALICE);
    await assertFails(db.doc(`liveLocations/${ALICE}`).set(valid));
    await assertFails(db.doc(`liveLocations/${ALICE}`).update({ latitude: 0 }));
    await assertFails(db.doc(`liveLocations/${ALICE}`).delete());
    await assertFails(db.doc(`liveLocations/${CAROL}`).set(valid));
  });

  it("stops the owner adding an arbitrary viewer or extra fields", async () => {
    const db = asSurvivor(ALICE);
    await assertFails(db.doc(`liveLocations/${ALICE}`).update({ viewers: [BOB, CAROL] }));
    await assertFails(db.doc(`liveLocations/${ALICE}`).update({ notes: "anything" }));
    await assertFails(db.doc(`liveLocations/${ALICE}`).set({ ...valid, viewers: [CAROL], extra: "x".repeat(1000) }));
  });

  it("stops other roles creating their own location doc", async () => {
    await assertFails(asTrusted(BOB).doc(`liveLocations/${BOB}`).set(valid));
    await assertFails(asAdmin().doc(`liveLocations/${ADMIN}`).set(valid));
  });

  it("stops anyone writing another user's location", async () => {
    await assertFails(asTrusted(BOB).doc(`liveLocations/${ALICE}`).update({ latitude: 0 }));
    await assertFails(asAdmin().doc(`liveLocations/${ALICE}`).update({ latitude: 0 }));
  });

  it("lets the owner, a viewer and an admin with MFA read the location", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc(`liveLocations/${ALICE}`).get());
    await assertSucceeds(asTrusted(BOB).doc(`liveLocations/${ALICE}`).get());
    await assertSucceeds(asAdmin().doc(`liveLocations/${ALICE}`).get());
  });

  it("lets the owner and an admin read a location doc that does not exist (sharing stopped)", async () => {
    await assertSucceeds(asSurvivor(CAROL).doc(`liveLocations/${CAROL}`).get());
    await assertSucceeds(asAdmin().doc(`liveLocations/${CAROL}`).get());
  });

  it("stops a stranger or signed-out caller reading the location", async () => {
    await assertFails(asSurvivor(CAROL).doc(`liveLocations/${ALICE}`).get());
    await assertFails(asTrusted(CAROL).doc(`liveLocations/${ALICE}`).get());
    await assertFails(asSignedOut().doc(`liveLocations/${ALICE}`).get());
  });
});

describe("admin MFA gate", () => {
  async function setConfig(data: object | null) {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const ref = context.firestore().doc("config/adminSecurity");
      if (data === null) await ref.delete();
      else await ref.set(data);
    });
  }

  it("denies an admin without a second factor when config/adminSecurity is missing", async () => {
    const db = asAdminWithoutMfa();
    await assertFails(db.doc(`liveLocations/${ALICE}`).get());
    await assertFails(db.doc(`userStatus/${ALICE}`).get());
    await assertFails(db.doc(`staffProfiles/${ADMIN}`).get());
    await assertFails(db.doc("alerts/alert-1").get());
    await assertFails(db.collection("auditLog").get());
    await assertFails(db.doc(`users/${ALICE}`).get());
    await assertFails(db.collection("users").where("role", "==", "survivor").get());
  });

  it("denies an admin without a second factor when mfaRequired is missing or not exactly false", async () => {
    for (const data of [{ mfaRequired: true }, { mfaRequired: "false" }, { mfaRequired: 0 }, { other: 1 }]) {
      await setConfig(data);
      await assertFails(asAdminWithoutMfa().doc(`userStatus/${ALICE}`).get());
    }
  });

  it("allows an admin without a second factor only when mfaRequired is false", async () => {
    await setConfig({ mfaRequired: false });
    const db = asAdminWithoutMfa();
    await assertSucceeds(db.doc(`liveLocations/${ALICE}`).get());
    await assertSucceeds(db.doc(`userStatus/${ALICE}`).get());
    await assertSucceeds(db.collection("staffProfiles").get());
    await assertSucceeds(db.collection("users").where("role", "==", "survivor").get());
  });

  it("allows an admin with a second factor while MFA is required", async () => {
    await setConfig({ mfaRequired: true });
    await assertSucceeds(asAdmin().doc(`userStatus/${ALICE}`).get());
  });

  it("never lets a second factor or the config switch make a non-admin an admin", async () => {
    await setConfig({ mfaRequired: false });
    const db = testEnv.authenticatedContext(CAROL, { role: "survivor", firebase: SECOND_FACTOR }).firestore();
    await assertFails(db.doc(`userStatus/${ALICE}`).get());
    await assertFails(db.collection("staffProfiles").get());
    await assertFails(db.collection("users").where("role", "==", "survivor").get());
  });
});

describe("userStatus", () => {
  it("lets the owner and an admin read a status", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc(`userStatus/${ALICE}`).get());
    await assertSucceeds(asAdmin().doc(`userStatus/${ALICE}`).get());
    await assertSucceeds(asAdmin().collection("userStatus").get());
  });

  it("stops a viewer, a stranger or a signed-out caller reading a status", async () => {
    await assertFails(asTrusted(BOB).doc(`userStatus/${ALICE}`).get());
    await assertFails(asSurvivor(CAROL).doc(`userStatus/${ALICE}`).get());
    await assertFails(asSurvivor(ALICE).collection("userStatus").get());
    await assertFails(asSignedOut().doc(`userStatus/${ALICE}`).get());
  });

  it("stops every client writing a status", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asAdmin()]) {
      await assertFails(db.doc(`userStatus/${ALICE}`).update({ status: "safe" }));
      await assertFails(db.doc(`userStatus/${ALICE}`).delete());
      await assertFails(db.doc(`userStatus/${CAROL}`).set({ status: "safe" }));
    }
  });
});

describe("staffProfiles", () => {
  it("lets an admin read and list staff profiles", async () => {
    await assertSucceeds(asAdmin().doc(`staffProfiles/${ADMIN}`).get());
    await assertSucceeds(asAdmin().collection("staffProfiles").get());
  });

  it("stops non-admins reading staff profiles", async () => {
    await assertFails(asSurvivor(ALICE).doc(`staffProfiles/${ADMIN}`).get());
    await assertFails(asTrusted(BOB).collection("staffProfiles").get());
    await assertFails(asSignedOut().doc(`staffProfiles/${ADMIN}`).get());
  });

  it("stops every client, even the admin it belongs to, writing a staff profile", async () => {
    await assertFails(asAdmin().doc(`staffProfiles/${ADMIN}`).update({ title: "Boss" }));
    await assertFails(asAdmin().doc("staffProfiles/other").set({ displayName: "x" }));
    await assertFails(asSurvivor(ALICE).doc(`staffProfiles/${ALICE}`).set({ displayName: "x" }));
  });
});

describe("config", () => {
  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc("config/adminSecurity").set({ mfaRequired: true });
    });
  });

  it("lets any signed-in user read config", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc("config/adminSecurity").get());
    await assertSucceeds(asTrusted(BOB).doc("config/adminSecurity").get());
    await assertSucceeds(asAdminWithoutMfa().doc("config/adminSecurity").get());
  });

  it("stops a signed-out caller reading config", async () => {
    await assertFails(asSignedOut().doc("config/adminSecurity").get());
  });

  it("stops every client, including an admin, switching MFA off", async () => {
    for (const db of [asSurvivor(ALICE), asAdmin(), asAdminWithoutMfa()]) {
      await assertFails(db.doc("config/adminSecurity").set({ mfaRequired: false }));
      await assertFails(db.doc("config/adminSecurity").update({ mfaRequired: false }));
      await assertFails(db.doc("config/adminSecurity").delete());
    }
  });

  // config/adminSecurity.mfaRequired == false turns the admin second-factor check off, so no
  // client may ever write it: not a signed-in user, and not an admin, with or without MFA.
  it("denies a signed-in user and a signed-in admin writing mfaRequired, even when the doc is missing", async () => {
    const writers = {
      survivor: asSurvivor(ALICE),
      trusted: asTrusted(BOB),
      adminWithMfa: asAdmin(),
      adminWithoutMfa: asAdminWithoutMfa(),
    };
    for (const db of Object.values(writers)) {
      await assertFails(db.doc("config/adminSecurity").set({ mfaRequired: false }));
      await assertFails(db.doc("config/adminSecurity").set({ mfaRequired: false }, { merge: true }));
      await assertFails(db.doc("config/adminSecurity").update({ mfaRequired: false }));
    }
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const stored = await context.firestore().doc("config/adminSecurity").get();
      expect(stored.data()).toEqual({ mfaRequired: true });
    });

    // A missing doc means MFA is required; a client must not be able to create it as false.
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc("config/adminSecurity").delete();
    });
    for (const db of Object.values(writers)) {
      await assertFails(db.doc("config/adminSecurity").set({ mfaRequired: false }));
    }
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const stored = await context.firestore().doc("config/adminSecurity").get();
      expect(stored.exists).toBe(false);
    });
  });
});

describe("admin dashboard queries", () => {
  it("lets an admin list survivors from users and join their statuses", async () => {
    const db = asAdmin();
    const survivors = await assertSucceeds(db.collection("users").where("role", "==", "survivor").get());
    expect(survivors.docs.map((d) => d.id)).toEqual([ALICE]);
    await assertSucceeds(db.collection("userStatus").get());
    await assertSucceeds(db.collection("alerts").where("status", "==", "active").get());
  });

  it("stops non-admins running the dashboard queries", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asSignedOut()]) {
      await assertFails(db.collection("users").where("role", "==", "survivor").get());
      await assertFails(db.collection("userStatus").get());
      await assertFails(db.collection("staffProfiles").get());
      await assertFails(db.collection("alerts").where("status", "==", "active").get());
      await assertFails(db.collection("liveLocations").get());
    }
  });
});

describe("alerts", () => {
  it("lets the survivor, a recipient and an admin read an alert", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc("alerts/alert-1").get());
    await assertSucceeds(asTrusted(BOB).doc("alerts/alert-1").get());
    await assertSucceeds(asAdmin().doc("alerts/alert-1").get());
  });

  it("stops a stranger reading an alert", async () => {
    await assertFails(asSurvivor(CAROL).doc("alerts/alert-1").get());
    await assertFails(asSignedOut().doc("alerts/alert-1").get());
  });

  it("stops every client writing alerts", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asAdmin()]) {
      await assertFails(db.collection("alerts").add({ survivorUid: ALICE, recipientUids: [BOB] }));
      await assertFails(db.doc("alerts/alert-1").update({ recipientUids: [] }));
      await assertFails(db.doc("alerts/alert-1").delete());
    }
  });
});

describe("pairings, invites and supportCases", () => {
  it("stops every client reading or writing pairings and invites", async () => {
    for (const db of [asSurvivor(ALICE), asAdmin()]) {
      await assertFails(db.doc("invites/any").get());
      await assertFails(db.doc("invites/any").set({ survivorUid: ALICE }));
      await assertFails(db.doc("pairings/any").set({ survivorUid: ALICE }));
    }
  });

  it("lets the survivor and an admin read a support case but nobody write it", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc("supportCases/case-1").set({ caseNumber: "C-0001", status: "open" });
      await context.firestore().doc("caseLinks/case-1").set({ survivorUid: ALICE });
    });
    await assertSucceeds(asSurvivor(ALICE).doc("supportCases/case-1").get());
    await assertSucceeds(asAdmin().doc("supportCases/case-1").get());
    await assertFails(asTrusted(BOB).doc("supportCases/case-1").get());
    await assertFails(asSurvivor(ALICE).doc("supportCases/case-1").update({ status: "closed" }));
    await assertFails(asAdmin().doc("supportCases/case-1").update({ status: "closed" }));
  });
});

describe("caseLinks", () => {
  it("stops everyone, even an admin, reading or writing case links", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc("caseLinks/case-1").set({ survivorUid: ALICE });
    });
    for (const db of [asSurvivor(ALICE), asAdmin()]) {
      await assertFails(db.doc("caseLinks/case-1").get());
      await assertFails(db.doc("caseLinks/case-2").set({ survivorUid: ALICE }));
    }
  });
});

describe("deals and resources", () => {
  it("lets a signed-in user read deals and resources", async () => {
    await assertSucceeds(asSurvivor(ALICE).collection("deals").get());
    await assertSucceeds(asTrusted(BOB).collection("resources").get());
  });

  it("stops a signed-out caller reading deals and resources", async () => {
    await assertFails(asSignedOut().collection("deals").get());
    await assertFails(asSignedOut().collection("resources").get());
  });

  it("stops every client writing deals and resources", async () => {
    for (const db of [asSurvivor(ALICE), asAdmin()]) {
      await assertFails(db.doc("deals/any").set({ title: "fake" }));
      await assertFails(db.doc("resources/any").set({ name: "fake" }));
    }
  });
});
