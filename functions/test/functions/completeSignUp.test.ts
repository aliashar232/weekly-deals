import { createHash, generateKeyPairSync } from "node:crypto";
import { deleteApp } from "firebase/app";
import { createUserWithEmailAndPassword, signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import {
  adminDb,
  clearEmulators,
  Client,
  client,
  expectCallableError,
  fakeEmail,
  getClaims,
  signInAs,
  TEST_PASSWORD,
} from "../support/emulator";

let c: Client;
let survivor: Client;
const completeSignUp = (data: unknown) => httpsCallable(c.functions, "completeSignUp")(data);

async function signUpNewUser(): Promise<string> {
  const credential = await createUserWithEmailAndPassword(c.auth, fakeEmail("new"), TEST_PASSWORD);
  return credential.user.uid;
}

function publicKey(): string {
  const pair = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  return pair.publicKey.export({ type: "spki", format: "der" }).toString("base64");
}

/** Signs in a survivor on the second client and has them create an invite code. */
async function createInvite(): Promise<{ code: string; survivorUid: string; survivorKey: string }> {
  const survivorUid = await signInAs(survivor, "survivor", "survivor");
  const survivorKey = publicKey();
  const result = await httpsCallable(survivor.functions, "createTrustedContactInvite")({
    contactId: "local-contact-1",
    publicKey: survivorKey,
  });
  return { code: (result.data as { code: string }).code, survivorUid, survivorKey };
}

function inviteDoc(code: string) {
  return adminDb().collection("invites").doc(createHash("sha256").update(code).digest("hex"));
}

async function expectNoRole(uid: string): Promise<void> {
  expect(await getClaims(uid)).toBeUndefined();
  expect((await adminDb().collection("users").doc(uid).get()).exists).toBe(false);
}

beforeAll(() => {
  c = client();
  survivor = client();
});

beforeEach(async () => {
  await signOut(c.auth);
  await signOut(survivor.auth);
  await clearEmulators();
});

afterAll(async () => {
  await deleteApp(c.app);
  await deleteApp(survivor.app);
});

describe("completeSignUp", () => {
  it("gives a new account the survivor role", async () => {
    const uid = await signUpNewUser();

    const result = await completeSignUp({ role: "survivor" });

    expect(result.data).toEqual({ role: "survivor" });
    expect(Object.keys(result.data as object)).toEqual(["role"]);
    const claims = await getClaims(uid);
    expect(claims).toEqual({ role: "survivor" });
    const doc = await adminDb().collection("users").doc(uid).get();
    expect(doc.data()?.role).toBe("survivor");
    expect(doc.data()?.createdAt).toBeInstanceOf(Timestamp);
  });

  it("stores no email or other personal data in the users doc", async () => {
    const uid = await signUpNewUser();

    await completeSignUp({ role: "survivor" });

    const doc = await adminDb().collection("users").doc(uid).get();
    expect(Object.keys(doc.data() ?? {}).sort()).toEqual(["createdAt", "role"]);
  });

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(completeSignUp({ role: "survivor" }), "unauthenticated");
  });

  it.each([
    ["an unknown role", { role: "superuser" }],
    ["a role with different case", { role: "Survivor" }],
    ["a missing role", {}],
    ["a non-string role", { role: 1 }],
    ["no data", null],
  ])("rejects %s", async (_label, data) => {
    const uid = await signUpNewUser();

    await expectCallableError(completeSignUp(data), "invalid-argument");

    expect(await getClaims(uid)).toBeUndefined();
    expect((await adminDb().collection("users").doc(uid).get()).exists).toBe(false);
  });

  it("refuses to grant the admin role", async () => {
    const uid = await signUpNewUser();

    await expectCallableError(completeSignUp({ role: "admin" }), "invalid-argument");

    expect(await getClaims(uid)).toBeUndefined();
    expect((await adminDb().collection("users").doc(uid).get()).exists).toBe(false);
  });

  it("refuses a second call while the token is still stale", async () => {
    const uid = await signUpNewUser();
    await completeSignUp({ role: "survivor" });

    await expectCallableError(completeSignUp({ role: "survivor" }), "already-exists");

    expect(await getClaims(uid)).toEqual({ role: "survivor" });
  });

  it("refuses a second call after the token is refreshed", async () => {
    const uid = await signUpNewUser();
    await completeSignUp({ role: "survivor" });
    await c.auth.currentUser?.getIdToken(true);

    await expectCallableError(completeSignUp({ role: "survivor" }), "already-exists");

    expect(await getClaims(uid)).toEqual({ role: "survivor" });
    const doc = await adminDb().collection("users").doc(uid).get();
    expect(doc.data()?.role).toBe("survivor");
  });

  it("rejects a survivor sign-up that carries an invite code", async () => {
    const { code } = await createInvite();
    const uid = await signUpNewUser();

    await expectCallableError(completeSignUp({ role: "survivor", inviteCode: code }), "invalid-argument");

    await expectNoRole(uid);
    expect((await inviteDoc(code).get()).data()?.status).toBe("pending");
  });

  it("refuses an account that already has the admin role", async () => {
    const uid = await signInAs(c, "admin", "admin");

    await expectCallableError(completeSignUp({ role: "survivor" }), "already-exists");

    expect(await getClaims(uid)).toEqual({ role: "admin" });
  });
});

describe("completeSignUp for a trusted person", () => {
  it("creates the trusted account and its pairing in one step", async () => {
    const { code, survivorUid, survivorKey } = await createInvite();
    const uid = await signUpNewUser();
    const myKey = publicKey();

    const result = await completeSignUp({ role: "trusted", inviteCode: `${code.slice(0, 4)}-${code.slice(4)}`, publicKey: myKey });

    const data = result.data as { role: string; pairing: { pairingId: string; conversationId: string } };
    expect(data).toEqual({
      role: "trusted",
      pairing: {
        pairingId: expect.any(String),
        conversationId: expect.any(String),
        partnerUid: survivorUid,
        partnerPublicKey: survivorKey,
        myPublicKey: myKey,
      },
    });
    expect(await getClaims(uid)).toEqual({ role: "trusted" });
    const userDoc = await adminDb().collection("users").doc(uid).get();
    expect(Object.keys(userDoc.data() ?? {}).sort()).toEqual(["createdAt", "role"]);
    expect(userDoc.data()?.role).toBe("trusted");
    const pairing = await adminDb().collection("pairings").doc(data.pairing.pairingId).get();
    expect(pairing.data()).toMatchObject({
      survivorUid,
      trustedUid: uid,
      status: "accepted",
      contactId: "local-contact-1",
      conversationId: data.pairing.conversationId,
    });
    const conversation = await adminDb().collection("conversations").doc(data.pairing.conversationId).get();
    expect(conversation.data()?.members).toEqual([survivorUid, uid]);
    expect((await inviteDoc(code).get()).data()).toMatchObject({ status: "accepted", trustedUid: uid });
  });

  it("writes the pairing in the client format keyed by survivor and trusted uid", async () => {
    const { code, survivorUid } = await createInvite();
    const uid = await signUpNewUser();

    const result = await completeSignUp({ role: "trusted", inviteCode: code, publicKey: publicKey() });

    const expectedId = `${survivorUid}:${uid}`;
    const data = result.data as { pairing: { pairingId: string; conversationId: string } };
    expect(data.pairing.pairingId).toBe(expectedId);
    expect(data.pairing.conversationId).toBe(expectedId);
    const pairing = await adminDb().collection("pairings").doc(expectedId).get();
    expect(pairing.data()).toMatchObject({
      survivorUid,
      trustedUid: uid,
      status: "accepted",
      conversationId: expectedId,
      inviteId: inviteDoc(code).id,
    });
    const conversation = await adminDb().collection("conversations").doc(expectedId).get();
    expect(conversation.data()).toMatchObject({
      members: [survivorUid, uid],
      kind: "TRUSTED",
      pairingId: expectedId,
      archived: false,
    });
  });

  it.each([
    ["no invite code", () => ({ role: "trusted", publicKey: publicKey() })],
    ["a malformed invite code", () => ({ role: "trusted", inviteCode: "not a code", publicKey: publicKey() })],
    ["no public key", () => ({ role: "trusted", inviteCode: "ABCDEFGH" })],
    ["a malformed public key", () => ({ role: "trusted", inviteCode: "ABCDEFGH", publicKey: "not-a-key" })],
  ])("rejects %s", async (_label, data) => {
    const uid = await signUpNewUser();

    await expectCallableError(completeSignUp(data()), "invalid-argument");

    await expectNoRole(uid);
  });

  it("rejects an unknown invite code and leaves no role or pairing", async () => {
    const { code } = await createInvite();
    const uid = await signUpNewUser();
    const unknown = code === "ABCDEFGH" ? "HGFEDCBA" : "ABCDEFGH";

    await expectCallableError(completeSignUp({ role: "trusted", inviteCode: unknown, publicKey: publicKey() }), "not-found");

    await expectNoRole(uid);
    expect((await inviteDoc(code).get()).data()?.status).toBe("pending");
    expect((await adminDb().collection("pairings").get()).size).toBe(0);
  });

  it("rejects an expired invite code and leaves the invite pending", async () => {
    const { code } = await createInvite();
    await inviteDoc(code).update({ expiresAt: Timestamp.fromMillis(Date.now() - 1000) });
    const uid = await signUpNewUser();

    await expectCallableError(completeSignUp({ role: "trusted", inviteCode: code, publicKey: publicKey() }), "deadline-exceeded");

    await expectNoRole(uid);
    expect((await inviteDoc(code).get()).data()).toMatchObject({ status: "pending", trustedUid: "", trustedPublicKey: "" });
    expect((await adminDb().collection("pairings").get()).size).toBe(0);
    expect((await adminDb().collection("conversations").get()).size).toBe(0);
  });

  it("rejects an invite code that was already used and leaves the first pairing alone", async () => {
    const { code } = await createInvite();
    const firstUid = await signUpNewUser();
    await completeSignUp({ role: "trusted", inviteCode: code, publicKey: publicKey() });
    const secondUid = await signUpNewUser();

    await expectCallableError(completeSignUp({ role: "trusted", inviteCode: code, publicKey: publicKey() }), "failed-precondition");

    await expectNoRole(secondUid);
    expect((await inviteDoc(code).get()).data()).toMatchObject({ status: "accepted", trustedUid: firstUid });
    expect((await adminDb().collection("pairings").get()).size).toBe(1);
  });
});
