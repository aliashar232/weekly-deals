import { createHash, randomBytes, randomUUID } from "node:crypto";
import { getFirestore, FieldValue, Timestamp } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import { HttpsError, onCall, CallableRequest } from "firebase-functions/https";
import { requireAdminSecondFactor } from "./auth";
import { consumePairingAttempt, requirePublicKey } from "./messaging";

async function accountRole(request: CallableRequest): Promise<unknown> {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign-in required.");
  const user = await getFirestore().doc(`users/${request.auth.uid}`).get();
  // Match the new Firestore role model without allowing a stale claim to elevate a role.
  return user.exists ? user.get("role") : request.auth.token.role;
}
async function role(request: CallableRequest, required: "survivor" | "admin"): Promise<string> {
  if (await accountRole(request) !== required) throw new HttpsError("permission-denied", "This account cannot perform this operation.");
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign-in required.");
  // Admins also need a second factor on this sign-in (backlog 35.1/35.5), like every admin callable.
  if (required === "admin") await requireAdminSecondFactor(request);
  return request.auth.uid;
}
function id(value: unknown): string {
  if (typeof value !== "string" || !/^[a-zA-Z0-9_-]{1,64}$/.test(value)) throw new HttpsError("invalid-argument", "Invalid identifier.");
  return value;
}
const hash = (code: string) => createHash("sha256").update(code).digest("hex");

/** Owner initiates a one-use, expiring support-case pairing. No private fields enter the case. */
export const createDocumentCaseInvite = onCall(async (request) => {
  const uid = await role(request, "survivor");
  const publicKey = requirePublicKey(request.data?.publicKey);
  await consumePairingAttempt(uid);
  const code = randomBytes(16).toString("base64url");
  const caseId = randomUUID();
  const db = getFirestore();
  const batch = db.batch();
  batch.create(db.doc(`documentCaseInvites/${hash(code)}`), {
    caseId, expiresAt: Timestamp.fromMillis(Date.now() + 24 * 60 * 60 * 1000), used: false,
  });
  batch.create(db.doc(`caseLinks/${caseId}`), { survivorUid: uid, adminUid: "", survivorPublicKey: publicKey, adminPublicKey: "", status: "pending" });
  batch.create(db.doc(`supportCases/${caseId}`), { caseNumber: caseId, status: "pending" });
  await batch.commit();
  return { code };
});

export const acceptDocumentCaseInvite = onCall(async (request) => {
  const uid = await role(request, "admin");
  const publicKey = requirePublicKey(request.data?.publicKey);
  const code = request.data?.code;
  if (typeof code !== "string" || !/^[a-zA-Z0-9_-]{22}$/.test(code)) throw new HttpsError("invalid-argument", "Invalid invite code.");
  await consumePairingAttempt(uid);
  const db = getFirestore();
  await db.runTransaction(async (tx) => {
    const ref = db.doc(`documentCaseInvites/${hash(code)}`);
    const invite = await tx.get(ref);
    if (!invite.exists || invite.get("used") || !(invite.get("expiresAt") instanceof Timestamp) || invite.get("expiresAt").toMillis() <= Date.now()) throw new HttpsError("not-found", "Invite expired or already accepted.");
    const caseId = invite.get("caseId");
    const link = await tx.get(db.doc(`caseLinks/${caseId}`));
    if (link.get("survivorUid") === uid) throw new HttpsError("permission-denied", "Cannot pair with yourself.");
    tx.update(ref, { used: true });
    tx.update(db.doc(`caseLinks/${caseId}`), { adminUid: uid, adminPublicKey: publicKey, status: "accepted" });
    tx.update(db.doc(`supportCases/${caseId}`), { status: "open" });
  });
  return { accepted: true };
});

export const listDocumentCases = onCall(async (request) => {
  const resolvedRole = await accountRole(request);
  const uid = await role(request, resolvedRole === "admin" ? "admin" : "survivor");
  const owner = resolvedRole !== "admin";
  const snapshot = await getFirestore().collection("caseLinks").where(owner ? "survivorUid" : "adminUid", "==", uid).where("status", "==", "accepted").get();
  return { cases: snapshot.docs.map((doc) => ({ caseId: doc.id,
    partnerUid: doc.get(owner ? "adminUid" : "survivorUid"),
    partnerPublicKey: doc.get(owner ? "adminPublicKey" : "survivorPublicKey"),
    myPublicKey: doc.get(owner ? "survivorPublicKey" : "adminPublicKey"),
  })) };
});

/** Wrapped file keys for paired trusted contacts: uid to ciphertext only that contact can open. */
function trustedKeysFrom(value: unknown): Record<string, string> {
  if (value === undefined) return {};
  if (typeof value !== "object" || value === null || Array.isArray(value)) throw new HttpsError("invalid-argument", "Invalid encrypted document metadata.");
  const entries = Object.entries(value);
  if (entries.length > 10 || entries.some(([uid, key]) => !/^[a-zA-Z0-9_-]{1,128}$/.test(uid) || !validWrappedKey(key))) {
    throw new HttpsError("invalid-argument", "Invalid encrypted document metadata.");
  }
  return Object.fromEntries(entries) as Record<string, string>;
}
function validWrappedKey(value: unknown): value is string {
  return typeof value === "string" && /^[A-Za-z0-9+/]+={0,2}$/.test(value) && value.length >= 60 && value.length <= 512;
}

/** One file key per upload, wrapped per recipient: an admin case, trusted contacts, or both (29.3). */
export const publishSharedDocument = onCall(async (request) => {
  const uid = await role(request, "survivor");
  const docId = id(request.data?.docId);
  const caseId = request.data?.caseId === undefined ? null : id(request.data.caseId);
  const wrappedKey = request.data?.wrappedKey;
  const trustedKeys = trustedKeysFrom(request.data?.trustedKeys);
  const fileName = request.data?.fileName;
  const mimeType = request.data?.mimeType;
  const category = request.data?.category;
  if ((caseId === null && Object.keys(trustedKeys).length === 0) ||
      (caseId !== null && !validWrappedKey(wrappedKey)) ||
      typeof fileName !== "string" || !fileName.trim() || fileName.length > 255 ||
      typeof mimeType !== "string" || mimeType.length > 128 ||
      !["ID", "PASSPORT", "MEDICAL", "LEGAL", "PHOTO", "OTHER"].includes(category)) throw new HttpsError("invalid-argument", "Invalid encrypted document metadata.");
  const path = `shared/${uid}/${docId}`;
  const [metadata] = await getStorage().bucket().file(path).getMetadata();
  if (metadata.contentType !== "application/octet-stream" || Number(metadata.size) > 10 * 1024 * 1024 || Number(metadata.size) < 29) throw new HttpsError("invalid-argument", "Encrypted upload required.");
  const db = getFirestore();
  await db.runTransaction(async (tx) => {
    const existing = await tx.get(db.doc(`sharedDocs/${docId}`));
    if (existing.exists && existing.get("ownerUid") !== uid) throw new HttpsError("permission-denied", "An accepted pairing is required.");
    const allowedUids: string[] = [];
    const row: Record<string, unknown> = { ownerUid: uid, storagePath: path, fileName, mimeType, category, sharedAt: FieldValue.serverTimestamp() };
    if (caseId !== null) {
      const link = await tx.get(db.doc(`caseLinks/${caseId}`));
      if (link.get("survivorUid") !== uid || link.get("status") !== "accepted") throw new HttpsError("permission-denied", "An accepted support-case pairing is required.");
      allowedUids.push(link.get("adminUid"));
      row.caseId = caseId;
      row.wrappedKey = wrappedKey;
    }
    for (const trustedUid of Object.keys(trustedKeys)) {
      const pairing = await tx.get(db.doc(`pairings/${uid}:${trustedUid}`));
      if (!pairing.exists || pairing.get("status") !== "accepted") throw new HttpsError("permission-denied", "An accepted pairing is required.");
      allowedUids.push(trustedUid);
    }
    if (Object.keys(trustedKeys).length > 0) row.trustedKeys = trustedKeys;
    // set replaces the row: recipients left out of a new share lose access to the new file key.
    tx.set(db.doc(`sharedDocs/${docId}`), { ...row, allowedUids });
  });
  return { shared: true };
});

export const revokeSharedDocument = onCall(async (request) => {
  const uid = await role(request, "survivor");
  const docId = id(request.data?.docId);
  const ref = getFirestore().doc(`sharedDocs/${docId}`);
  await getFirestore().runTransaction(async (tx) => {
    const document = await tx.get(ref);
    if (document.exists && document.get("ownerUid") !== uid) throw new HttpsError("permission-denied", "Not your document.");
    tx.delete(ref);
  });
  // Authorization is removed before best-effort ciphertext cleanup.
  const cleanupPending = await getStorage().bucket().file(`shared/${uid}/${docId}`).delete({ ignoreNotFound: true })
    .then(() => false).catch(() => true);
  return { revoked: true, cleanupPending };
});
