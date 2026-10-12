import { initializeApp } from "firebase-admin/app";
import { setGlobalOptions } from "firebase-functions/options";

initializeApp();

// Montreal, so account data for Canadian survivors stays in Canada.
// The Android client must call functions in this same region.
setGlobalOptions({ region: "northamerica-northeast1" });

export { completeSignUp, setAdminRole } from "./roles";
export { acceptTrustedContactInvite, createTrustedContactInvite, listTrustedContactPairings } from "./messaging";
export { onMessageCreated } from "./notifications";
export { publishSharedProfile, listSharedProfiles } from "./profiles";
export { createDocumentCaseInvite, acceptDocumentCaseInvite, listDocumentCases, publishSharedDocument, revokeSharedDocument } from "./documents";
