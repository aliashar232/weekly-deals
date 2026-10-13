/**
 * Pure admin-access decision (backlog 35.1/35.5, audit SEC-5). Kept free of Firebase
 * imports so it can be unit-tested without the emulators.
 *
 * An admin needs the `role == "admin"` claim AND a second factor on this sign-in
 * (Identity Platform puts `firebase.sign_in_second_factor` in the ID token, e.g. "totp"),
 * unless config/adminSecurity.mfaRequired is explicitly false (emulator demo only).
 * The same definition is in firebase/firestore.rules isAdmin().
 */

/** The ID token claims the decision needs; extra claims are ignored. */
export interface AdminTokenClaims {
  role?: unknown;
  firebase?: { sign_in_second_factor?: unknown } | unknown;
}

/** True if the token was minted after a second-factor sign-in. */
export function hasSecondFactor(token: AdminTokenClaims | undefined): boolean {
  const firebase = token?.firebase;
  if (typeof firebase !== "object" || firebase === null) return false;
  const factor = (firebase as { sign_in_second_factor?: unknown }).sign_in_second_factor;
  return typeof factor === "string" && factor.length > 0;
}

/**
 * Reads config/adminSecurity data. A missing doc or field, or any value other
 * than the boolean false, means MFA is required.
 */
export function mfaRequiredFromConfig(data: Record<string, unknown> | undefined): boolean {
  return data?.mfaRequired !== false;
}

export type AdminDecision = "allowed" | "not-admin" | "mfa-required";

export function decideAdminAccess(token: AdminTokenClaims | undefined, mfaRequired: boolean): AdminDecision {
  if (token?.role !== "admin") return "not-admin";
  if (mfaRequired && !hasSecondFactor(token)) return "mfa-required";
  return "allowed";
}
