import { getFirestore } from "firebase-admin/firestore";
import { CallableRequest, HttpsError } from "firebase-functions/https";

export const MEDICAL_FIELDS = ["allergies", "conditions", "medications", "notes"] as const;

/** Only an explicit, bounded medical payload is accepted; no profile is copied implicitly. */
export function medicalPayload(value: unknown): Record<string, string> | null {
  if (value === undefined || value === null) return null;
  if (typeof value !== "object" || Array.isArray(value)) throw new HttpsError("invalid-argument", "Invalid medical information.");
  const fields = value as Record<string, unknown>;
  if (Object.keys(fields).some((key) => !(MEDICAL_FIELDS as readonly string[]).includes(key))) {
    throw new HttpsError("invalid-argument", "Unsupported medical field.");
  }
  const result: Record<string, string> = {};
  for (const key of MEDICAL_FIELDS) {
    if (!(key in fields)) continue;
    if (typeof fields[key] !== "string" || fields[key].length > 1000) {
      throw new HttpsError("invalid-argument", "Medical fields must be strings of at most 1,000 characters.");
    }
    if (fields[key].trim()) result[key] = fields[key];
  }
  return Object.keys(result).length ? result : null;
}

/** Match the app's Firestore role model; a stored downgrade overrides legacy claims. */
export async function requireAlertSurvivor(request: CallableRequest): Promise<string> {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign-in required.");
  const user = await getFirestore().doc(`users/${request.auth.uid}`).get();
  const role = user.exists ? user.get("role") : request.auth.token.role;
  if (role !== "survivor") throw new HttpsError("permission-denied", "Not allowed.");
  return request.auth.uid;
}
