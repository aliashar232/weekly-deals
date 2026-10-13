package ca.weeklydeals.app.data.auth

/**
 * Multi-factor authentication for admin accounts (backlog 35.1, design doc 3.2.4): TOTP from an
 * authenticator app. Kept apart from [AuthRepository] because survivors and trusted contacts
 * never use it.
 */
interface AdminMfaRepository {
    /** Finishes a sign-in that failed with [AuthError.MfaRequired], using a 6-digit TOTP [code]. */
    suspend fun resolveSignIn(challenge: MfaChallenge, code: String): AuthResult<Role>

    /** True if the signed-in account has a second factor enrolled. */
    suspend fun hasSecondFactor(): Boolean

    /**
     * Whether the backend requires admins to use a second factor, from `config/adminSecurity`.
     * Missing config means required; only the local emulator demo turns it off.
     */
    suspend fun isSecondFactorRequired(): Boolean

    /** Starts TOTP enrollment for the signed-in admin. */
    suspend fun startTotpEnrollment(): AuthResult<TotpEnrollment>

    /** Confirms enrollment with the first code from the authenticator app. */
    suspend fun finishTotpEnrollment(enrollment: TotpEnrollment, code: String): AuthResult<Unit>
}

/** A pending TOTP enrollment. Implementations keep the SDK secret inside. */
interface TotpEnrollment {
    /** Base32 secret to type into an authenticator app. Show only on screen; never log it. */
    val sharedSecretKey: String

    /** `otpauth://` URI for a QR code. */
    val qrCodeUri: String
}

/** Used when Firebase is not configured, and in previews. Every operation fails. */
object UnavailableAdminMfaRepository : AdminMfaRepository {
    override suspend fun resolveSignIn(challenge: MfaChallenge, code: String): AuthResult<Role> =
        AuthResult.Failure(AuthError.Unknown)

    override suspend fun hasSecondFactor(): Boolean = false

    override suspend fun isSecondFactorRequired(): Boolean = true

    override suspend fun startTotpEnrollment(): AuthResult<TotpEnrollment> = AuthResult.Failure(AuthError.Unknown)

    override suspend fun finishTotpEnrollment(enrollment: TotpEnrollment, code: String): AuthResult<Unit> =
        AuthResult.Failure(AuthError.Unknown)
}
