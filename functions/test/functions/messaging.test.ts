import { generateKeyPairSync, createHash } from "node:crypto";
import { deleteApp } from "firebase/app";
import { createUserWithEmailAndPassword, signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { FieldValue, Timestamp } from "firebase-admin/firestore";
import {
  adminDb,
  clearEmulators,
  Client,
  client,
  expectCallableError,
  fakeEmail,
  signInAs,
  TEST_PASSWORD,
} from "../support/emulator";

let survivor: Client;
let trusted: Client;

function publicKey(): string {
  const pair = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  return pair.publicKey.export({ type: "spki", format: "der" }).toString("base64");
}

async function createAccountWithRole(c: Client, role: "survivor" | "trusted"): Promise<string> {
  // A trusted person now signs up with an invite code (completeSignUp.test.ts), so here the
  // trusted account gets its claim directly and redeems invites through acceptTrustedContactInvite.
  if (role === "trusted") return signInAs(c, "trusted", "trusted");
  const result = await createUserWithEmailAndPassword(c.auth, fakeEmail(role), TEST_PASSWORD);
  await httpsCallable(c.functions, "completeSignUp")({ role });
  await result.user.getIdToken(true);
  return result.user.uid;
}

beforeAll(() => {
  survivor = client();
  trusted = client();
});

beforeEach(async () => {
  await signOut(survivor.auth);
  await signOut(trusted.auth);
  await clearEmulators();
});

afterAll(async () => {
  await deleteApp(survivor.app);
  await deleteApp(trusted.app);
});

describe("trusted-contact pairing", () => {
  it("creates a one-use invite, conversation, and pairing for the two roles", async () => {
    const survivorUid = await createAccountWithRole(survivor, "survivor");
    const trustedUid = await createAccountWithRole(trusted, "trusted");
    const createInvite = httpsCallable(survivor.functions, "createTrustedContactInvite");
    const acceptInvite = httpsCallable(trusted.functions, "acceptTrustedContactInvite");
    const listPairings = httpsCallable(survivor.functions, "listTrustedContactPairings");

    const invite = await createInvite({ contactId: "local-contact-1", publicKey: publicKey() });
    const code = (invite.data as { code: string }).code;
    expect(code).toMatch(/^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}$/);

    const accepted = await acceptInvite({ code: `${code.slice(0, 4)}-${code.slice(4)}`, publicKey: publicKey() });
    const result = accepted.data as { pairingId: string; conversationId: string; partnerUid: string; partnerPublicKey: string };
    expect(result.partnerUid).toBe(survivorUid);
    expect(result.pairingId).toBe(`${survivorUid}:${trustedUid}`);
    expect(result.conversationId).toBe(result.pairingId);
    expect(result.partnerPublicKey).toBeTruthy();

    const pairing = await adminDb().collection("pairings").doc(result.pairingId).get();
    expect(pairing.data()).toMatchObject({
      survivorUid,
      trustedUid,
      status: "accepted",
      contactId: "local-contact-1",
      conversationId: result.conversationId,
    });
    const conversation = await adminDb().collection("conversations").doc(result.conversationId).get();
    expect(conversation.data()?.members).toEqual([survivorUid, trustedUid]);
    expect(conversation.data()?.kind).toBe("TRUSTED");

    const listed = await listPairings(null);
    expect((listed.data as { pairings: Array<{ conversationId: string; contactId: string }> }).pairings).toEqual([
      expect.objectContaining({ conversationId: result.conversationId, contactId: "local-contact-1" }),
    ]);
    const trustedListed = await httpsCallable(trusted.functions, "listTrustedContactPairings")();
    expect((trustedListed.data as { pairings: Array<{ partnerUid: string; conversationId: string }> }).pairings)
      .toEqual([expect.objectContaining({
        partnerUid: survivorUid,
        conversationId: result.conversationId,
        partnerLastSeenAt: null,
      })]);

    const inviteId = createHash("sha256").update(code).digest("hex");
    expect((await adminDb().collection("invites").doc(inviteId).get()).data()?.status).toBe("accepted");
  });

  it("allows the trusted account to safely retry redemption of its own accepted invite", async () => {
    await createAccountWithRole(survivor, "survivor");
    await createAccountWithRole(trusted, "trusted");
    const invite = await httpsCallable(survivor.functions, "createTrustedContactInvite")({
      contactId: "contact-2",
      publicKey: publicKey(),
    });
    const code = (invite.data as { code: string }).code;
    const accept = httpsCallable(trusted.functions, "acceptTrustedContactInvite");
    const first = (await accept({ code, publicKey: publicKey() })).data as { conversationId: string };
    const second = (await accept({ code, publicKey: publicKey() })).data as { conversationId: string };
    expect(second.conversationId).toBe(first.conversationId);
  });

  it("rejects invite operations from the wrong role and malformed or unknown codes", async () => {
    await createAccountWithRole(survivor, "survivor");
    await createAccountWithRole(trusted, "trusted");
    await expectCallableError(
      httpsCallable(trusted.functions, "createTrustedContactInvite")({ contactId: "contact-3", publicKey: publicKey() }),
      "permission-denied",
    );
    await expectCallableError(
      httpsCallable(survivor.functions, "acceptTrustedContactInvite")({ code: "not a code", publicKey: publicKey() }),
      "permission-denied",
    );
    await expectCallableError(
      httpsCallable(trusted.functions, "acceptTrustedContactInvite")({ code: "not a code", publicKey: publicKey() }),
      "invalid-argument",
    );
    await expectCallableError(
      httpsCallable(trusted.functions, "acceptTrustedContactInvite")({ code: "ABCDEFGH", publicKey: publicKey() }),
      "not-found",
    );
  });

  it("rejects malformed public keys and prevents an invite from being reused by another account", async () => {
    await createAccountWithRole(survivor, "survivor");
    await createAccountWithRole(trusted, "trusted");
    const createInvite = httpsCallable(survivor.functions, "createTrustedContactInvite");
    await expectCallableError(createInvite({ contactId: "contact-4", publicKey: "not-a-key" }), "invalid-argument");
    const invite = await createInvite({ contactId: "contact-4", publicKey: publicKey() });
    const code = (invite.data as { code: string }).code;
    await httpsCallable(trusted.functions, "acceptTrustedContactInvite")({ code, publicKey: publicKey() });

    const other = client();
    try {
      await createAccountWithRole(other, "trusted");
      await expectCallableError(
        httpsCallable(other.functions, "acceptTrustedContactInvite")({ code, publicKey: publicKey() }),
        "failed-precondition",
      );
    } finally {
      await deleteApp(other.app);
    }
  });

  it("rejects expired codes and rate-limits repeated redemption attempts", async () => {
    await createAccountWithRole(survivor, "survivor");
    await createAccountWithRole(trusted, "trusted");
    const invite = await httpsCallable(survivor.functions, "createTrustedContactInvite")({
      contactId: "contact-expired",
      publicKey: publicKey(),
    });
    const code = (invite.data as { code: string }).code;
    const inviteId = createHash("sha256").update(code).digest("hex");
    await adminDb().collection("invites").doc(inviteId).update({ expiresAt: Timestamp.fromMillis(Date.now() - 1000) });
    const accept = httpsCallable(trusted.functions, "acceptTrustedContactInvite");
    await expectCallableError(accept({ code, publicKey: publicKey() }), "deadline-exceeded");

    for (let attempt = 0; attempt < 9; attempt += 1) {
      await expectCallableError(accept({ code: "ABCDEFGH", publicKey: publicKey() }), "not-found");
    }
    await expectCallableError(accept({ code: "ABCDEFGH", publicKey: publicKey() }), "resource-exhausted");
  });

  it("shows the trusted account the survivor's last-seen time only while the survivor shares it", async () => {
    const survivorUid = await createAccountWithRole(survivor, "survivor");
    await createAccountWithRole(trusted, "trusted");
    const invite = await httpsCallable(survivor.functions, "createTrustedContactInvite")({
      contactId: "contact-seen",
      publicKey: publicKey(),
    });
    const code = (invite.data as { code: string }).code;
    await httpsCallable(trusted.functions, "acceptTrustedContactInvite")({ code, publicKey: publicKey() });
    type Listed = { pairings: Array<{ partnerUid: string; partnerLastSeenAt: number | null }> };
    const trustedSees = async () =>
      ((await httpsCallable(trusted.functions, "listTrustedContactPairings")()).data as Listed).pairings;
    const presence = adminDb().collection("presence").doc(survivorUid);

    expect(await trustedSees()).toEqual([expect.objectContaining({ partnerUid: survivorUid, partnerLastSeenAt: null })]);

    // A stored time is ignored while sharing is off.
    await presence.set({ shareLastSeen: false, lastSeenAt: Timestamp.fromMillis(1_700_000_000_000) });
    expect((await trustedSees())[0].partnerLastSeenAt).toBeNull();

    // Sharing on but nothing recorded yet.
    await httpsCallable(survivor.functions, "lastSeenSharing")({ enabled: true });
    await presence.update({ lastSeenAt: FieldValue.delete() });
    expect((await trustedSees())[0].partnerLastSeenAt).toBeNull();

    const before = Date.now() - 60_000;
    await httpsCallable(survivor.functions, "recordLastSeen")({});
    const seen = (await trustedSees())[0].partnerLastSeenAt;
    expect(typeof seen).toBe("number");
    expect(seen).toBeGreaterThan(before);
    const survivorListed = (await httpsCallable(survivor.functions, "listTrustedContactPairings")()).data as Listed;
    expect(survivorListed.pairings[0].partnerLastSeenAt).toBeNull();

    await httpsCallable(survivor.functions, "lastSeenSharing")({ enabled: false });
    expect((await trustedSees())[0].partnerLastSeenAt).toBeNull();
  });
});
