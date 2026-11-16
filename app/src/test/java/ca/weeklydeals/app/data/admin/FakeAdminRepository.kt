package ca.weeklydeals.app.data.admin

import ca.weeklydeals.app.data.auth.AdminMfaRepository
import ca.weeklydeals.app.data.auth.AuthError
import ca.weeklydeals.app.data.auth.AuthResult
import ca.weeklydeals.app.data.auth.MfaChallenge
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.auth.TotpEnrollment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** In-memory [AdminRepository]: set the flows' values, then check [calls]. */
class FakeAdminRepository : AdminRepository {
    val calls = mutableListOf<String>()
    val users = MutableStateFlow<List<UserStatusEntry>>(emptyList())
    val alerts = MutableStateFlow<List<AlertEntry>>(emptyList())
    val staff = MutableStateFlow<Map<String, StaffProfile>>(emptyMap())
    val liveLocations = MutableStateFlow<Map<String, LiveLocationEntry>>(emptyMap())
    val recentAlerts = MutableStateFlow<List<AlertEntry>>(emptyList())
    val medical = MutableStateFlow<Map<String, AlertMedical>>(emptyMap())

    /** The window start the last observeRecentAlerts call asked for. */
    var recentSince: Long? = null

    /** When true, observeRecentAlerts fails like a denied Firestore listener. */
    var failRecent = false

    /** When true, observeUserStatuses fails like a denied Firestore listener. */
    var failUsers = false
    var actionResult = true

    override fun observeUserStatuses(): Flow<List<UserStatusEntry>> =
        if (failUsers) flow { calls += "observeUserStatuses"; throw AdminDataException("users") }
        else users.onStart { calls += "observeUserStatuses" }

    override fun observeActiveAlerts(): Flow<List<AlertEntry>> = alerts.onStart { calls += "observeActiveAlerts" }

    override fun observeLiveLocation(uid: String): Flow<LiveLocationEntry?> =
        liveLocations.map { it[uid] }.onStart { calls += "observeLiveLocation:$uid" }

    override fun observeStaff(): Flow<Map<String, StaffProfile>> = staff.onStart { calls += "observeStaff" }

    override fun observeRecentAlerts(sinceMillis: Long): Flow<List<AlertEntry>> {
        recentSince = sinceMillis
        return if (failRecent) flow { calls += "observeRecentAlerts"; throw AdminDataException("recentAlerts") }
        else recentAlerts.onStart { calls += "observeRecentAlerts" }
    }

    override fun observeAlertMedical(alertId: String): Flow<AlertMedical?> =
        medical.map { it[alertId] }.onStart { calls += "observeAlertMedical:$alertId" }

    override suspend fun resolveAlert(alertId: String): Boolean {
        calls += "resolveAlert:$alertId"
        return actionResult
    }

    override suspend fun assignStaff(survivorUid: String, staffUid: String): Boolean {
        calls += "assignStaff:$survivorUid:$staffUid"
        return actionResult
    }
}

class FakeTotpEnrollment(override val sharedSecretKey: String = "SECRET", override val qrCodeUri: String = "otpauth://totp/x") :
    TotpEnrollment

/** In-memory [AdminMfaRepository]. */
class FakeAdminMfaRepository(
    var required: Boolean = true,
    var enrolled: Boolean = false,
) : AdminMfaRepository {
    val calls = mutableListOf<String>()
    var resolveResult: AuthResult<Role> = AuthResult.Success(Role.ADMIN)
    var startResult: AuthResult<TotpEnrollment> = AuthResult.Success(FakeTotpEnrollment())
    var finishResult: AuthResult<Unit> = AuthResult.Success(Unit)

    override suspend fun resolveSignIn(challenge: MfaChallenge, code: String): AuthResult<Role> {
        calls += "resolveSignIn:$code"
        return resolveResult
    }

    override suspend fun hasSecondFactor(): Boolean = enrolled.also { calls += "hasSecondFactor" }

    override suspend fun isSecondFactorRequired(): Boolean = required.also { calls += "isSecondFactorRequired" }

    override suspend fun startTotpEnrollment(): AuthResult<TotpEnrollment> {
        calls += "startTotpEnrollment"
        return startResult
    }

    override suspend fun finishTotpEnrollment(enrollment: TotpEnrollment, code: String): AuthResult<Unit> {
        calls += "finishTotpEnrollment:$code"
        if (finishResult is AuthResult.Success) enrolled = true
        return finishResult
    }

    companion object {
        val REJECTED: AuthResult<Unit> = AuthResult.Failure(AuthError.InvalidCredentials)
    }
}
