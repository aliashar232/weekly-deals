package ca.weeklydeals.app.data.auth

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.data.remote.FirestorePaths
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.TotpMultiFactorGenerator
import com.google.firebase.auth.TotpSecret
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * [AdminMfaRepository] with Firebase Authentication TOTP (Identity Platform). Logs only the
 * operation and error type, never codes, secrets or emails.
 */
class FirebaseAdminMfaRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val log: (String) -> Unit = ::debugLog,
) : AdminMfaRepository {

    override suspend fun resolveSignIn(challenge: MfaChallenge, code: String): AuthResult<Role> =
        runCatchingMfa("resolveSignIn") {
            val resolver = (challenge as? FirebaseMfaChallenge)?.resolver
                ?: return@runCatchingMfa failed("resolveSignIn", AuthError.Unknown)
            val hint = resolver.hints.firstOrNull { it.factorId == TotpMultiFactorGenerator.FACTOR_ID }
                ?: return@runCatchingMfa failed("resolveSignIn", AuthError.Unknown)
            val assertion = TotpMultiFactorGenerator.getAssertionForSignIn(hint.uid, code)
            val user = resolver.resolveSignIn(assertion).await().user
                ?: return@runCatchingMfa failed("resolveSignIn", AuthError.Unknown)
            val role = Role.fromClaim(user.getIdToken(false).await().claims[ROLE_CLAIM])
            if (role == null) {
                auth.signOut()
                failed("resolveSignIn", AuthError.Unknown)
            } else {
                AuthResult.Success(role)
            }
        }

    override suspend fun hasSecondFactor(): Boolean =
        auth.currentUser?.multiFactor?.enrolledFactors?.isNotEmpty() == true

    // Fails closed: any read problem means a second factor is required.
    override suspend fun isSecondFactorRequired(): Boolean = try {
        firestore.document(FirestorePaths.adminSecurity()).get().await().getBoolean(MFA_REQUIRED_FIELD) ?: true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("isSecondFactorRequired failed: ${e::class.simpleName}")
        true
    }

    override suspend fun startTotpEnrollment(): AuthResult<TotpEnrollment> = runCatchingMfa("startTotpEnrollment") {
        val user = auth.currentUser ?: return@runCatchingMfa failed("startTotpEnrollment", AuthError.Unknown)
        val session = user.multiFactor.session.await()
        val secret = TotpMultiFactorGenerator.generateSecret(session).await()
        val accountName = user.email?.takeIf { it.isNotBlank() } ?: DEFAULT_ACCOUNT_NAME
        AuthResult.Success(FirebaseTotpEnrollment(secret, secret.generateQrCodeUrl(accountName, ISSUER)))
    }

    override suspend fun finishTotpEnrollment(enrollment: TotpEnrollment, code: String): AuthResult<Unit> =
        runCatchingMfa("finishTotpEnrollment") {
            val secret = (enrollment as? FirebaseTotpEnrollment)?.secret
                ?: return@runCatchingMfa failed("finishTotpEnrollment", AuthError.Unknown)
            val user = auth.currentUser ?: return@runCatchingMfa failed("finishTotpEnrollment", AuthError.Unknown)
            val assertion = TotpMultiFactorGenerator.getAssertionForEnrollment(secret, code)
            user.multiFactor.enroll(assertion, FACTOR_DISPLAY_NAME).await()
            try {
                // The new token carries the second factor that Security Rules check.
                user.getIdToken(true).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("finishTotpEnrollment token refresh failed: ${AuthErrorMapper.map(e).name}")
            }
            AuthResult.Success(Unit)
        }

    private inline fun <T> runCatchingMfa(operation: String, block: () -> AuthResult<T>): AuthResult<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failed(operation, AuthErrorMapper.map(e))
    }

    private fun failed(operation: String, error: AuthError): AuthResult.Failure {
        log("$operation failed: ${error.name}")
        return AuthResult.Failure(error)
    }

    private companion object {
        const val ROLE_CLAIM = "role"
        const val MFA_REQUIRED_FIELD = "mfaRequired"
        const val ISSUER = "Weekly Deals"
        const val DEFAULT_ACCOUNT_NAME = "admin"
        const val FACTOR_DISPLAY_NAME = "Authenticator"
        const val TAG = "AdminMfaRepository"

        fun debugLog(message: String) {
            if (BuildConfig.DEBUG) Log.w(TAG, message)
        }
    }
}

/** Keeps the SDK secret inside; the UI sees only the text to show. */
internal class FirebaseTotpEnrollment(val secret: TotpSecret, override val qrCodeUri: String) : TotpEnrollment {
    override val sharedSecretKey: String get() = secret.sharedSecretKey

    // Never print the secret.
    override fun toString(): String = "TotpEnrollment"
}
