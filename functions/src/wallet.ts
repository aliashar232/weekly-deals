import { createHash } from "node:crypto";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/https";
import { field } from "./auth";
import { requireAlertSurvivor } from "./medical";

/**
 * Sandbox wallet ledger (backlog 46.2, research 46.1). wallets/{uid} holds
 * `{ balanceCents, currency, updatedAt }` and wallets/{uid}/transactions/{txId} holds
 * `{ amountCents, type, createdAt, clientTxId }`. The owner reads both through the rules;
 * no client may write them, so only this function changes a balance.
 *
 * SANDBOX ONLY: no card, bank or payment provider is involved and no real money moves.
 * Nothing here sends a notification, email or receipt, so wallet activity never shows
 * outside the hidden app (46.4). Never log amounts, balances or uids from here.
 */

export const WALLETS = "wallets";
export const WALLET_TRANSACTIONS = "transactions";
export const SANDBOX_TOPUP = "sandbox_topup";
const CURRENCY = "CAD";

// Same per-top-up limit as MAX_SANDBOX_ADD_CENTS in the app's WalletGateway.kt ($500.00).
export const MAX_TOPUP_CENTS = 50_000;
// A ceiling so test funds stay plausible demo amounts ($10,000.00).
export const MAX_BALANCE_CENTS = 1_000_000;
const CLIENT_TX_ID = /^[A-Za-z0-9_-]{8,64}$/;

export function walletTxIdFor(uid: string, clientTxId: string): string {
  return createHash("sha256").update(`wallet:${uid}:${clientTxId}`, "utf8").digest("hex");
}

function requireTopUpAmount(value: unknown): number {
  if (typeof value !== "number" || !Number.isSafeInteger(value) || value < 1 || value > MAX_TOPUP_CENTS) {
    throw new HttpsError("invalid-argument", `The amount must be a whole number of cents from 1 to ${MAX_TOPUP_CENTS}.`);
  }
  return value;
}

/**
 * Adds sandbox test funds to the caller's wallet. Survivors only. The balance and the
 * transaction are written in one transaction. Idempotent per clientTxId: a retry returns
 * the current balance with `credited: false` and credits nothing; reusing an id for a
 * different amount is rejected.
 */
export const addSandboxFunds = onCall(
  async (request): Promise<{ txId: string; balanceCents: number; credited: boolean }> => {
    const uid = await requireAlertSurvivor(request);
    const amountCents = requireTopUpAmount(field(request.data, "amountCents"));
    const clientTxId = field(request.data, "clientTxId");
    if (typeof clientTxId !== "string" || !CLIENT_TX_ID.test(clientTxId)) {
      throw new HttpsError("invalid-argument", "A valid client transaction id is required.");
    }

    const db = getFirestore();
    const walletRef = db.collection(WALLETS).doc(uid);
    const txId = walletTxIdFor(uid, clientTxId);
    const txRef = walletRef.collection(WALLET_TRANSACTIONS).doc(txId);
    return db.runTransaction(async (tx) => {
      const [wallet, existing] = await Promise.all([tx.get(walletRef), tx.get(txRef)]);
      const stored = wallet.get("balanceCents");
      const balanceCents = typeof stored === "number" && Number.isSafeInteger(stored) ? stored : 0;
      if (existing.exists) {
        if (existing.get("amountCents") !== amountCents) {
          throw new HttpsError("already-exists", "That transaction id was already used.");
        }
        return { txId, balanceCents, credited: false };
      }
      const newBalance = balanceCents + amountCents;
      if (newBalance > MAX_BALANCE_CENTS) {
        throw new HttpsError("failed-precondition", `The sandbox balance cannot go over ${MAX_BALANCE_CENTS} cents.`);
      }
      const now = FieldValue.serverTimestamp();
      tx.set(walletRef, { balanceCents: newBalance, currency: CURRENCY, updatedAt: now });
      tx.create(txRef, { amountCents, type: SANDBOX_TOPUP, createdAt: now, clientTxId });
      return { txId, balanceCents: newBalance, credited: true };
    });
  },
);
