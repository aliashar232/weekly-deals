import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/https";
import { AUDIT_LOG, field, requireAdmin, requireUid } from "./auth";
import { USER_STATUS } from "./location";

/**
 * Support staff (backlog 35.4). Staff are admin accounts; their work contact details
 * live in staffProfiles/{adminUid}, readable by admins only. Never log profile fields.
 */

export const STAFF_PROFILES = "staffProfiles";
const USERS = "users";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function requireText(data: unknown, name: string, maxLength: number, required: boolean): string {
  const value = field(data, name);
  if (value === undefined || value === null) {
    if (required) throw new HttpsError("invalid-argument", `${name} is required.`);
    return "";
  }
  if (typeof value !== "string") {
    throw new HttpsError("invalid-argument", `${name} must be text.`);
  }
  const trimmed = value.trim();
  if ((required && trimmed.length === 0) || trimmed.length > maxLength) {
    throw new HttpsError("invalid-argument", `${name} must be ${required ? "1" : "0"} to ${maxLength} characters.`);
  }
  return trimmed;
}

/** Creates or replaces the calling admin's own staff profile. */
export const upsertStaffProfile = onCall(async (request): Promise<{ uid: string }> => {
  const uid = await requireAdmin(request);
  const displayName = requireText(request.data, "displayName", 100, true);
  const title = requireText(request.data, "title", 100, false);
  const phone = requireText(request.data, "phone", 32, false);
  const email = requireText(request.data, "email", 254, false);
  if (email.length > 0 && !EMAIL.test(email)) {
    throw new HttpsError("invalid-argument", "email must be an email address.");
  }
  await getFirestore().collection(STAFF_PROFILES).doc(uid).set({
    displayName,
    title,
    phone,
    email,
    updatedAt: FieldValue.serverTimestamp(),
  });
  return { uid };
});

/**
 * Assigns a support staff member to a survivor. The staff member must be an admin
 * with a staff profile, and the target must be a survivor. Audited.
 */
export const assignSupportStaff = onCall(async (request): Promise<{ survivorUid: string; staffUid: string }> => {
  const actorUid = await requireAdmin(request);
  const survivorUid = requireUid(field(request.data, "survivorUid"));
  const staffUid = requireUid(field(request.data, "staffUid"));

  const db = getFirestore();
  const survivorRef = db.collection(USERS).doc(survivorUid);
  const staffUserRef = db.collection(USERS).doc(staffUid);
  const staffProfileRef = db.collection(STAFF_PROFILES).doc(staffUid);
  const statusRef = db.collection(USER_STATUS).doc(survivorUid);
  await db.runTransaction(async (tx) => {
    const [survivor, staffUser, staffProfile, status] = await Promise.all([
      tx.get(survivorRef),
      tx.get(staffUserRef),
      tx.get(staffProfileRef),
      tx.get(statusRef),
    ]);
    if (!survivor.exists) {
      throw new HttpsError("not-found", "No such survivor.");
    }
    if (survivor.get("role") !== "survivor") {
      throw new HttpsError("failed-precondition", "Support staff can only be assigned to survivors.");
    }
    if (staffUser.get("role") !== "admin" || !staffProfile.exists) {
      throw new HttpsError("failed-precondition", "The staff member must be an admin with a staff profile.");
    }

    const now = FieldValue.serverTimestamp();
    if (status.exists) {
      tx.update(statusRef, { assignedStaffUid: staffUid, updatedAt: now });
    } else {
      tx.create(statusRef, { status: "safe", assignedStaffUid: staffUid, updatedAt: now });
    }
    tx.create(db.collection(AUDIT_LOG).doc(), {
      action: "assignSupportStaff",
      actorUid,
      targetUid: survivorUid,
      staffUid,
      at: now,
    });
  });
  return { survivorUid, staffUid };
});
