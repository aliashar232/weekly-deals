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
import com.google.firebase.functions.FirebaseFunctionsException
import java.io.IOException

/** Maps Firebase Auth and Cloud Functions failures to [AuthError]. */
internal object AuthErrorMapper {
    private const val INVALID_EMAIL = "ERROR_INVALID_EMAIL"

    fun map(error: Throwable): AuthError = when (error) {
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
        is FirebaseFunctionsException -> mapFunctionsError(error)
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

    private fun mapFunctionsError(error: FirebaseFunctionsException): AuthError = when (error.code) {
        FirebaseFunctionsException.Code.ALREADY_EXISTS -> AuthError.RoleAlreadySet
        FirebaseFunctionsException.Code.PERMISSION_DENIED -> AuthError.PermissionDenied
        FirebaseFunctionsException.Code.UNAVAILABLE,
        FirebaseFunctionsException.Code.DEADLINE_EXCEEDED,
        -> AuthError.Network
        FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> AuthError.TooManyRequests
        // The SDK reports a dropped connection as INTERNAL with the IOException as cause.
        FirebaseFunctionsException.Code.INTERNAL ->
            if (error.cause is IOException) AuthError.Network else AuthError.Unknown
        else -> AuthError.Unknown
    }
}

/** Keeps Firebase's resolver for the admin MFA step without exposing it to ViewModels. */
internal class FirebaseMfaChallenge(val resolver: MultiFactorResolver) : MfaChallenge {
    override val factorIds: List<String> get() = resolver.hints.map { it.factorId }
}
