import { getFirestore, FieldValue } from "firebase-admin/firestore";
import { CallableRequest, HttpsError, onCall } from "firebase-functions/https";

const FIELDS = ["situationSummary", "documentsToGather", "medicalInfo"];

function requireRole(request: CallableRequest, role: string): string {
  if (!request.auth) throw new HttpsError("unauthenticated", "Sign-in required.");
  if (request.auth.token.role !== role) throw new HttpsError("permission-denied", "Account role cannot access this profile.");
  return request.auth.uid;
}

/** An empty replacement revokes sharing. Private values and recipient lists are never accepted. */
export const publishSharedProfile = onCall(async (request) => {
  const uid = requireRole(request, "survivor");
  const data = request.data as Record<string, unknown> | null;
  const fields = data?.fields;
  if (!data || Object.keys(data).some((key) => key !== "fields") ||
      !fields || typeof fields !== "object" || Array.isArray(fields) ||
      Object.entries(fields).some(([key, value]) => !FIELDS.includes(key) || typeof value !== "string" || value.length > 4000)) {
    throw new HttpsError("invalid-argument", "Only selected profile fields may be shared (maximum 4000 characters each).");
  }
  const ref = getFirestore().collection("sharedProfiles").doc(uid);
  // set replaces the entire projection so deselected fields cannot linger on the server.
  if (Object.keys(fields).length === 0) await ref.delete();
  else await ref.set({ fields, updatedAt: FieldValue.serverTimestamp() });
  return { saved: true };
});

/** Pairings are checked on every request; no arbitrary owner id or admin access is accepted. */
export const listSharedProfiles = onCall(async (request) => {
  const uid = requireRole(request, "trusted");
  const db = getFirestore();
  const pairings = await db.collection("pairings").where("trustedUid", "==", uid).where("status", "==", "accepted").get();
  const owners = [...new Set(pairings.docs.map((doc) => doc.get("survivorUid") as string))];
  const profiles = await Promise.all(owners.map(async (ownerUid) => {
    const snapshot = await db.collection("sharedProfiles").doc(ownerUid).get();
    const saved = snapshot.get("fields") as Record<string, unknown> | undefined;
    if (!saved) return null;
    const fields = Object.fromEntries(Object.entries(saved).filter(([key, value]) => FIELDS.includes(key) && typeof value === "string"));
    return Object.keys(fields).length ? { ownerUid, fields } : null;
  }));
  return { profiles: profiles.filter((profile) => profile !== null) };
});
