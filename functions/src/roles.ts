import { getAuth, UserRecord } from "firebase-admin/auth";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/https";
import * as logger from "firebase-functions/logger";
import {
  consumePairingAttempt,
  InviteRedemption,
  normalizeCode,
  prepareInviteRedemption,
  redeemInvite,
  requirePublicKey,
  TrustedPairing,
  undoInviteRedemption,
} from "./messaging";
import { AUDIT_LOG, field, requireAdmin, requireSignedIn, requireUid } from "./auth";

/**
 * Account roles (design doc 3.2.4). Every account has exactly one, stored as the
 * custom claim `role` and mirrored in users/{uid}. Only survivor and trusted are
 * self-service; admin is granted by an existing admin or by scripts/bootstrapAdmin.ts.
 */
export const SELF_SERVICE_ROLES = ["survivor", "trusted"] as const;
export type SelfServiceRole = (typeof SELF_SERVICE_ROLES)[number];
export type Role = SelfServiceRole | "admin";

export const ROLES = ["survivor", "trusted", "admin"] as const;
export const USERS = "users";
export { AUDIT_LOG };

// gRPC status returned by Firestore create() when the document exists.
const GRPC_ALREADY_EXISTS = 6;

function isSelfServiceRole(value: unknown): value is SelfServiceRole {
  return SELF_SERVICE_ROLES.includes(value as SelfServiceRole);
}

/**
 * Gives a newly signed-up account its role. Identity comes only from the verified
 * token (design doc 3.3.6); the users doc holds no email or other personal data.
 *
 * A trusted account signs up with a survivor's invite code (#10, #31.3): the invite is
 * redeemed and the users doc created in one transaction, so a bad code leaves no role,
 * users doc, pairing or invite change behind. Survivor sign-up takes no invite code.
 */
export const completeSignUp = onCall(async (request): Promise<{ role: SelfServiceRole; pairing?: TrustedPairing }> => {
  const uid = requireSignedIn(request);
  const role = field(request.data, "role");
  if (!isSelfServiceRole(role)) {
    throw new HttpsError("invalid-argument", "Role must be survivor or trusted.");
  }
  const rawCode = field(request.data, "inviteCode");
  let invite: { code: string; publicKey: string } | undefined;
  if (role === "trusted") {
    invite = { code: normalizeCode(rawCode), publicKey: requirePublicKey(field(request.data, "publicKey")) };
  } else if (rawCode !== undefined && rawCode !== null) {
    throw new HttpsError("invalid-argument", "Survivor sign-up does not take an invite code.");
  }
  // The token can be stale, so check the stored claims too.
  if (request.auth?.token.role !== undefined) {
    throw new HttpsError("already-exists", "Account already has a role.");
  }
  const auth = getAuth();
  const user = await auth.getUser(uid);
  if (user.customClaims?.role !== undefined) {
    throw new HttpsError("already-exists", "Account already has a role.");
  }

  const db = getFirestore();
  const userRef = db.collection(USERS).doc(uid);
  let redemption: InviteRedemption | undefined;
  let redeemed: { pairing: TrustedPairing; created: boolean } | undefined;
  if (invite) {
    await consumePairingAttempt(uid);
    const prepared = await prepareInviteRedemption(invite.code, uid, invite.publicKey);
    redemption = prepared;
    redeemed = await db.runTransaction(async (transaction) => {
      if ((await transaction.get(userRef)).exists) {
        throw new HttpsError("already-exists", "Account already has a role.");
      }
      const result = await redeemInvite(transaction, prepared);
      transaction.create(userRef, { role, createdAt: FieldValue.serverTimestamp() });
      return result;
    });
  } else {
    // create() fails if the doc exists, so concurrent calls cannot both succeed.
    try {
      await userRef.create({ role, createdAt: FieldValue.serverTimestamp() });
    } catch (error) {
      if ((error as { code?: unknown }).code === GRPC_ALREADY_EXISTS) {
        throw new HttpsError("already-exists", "Account already has a role.");
      }
      throw error;
    }
  }

  try {
    await auth.setCustomUserClaims(uid, { ...user.customClaims, role });
  } catch (error) {
    // Roll back so the user can retry sign-up, with the invite usable again.
    const rollback = db.batch().delete(userRef);
    if (redemption && redeemed?.created) undoInviteRedemption(rollback, redemption);
    await rollback.commit().catch(() => undefined);
    logger.error("completeSignUp: setting the role claim failed", { code: (error as { code?: unknown }).code });
    throw new HttpsError("internal", "Could not complete sign-up.");
  }
  return redeemed ? { role, pairing: redeemed.pairing } : { role };
});

function isRole(value: unknown): value is Role {
  return ROLES.includes(value as Role);
}

/**
 * Sets an existing account's role claim (keeping its other claims), mirrors it in
 * users/{uid} and writes the audit log entry first, so no change goes unaudited.
 * Retrying after a failure is safe: the result is the same.
 */
async function applyRole(actorUid: string, targetUid: string, role: Role, action: "setRole" | "setAdminRole"): Promise<void> {
  const auth = getAuth();
  let target: UserRecord;
  try {
    target = await auth.getUser(targetUid);
  } catch (error) {
    if ((error as { code?: unknown }).code === "auth/user-not-found") {
      throw new HttpsError("not-found", "No such account.");
    }
    throw error;
  }

  const db = getFirestore();
  const userRef = db.collection(USERS).doc(targetUid);
  await db.runTransaction(async (tx) => {
    const snapshot = await tx.get(userRef);
    if (snapshot.exists) {
      tx.update(userRef, { role });
    } else {
      tx.create(userRef, { role, createdAt: FieldValue.serverTimestamp() });
    }
    const entry: Record<string, unknown> = { action, actorUid, targetUid, at: FieldValue.serverTimestamp() };
    if (action === "setRole") entry.role = role;
    tx.create(db.collection(AUDIT_LOG).doc(), entry);
  });
  await auth.setCustomUserClaims(targetUid, { ...target.customClaims, role });
}

/**
 * Changes any account's role (backlog 35.1). Admin callers with a second factor only;
 * an admin cannot change their own role, so the last admin cannot lock everyone out
 * by accident. The target must sign in again (or refresh its token) to get the new claim.
 */
export const setRole = onCall(async (request): Promise<{ uid: string; role: Role }> => {
  const actorUid = await requireAdmin(request);
  const targetUid = requireUid(field(request.data, "uid"));
  const role = field(request.data, "role");
  if (!isRole(role)) {
    throw new HttpsError("invalid-argument", "Role must be survivor, trusted or admin.");
  }
  if (targetUid === actorUid) {
    throw new HttpsError("failed-precondition", "You cannot change your own role.");
  }
  await applyRole(actorUid, targetUid, role, "setRole");
  return { uid: targetUid, role };
});

/**
 * Grants the admin role to an existing account. Kept for existing callers; same
 * gate as setRole (admin with a second factor). Every grant is audited (design doc 3.3.6).
 */
export const setAdminRole = onCall(async (request): Promise<{ uid: string; role: "admin" }> => {
  const actorUid = await requireAdmin(request);
  const targetUid = requireUid(field(request.data, "uid"));
  await applyRole(actorUid, targetUid, "admin", "setAdminRole");
  return { uid: targetUid, role: "admin" };
});
