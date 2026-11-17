import { getStorage } from "firebase-admin/storage";
import { Timestamp } from "firebase-admin/firestore";
import { deleteExpiredMessages } from "../../src/messageExpiry";
import { deleteMessageAudio } from "../../src/voiceCleanup";
import { adminDb, clearEmulators } from "../support/emulator";

/** Server deletion of disappearing messages (backlog 18.2); the scheduler only calls this helper. */
const SURVIVOR = "survivor-uid";
const TRUSTED = "trusted-uid";
const CIPHERTEXT = "A".repeat(40);
const HOUR_MS = 60 * 60 * 1000;
const T0 = Date.now();

async function sendMessage(path: string, senderUid: string, expiresAtMs?: number): Promise<void> {
  await adminDb().doc(path).set({
    senderUid,
    body: CIPHERTEXT,
    sentAt: new Date(T0),
    ...(expiresAtMs === undefined ? {} : { expiresAt: Timestamp.fromMillis(expiresAtMs) }),
  });
}

async function exists(path: string): Promise<boolean> {
  return (await adminDb().doc(path).get()).exists;
}

/** Polls until onMessageCreated has written [expected] inbox entries, or gives up after a few seconds. */
async function waitForInbox(uid: string, expected: number): Promise<number> {
  for (let attempt = 0; attempt < 40; attempt += 1) {
    const size = (await adminDb().collection(`users/${uid}/inbox`).get()).size;
    if (size >= expected) return size;
    await new Promise((resolve) => setTimeout(resolve, 250));
  }
  return (await adminDb().collection(`users/${uid}/inbox`).get()).size;
}

describe("deleteExpiredMessages", () => {
  beforeEach(async () => {
    await clearEmulators();
  });

  it("deletes the expired sender's audio, preserves another sender's file, and accepts missing audio", async () => {
    const id = "voice-12345678-1234-4234-8234-123456789abc";
    adminDb();
    const bucket = getStorage().bucket();
    const owned = bucket.file(`voiceNotes/voice-chat/${TRUSTED}/${id}`);
    const unrelated = bucket.file(`voiceNotes/voice-chat/${SURVIVOR}/${id}`);
    await Promise.all([owned.save(Buffer.alloc(64), { resumable: false }), unrelated.save(Buffer.alloc(64), { resumable: false })]);
    const path = `conversations/voice-chat/messages/${id}`;
    await sendMessage(path, TRUSTED, T0 + HOUR_MS);

    expect(await deleteExpiredMessages(new Date(T0 + HOUR_MS))).toBe(1);
    expect(await exists(path)).toBe(false);
    expect((await owned.exists())[0]).toBe(false);
    expect((await unrelated.exists())[0]).toBe(true);
    await unrelated.delete();

    await sendMessage(path, TRUSTED, T0 + HOUR_MS);
    expect(await deleteExpiredMessages(new Date(T0 + HOUR_MS))).toBe(1);
  });

  it("cleans up audio when a deletion happens outside the sweep, as with TTL", async () => {
    adminDb();
    const id = "voice-87654321-4321-4321-8321-cba987654321";
    const object = getStorage().bucket().file(`voiceNotes/ttl-chat/${TRUSTED}/${id}`);
    await object.save(Buffer.alloc(64), { resumable: false });
    const path = `conversations/ttl-chat/messages/${id}`;
    await sendMessage(path, TRUSTED, T0 - HOUR_MS);
    await adminDb().doc(path).delete();
    // The trigger's first run can take several seconds to start in the emulator (its metadata
    // lookup has to time out first), so wait up to 25 s rather than 7.5 s.
    for (let attempt = 0; attempt < 100 && (await object.exists())[0]; attempt++) {
      await new Promise((resolve) => setTimeout(resolve, 250));
    }
    expect((await object.exists())[0]).toBe(false);
  }, 40_000);

  it("skips audio for a voice message with an invalid sender and still sweeps it and the next one", async () => {
    const bad = "conversations/bad-sender/messages/voice-12345678-1234-4234-8234-123456789abc";
    const good = "conversations/bad-sender/messages/later-message";
    await sendMessage(bad, "not/a/uid", T0 + HOUR_MS);
    await sendMessage(good, TRUSTED, T0 + HOUR_MS + 1);

    expect(await deleteExpiredMessages(new Date(T0 + HOUR_MS + 1))).toBe(2);
    expect(await exists(bad)).toBe(false);
    expect(await exists(good)).toBe(false);
  });

  it("never touches Storage for an invalid voice identity", async () => {
    const bucket = jest.spyOn(getStorage(), "bucket");
    try {
      const id = "voice-12345678-1234-4234-8234-123456789abc";
      await expect(deleteMessageAudio("chat", id, 42)).resolves.toBeUndefined();
      await expect(deleteMessageAudio("bad/chat", id, TRUSTED)).resolves.toBeUndefined();
      expect(bucket).not.toHaveBeenCalled();
    } finally {
      bucket.mockRestore();
    }
  });

  it("retains the expired message when Storage fails so the sweep can retry", async () => {
    const id = "voice-12345678-1234-4234-8234-123456789abc";
    const path = `conversations/failed-audio/messages/${id}`;
    await sendMessage(path, TRUSTED, T0 + HOUR_MS);
    const failure = jest.spyOn(getStorage(), "bucket").mockImplementationOnce(() => {
      throw new Error("Storage unavailable");
    });
    try {
      await expect(deleteExpiredMessages(new Date(T0 + HOUR_MS))).rejects.toThrow("Storage unavailable");
      expect(await exists(path)).toBe(true);
    } finally {
      failure.mockRestore();
    }
    expect(await deleteExpiredMessages(new Date(T0 + HOUR_MS))).toBe(1);
  });

  it("deletes only expired messages and their inbox entries", async () => {
    await adminDb().doc("conversations/conv-1").set({ members: [SURVIVOR, TRUSTED], kind: "TRUSTED", archived: false });
    await sendMessage("conversations/conv-1/messages/expired", TRUSTED, T0 + HOUR_MS);
    await sendMessage("conversations/conv-1/messages/later", TRUSTED, T0 + 3 * HOUR_MS);
    await sendMessage("conversations/conv-1/messages/plain", TRUSTED);
    expect(await waitForInbox(SURVIVOR, 3)).toBe(3);
    // The trigger copies the expiry so the inbox TTL policy can remove the entry too.
    const entry = await adminDb().doc(`users/${SURVIVOR}/inbox/conv-1_expired`).get();
    expect(entry.get("expiresAt")).toEqual(Timestamp.fromMillis(T0 + HOUR_MS));
    expect((await adminDb().doc(`users/${SURVIVOR}/inbox/conv-1_plain`).get()).get("expiresAt")).toBeUndefined();

    expect(await deleteExpiredMessages(new Date(T0 + 2 * HOUR_MS))).toBe(1);

    expect(await exists("conversations/conv-1/messages/expired")).toBe(false);
    expect(await exists(`users/${SURVIVOR}/inbox/conv-1_expired`)).toBe(false);
    expect(await exists("conversations/conv-1/messages/later")).toBe(true);
    expect(await exists(`users/${SURVIVOR}/inbox/conv-1_later`)).toBe(true);
    expect(await exists("conversations/conv-1/messages/plain")).toBe(true);
    expect(await exists(`users/${SURVIVOR}/inbox/conv-1_plain`)).toBe(true);
  });

  it("deletes a message whose expiry is exactly now, and nothing on a second run", async () => {
    await sendMessage("conversations/conv-2/messages/m-1", TRUSTED, T0 + HOUR_MS);

    expect(await deleteExpiredMessages(new Date(T0 + HOUR_MS))).toBe(1);
    expect(await deleteExpiredMessages(new Date(T0 + HOUR_MS))).toBe(0);
    expect(await exists("conversations/conv-2/messages/m-1")).toBe(false);
  });

  it("never deletes ordinary messages, support case messages or a non-timestamp expiry", async () => {
    await sendMessage("conversations/conv-3/messages/plain", SURVIVOR);
    await adminDb().doc("supportCases/case-1/messages/s-1").set({
      body: "hello",
      fromStaff: false,
      sentAt: new Date(T0),
      expiresAt: Timestamp.fromMillis(T0),
    });
    await adminDb().doc("conversations/conv-3/messages/number").set({
      senderUid: SURVIVOR,
      body: CIPHERTEXT,
      sentAt: new Date(T0),
      expiresAt: T0,
    });
    // Sorts after the skipped support message, which must not stop the sweep.
    await sendMessage("conversations/conv-3/messages/expired", SURVIVOR, T0 + 1);

    expect(await deleteExpiredMessages(new Date(T0 + HOUR_MS))).toBe(1);

    expect(await exists("conversations/conv-3/messages/plain")).toBe(true);
    expect(await exists("supportCases/case-1/messages/s-1")).toBe(true);
    expect(await exists("conversations/conv-3/messages/number")).toBe(true);
    expect(await exists("conversations/conv-3/messages/expired")).toBe(false);
  });

  it("deletes more expired messages than fit in one page or batch", async () => {
    // No conversation document, so onMessageCreated writes no inbox entries for these.
    const count = 520;
    for (let start = 0; start < count; start += 260) {
      const batch = adminDb().batch();
      for (let index = start; index < start + 260; index += 1) {
        batch.set(adminDb().doc(`conversations/conv-big/messages/m-${index}`), {
          senderUid: SURVIVOR,
          body: CIPHERTEXT,
          sentAt: new Date(T0),
          expiresAt: Timestamp.fromMillis(T0 + index),
        });
      }
      await batch.commit();
    }
    await sendMessage("conversations/conv-big/messages/kept", SURVIVOR, T0 + HOUR_MS);

    expect(await deleteExpiredMessages(new Date(T0 + count))).toBe(count);

    const left = await adminDb().collection("conversations/conv-big/messages").get();
    expect(left.docs.map((doc) => doc.id)).toEqual(["kept"]);
  });
});
