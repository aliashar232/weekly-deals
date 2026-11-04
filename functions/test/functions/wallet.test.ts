import { createHash } from "node:crypto";
import { deleteApp } from "firebase/app";
import { signOut } from "firebase/auth";
import { httpsCallable } from "firebase/functions";
import { Timestamp } from "firebase-admin/firestore";
import { adminDb, clearEmulators, Client, client, expectCallableError, signInAs } from "../support/emulator";

let c: Client;
const addSandboxFunds = (data: unknown) => httpsCallable(c.functions, "addSandboxFunds")(data);
const txIdFor = (uid: string, clientTxId: string) =>
  createHash("sha256").update(`wallet:${uid}:${clientTxId}`).digest("hex");
const wallet = (uid: string) => adminDb().collection("wallets").doc(uid);
const transactions = async (uid: string) => (await wallet(uid).collection("transactions").get()).docs;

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

describe("addSandboxFunds", () => {
  it("credits the balance and records one transaction", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    const result = await addSandboxFunds({ amountCents: 1250, clientTxId: "client-tx-1" });

    const txId = txIdFor(uid, "client-tx-1");
    expect(result.data).toEqual({ txId, balanceCents: 1250, credited: true });
    const stored = (await wallet(uid).get()).data();
    expect(stored).toEqual({ balanceCents: 1250, currency: "CAD", updatedAt: expect.any(Timestamp) });
    const [transaction] = await transactions(uid);
    expect(transaction.id).toBe(txId);
    expect(transaction.data()).toEqual({
      amountCents: 1250,
      type: "sandbox_topup",
      createdAt: expect.any(Timestamp),
      clientTxId: "client-tx-1",
    });
  });

  it("adds later top-ups to the existing balance", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    await addSandboxFunds({ amountCents: 1250, clientTxId: "client-tx-1" });
    const result = await addSandboxFunds({ amountCents: 50_000, clientTxId: "client-tx-2" });

    expect(result.data).toMatchObject({ balanceCents: 51_250, credited: true });
    expect((await wallet(uid).get()).get("balanceCents")).toBe(51_250);
    expect(await transactions(uid)).toHaveLength(2);
  });

  it("credits a retry with the same client id only once", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await addSandboxFunds({ amountCents: 700, clientTxId: "client-tx-1" });

    const retry = await addSandboxFunds({ amountCents: 700, clientTxId: "client-tx-1" });

    expect(retry.data).toEqual({ txId: txIdFor(uid, "client-tx-1"), balanceCents: 700, credited: false });
    expect((await wallet(uid).get()).get("balanceCents")).toBe(700);
    expect(await transactions(uid)).toHaveLength(1);
  });

  it("credits concurrent retries with the same client id only once", async () => {
    const uid = await signInAs(c, "survivor", "survivor");

    const results = await Promise.all([1, 2, 3].map(() => addSandboxFunds({ amountCents: 300, clientTxId: "client-tx-1" })));

    expect(results.filter((r) => (r.data as { credited: boolean }).credited)).toHaveLength(1);
    expect((await wallet(uid).get()).get("balanceCents")).toBe(300);
    expect(await transactions(uid)).toHaveLength(1);
  });

  it("rejects a reused client id with a different amount", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await addSandboxFunds({ amountCents: 700, clientTxId: "client-tx-1" });

    await expectCallableError(addSandboxFunds({ amountCents: 900, clientTxId: "client-tx-1" }), "already-exists");

    expect((await wallet(uid).get()).get("balanceCents")).toBe(700);
  });

  it("keeps each survivor's ledger separate, even with the same client id", async () => {
    const first = await signInAs(c, "survivor-a", "survivor");
    await addSandboxFunds({ amountCents: 100, clientTxId: "client-tx-1" });
    await signOut(c.auth);
    const second = await signInAs(c, "survivor-b", "survivor");

    const result = await addSandboxFunds({ amountCents: 200, clientTxId: "client-tx-1" });

    expect(result.data).toMatchObject({ balanceCents: 200, credited: true });
    expect((await wallet(first).get()).get("balanceCents")).toBe(100);
    expect((await wallet(second).get()).get("balanceCents")).toBe(200);
  });

  it("refuses a top-up that would take the balance over the sandbox ceiling", async () => {
    const uid = await signInAs(c, "survivor", "survivor");
    await wallet(uid).set({ balanceCents: 990_000, currency: "CAD", updatedAt: Timestamp.now() });

    await expectCallableError(addSandboxFunds({ amountCents: 10_001, clientTxId: "client-tx-1" }), "failed-precondition");
    const result = await addSandboxFunds({ amountCents: 10_000, clientTxId: "client-tx-2" });

    expect(result.data).toMatchObject({ balanceCents: 1_000_000, credited: true });
    expect(await transactions(uid)).toHaveLength(1);
  });

  it.each([
    ["a missing amount", { clientTxId: "client-tx-1" }],
    ["a zero amount", { amountCents: 0, clientTxId: "client-tx-1" }],
    ["a negative amount", { amountCents: -500, clientTxId: "client-tx-1" }],
    ["a fractional amount", { amountCents: 12.5, clientTxId: "client-tx-1" }],
    ["an amount as text", { amountCents: "1250", clientTxId: "client-tx-1" }],
    ["an amount over the per-top-up limit", { amountCents: 50_001, clientTxId: "client-tx-1" }],
    ["a missing client id", { amountCents: 1250 }],
    ["a short client id", { amountCents: 1250, clientTxId: "short" }],
    ["a client id with a slash", { amountCents: 1250, clientTxId: "client/tx-1" }],
    ["an over-long client id", { amountCents: 1250, clientTxId: "x".repeat(65) }],
  ])("rejects %s", async (_label, data) => {
    const uid = await signInAs(c, "survivor", "survivor");

    await expectCallableError(addSandboxFunds(data), "invalid-argument");

    expect((await wallet(uid).get()).exists).toBe(false);
  });

  it("accepts an app-created survivor whose role is only in users/{uid}", async () => {
    const uid = await signInAs(c, "new-survivor");
    await adminDb().doc(`users/${uid}`).set({ role: "survivor" });

    const result = await addSandboxFunds({ amountCents: 500, clientTxId: "client-tx-1" });

    expect(result.data).toMatchObject({ balanceCents: 500, credited: true });
  });

  it("rejects a caller who is not signed in", async () => {
    await expectCallableError(addSandboxFunds({ amountCents: 500, clientTxId: "client-tx-1" }), "unauthenticated");
  });

  it.each(["trusted", "admin"])("rejects a %s caller", async (role) => {
    const uid = await signInAs(c, role, role);

    await expectCallableError(addSandboxFunds({ amountCents: 500, clientTxId: "client-tx-1" }), "permission-denied");

    expect((await wallet(uid).get()).exists).toBe(false);
  });

  it("rejects a stale survivor claim after the stored role changes", async () => {
    const uid = await signInAs(c, "downgraded", "survivor");
    await adminDb().doc(`users/${uid}`).set({ role: "trusted" });

    await expectCallableError(addSandboxFunds({ amountCents: 500, clientTxId: "client-tx-1" }), "permission-denied");
  });
});
