import { createHash } from "node:crypto";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/https";
import { randomCode } from "./messaging";
import { addInboxEntry, pushTo } from "./notifications";
import { NotificationType } from "./notificationPayloads";
import { AUDIT_LOG, requireAdmin } from "./auth";

/**
 * Anonymous support (#34, design doc 3.2.5.c and 3.3.6). Staff see a case only by its case
 * number; caseLinks/{caseId} joins it to the survivor and no client can read it. Message text is
 * plaintext here (readable only by admins and the case's survivor) and is never logged.
 */
const SUPPORT_CASES = "supportCases";
const MESSAGES = "messages";
const CASE_LINKS = "caseLinks";
const CASE_NUMBERS = "supportCaseNumbers";
const MAX_TEXT_LENGTH = 4000;
const MAX_DISPLAY_NAME_LENGTH = 60;
const CASE_NUMBER_LENGTH = 6;
const CASE_NUMBER_CANDIDATES = 5;
const CLIENT_MESSAGE_ID = /^[A-Za-z0-9_-]{1,64}$/;
// Firestore document ids made by this file: 64 hex characters, or 20-character auto ids.
const CASE_ID = /^[A-Za-z0-9_-]{1,128}$/;

function field(data: unknown, key: string): unknown {
  return typeof data === "object" && data !== null ? (data as Record<string, unknown>)[key] : undefined;
}

function requireSurvivor(request: CallableRequest): string {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "Sign-in required.");
  if (request.auth?.token.role !== "survivor") {
    throw new HttpsError("permission-denied", "A survivor account is required.");
  }
  return uid;
}

function requireText(value: unknown): string {
  const text = typeof value === "string" ? value.trim() : "";
  if (text.length === 0 || text.length > MAX_TEXT_LENGTH) {
    throw new HttpsError("invalid-argument", `A message of 1 to ${MAX_TEXT_LENGTH} characters is required.`);
  }
  return text;
}

function requireClientMessageId(value: unknown): string {
  if (typeof value !== "string" || !CLIENT_MESSAGE_ID.test(value)) {
    throw new HttpsError("invalid-argument", "A valid client message id is required.");
  }
  return value;
}

function requireCaseId(value: unknown): string {
  if (typeof value !== "string" || !CASE_ID.test(value)) {
    throw new HttpsError("invalid-argument", "A valid case id is required.");
  }
  return value;
}

/**
 * Sends a survivor's message to support, opening a case when caseId is null. A new case's id is
 * derived from the account and clientMessageId, so retrying a lost first send reuses the same case.
 */
export const sendSupportMessage = onCall(async (request): Promise<{ caseId: string; caseNumber: string }> => {
  const survivorUid = requireSurvivor(request);
  const data: unknown = request.data;
  const rawCaseId = field(data, "caseId");
  const clientMessageId = requireClientMessageId(field(data, "clientMessageId"));
  const body = requireText(field(data, "text"));
  const anonymous = field(data, "anonymous");
  if (typeof anonymous !== "boolean") {
    throw new HttpsError("invalid-argument", "anonymous must be true or false.");
  }
  let displayName: string | null = null;
  if (!anonymous) {
    const rawName = field(data, "displayName");
    displayName = typeof rawName === "string" ? rawName.trim() : "";
    if (displayName.length === 0 || displayName.length > MAX_DISPLAY_NAME_LENGTH) {
      throw new HttpsError("invalid-argument", `A name of 1 to ${MAX_DISPLAY_NAME_LENGTH} characters is required.`);
    }
  }
  const opening = rawCaseId === undefined || rawCaseId === null;
  const caseId = opening
    ? createHash("sha256").update(`support:${survivorUid}:${clientMessageId}`, "utf8").digest("hex")
    : requireCaseId(rawCaseId);

  const db = getFirestore();
  const caseRef = db.collection(SUPPORT_CASES).doc(caseId);
  const linkRef = db.collection(CASE_LINKS).doc(caseId);
  const messageRef = caseRef.collection(MESSAGES).doc(clientMessageId);
  const caseNumber = await db.runTransaction(async (transaction) => {
    const [link, supportCase, message] = await Promise.all([
      transaction.get(linkRef),
      transaction.get(caseRef),
      transaction.get(messageRef),
    ]);
    if (link.exists || supportCase.exists || !opening) {
      // Same answer whether the case is missing or someone else's, so its existence never leaks.
      if (!link.exists || !supportCase.exists || link.get("survivorUid") !== survivorUid) {
        throw new HttpsError("not-found", "No such support case.");
      }
      const existingNumber = supportCase.get("caseNumber") as string;
      if (message.exists) {
        if (message.get("fromStaff") !== false) throw new HttpsError("already-exists", "Message id already used.");
        return existingNumber; // A retry of a message that was already stored.
      }
      transaction.create(messageRef, { body, fromStaff: false, sentAt: FieldValue.serverTimestamp() });
      // Latest choice wins: an anonymous send clears the name.
      transaction.update(caseRef, { displayName, lastMessageAt: FieldValue.serverTimestamp() });
      return existingNumber;
    }

    const candidates = Array.from({ length: CASE_NUMBER_CANDIDATES }, () => `CASE-${randomCode(CASE_NUMBER_LENGTH)}`);
    const reservations = await transaction.getAll(...candidates.map((number) => db.collection(CASE_NUMBERS).doc(number)));
    const free = reservations.find((reservation) => !reservation.exists);
    if (!free) throw new HttpsError("internal", "Could not open a support case. Please try again.");
    transaction.create(free.ref, { caseId });
    transaction.create(caseRef, {
      caseNumber: free.id,
      status: "open",
      displayName,
      createdAt: FieldValue.serverTimestamp(),
      lastMessageAt: FieldValue.serverTimestamp(),
    });
    transaction.create(linkRef, { survivorUid, createdAt: FieldValue.serverTimestamp() });
    transaction.create(messageRef, { body, fromStaff: false, sentAt: FieldValue.serverTimestamp() });
    return free.id;
  });
  return { caseId, caseNumber };
});

/**
 * Support staff reply in a case. Every reply is audited without its text, and the survivor gets
 * the same inbox entry and data-only push as a chat message.
 */
export const replySupportMessage = onCall(async (request): Promise<{ ok: true }> => {
  const actorUid = await requireAdmin(request);
  const caseId = requireCaseId(field(request.data, "caseId"));
  const clientMessageId = requireClientMessageId(field(request.data, "clientMessageId"));
  const body = requireText(field(request.data, "text"));

  const db = getFirestore();
  const caseRef = db.collection(SUPPORT_CASES).doc(caseId);
  const linkRef = db.collection(CASE_LINKS).doc(caseId);
  const messageRef = caseRef.collection(MESSAGES).doc(clientMessageId);
  const survivorUid = await db.runTransaction(async (transaction) => {
    const [link, supportCase, message] = await Promise.all([
      transaction.get(linkRef),
      transaction.get(caseRef),
      transaction.get(messageRef),
    ]);
    const owner = link.get("survivorUid") as unknown;
    if (!supportCase.exists || typeof owner !== "string") {
      throw new HttpsError("not-found", "No such support case.");
    }
    if (message.exists) {
      if (message.get("fromStaff") !== true) throw new HttpsError("already-exists", "Message id already used.");
      return owner; // A retry: the reply and its audit entry are already stored.
    }
    transaction.create(messageRef, { body, fromStaff: true, sentAt: FieldValue.serverTimestamp() });
    transaction.update(caseRef, { lastMessageAt: FieldValue.serverTimestamp() });
    transaction.create(db.collection(AUDIT_LOG).doc(), {
      action: "supportReply",
      actorUid,
      caseId,
      at: FieldValue.serverTimestamp(),
    });
    return owner;
  });

  // Also on a retry, in case the first call stopped before notifying; the entry id stops a second push.
  if (await addInboxEntry(survivorUid, caseId, clientMessageId)) {
    await pushTo([survivorUid], NotificationType.NEW_MESSAGE);
  }
  return { ok: true };
});
