import { initializeApp } from "firebase-admin/app";
import { setGlobalOptions } from "firebase-functions/options";

initializeApp();

// Montreal, so account data for Canadian survivors stays in Canada.
// The Android client must call functions in this same region.
setGlobalOptions({ region: "northamerica-northeast1" });

export { completeSignUp, setAdminRole, setRole } from "./roles";
export {
  cancelAlert,
  relaySatelliteSos,
  resolveAlert,
  sendDistressAlert,
  setLocationViewers,
  stopLiveLocation,
  updateLiveLocation,
} from "./location";
export { assignSupportStaff, upsertStaffProfile } from "./staff";
export { acceptTrustedContactInvite, createTrustedContactInvite, listTrustedContactPairings } from "./messaging";
export { onMessageCreated } from "./notifications";
export { deleteExpiredVoiceAudio, expireMessages } from "./expireMessages";
export { publishSharedProfile, listSharedProfiles } from "./profiles";
export { replySupportMessage, sendSupportMessage } from "./support";
export { lastSeenSharing, recordLastSeen } from "./presence";
export { createDocumentCaseInvite, acceptDocumentCaseInvite, listDocumentCases, publishSharedDocument, revokeSharedDocument } from "./documents";
export { addSandboxFunds } from "./wallet";
export { eraseMyCloudData } from "./erase";
export { acknowledgeAlert } from "./acknowledgements";
export { escalateAlerts, setEscalationOrder } from "./escalation";
export { deleteSharedJournalEntry } from "./sharedEntryDeletion";
export { askAssistant } from "./assistant";
export { talkItThrough } from "./talkItThrough";
