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
  expectCallableError,
  setAdminMfaRequired,
  signInAs,
} from "../support/emulator";

let survivor: Client;
let other: Client;
let staff: Client;

type SendResult = { caseId: string; caseNumber: string };
const send = async (c: Client, data: unknown) =>
  (await httpsCallable(c.functions, "sendSupportMessage")(data)).data as SendResult;
const reply = (c: Client, data: unknown) => httpsCallable(c.functions, "replySupportMessage")(data);
const supportCase = (caseId: string) => adminDb().collection("supportCases").doc(caseId);
const messages = (caseId: string) => supportCase(caseId).collection("messages").get();

beforeAll(() => {
  survivor = client();
  other = client();
  staff = client();
});

beforeEach(async () => {
  await Promise.all([survivor, other, staff].map((c) => signOut(c.auth)));
  await clearEmulators();
  // Staff replies need the admin second factor (backlog 35.1/35.5); off here like the emulator demo.
  await setAdminMfaRequired(false);
});

afterAll(async () => {
  await Promise.all([survivor, other, staff].map((c) => deleteApp(c.app)));
});

describe("sendSupportMessage", () => {
  it("opens a case with a case number, a hidden link, and the first message", async () => {
    const survivorUid = await signInAs(survivor, "survivor", "survivor");

    const result = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "  I need help  ", anonymous: true });

    expect(result.caseNumber).toMatch(/^CASE-[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{6}$/);
    const caseDoc = (await supportCase(result.caseId).get()).data();
    expect(Object.keys(caseDoc ?? {}).sort()).toEqual(["caseNumber", "createdAt", "displayName", "lastMessageAt", "status"]);
    expect(caseDoc).toMatchObject({ caseNumber: result.caseNumber, status: "open", displayName: null });
    expect(caseDoc?.createdAt).toBeInstanceOf(Timestamp);
    expect(caseDoc?.lastMessageAt).toBeInstanceOf(Timestamp);
    const link = (await adminDb().collection("caseLinks").doc(result.caseId).get()).data();
    expect(Object.keys(link ?? {}).sort()).toEqual(["createdAt", "survivorUid"]);
    expect(link?.survivorUid).toBe(survivorUid);
    const reservation = await adminDb().collection("supportCaseNumbers").doc(result.caseNumber).get();
    expect(reservation.data()).toEqual({ caseId: result.caseId });
    const message = (await supportCase(result.caseId).collection("messages").doc("m-1").get()).data();
    expect(Object.keys(message ?? {}).sort()).toEqual(["body", "fromStaff", "sentAt"]);
    expect(message).toMatchObject({ body: "I need help", fromStaff: false });
    expect(message?.sentAt).toBeInstanceOf(Timestamp);
  });

  it("adds a second message to the same case without touching its creation time", async () => {
    await signInAs(survivor, "survivor", "survivor");
    const first = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "First", anonymous: true });
    const before = (await supportCase(first.caseId).get()).data();

    const second = await send(survivor, { caseId: first.caseId, clientMessageId: "m-2", text: "Second", anonymous: true });

    expect(second).toEqual(first);
    expect((await adminDb().collection("supportCases").get()).size).toBe(1);
    expect((await messages(first.caseId)).size).toBe(2);
    const after = (await supportCase(first.caseId).get()).data();
    expect((after?.createdAt as Timestamp).isEqual(before?.createdAt as Timestamp)).toBe(true);
    expect((after?.lastMessageAt as Timestamp).toMillis()).toBeGreaterThanOrEqual((before?.lastMessageAt as Timestamp).toMillis());
  });

  it("answers not-found for another survivor's case or an unknown case, and writes nothing", async () => {
    await signInAs(survivor, "survivor", "survivor");
    await signInAs(other, "other", "survivor");
    const owned = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "Mine", anonymous: true });

    await expectCallableError(
      send(other, { caseId: owned.caseId, clientMessageId: "m-2", text: "Not mine", anonymous: true }),
      "not-found",
    );
    await expectCallableError(
      send(other, { caseId: "no-such-case", clientMessageId: "m-3", text: "Unknown", anonymous: true }),
      "not-found",
    );

    expect((await messages(owned.caseId)).size).toBe(1);
    expect((await supportCase("no-such-case").get()).exists).toBe(false);
  });

  it("stores a retried message once, also when the first send of a case is retried", async () => {
    await signInAs(survivor, "survivor", "survivor");
    const first = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "Hello", anonymous: true });
    const retriedOpen = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "Hello", anonymous: true });
    await send(survivor, { caseId: first.caseId, clientMessageId: "m-2", text: "Again", anonymous: true });
    const retried = await send(survivor, { caseId: first.caseId, clientMessageId: "m-2", text: "Again", anonymous: true });

    expect(retriedOpen).toEqual(first);
    expect(retried).toEqual(first);
    expect((await adminDb().collection("supportCases").get()).size).toBe(1);
    expect((await adminDb().collection("supportCaseNumbers").get()).size).toBe(1);
    expect((await messages(first.caseId)).docs.map((doc) => doc.id).sort()).toEqual(["m-1", "m-2"]);
  });

  it("requires a typed name when anonymity is off", async () => {
    await signInAs(survivor, "survivor", "survivor");
    for (const displayName of [undefined, "", "   ", 42, "x".repeat(61)]) {
      await expectCallableError(
        send(survivor, { caseId: null, clientMessageId: "m-1", text: "Hello", anonymous: false, displayName }),
        "invalid-argument",
      );
    }
    expect((await adminDb().collection("supportCases").get()).size).toBe(0);

    const result = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "Hello", anonymous: false, displayName: "  Sam  " });

    expect((await supportCase(result.caseId).get()).get("displayName")).toBe("Sam");
  });

  it("clears the case's name on an anonymous send, ignoring any name sent with it", async () => {
    await signInAs(survivor, "survivor", "survivor");
    const result = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "Hi", anonymous: false, displayName: "Sam" });

    await send(survivor, { caseId: result.caseId, clientMessageId: "m-2", text: "Hi", anonymous: true, displayName: "Ignored" });

    expect((await supportCase(result.caseId).get()).get("displayName")).toBeNull();
  });

  it.each([
    ["an empty message", { clientMessageId: "m-1", text: "   ", anonymous: true }],
    ["a message over 4000 characters", { clientMessageId: "m-1", text: "x".repeat(4001), anonymous: true }],
    ["a malformed client message id", { clientMessageId: "bad id!", text: "Hello", anonymous: true }],
    ["a missing anonymous flag", { clientMessageId: "m-1", text: "Hello" }],
    ["a malformed case id", { caseId: "a/b", clientMessageId: "m-1", text: "Hello", anonymous: true }],
  ])("rejects %s", async (_label, data) => {
    await signInAs(survivor, "survivor", "survivor");

    await expectCallableError(send(survivor, { caseId: null, ...data }), "invalid-argument");

    expect((await adminDb().collection("supportCases").get()).size).toBe(0);
  });

  it("accepts a message of exactly 4000 characters", async () => {
    await signInAs(survivor, "survivor", "survivor");

    const result = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "x".repeat(4000), anonymous: true });

    expect((await supportCase(result.caseId).collection("messages").doc("m-1").get()).get("body")).toHaveLength(4000);
  });

  it.each(["trusted", "admin"])("rejects a %s caller", async (role) => {
    await signInAs(staff, role, role);

    await expectCallableError(send(staff, { caseId: null, clientMessageId: "m-1", text: "Hello", anonymous: true }), "permission-denied");
  });

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(send(survivor, { caseId: null, clientMessageId: "m-1", text: "Hello", anonymous: true }), "unauthenticated");
  });
});

describe("replySupportMessage", () => {
  async function openCase(): Promise<{ survivorUid: string; caseId: string }> {
    const survivorUid = await signInAs(survivor, "survivor", "survivor");
    const { caseId } = await send(survivor, { caseId: null, clientMessageId: "m-1", text: "Help", anonymous: true });
    return { survivorUid, caseId };
  }

  it("stores the staff reply, notifies the survivor, and audits it without the text", async () => {
    const { survivorUid, caseId } = await openCase();
    const adminUid = await signInAs(staff, "admin", "admin");
    const before = (await supportCase(caseId).get()).get("lastMessageAt") as Timestamp;

    const result = await reply(staff, { caseId, clientMessageId: "r-1", text: "  We are here  " });

    expect(result.data).toEqual({ ok: true });
    const message = (await supportCase(caseId).collection("messages").doc("r-1").get()).data();
    expect(message).toMatchObject({ body: "We are here", fromStaff: true });
    expect(message?.sentAt).toBeInstanceOf(Timestamp);
    const after = (await supportCase(caseId).get()).get("lastMessageAt") as Timestamp;
    expect(after.toMillis()).toBeGreaterThanOrEqual(before.toMillis());

    const inbox = await adminDb().collection(`users/${survivorUid}/inbox`).get();
    expect(inbox.docs.map((doc) => doc.id)).toEqual([`${caseId}_r-1`]);
    const entry = inbox.docs[0].data();
    expect(Object.keys(entry).sort()).toEqual(["conversationId", "createdAt", "read", "type"]);
    expect(entry).toMatchObject({ type: "new_message", conversationId: caseId, read: false });

    const audit = await adminDb().collection("auditLog").get();
    expect(audit.size).toBe(1);
    const auditEntry = audit.docs[0].data();
    expect(Object.keys(auditEntry).sort()).toEqual(["action", "actorUid", "at", "caseId"]);
    expect(auditEntry).toMatchObject({ action: "supportReply", actorUid: adminUid, caseId });
  });

  it("refuses a password-only staff member once two-step verification is required", async () => {
    const { caseId } = await openCase();
    await signInAs(staff, "admin", "admin");
    await setAdminMfaRequired(null);

    await expectCallableError(reply(staff, { caseId, clientMessageId: "r-1", text: "Reply" }), "permission-denied");
    expect((await supportCase(caseId).collection("messages").doc("r-1").get()).exists).toBe(false);

    await callWithSecondFactor(staff, "replySupportMessage", { caseId, clientMessageId: "r-1", text: "Reply" });
    expect((await supportCase(caseId).collection("messages").doc("r-1").get()).exists).toBe(true);
  });

  it("stores a retried reply, its inbox entry and audit entry once", async () => {
    const { survivorUid, caseId } = await openCase();
    await signInAs(staff, "admin", "admin");

    await reply(staff, { caseId, clientMessageId: "r-1", text: "Reply" });
    await reply(staff, { caseId, clientMessageId: "r-1", text: "Reply" });

    expect((await messages(caseId)).size).toBe(2);
    expect((await adminDb().collection(`users/${survivorUid}/inbox`).get()).size).toBe(1);
    expect((await adminDb().collection("auditLog").get()).size).toBe(1);
  });

  it.each(["survivor", "trusted"])("rejects a %s caller", async (role) => {
    const { caseId } = await openCase();
    await signInAs(staff, role, role);

    await expectCallableError(reply(staff, { caseId, clientMessageId: "r-1", text: "Reply" }), "permission-denied");

    expect((await messages(caseId)).size).toBe(1);
    expect((await adminDb().collection("auditLog").get()).size).toBe(0);
  });

  it("answers not-found for an unknown case", async () => {
    await signInAs(staff, "admin", "admin");

    await expectCallableError(reply(staff, { caseId: "no-such-case", clientMessageId: "r-1", text: "Reply" }), "not-found");

    expect((await adminDb().collection("auditLog").get()).size).toBe(0);
  });

  it("rejects an empty reply", async () => {
    const { caseId } = await openCase();
    await signInAs(staff, "admin", "admin");

    await expectCallableError(reply(staff, { caseId, clientMessageId: "r-1", text: " " }), "invalid-argument");
  });

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(reply(staff, { caseId: "case", clientMessageId: "r-1", text: "Reply" }), "unauthenticated");
  });
});
