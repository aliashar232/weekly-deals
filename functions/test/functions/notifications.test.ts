import { QuerySnapshot } from "firebase-admin/firestore";
import type { BatchResponse } from "firebase-admin/messaging";
import { deadTokens, NotificationType, pushPayload, recipientsOf } from "../../src/notificationPayloads";
import { adminDb, clearEmulators } from "../support/emulator";

const SURVIVOR = "survivor-uid";
const TRUSTED = "trusted-uid";
const CIPHERTEXT = "A".repeat(40);

/** Polls until the trigger has written the inbox entry, or gives up after a few seconds. */
async function waitForInbox(uid: string, expected: number): Promise<QuerySnapshot> {
  for (let attempt = 0; attempt < 40; attempt += 1) {
    const snapshot = await adminDb().collection(`users/${uid}/inbox`).get();
    if (snapshot.size >= expected) return snapshot;
    await new Promise((resolve) => setTimeout(resolve, 250));
  }
  return adminDb().collection(`users/${uid}/inbox`).get();
}

async function sendMessage(conversationId: string, messageId: string, senderUid: string): Promise<void> {
  await adminDb().doc(`conversations/${conversationId}/messages/${messageId}`).set({
    senderUid,
    body: CIPHERTEXT,
    sentAt: new Date(),
  });
}

describe("notification helpers", () => {
  it("notifies every member except the sender, once each", () => {
    expect(recipientsOf([SURVIVOR, TRUSTED, TRUSTED], TRUSTED)).toEqual([SURVIVOR]);
  });

  it("ignores a malformed member list", () => {
    expect(recipientsOf(undefined, TRUSTED)).toEqual([]);
    expect(recipientsOf([42, "", null], TRUSTED)).toEqual([]);
  });

  it("builds a data-only push that carries only the type", () => {
    const payload = pushPayload(NotificationType.NEW_MESSAGE);
    expect(payload).toEqual({ data: { type: "new_message" }, android: { priority: "high" } });
    expect(payload).not.toHaveProperty("notification");
  });

  it("marks only permanently invalid tokens as dead", () => {
    const response = {
      successCount: 1,
      failureCount: 2,
      responses: [
        { success: true, messageId: "m-1" },
        { success: false, error: { code: "messaging/registration-token-not-registered" } },
        { success: false, error: { code: "messaging/internal-error" } },
      ],
    } as unknown as BatchResponse;
    expect(deadTokens(["live", "gone", "flaky"], response)).toEqual(["gone"]);
  });
});

describe("onMessageCreated", () => {
  beforeEach(async () => {
    await clearEmulators();
    await adminDb().doc("conversations/conv-1").set({ members: [SURVIVOR, TRUSTED], kind: "TRUSTED", archived: false });
  });

  it("gives the other member an inbox entry with no message text", async () => {
    await sendMessage("conv-1", "msg-1", TRUSTED);

    const inbox = await waitForInbox(SURVIVOR, 1);
    expect(inbox.size).toBe(1);
    const entry = inbox.docs[0];
    expect(entry.id).toBe("conv-1_msg-1");
    expect(Object.keys(entry.data()).sort()).toEqual(["conversationId", "createdAt", "read", "type"]);
    expect(entry.get("type")).toBe("new_message");
    expect(entry.get("conversationId")).toBe("conv-1");
    expect(entry.get("read")).toBe(false);
  });

  it("does not notify the sender", async () => {
    await sendMessage("conv-1", "msg-1", TRUSTED);
    await waitForInbox(SURVIVOR, 1);

    const senderInbox = await adminDb().collection(`users/${TRUSTED}/inbox`).get();
    expect(senderInbox.size).toBe(0);
  });

  it("adds one entry per message, in both directions", async () => {
    await sendMessage("conv-1", "msg-1", TRUSTED);
    await sendMessage("conv-1", "msg-2", TRUSTED);
    await sendMessage("conv-1", "msg-3", SURVIVOR);

    expect((await waitForInbox(SURVIVOR, 2)).size).toBe(2);
    expect((await waitForInbox(TRUSTED, 1)).size).toBe(1);
  });

  it("ignores a message from someone outside the conversation", async () => {
    await sendMessage("conv-1", "msg-1", "stranger-uid");
    // Give the trigger time to run before checking that it wrote nothing.
    await new Promise((resolve) => setTimeout(resolve, 2000));

    expect((await adminDb().collection(`users/${SURVIVOR}/inbox`).get()).size).toBe(0);
    expect((await adminDb().collection(`users/${TRUSTED}/inbox`).get()).size).toBe(0);
  });
});
