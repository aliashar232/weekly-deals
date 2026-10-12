import { createHash, createPublicKey, randomBytes } from "node:crypto";
import { DocumentReference, FieldValue, getFirestore, Timestamp, Transaction, WriteBatch } from "firebase-admin/firestore";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/https";
import { sharedLastSeenAt } from "./presence";

const INVITES = "invites";
const PAIRINGS = "pairings";
const CONVERSATIONS = "conversations";
const RATE_LIMITS = "pairingRateLimits";
const INVITE_TTL_MS = 24 * 60 * 60 * 1000;
const ATTEMPT_WINDOW_MS = 15 * 60 * 1000;
const MAX_ATTEMPTS_PER_WINDOW = 10;
const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const CONTACT_ID = /^[A-Za-z0-9_-]{1,64}$/;
const INVITE_CODE = /^[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}$/;

type PairingRole = "survivor" | "trusted";

function field(data: unknown, key: string): unknown {
  return typeof data === "object" && data !== null ? (data as Record<string, unknown>)[key] : undefined;
}

function requireRole(request: CallableRequest, role: PairingRole): string {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
  if (request.auth?.token.role !== role) {
    throw new HttpsError("permission-denied", `A ${role} account is required.`);
  }
  return uid;
}

export function requirePublicKey(value: unknown): string {
  if (typeof value !== "string" || value.length > 1024) {
    throw new HttpsError("invalid-argument", "A valid message public key is required.");
  }
  try {
    const bytes = Buffer.from(value, "base64");
    if (bytes.length < 64 || bytes.length > 512 || bytes.toString("base64") !== value) throw new Error();
    const key = createPublicKey({ key: bytes, format: "der", type: "spki" });
    if (key.asymmetricKeyType !== "ec" || key.asymmetricKeyDetails?.namedCurve !== "prime256v1") {
      throw new Error();
    }
    return value;
  } catch {
    throw new HttpsError("invalid-argument", "The message key must be a P-256 public key.");
  }
}

function hash(value: string): string {
  return createHash("sha256").update(value, "utf8").digest("hex");
}

/** A random code over the 32-letter unambiguous alphabet (no 0/O or 1/I). Also used for support case numbers. */
export function randomCode(length: number): string {
  const bytes = randomBytes(length);
  return Array.from(bytes, (byte) => CODE_ALPHABET[byte & 31]).join("");
}

export function normalizeCode(value: unknown): string {
  if (typeof value !== "string") throw new HttpsError("invalid-argument", "Enter a valid invite code.");
  const code = value.toUpperCase().replace(/[\s-]/g, "");
  if (!INVITE_CODE.test(code)) throw new HttpsError("invalid-argument", "Enter a valid 8-character invite code.");
  return code;
}

export async function consumePairingAttempt(uid: string): Promise<void> {
  const db = getFirestore();
  const ref = db.collection(RATE_LIMITS).doc(uid);
  const now = Date.now();
  await db.runTransaction(async (transaction) => {
    const current = await transaction.get(ref);
    const windowStartedAt = current.get("windowStartedAt") as Timestamp | undefined;
    const attempts = current.get("attempts") as number | undefined;
    if (!windowStartedAt || now - windowStartedAt.toMillis() >= ATTEMPT_WINDOW_MS) {
      transaction.set(ref, { windowStartedAt: Timestamp.fromMillis(now), attempts: 1 });
      return;
    }
    if ((attempts ?? 0) >= MAX_ATTEMPTS_PER_WINDOW) {
      throw new HttpsError("resource-exhausted", "Too many pairing attempts. Try again later.");
    }
    transaction.update(ref, { attempts: FieldValue.increment(1) });
  });
}

/** Creates a 24-hour, one-use invite. Only the opaque local contact id and public key leave the phone. */
export const createTrustedContactInvite = onCall(async (request) => {
  const survivorUid = requireRole(request, "survivor");
  const contactId = field(request.data, "contactId");
  if (typeof contactId !== "string" || !CONTACT_ID.test(contactId)) {
    throw new HttpsError("invalid-argument", "A valid local contact id is required.");
  }
  const survivorPublicKey = requirePublicKey(field(request.data, "publicKey"));
  await consumePairingAttempt(survivorUid);

  const db = getFirestore();
  const expiresAt = Timestamp.fromMillis(Date.now() + INVITE_TTL_MS);
  for (let attempt = 0; attempt < 5; attempt += 1) {
    const code = randomCode(8);
    const inviteRef = db.collection(INVITES).doc(hash(code));
    try {
      await inviteRef.create({
        survivorUid,
        trustedUid: "",
        status: "pending",
        contactId,
        survivorPublicKey,
        trustedPublicKey: "",
        createdAt: FieldValue.serverTimestamp(),
        expiresAt,
      });
      return { code, expiresAt: expiresAt.toMillis() };
    } catch (error) {
      if ((error as { code?: unknown }).code !== 6) throw error;
    }
  }
  throw new HttpsError("internal", "Could not create an invite. Please try again.");
});

/** A pairing as returned to the trusted account that redeemed the invite. */
export interface TrustedPairing {
  pairingId: string;
  conversationId: string;
  partnerUid: string;
  partnerPublicKey: string;
  myPublicKey: string;
}

/** An invite looked up before its transaction, so the pairing and conversation ids are known up front. */
export interface InviteRedemption {
  readonly trustedUid: string;
  readonly trustedPublicKey: string;
  readonly survivorUid: string;
  readonly survivorPublicKey: unknown;
  readonly inviteRef: DocumentReference;
  readonly pairingRef: DocumentReference;
  readonly conversationRef: DocumentReference;
}

/**
 * Finds the invite for [code]. Callers rate-limit with [consumePairingAttempt] first and then
 * pass the result to [redeemInvite] inside their transaction.
 */
export async function prepareInviteRedemption(
  code: string,
  trustedUid: string,
  trustedPublicKey: string,
): Promise<InviteRedemption> {
  const db = getFirestore();
  const inviteRef = db.collection(INVITES).doc(hash(code));
  const invite = await inviteRef.get();
  if (!invite.exists) throw new HttpsError("not-found", "That invite code is invalid or expired.");

  const inviteData = invite.data()!;
  const survivorUid = inviteData.survivorUid as string;
  if (survivorUid === trustedUid) throw new HttpsError("failed-precondition", "You cannot accept your own invite.");
  return {
    trustedUid,
    trustedPublicKey,
    survivorUid,
    survivorPublicKey: inviteData.survivorPublicKey,
    inviteRef,
    pairingRef: db.collection(PAIRINGS).doc(hash(`pairing:${survivorUid}:${trustedUid}`)),
    conversationRef: db.collection(CONVERSATIONS).doc(hash(`conversation:${survivorUid}:${trustedUid}`)),
  };
}

/**
 * Consumes the invite and creates its pairing and chat inside [transaction]. All of its reads
 * happen before its writes, so a caller may read before calling it and write after it.
 * [created] is false when an earlier redemption by the same account is being retried.
 */
export async function redeemInvite(
  transaction: Transaction,
  redemption: InviteRedemption,
): Promise<{ pairing: TrustedPairing; created: boolean }> {
  const { trustedUid, trustedPublicKey, survivorUid, inviteRef, pairingRef, conversationRef } = redemption;
  const pairingId = pairingRef.id;
  const conversationId = conversationRef.id;
  const [currentInvite, existingPairing, existingConversation] = await Promise.all([
    transaction.get(inviteRef),
    transaction.get(pairingRef),
    transaction.get(conversationRef),
  ]);
  if (!currentInvite.exists) throw new HttpsError("not-found", "That invite code is invalid or expired.");
  const currentData = currentInvite.data()!;

  if (currentData.status === "accepted" && currentData.trustedUid === trustedUid && existingPairing.exists) {
    const pairing = existingPairing.data()!;
    return {
      pairing: {
        pairingId,
        conversationId: pairing.conversationId as string,
        partnerUid: survivorUid,
        partnerPublicKey: pairing.survivorPublicKey as string,
        myPublicKey: pairing.trustedPublicKey as string,
      },
      created: false,
    };
  }
  if (currentData.status !== "pending") {
    throw new HttpsError("failed-precondition", "That invite has already been used.");
  }
  const expiresAt = currentData.expiresAt as Timestamp | undefined;
  if (!expiresAt || expiresAt.toMillis() <= Date.now()) {
    throw new HttpsError("deadline-exceeded", "That invite code has expired.");
  }
  if (currentData.survivorUid !== survivorUid || currentData.survivorPublicKey !== redemption.survivorPublicKey) {
    throw new HttpsError("aborted", "The invite changed. Request a new code.");
  }
  if (existingPairing.exists || existingConversation.exists) {
    const existing = existingPairing.data();
    if (existing?.status === "accepted" && existing.trustedUid === trustedUid) {
      if (
        existing.survivorPublicKey !== currentData.survivorPublicKey
        || existing.trustedPublicKey !== trustedPublicKey
      ) {
        throw new HttpsError("failed-precondition", "These accounts are already paired with a different device key.");
      }
      transaction.update(inviteRef, {
        trustedUid,
        trustedPublicKey,
        status: "accepted",
        acceptedAt: FieldValue.serverTimestamp(),
      });
      return {
        pairing: {
          pairingId,
          conversationId: existing.conversationId as string,
          partnerUid: survivorUid,
          partnerPublicKey: existing.survivorPublicKey as string,
          myPublicKey: existing.trustedPublicKey as string,
        },
        created: false,
      };
    }
    throw new HttpsError("already-exists", "These accounts are already paired.");
  }

  const contactId = currentData.contactId as string;
  const survivorPublicKey = requirePublicKey(currentData.survivorPublicKey);
  transaction.create(pairingRef, {
    survivorUid,
    trustedUid,
    status: "accepted",
    contactId,
    conversationId,
    survivorPublicKey,
    trustedPublicKey,
    createdAt: FieldValue.serverTimestamp(),
  });
  transaction.create(conversationRef, {
    members: [survivorUid, trustedUid],
    kind: "TRUSTED",
    pairingId,
    archived: false,
    createdAt: FieldValue.serverTimestamp(),
  });
  transaction.update(inviteRef, {
    trustedUid,
    trustedPublicKey,
    status: "accepted",
    acceptedAt: FieldValue.serverTimestamp(),
  });
  return {
    pairing: {
      pairingId,
      conversationId,
      partnerUid: survivorUid,
      partnerPublicKey: survivorPublicKey,
      myPublicKey: trustedPublicKey,
    },
    created: true,
  };
}

/**
 * Reverses a redemption that [redeemInvite] created, so the survivor's invite can be used again.
 * Only for a pairing whose chat has no messages yet (e.g. a trusted sign-up that failed afterwards).
 */
export function undoInviteRedemption(batch: WriteBatch, redemption: InviteRedemption): void {
  batch.delete(redemption.pairingRef);
  batch.delete(redemption.conversationRef);
  batch.update(redemption.inviteRef, {
    trustedUid: "",
    trustedPublicKey: "",
    status: "pending",
    acceptedAt: FieldValue.delete(),
  });
}

/** Redeems an invite for the signed-in trusted account and creates its pairing and chat atomically. */
export const acceptTrustedContactInvite = onCall(async (request): Promise<TrustedPairing> => {
  const trustedUid = requireRole(request, "trusted");
  const code = normalizeCode(field(request.data, "code"));
  const trustedPublicKey = requirePublicKey(field(request.data, "publicKey"));
  await consumePairingAttempt(trustedUid);

  const redemption = await prepareInviteRedemption(code, trustedUid, trustedPublicKey);
  const { pairing } = await getFirestore().runTransaction((transaction) => redeemInvite(transaction, redemption));
  return pairing;
});

/**
 * Returns only the caller's accepted pairings and the peer's public key; no contact PII is stored remotely.
 * A trusted caller also gets the survivor's last-seen time, but only while the survivor shares it (#10).
 */
export const listTrustedContactPairings = onCall(async (request) => {
  const uid = request.auth?.uid;
  const role = request.auth?.token.role;
  if (!uid || (role !== "survivor" && role !== "trusted")) {
    if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
    throw new HttpsError("permission-denied", "A survivor or trusted account is required.");
  }
  const db = getFirestore();
  const [asSurvivor, asTrusted] = await Promise.all([
    db.collection(PAIRINGS).where("survivorUid", "==", uid).where("status", "==", "accepted").get(),
    db.collection(PAIRINGS).where("trustedUid", "==", uid).where("status", "==", "accepted").get(),
  ]);
  const lastSeen = new Map<string, number | null>();
  if (role === "trusted") {
    const survivorUids = [...new Set(asTrusted.docs.map((doc) => doc.get("survivorUid") as string))];
    const times = await Promise.all(survivorUids.map((survivorUid) => sharedLastSeenAt(survivorUid)));
    survivorUids.forEach((survivorUid, index) => lastSeen.set(survivorUid, times[index]));
  }
  return {
    pairings: [...asSurvivor.docs, ...asTrusted.docs].map((doc) => {
      const pairing = doc.data();
      const isSurvivor = pairing.survivorUid === uid;
      return {
        pairingId: doc.id,
        conversationId: pairing.conversationId as string,
        contactId: isSurvivor ? pairing.contactId as string : "",
        partnerUid: isSurvivor ? pairing.trustedUid as string : pairing.survivorUid as string,
        partnerPublicKey: isSurvivor ? pairing.trustedPublicKey as string : pairing.survivorPublicKey as string,
        myPublicKey: isSurvivor ? pairing.survivorPublicKey as string : pairing.trustedPublicKey as string,
        partnerLastSeenAt: isSurvivor ? null : lastSeen.get(pairing.survivorUid as string) ?? null,
      };
    }),
  };
});
