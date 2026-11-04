import { getFirestore } from "firebase-admin/firestore";
import { CallableRequest, HttpsError } from "firebase-functions/https";
import { AdminTokenClaims, decideAdminAccess, hasSecondFactor, mfaRequiredFromConfig } from "./adminGate";

/** Shared caller checks and argument helpers for every callable. */

export const CONFIG = "config";
export const ADMIN_SECURITY_DOC = "adminSecurity";
export const AUDIT_LOG = "auditLog";

// Firebase Auth uids are at most 128 characters.
export const MAX_UID_LENGTH = 128;

export function field(data: unknown, name: string): unknown {
  return typeof data === "object" && data !== null ? (data as Record<string, unknown>)[name] : undefined;
}

export function isUid(value: unknown): value is string {
  return typeof value === "string" && value.length > 0 && value.length <= MAX_UID_LENGTH && !value.includes("/");
}

export function requireUid(value: unknown): string {
  if (!isUid(value)) {
    throw new HttpsError("invalid-argument", "A valid uid is required.");
  }
  return value;
}

export function requireSignedIn(request: CallableRequest): string {
  const uid = request.auth?.uid;
  if (!uid) {
    throw new HttpsError("unauthenticated", "Sign-in required.");
  }
  return uid;
}

/**
 * The caller's survivor/trusted role. Sign-up in the app stores it in users/{uid} and never calls
 * completeSignUp, so app-created accounts have no role claim; a stored role also overrides a stale
 * claim. The token is only the fallback for accounts without a users doc. Matches documents.ts and
 * medical.ts. Admin checks stay on the claim and second factor (see [requireAdmin]).
 */
export async function accountRole(request: CallableRequest): Promise<unknown> {
  const uid = requireSignedIn(request);
  const user = await getFirestore().collection("users").doc(uid).get();
  return user.exists ? user.get("role") : request.auth?.token.role;
}

export async function requireRole(
  request: CallableRequest,
  role: "survivor" | "trusted",
  message = "Not allowed.",
): Promise<string> {
  const uid = requireSignedIn(request);
  if (await accountRole(request) !== role) {
    throw new HttpsError("permission-denied", message);
  }
  return uid;
}

/** config/adminSecurity.mfaRequired; a missing doc or field means required. */
export async function isAdminMfaRequired(): Promise<boolean> {
  const snapshot = await getFirestore().collection(CONFIG).doc(ADMIN_SECURITY_DOC).get();
  return mfaRequiredFromConfig(snapshot.data());
}

/**
 * The second-factor half of the admin gate, for callables that already check the admin role
 * another way (documents.ts reads the authoritative role from users/{uid}). Throws the same
 * mfa-required error as [requireAdmin] when a second factor is required but missing.
 */
export async function requireAdminSecondFactor(request: CallableRequest): Promise<void> {
  const token = request.auth?.token as AdminTokenClaims | undefined;
  if (await isAdminMfaRequired() && !hasSecondFactor(token)) {
    throw new HttpsError("permission-denied", "Two-step verification is required.", { reason: "mfa-required" });
  }
}

/**
 * Every admin-only callable goes through here: role claim AND second factor
 * (design doc 3.2.4, audit SEC-5). See adminGate.ts for the decision itself.
 */
export async function requireAdmin(request: CallableRequest): Promise<string> {
  const uid = requireSignedIn(request);
  const token = request.auth?.token as AdminTokenClaims | undefined;
  // Skip the config read for non-admins: they are denied either way.
  if (token?.role !== "admin") {
    throw new HttpsError("permission-denied", "Not allowed.");
  }
  const decision = decideAdminAccess(token, await isAdminMfaRequired());
  if (decision === "mfa-required") {
    throw new HttpsError("permission-denied", "Two-step verification is required.", { reason: "mfa-required" });
  }
  if (decision !== "allowed") {
    throw new HttpsError("permission-denied", "Not allowed.");
  }
  return uid;
}

/** A finite number in [min, max], or invalid-argument. */
export function requireNumberInRange(value: unknown, min: number, max: number, message: string): number {
  if (typeof value !== "number" || !Number.isFinite(value) || value < min || value > max) {
    throw new HttpsError("invalid-argument", message);
  }
  return value;
}
