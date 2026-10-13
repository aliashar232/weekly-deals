package ca.weeklydeals.app.data.auth

import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthMultiFactorException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.MultiFactorResolver
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import java.io.IOException

/** Maps Firebase Authentication, Firestore and invite-redemption failures to [AuthError]. */
internal object AuthErrorMapper {
    private const val INVALID_EMAIL = "ERROR_INVALID_EMAIL"
    private const val EXPIRED = "expired"

    /**
     * [inviteSignUp] is true for a trusted sign-up that redeems an invite code (#10). Then the
     * malformed, unknown, or expired direct-Firestore invite becomes a safe sign-up message.
     */
    fun map(error: Throwable, inviteSignUp: Boolean = false): AuthError = when (error) {
        is TrustedInviteException.Expired -> AuthError.InviteExpired
        is TrustedInviteException.Invalid -> AuthError.InvalidInvite
        // Before its parent, FirebaseAuthInvalidCredentialsException.
        is FirebaseAuthWeakPasswordException -> AuthError.WeakPassword
        is FirebaseAuthInvalidCredentialsException ->
            if (error.errorCode == INVALID_EMAIL) AuthError.InvalidEmail else AuthError.InvalidCredentials
        // "No such account" looks the same as a wrong password.
        is FirebaseAuthInvalidUserException -> AuthError.InvalidCredentials
        is FirebaseAuthUserCollisionException -> AuthError.EmailAlreadyInUse
        is FirebaseAuthMultiFactorException -> AuthError.MfaRequired(FirebaseMfaChallenge(error.resolver))
        is FirebaseTooManyRequestsException -> AuthError.TooManyRequests
        is FirebaseNetworkException -> AuthError.Network
        is FirebaseFirestoreException -> mapFirestoreError(error)
        is FirebaseFunctionsException -> mapFunctionsError(error, inviteSignUp)
        is FirebaseException -> if (isConnectionFailure(error)) AuthError.Network else AuthError.Unknown
        else -> AuthError.Unknown
    }

    // Firebase Auth reports some connection failures (refused, dropped, unresolvable host)
    // as "An internal error has occurred. [ <socket message> ]" instead of
    // FirebaseNetworkException, so recognise the common socket messages.
    private val CONNECTION_FAILURE_HINTS = listOf(
        "failed to connect",
        "unexpected end of stream",
        "unable to resolve host",
        "connection refused",
        "connection reset",
        "connection abort",
        "timeout",
        "timed out",
    )

    private fun isConnectionFailure(error: FirebaseException): Boolean {
        val message = error.message.orEmpty().lowercase()
        return error.cause is IOException || CONNECTION_FAILURE_HINTS.any { it in message }
    }

    private fun mapFunctionsError(error: FirebaseFunctionsException, inviteSignUp: Boolean): AuthError = when (error.code) {
        FirebaseFunctionsException.Code.ALREADY_EXISTS -> AuthError.RoleAlreadySet
        FirebaseFunctionsException.Code.PERMISSION_DENIED -> AuthError.PermissionDenied
        FirebaseFunctionsException.Code.NOT_FOUND,
        FirebaseFunctionsException.Code.INVALID_ARGUMENT,
        FirebaseFunctionsException.Code.FAILED_PRECONDITION,
        -> if (inviteSignUp) AuthError.InvalidInvite else AuthError.Unknown
        // The server's expired-invite error says "expired"; a client-side timeout does not.
        FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
            if (inviteSignUp && isExpiredInvite(error)) AuthError.InviteExpired else AuthError.Network
        FirebaseFunctionsException.Code.UNAVAILABLE -> AuthError.Network
        FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> AuthError.TooManyRequests
        // The SDK reports a dropped connection as INTERNAL with the IOException as cause.
        FirebaseFunctionsException.Code.INTERNAL ->
            if (error.cause is IOException) AuthError.Network else AuthError.Unknown
        else -> AuthError.Unknown
    }

    private fun mapFirestoreError(error: FirebaseFirestoreException): AuthError = when (error.code) {
        FirebaseFirestoreException.Code.ALREADY_EXISTS -> AuthError.RoleAlreadySet
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> AuthError.PermissionDenied
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> AuthError.Network
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> AuthError.TooManyRequests
        FirebaseFirestoreException.Code.INTERNAL ->
            if (isConnectionFailure(error)) AuthError.Network else AuthError.Unknown
        else -> AuthError.Unknown
    }

    private fun isExpiredInvite(error: FirebaseFunctionsException): Boolean =
        EXPIRED in error.message.orEmpty().lowercase()
}

/** Keeps Firebase's resolver for the admin MFA step without exposing it to ViewModels. */
internal class FirebaseMfaChallenge(val resolver: MultiFactorResolver) : MfaChallenge {
    override val factorIds: List<String> get() = resolver.hints.map { it.factorId }
}
