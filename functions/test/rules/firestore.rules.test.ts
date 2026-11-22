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
const NEW_TRUSTED = "new-trusted-signup";
const INVITE_ID = "a".repeat(64);
const PUBLIC_KEY = "A".repeat(124);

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

describe("selected encrypted journal entries", () => {
  const path = (trusted: string) => `conversations/${ALICE}:${trusted}/sharedEntries/${ALICE}/entries`;
  const encrypted = "A".repeat(64);
  const share = (recipientUid: string) => ({
    ownerUid: ALICE, entryId: "chosen", recipientUid, body: encrypted, sharedAt: serverTimestamp(),
  });

  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      for (const recipient of [BOB, CAROL]) {
        await db.doc(`conversations/${ALICE}:${recipient}`).set({ members: [ALICE, recipient] });
        await db.doc(`pairings/${ALICE}:${recipient}`).set({ survivorUid: ALICE, trustedUid: recipient, status: "accepted" });
      }
    });
  });

  it("keeps a proposed plan separate until its owner accepts", async () => {
    const path = `conversations/${ALICE}:${BOB}/sharedPlan/current`;
    const owner = asSurvivor(ALICE).doc(path);
    const contact = asTrusted(BOB).doc(path);
    const proposal = "B".repeat(64);
    await assertSucceeds(owner.set({ text: encrypted, proposal: "", revision: 1 }));
    await assertFails(asTrusted(CAROL).doc(path).get());
    await assertFails(contact.update({ text: proposal, revision: 2 }));
    await assertSucceeds(contact.update({ proposal, revision: 2 }));
    await assertFails(owner.update({ text: proposal, proposal: "", revision: 2 }));
    await assertSucceeds(owner.update({ text: proposal, proposal: "", revision: 3 }));
    expect((await contact.get()).get("text")).toEqual(proposal);
  });

  it("delivers help privately and serializes cancellation, replacement and replies", async () => {
    const path = `conversations/${ALICE}:${BOB}/helpRequests/current`;
    const owner = asSurvivor(ALICE).doc(path);
    const contact = asTrusted(BOB).doc(path);
    const pending = { id: "first", body: encrypted, updatedAt: serverTimestamp(), status: "pending" };
    const change = (status: string) => ({ status, updatedAt: serverTimestamp() });
    await assertSucceeds(owner.set(pending));
    await assertSucceeds(contact.get());
    await assertFails(asTrusted(CAROL).doc(path).get());
    await assertFails(owner.update(change("accepted")));
    await assertFails(contact.update(change("cancelled")));
    await assertFails(owner.set({ ...pending, id: "second" }));
    await assertSucceeds(owner.update(change("cancelled")));
    await assertFails(contact.update(change("accepted")));
    await assertSucceeds(owner.set({ ...pending, id: "second" }));
    await assertSucceeds(contact.update(change("declined")));
    await assertSucceeds(owner.set({ ...pending, id: "third" }));
    await assertSucceeds(contact.update(change("accepted")));
    await testEnv.withSecurityRulesDisabled(async ctx => {
      await ctx.firestore().doc(`pairings/${ALICE}:${BOB}`).delete();
    });
    await assertFails(contact.get());
  });

  it("only returns the selected ciphertext to the chosen contact and removes it on unshare", async () => {
    const owner = asSurvivor(ALICE).doc(`${path(BOB)}/chosen`);
    await assertSucceeds(owner.set(share(BOB)));
    await assertSucceeds(asSurvivor(ALICE).doc(`${path(CAROL)}/chosen`).set(share(CAROL)));
    const received = await assertSucceeds(asTrusted(BOB).collection(path(BOB)).get());
    expect(received.docs.map((doc) => [doc.id, doc.get("body")])).toEqual([["chosen", encrypted]]);
    await assertFails(asTrusted(CAROL).collection(path(BOB)).get());
    await assertFails(asAdmin().doc(owner.path).get());
    await assertFails(asSignedOut().doc(owner.path).get());
    await assertFails(asTrusted(BOB).doc(owner.path).delete());
    await assertSucceeds(owner.delete());
    expect((await assertSucceeds(asTrusted(BOB).collection(path(BOB)).get())).empty).toBe(true);
    expect((await assertSucceeds(asTrusted(CAROL).collection(path(CAROL)).get())).size).toBe(1);
  });

  it("rejects wrong-recipient and plaintext fields and rechecks pairing on read and write", async () => {
    const owner = asSurvivor(ALICE).doc(`${path(BOB)}/chosen`);
    await assertFails(owner.set(share(CAROL)));
    await assertFails(owner.set({ ...share(BOB), title: "private" }));
    await assertFails(asTrusted(BOB).doc(owner.path).set(share(BOB)));
    await assertSucceeds(owner.set(share(BOB)));
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`pairings/${ALICE}:${BOB}`).delete();
    });
    await assertFails(asTrusted(BOB).doc(owner.path).get());
    await assertFails(owner.set(share(BOB)));
    await assertSucceeds(owner.delete());
  });
});

describe("temporary shopping receipts", () => {
  const room = "receiptRooms/" + "a".repeat(32);
  const line = room + "/lines/0";
  const guest = (uid: string) => testEnv.authenticatedContext(uid, { firebase: { sign_in_provider: "anonymous" } }).firestore();

  it("shares only with room guests and prevents double claims and changing someone else's share", async () => {
    const one = guest("guest1"), two = guest("guest2"), other = guest("outside");
    const batch = one.batch();
    batch.set(one.doc(room), { host: "guest1", members: { guest1: "One" }, startedAt: serverTimestamp() });
    batch.set(one.doc(line), { name: "Coffee", cents: 399, people: [], mode: "open" });
    await assertSucceeds(batch.commit());
    await assertFails(other.doc(line).get());
    await assertFails(asSurvivor(ALICE).doc(room).update({ ["members." + ALICE]: "Main account" }));
    await assertSucceeds(two.doc(room).update({ "members.guest2": "Two" }));
    await assertSucceeds(two.doc(line).get());
    await assertFails(two.doc(room).update({ "members.guest1": "Changed" }));
    const results = await Promise.allSettled([
      one.doc(line).update({ people: ["guest1"], mode: "solo" }),
      two.doc(line).update({ people: ["guest2"], mode: "solo" }),
    ]);
    expect(results.filter(x => x.status === "fulfilled")).toHaveLength(1);
    const winner = (await one.doc(line).get()).get("people")[0];
    const first = winner === "guest1" ? one : two;
    const second = winner === "guest1" ? two : one;
    const next = winner === "guest1" ? "guest2" : "guest1";
    await assertFails(second.doc(line).update({ people: [], mode: "open" }));
    await assertSucceeds(first.doc(line).update({ people: [], mode: "open" }));
    await assertSucceeds(first.doc(line).update({ people: [winner], mode: "split" }));
    await assertSucceeds(second.doc(line).update({ people: [winner, next] }));
    await assertFails(second.doc(line).update({ cents: 1 }));
    await testEnv.withSecurityRulesDisabled(async ctx => {
      await ctx.firestore().doc(room).update({ startedAt: new Date(Date.now() - 3 * 3600_000) });
    });
    await assertFails(first.doc(room).get());
    await assertFails(second.doc(line).update({ people: [winner] }));
  });
});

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
    await db.doc(`users/${CAROL}`).set({ role: "trusted", createdAt: new Date(0) });
    await db.doc(`users/${ADMIN}`).set({ role: "admin", createdAt: new Date(0) });
    await db.doc("auditLog/entry-1").set({ action: "setAdminRole", actorUid: ADMIN, targetUid: BOB, at: new Date(0) });
    await db.doc("sharedDocs/doc-1").set({ ownerUid: ALICE, allowedUids: [BOB], category: "ID", createdAt: new Date(0) });
    await db.doc("conversations/conv-1").set({ members: [ALICE, BOB], kind: "TRUSTED", archived: false });
    await db.doc(`pairings/${ALICE}:${BOB}`).set({ survivorUid: ALICE, trustedUid: BOB, status: "accepted" });
    await db.doc(`sharedProfiles/${ALICE}`).set({ fields: { situationSummary: "Shared" }, updatedAt: new Date(0) });
    await db.doc("conversations/conv-1/messages/msg-1").set({ senderUid: ALICE, body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", sentAt: new Date(0) });
    await db.doc(`liveLocations/${ALICE}`).set({
      latitude: 53.5,
      longitude: -113.5,
      accuracyMeters: 10,
      viewers: [BOB],
      adminsCanView: true,
      updatedAt: new Date(0),
    });
    await db.doc(`userStatus/${ALICE}`).set({ status: "safe", lastSeenAt: new Date(0), updatedAt: new Date(0) });
    await db.doc(`staffProfiles/${ADMIN}`).set({ displayName: "Staff", title: "", phone: "", email: "", updatedAt: new Date(0) });
    await db.doc("alerts/alert-1").set({ survivorUid: ALICE, recipientUids: [BOB], at: new Date(0) });
    await db.doc("supportCases/case-alice").set({ caseNumber: "CASE-ABC234", status: "open", displayName: null, createdAt: new Date(0), lastMessageAt: new Date(0) });
    await db.doc("supportCases/case-alice/messages/smsg-1").set({ body: "hello", fromStaff: false, sentAt: new Date(0) });
    await db.doc("caseLinks/case-alice").set({ survivorUid: ALICE, createdAt: new Date(0) });
    await db.doc("supportCaseNumbers/CASE-ABC234").set({ caseId: "case-alice" });
    await db.doc(`presence/${ALICE}`).set({ shareLastSeen: true, lastSeenAt: new Date(0) });
  });
});

afterAll(async () => {
  await testEnv.cleanup();
});

describe("users/{uid}", () => {
  it("allows the owner and a paired trusted contact to read a shared profile", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc(`sharedProfiles/${ALICE}`).get());
    await assertSucceeds(asTrusted(BOB).doc(`sharedProfiles/${ALICE}`).get());
    await assertFails(asTrusted(CAROL).doc(`sharedProfiles/${ALICE}`).get());
    await assertFails(asAdmin().doc(`sharedProfiles/${ALICE}`).get());
    await assertFails(asSignedOut().doc(`sharedProfiles/${ALICE}`).get());
  });

  it("lets a survivor publish only the selected profile fields", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc(`sharedProfiles/${ALICE}`).set({
      fields: { medicalInfo: "Shared only by choice" },
      updatedAt: serverTimestamp(),
    }));
    await assertFails(asSurvivor(ALICE).doc(`sharedProfiles/${ALICE}`).set({
      fields: { privateNote: "Not allowed" },
      updatedAt: serverTimestamp(),
    }));
    await assertFails(asSurvivor(ALICE).doc(`sharedProfiles/${ALICE}`).set({
      fields: { medicalInfo: "x".repeat(4001) },
      updatedAt: serverTimestamp(),
    }));
    await assertFails(asTrusted(BOB).doc(`sharedProfiles/${BOB}`).set({
      fields: { medicalInfo: "Injected" },
      updatedAt: serverTimestamp(),
    }));
  });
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

  it("lets a new account create its own non-admin role document", async () => {
    const db = testEnv.authenticatedContext("new-uid").firestore();
    await assertSucceeds(db.doc("users/new-uid").set({ role: "survivor", createdAt: serverTimestamp() }));
    const trusted = testEnv.authenticatedContext("new-trusted").firestore();
    await assertSucceeds(trusted.doc("users/new-trusted").set({ role: "trusted", createdAt: serverTimestamp() }));
    const admin = testEnv.authenticatedContext("new-admin").firestore();
    await assertFails(admin.doc("users/new-admin").set({ role: "admin", createdAt: serverTimestamp() }));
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

describe("users/{uid}/devices", () => {
  it("supports Firestore roles without claims and rejects attempts to self-grant admin", async () => {
    const db = testEnv.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc(`users/${ALICE}/devices/no-claim`).set({ token: "fake-fcm-token", updatedAt: serverTimestamp() }));
    await assertFails(db.doc(`users/${ALICE}`).update({ role: "admin" }));
    const newcomer = testEnv.authenticatedContext("new-admin").firestore();
    await assertFails(newcomer.doc("users/new-admin").set({ role: "admin", createdAt: serverTimestamp() }));
  });
  const token = { token: "fake-fcm-token", updatedAt: serverTimestamp() };

  it("lets a user save, read and delete their own push token", async () => {
    const db = asSurvivor(ALICE);
    await assertSucceeds(db.doc(`users/${ALICE}/devices/d-1`).set(token));
    await assertSucceeds(db.doc(`users/${ALICE}/devices/d-1`).get());
    await assertSucceeds(db.doc(`users/${ALICE}/devices/d-1`).delete());
  });

  it("lets trusted and admin accounts save their own token", async () => {
    await assertSucceeds(asTrusted(BOB).doc(`users/${BOB}/devices/d-1`).set(token));
    await assertSucceeds(asAdmin().doc(`users/${ADMIN}/devices/d-1`).set(token));
  });

  it("stops anyone else reading or writing a user's tokens, admins included", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`users/${ALICE}/devices/d-1`).set({ token: "t", updatedAt: new Date(0) });
    });
    await assertFails(asTrusted(BOB).doc(`users/${ALICE}/devices/d-1`).get());
    await assertFails(asAdmin().doc(`users/${ALICE}/devices/d-1`).get());
    await assertFails(asAdmin().collection(`users/${ALICE}/devices`).get());
    await assertFails(asTrusted(BOB).doc(`users/${ALICE}/devices/d-2`).set(token));
    await assertFails(asAdmin().doc(`users/${ALICE}/devices/d-1`).delete());
    await assertFails(asSignedOut().doc(`users/${ALICE}/devices/d-1`).get());
  });

  it("stops an account without a role saving a token", async () => {
    const db = testEnv.authenticatedContext("new-uid").firestore();
    await assertFails(db.doc("users/new-uid/devices/d-1").set(token));
  });

  it("accepts only a token and the server time", async () => {
    const db = asSurvivor(ALICE);
    await assertFails(db.doc(`users/${ALICE}/devices/d-1`).set({ ...token, email: "alice@example.test" }));
    await assertFails(db.doc(`users/${ALICE}/devices/d-1`).set({ token: "fake-fcm-token" }));
    await assertFails(db.doc(`users/${ALICE}/devices/d-1`).set({ token: "", updatedAt: serverTimestamp() }));
    await assertFails(db.doc(`users/${ALICE}/devices/d-1`).set({ token: 42, updatedAt: serverTimestamp() }));
    await assertFails(db.doc(`users/${ALICE}/devices/d-1`).set({ token: "t", updatedAt: new Date(0) }));
  });
});

describe("users/{uid}/inbox", () => {
  it("lets a Firestore-role owner read and mark notifications without a role claim", async () => {
    const db = testEnv.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc(`users/${ALICE}/inbox/conv-1_msg-1`).get());
    await assertSucceeds(db.doc(`users/${ALICE}/inbox/conv-1_msg-1`).update({ read: true }));
    await assertFails(db.doc(`users/${ALICE}/inbox/conv-1_msg-1`).update({ conversationId: "other" }));
  });
  beforeEach(async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`users/${ALICE}/inbox/conv-1_msg-1`).set({
        type: "new_message",
        conversationId: "conv-1",
        createdAt: new Date(0),
        read: false,
      });
    });
  });

  it("lets the owner read and list their inbox", async () => {
    await assertSucceeds(asSurvivor(ALICE).doc(`users/${ALICE}/inbox/conv-1_msg-1`).get());
    await assertSucceeds(asSurvivor(ALICE).collection(`users/${ALICE}/inbox`).get());
  });

  it("stops anyone else reading the inbox, admins included", async () => {
    await assertFails(asTrusted(BOB).doc(`users/${ALICE}/inbox/conv-1_msg-1`).get());
    await assertFails(asAdmin().collection(`users/${ALICE}/inbox`).get());
    await assertFails(asSignedOut().collection(`users/${ALICE}/inbox`).get());
  });

  it("stops clients creating inbox entries, even for themselves", async () => {
    const entry = { type: "new_message", conversationId: "conv-1", createdAt: serverTimestamp(), read: false };
    await assertFails(asSurvivor(ALICE).doc(`users/${ALICE}/inbox/fake`).set(entry));
    await assertFails(asTrusted(BOB).doc(`users/${ALICE}/inbox/fake`).set(entry));
  });

  it("lets the owner mark an entry read, and change nothing else", async () => {
    const db = asSurvivor(ALICE);
    await assertSucceeds(db.doc(`users/${ALICE}/inbox/conv-1_msg-1`).update({ read: true }));
    await assertFails(db.doc(`users/${ALICE}/inbox/conv-1_msg-1`).update({ read: false }));
    await assertFails(db.doc(`users/${ALICE}/inbox/conv-1_msg-1`).update({ type: "alert_acknowledged" }));
    await assertFails(db.doc(`users/${ALICE}/inbox/conv-1_msg-1`).update({ read: true, conversationId: "conv-2" }));
  });

  it("stops another user marking the owner's entry read", async () => {
    await assertFails(asTrusted(BOB).doc(`users/${ALICE}/inbox/conv-1_msg-1`).update({ read: true }));
  });

  it("lets only the owner delete an entry", async () => {
    await assertFails(asAdmin().doc(`users/${ALICE}/inbox/conv-1_msg-1`).delete());
    await assertSucceeds(asSurvivor(ALICE).doc(`users/${ALICE}/inbox/conv-1_msg-1`).delete());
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

  it("keeps a case document from a listed non-admin unless they hold a wrapped key (29.3)", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc("sharedDocs/case-doc").set({ ownerUid: ALICE, allowedUids: [BOB], caseId: "c1" });
      await context.firestore().doc("sharedDocs/trusted-doc").set({ ownerUid: ALICE, allowedUids: [BOB], caseId: "c1", trustedKeys: { [BOB]: "x" } });
    });
    await assertFails(asTrusted(BOB).doc("sharedDocs/case-doc").get());
    await assertSucceeds(asTrusted(BOB).doc("sharedDocs/trusted-doc").get());
  });

  it("stops a stranger or signed-out caller reading a shared doc", async () => {
    await assertFails(asSignedOut().doc("sharedDocs/doc-1").get());
    await assertFails(asSurvivor(CAROL).doc("sharedDocs/doc-1").get());
  });

  it("stops an allowed uid updating or deleting a shared doc", async () => {
    await assertFails(asTrusted(BOB).doc("sharedDocs/doc-1").update({ allowedUids: [BOB, CAROL] }));
    await assertFails(asTrusted(BOB).doc("sharedDocs/doc-1").delete());
  });

  it("requires the authorized callable for owner updates and deletion", async () => {
    await assertFails(asSurvivor(ALICE).doc("sharedDocs/doc-1").update({ allowedUids: [] }));
    await assertFails(asSurvivor(ALICE).doc("sharedDocs/doc-1").delete());
  });

  it("stops the owner handing a shared doc to someone else", async () => {
    await assertFails(asSurvivor(ALICE).doc("sharedDocs/doc-1").update({ ownerUid: BOB }));
  });

  it("requires the authorized callable for publishing", async () => {
    await assertFails(asSurvivor(ALICE).doc("sharedDocs/doc-2").set({ ownerUid: ALICE, allowedUids: [] }));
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

  describe("disappearing messages (backlog 18.2)", () => {
    const HOUR_MS = 60 * 60 * 1000;
    const DAY_MS = 24 * HOUR_MS;
    const send = (expiresAt: unknown, messageId = "msg-2") =>
      asTrusted(BOB).doc(`conversations/conv-1/messages/${messageId}`).set({
        senderUid: BOB,
        body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        sentAt: serverTimestamp(),
        expiresAt,
      });

    it("lets a member send a message that expires within the longest timer", async () => {
      await assertSucceeds(send(new Date(Date.now() + HOUR_MS)));
      await assertSucceeds(send(new Date(Date.now() + 7 * DAY_MS), "msg-3"));
    });

    it("refuses an expiry that has passed, is too far ahead or is not a timestamp", async () => {
      await assertFails(send(new Date(Date.now() - 60_000)));
      await assertFails(send(new Date(Date.now() + 9 * DAY_MS)));
      await assertFails(send(Date.now() + HOUR_MS));
      await assertFails(send("tomorrow"));
      await assertFails(send(null));
    });

    it("still refuses any other extra field", async () => {
      await assertFails(
        asTrusted(BOB).doc("conversations/conv-1/messages/msg-2").set({
          senderUid: BOB,
          body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
          sentAt: serverTimestamp(),
          expiresAt: new Date(Date.now() + HOUR_MS),
          deleteAt: new Date(Date.now() + HOUR_MS),
        }),
      );
    });

    it("never lets a member update or delete a disappearing message early", async () => {
      await testEnv.withSecurityRulesDisabled((context) =>
        context.firestore().doc("conversations/conv-1/messages/msg-4").set({
          senderUid: BOB,
          body: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
          sentAt: new Date(0),
          expiresAt: new Date(Date.now() + HOUR_MS),
        }));
      await assertFails(asTrusted(BOB).doc("conversations/conv-1/messages/msg-4").update({ expiresAt: new Date(Date.now() + 60_000) }));
      await assertFails(asTrusted(BOB).doc("conversations/conv-1/messages/msg-4").delete());
      await assertFails(asSurvivor(ALICE).doc("conversations/conv-1/messages/msg-4").delete());
    });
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

  describe("sharing controls (#57)", () => {
    async function setLocation(data: object) {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().doc(`liveLocations/${ALICE}`).set(data);
      });
    }

    it("hides the location from admins unless the survivor chose them", async () => {
      await setLocation({ latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [BOB], adminsCanView: false, updatedAt: new Date(0) });
      await assertFails(asAdmin().doc(`liveLocations/${ALICE}`).get());
      await assertSucceeds(asTrusted(BOB).doc(`liveLocations/${ALICE}`).get());
    });

    it("treats a location without the admins choice as not shared with admins", async () => {
      await setLocation({ latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [BOB], updatedAt: new Date(0) });
      await assertFails(asAdmin().doc(`liveLocations/${ALICE}`).get());
    });

    it("rejects a non-true admins value", async () => {
      await setLocation({ latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [], adminsCanView: "true", updatedAt: new Date(0) });
      await assertFails(asAdmin().doc(`liveLocations/${ALICE}`).get());
    });

    it("locks out a contact as soon as they are removed from the viewers", async () => {
      await setLocation({ latitude: 1, longitude: 2, accuracyMeters: 3, viewers: [], adminsCanView: true, updatedAt: new Date(0) });
      await assertFails(asTrusted(BOB).doc(`liveLocations/${ALICE}`).get());
      await assertSucceeds(asAdmin().doc(`liveLocations/${ALICE}`).get());
      await assertSucceeds(asSurvivor(ALICE).doc(`liveLocations/${ALICE}`).get());
    });

    it("still stops admins from listing every location", async () => {
      await assertFails(asAdmin().collection("liveLocations").get());
    });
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
  it("lets a survivor create an expiring invite, but does not let clients list them", async () => {
    const db = asSurvivor(ALICE);
    await assertSucceeds(db.doc(`invites/${INVITE_ID}`).set({
      survivorUid: ALICE,
      trustedUid: "",
      status: "pending",
      contactId: "local-contact-1",
      survivorPublicKey: PUBLIC_KEY,
      trustedPublicKey: "",
      createdAt: serverTimestamp(),
      expiresAt: new Date(Date.now() + 60 * 60 * 1000),
    }));
    await assertFails(db.collection("invites").get());
    await assertFails(asTrusted(BOB).doc(`invites/${INVITE_ID}`).set({ survivorUid: BOB }));
  });

  it("lets a trusted account consume a pending invite", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`invites/${INVITE_ID}`).set({
        survivorUid: ALICE,
        trustedUid: "",
        status: "pending",
        contactId: "local-contact-1",
        survivorPublicKey: PUBLIC_KEY,
        trustedPublicKey: "",
        createdAt: new Date(),
        expiresAt: new Date(Date.now() + 60 * 60 * 1000),
      });
    });
    await assertSucceeds(asTrusted(BOB).doc(`invites/${INVITE_ID}`).update({
      trustedUid: BOB,
      trustedPublicKey: PUBLIC_KEY,
      status: "accepted",
      acceptedAt: serverTimestamp(),
    }));
  });

  it("redeems an invite and creates its pairing and conversation", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`invites/${INVITE_ID}`).set({
        survivorUid: ALICE,
        trustedUid: "",
        status: "pending",
        contactId: "local-contact-1",
        survivorPublicKey: PUBLIC_KEY,
        trustedPublicKey: "",
        createdAt: new Date(),
        expiresAt: new Date(Date.now() + 60 * 60 * 1000),
      });
    });

    const pairingId = `${ALICE}:${CAROL}`;
    // New Production accounts have only a Firestore role, with no custom role claim.
    const db = testEnv.authenticatedContext(CAROL).firestore();
    const inviteRef = db.doc(`invites/${INVITE_ID}`);
    await assertSucceeds(inviteRef.update({
      trustedUid: CAROL,
      trustedPublicKey: PUBLIC_KEY,
      status: "accepted",
      acceptedAt: serverTimestamp(),
    }));
    await assertSucceeds(inviteRef.get());
    const batch = db.batch();
    batch.set(db.doc(`pairings/${pairingId}`), {
        survivorUid: ALICE,
        trustedUid: CAROL,
        status: "accepted",
        contactId: "local-contact-1",
        conversationId: pairingId,
        inviteId: INVITE_ID,
        survivorPublicKey: PUBLIC_KEY,
        trustedPublicKey: PUBLIC_KEY,
        createdAt: serverTimestamp(),
    });
    batch.set(db.doc(`conversations/${pairingId}`), {
        members: [ALICE, CAROL],
        kind: "TRUSTED",
        pairingId,
        archived: false,
        createdAt: serverTimestamp(),
    });
    await assertSucceeds(batch.commit());
    await assertSucceeds(asSurvivor(ALICE).doc(`pairings/${pairingId}`).get());
    await assertSucceeds(asTrusted(CAROL).doc(`conversations/${pairingId}`).get());
    await assertFails(asTrusted(BOB).doc(`pairings/${pairingId}`).get());
  });

  it("creates a trusted role and redeems its invite atomically during sign-up", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`invites/${INVITE_ID}`).set({
        survivorUid: ALICE,
        trustedUid: "",
        status: "pending",
        contactId: "local-contact-1",
        survivorPublicKey: PUBLIC_KEY,
        trustedPublicKey: "",
        createdAt: new Date(),
        expiresAt: new Date(Date.now() + 60 * 60 * 1000),
      });
    });

    const db = testEnv.authenticatedContext(NEW_TRUSTED).firestore();
    const pairingId = `${ALICE}:${NEW_TRUSTED}`;
    const batch = db.batch();
    batch.set(db.doc(`users/${NEW_TRUSTED}`), { role: "trusted", createdAt: serverTimestamp() });
    batch.update(db.doc(`invites/${INVITE_ID}`), {
      trustedUid: NEW_TRUSTED,
      trustedPublicKey: PUBLIC_KEY,
      status: "accepted",
      acceptedAt: serverTimestamp(),
    });
    batch.set(db.doc(`pairings/${pairingId}`), {
      survivorUid: ALICE,
      trustedUid: NEW_TRUSTED,
      status: "accepted",
      contactId: "local-contact-1",
      conversationId: pairingId,
      inviteId: INVITE_ID,
      survivorPublicKey: PUBLIC_KEY,
      trustedPublicKey: PUBLIC_KEY,
      createdAt: serverTimestamp(),
    });
    batch.set(db.doc(`conversations/${pairingId}`), {
      members: [ALICE, NEW_TRUSTED],
      kind: "TRUSTED",
      pairingId,
      archived: false,
      createdAt: serverTimestamp(),
    });

    await assertSucceeds(batch.commit());
    await assertSucceeds(db.doc(`users/${NEW_TRUSTED}`).get());
    await assertSucceeds(db.doc(`pairings/${pairingId}`).get());
    await assertSucceeds(db.doc(`conversations/${pairingId}`).get());
  });

  it("does not let a client invent a pairing without consuming a matching invite", async () => {
    const pairingId = `${ALICE}:${BOB}`;
    await assertFails(asTrusted(BOB).doc(`pairings/${pairingId}`).set({
      survivorUid: ALICE,
      trustedUid: BOB,
      status: "accepted",
      contactId: "local-contact-1",
      conversationId: pairingId,
      inviteId: INVITE_ID,
      survivorPublicKey: PUBLIC_KEY,
      trustedPublicKey: PUBLIC_KEY,
      createdAt: serverTimestamp(),
    }));
    await assertFails(asTrusted(BOB).doc(`invites/${INVITE_ID}`).get());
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

describe("supportCases/{caseId}/messages", () => {
  it("lets the linked survivor read the case and its messages", async () => {
    const db = asSurvivor(ALICE);
    await assertSucceeds(db.doc("supportCases/case-alice").get());
    await assertSucceeds(db.doc("supportCases/case-alice/messages/smsg-1").get());
    await assertSucceeds(db.collection("supportCases/case-alice/messages").get());
  });

  it("stops another survivor reading the case or its messages", async () => {
    await assertFails(asSurvivor(CAROL).doc("supportCases/case-alice").get());
    await assertFails(asSurvivor(CAROL).doc("supportCases/case-alice/messages/smsg-1").get());
    await assertFails(asSurvivor(CAROL).collection("supportCases/case-alice/messages").get());
  });

  it("stops a trusted account or signed-out caller reading the case or its messages", async () => {
    await assertFails(asTrusted(BOB).doc("supportCases/case-alice").get());
    await assertFails(asTrusted(BOB).doc("supportCases/case-alice/messages/smsg-1").get());
    await assertFails(asTrusted(BOB).collection("supportCases/case-alice/messages").get());
    await assertFails(asSignedOut().doc("supportCases/case-alice/messages/smsg-1").get());
  });

  it("lets an admin read cases and their messages", async () => {
    await assertSucceeds(asAdmin().doc("supportCases/case-alice").get());
    await assertSucceeds(asAdmin().collection("supportCases").get());
    await assertSucceeds(asAdmin().doc("supportCases/case-alice/messages/smsg-1").get());
    await assertSucceeds(asAdmin().collection("supportCases/case-alice/messages").get());
  });

  it("stops every client creating, updating or deleting case messages", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asAdmin()]) {
      await assertFails(db.doc("supportCases/case-alice/messages/smsg-2").set({ body: "hi", fromStaff: false, sentAt: serverTimestamp() }));
      await assertFails(db.doc("supportCases/case-alice/messages/smsg-1").update({ body: "edit" }));
      await assertFails(db.doc("supportCases/case-alice/messages/smsg-1").delete());
    }
  });
});

describe("presence and supportCaseNumbers", () => {
  it("stops survivor, trusted and admin reading presence", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asAdmin()]) {
      await assertFails(db.doc(`presence/${ALICE}`).get());
    }
  });

  it("stops survivor, trusted and admin writing presence", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asAdmin()]) {
      await assertFails(db.doc(`presence/${ALICE}`).set({ shareLastSeen: false }));
      await assertFails(db.doc(`presence/${ALICE}`).update({ lastSeenAt: serverTimestamp() }));
      await assertFails(db.doc(`presence/${ALICE}`).delete());
    }
  });

  it("stops survivor, trusted and admin reading case-number reservations", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asAdmin()]) {
      await assertFails(db.doc("supportCaseNumbers/CASE-ABC234").get());
    }
  });

  it("stops survivor, trusted and admin writing case-number reservations", async () => {
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asAdmin()]) {
      await assertFails(db.doc("supportCaseNumbers/CASE-XYZ789").set({ caseId: "case-alice" }));
      await assertFails(db.doc("supportCaseNumbers/CASE-ABC234").update({ caseId: "other" }));
      await assertFails(db.doc("supportCaseNumbers/CASE-ABC234").delete());
    }
  });
});

describe("deals and resources", () => {
  it("lets a signed-in user read deals and resources", async () => {
    await assertSucceeds(asSurvivor(ALICE).collection("deals").get());
    await assertSucceeds(asTrusted(BOB).collection("resources").get());
  });

  it("lets signed-out callers read public deals but not resources", async () => {
    await assertSucceeds(asSignedOut().collection("deals").get());
    await assertFails(asSignedOut().collection("resources").get());
  });

  it("stops every client writing resources", async () => {
    for (const db of [asSurvivor(ALICE), asAdmin(), asSignedOut()]) {
      await assertFails(db.doc("resources/any").set({ name: "fake" }));
    }
  });
});

describe("deals catalogue (backlog #53)", () => {
  it("keeps the legacy catalogue read-only while the new catalogue is public", async () => {
    await assertSucceeds(asSignedOut().collection("shoppingCatalog").get());
    await assertFails(asAdmin().doc("deals/legacy").set({ name: "Do not replace older clients’ data" }));
  });
  const ASIN = "B0BS1QCFHX";
  const deal = () => ({
    asin: ASIN,
    name: "Sony WH-CH720N Headphones",
    unit: "Wireless, noise cancelling",
    category: "Electronics",
    description: "Lightweight over-ear headphones.",
    sortOrder: 1,
    updatedAt: serverTimestamp(),
  });

  it("accepts Amazon photos and bounded sample percentages", async () => {
    const db = asAdmin();
    const product = { ...deal(), imageUrl: "https://m.media-amazon.com/images/I/51rpbVmi9XL._SL600_.jpg", sampleDiscountPercent: 25 };
    await assertSucceeds(db.doc(`shoppingCatalog/${ASIN}`).set(product));
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...product, imageUrl: "https://example.test/photo.jpg" }));
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...product, imageUrl: "https://m.media-amazon.com.evil.test/images/I/x.jpg" }));
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...product, sampleDiscountPercent: 100 }));
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...product, sampleDiscountPercent: 12.5 }));
  });
  it("lets an admin with a second factor add, edit and remove a product", async () => {
    await assertSucceeds(asAdmin().doc(`shoppingCatalog/${ASIN}`).set(deal()));
    await assertSucceeds(asAdmin().doc(`shoppingCatalog/${ASIN}`).set({ ...deal(), name: "Renamed" }));
    await assertSucceeds(asAdmin().doc(`shoppingCatalog/${ASIN}`).delete());
  });

  it("stops survivors, trusted people, signed-out callers and admins without MFA writing", async () => {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      await context.firestore().doc(`shoppingCatalog/${ASIN}`).set({ ...deal(), updatedAt: new Date(0) });
    });
    for (const db of [asSurvivor(ALICE), asTrusted(BOB), asSignedOut(), asAdminWithoutMfa()]) {
      await assertFails(db.doc("shoppingCatalog/B000000001").set({ ...deal(), asin: "B000000001" }));
      await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...deal(), name: "Changed" }));
      await assertFails(db.doc(`shoppingCatalog/${ASIN}`).delete());
    }
  });

  it("rejects a product with a price, a bad ASIN, a mismatched id or a client timestamp", async () => {
    const db = asAdmin();
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...deal(), priceCents: 999 }));
    await assertFails(db.doc("shoppingCatalog/b0bs1qcfhx").set({ ...deal(), asin: "b0bs1qcfhx" }));
    await assertFails(db.doc("shoppingCatalog/B000000001").set(deal()));
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...deal(), updatedAt: new Date(0) }));
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set({ ...deal(), name: "" }));
    const missingField: Record<string, unknown> = deal();
    delete missingField.description;
    await assertFails(db.doc(`shoppingCatalog/${ASIN}`).set(missingField));
  });
});
