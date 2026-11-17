package ca.weeklydeals.app.data.remote

/** Callable Cloud Function names; each must match an export in functions/src/index.ts. */
object CloudFunctions {
    /** `{ latitude, longitude, accuracyMeters }`, survivor only (backlog 3.4). */
    const val UPDATE_LIVE_LOCATION = "updateLiveLocation"

    /** No arguments; deletes the caller's `liveLocations` doc (backlog 3.4). */
    const val STOP_LIVE_LOCATION = "stopLiveLocation"
    const val SET_LOCATION_VIEWERS = "setLocationViewers"

    /** `{ clientAlertId, latitude?, longitude?, accuracyMeters? }`, survivor only (35.6 demo). */
    const val SEND_DISTRESS_ALERT = "sendDistressAlert"

    /** `{ alertId }`, the alert's own survivor only: cancels it as a false alarm (15.2). */
    const val CANCEL_ALERT = "cancelAlert"

    /**
     * `{ clientAlertId, lat?, lng?, msg? }`, survivor only: the SIMULATED satellite channel's
     * gateway (47.2); same alert as [SEND_DISTRESS_ALERT] for the same id.
     */
    const val RELAY_SATELLITE_SOS = "relaySatelliteSos"

    /** `{ alertId }`, admin only (35.3). */
    const val RESOLVE_ALERT = "resolveAlert"

    /** `{ uid, role }`, admin only (35.1). */
    const val SET_ROLE = "setRole"

    /** `{ survivorUid, staffUid }`, admin only (35.4). */
    const val ASSIGN_SUPPORT_STAFF = "assignSupportStaff"

    /** `{ displayName, title, phone, email }`, admin only, for the caller's own profile (35.4). */
    const val UPSERT_STAFF_PROFILE = "upsertStaffProfile"

    /** `{ amountCents, clientTxId }`, survivor only; sandbox test funds, idempotent per clientTxId (46.2). */
    const val ADD_SANDBOX_FUNDS = "addSandboxFunds"

    /** `{ deleteAccount? }`, survivor only; deletes the caller's cloud data, keeping evidence (13.3). */
    const val ERASE_MY_CLOUD_DATA = "eraseMyCloudData"

    /** `{ order }`, survivor only; the paired contacts' uids, most important first (45.2). */
    const val SET_ESCALATION_ORDER = "setEscalationOrder"

    /** `{ alertId }`, trusted only, for an alert the caller received (44.1/45.2). */
    const val ACKNOWLEDGE_ALERT = "acknowledgeAlert"
    const val DELETE_SHARED_JOURNAL_ENTRY = "deleteSharedJournalEntry"
}
