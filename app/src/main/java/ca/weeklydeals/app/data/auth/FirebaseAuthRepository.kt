package ca.weeklydeals.app.data.auth

import android.util.Log
import ca.weeklydeals.app.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * [AuthRepository] backed by Firebase Authentication and Firestore. A plain sign-up saves its
 * role in users/{uid} directly, which works on Firebase's free Spark plan without Cloud Functions.
 * Logs only the operation and error type, never emails, passwords, invite codes or messages.
 *
 * A trusted sign-up with an invite code (#10) instead calls the completeSignUp callable in
 * functions/, which redeems the code, pairs the accounts and saves the role in one step.
 * [currentUserPublicKey] returns this device's message public key, which that call sends.
 */
class FirebaseAuthRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions,
    private val log: (String) -> Unit = ::debugLog,
    private val currentUserPublicKey: (() -> String)? = null,
) : AuthRepository {

    // Runs to the end even if the caller is cancelled, so a half-done sign-up still cleans up.
    override suspend fun signUp(email: String, password: String, role: Role, inviteCode: String?): AuthResult<Role> =
        withContext(NonCancellable) {
            if (role == Role.ADMIN) return@withContext failed("signUp", AuthError.PermissionDenied)
            val code = inviteCode?.let { AuthManager.normalizeInviteCode(it) }?.takeIf { it.isNotEmpty() }
            if (code != null && role != Role.TRUSTED) return@withContext failed("signUp", AuthError.PermissionDenied)

            val user = try {
                auth.createUserWithEmailAndPassword(email, password).await().user
            } catch (e: Exception) {
                return@withContext failed("signUp", e)
            } ?: return@withContext failed("signUp", AuthError.Unknown)

            val inviteRequest = code?.let { redeemed ->
                val publicKey = try {
                    currentUserPublicKey?.invoke()?.takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                }
                if (publicKey == null) {
                    // The server cannot pair without the key, so no account is kept.
                    discardAccount(user)
                    return@withContext failed("signUp", AuthError.Unknown)
                }
                mapOf("role" to role.claim, "inviteCode" to redeemed, "publicKey" to publicKey)
            }

            try {
                if (inviteRequest == null) {
                    firestore.collection(USERS).document(user.uid).set(
                        mapOf("role" to role.claim, "createdAt" to FieldValue.serverTimestamp()),
                    ).await()
                } else {
                    functions.getHttpsCallable(COMPLETE_SIGN_UP).call(inviteRequest).await()
                }
            } catch (e: Exception) {
                discardAccount(user)
                return@withContext failed("signUp", AuthErrorMapper.map(e, inviteSignUp = code != null))
            }

            try {
                user.getIdToken(true).await()
            } catch (e: Exception) {
                // The role is already in Firestore (the callable also sets the claim);
                // refresh prompts authState to read it.
                log("signUp token refresh failed: ${AuthErrorMapper.map(e).name}")
            }
            AuthResult.Success(role)
        }

    override suspend fun signIn(email: String, password: String): AuthResult<Role> = runCatchingAuth("signIn") {
        val user = auth.signInWithEmailAndPassword(email, password).await().user
            ?: return@runCatchingAuth failed("signIn", AuthError.Unknown)
        val role = roleFor(user)
        if (role == null) {
            // Only possible if a failed sign-up could not delete its account.
            auth.signOut()
            failed("signIn", AuthError.Unknown)
        } else {
            AuthResult.Success(role)
        }
    }

    override suspend fun sendPasswordReset(email: String): AuthResult<Unit> = runCatchingAuth("sendPasswordReset") {
        try {
            auth.sendPasswordResetEmail(email).await()
        } catch (_: FirebaseAuthInvalidUserException) {
            // Same result as for a real account.
        }
        AuthResult.Success(Unit)
    }

    override fun signOut() {
        auth.signOut()
    }

    override suspend fun currentRole(): Role? {
        val user = auth.currentUser ?: return null
        return when (val state = stateOf(user)) {
            is AuthState.SignedIn -> state.role
            else -> null
        }
    }

    // Token changes cover sign-in and sign-out. Role data is read from Firestore.
    @OptIn(ExperimentalCoroutinesApi::class)
    override val authState: Flow<AuthState> = callbackFlow {
        val listener = FirebaseAuth.IdTokenListener { trySend(it.currentUser) }
        auth.addIdTokenListener(listener)
        awaitClose { auth.removeIdTokenListener(listener) }
    }.mapLatest { user -> if (user == null) AuthState.SignedOut else stateOf(user) }
        .distinctUntilChanged()

    private suspend fun stateOf(user: FirebaseUser): AuthState {
        val role = try {
            roleFor(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("token read failed: ${AuthErrorMapper.map(e).name}")
            return AuthState.RoleUnavailable(user.uid)
        }
        if (role == null) return AuthState.MissingRole(user.uid)
        return AuthState.SignedIn(user.uid, role)
    }

    /** Firestore is authoritative; the custom claim remains a fallback for older accounts. */
    private suspend fun roleFor(user: FirebaseUser): Role? {
        val saved = firestore.collection(USERS).document(user.uid).get().await()
        Role.fromClaim(saved.get("role"))?.let { return it }
        return Role.fromClaim(user.getIdToken(false).await().claims[ROLE_CLAIM])
    }

    /** Deletes an account whose role could not be set; signs out if even that fails. */
    private suspend fun discardAccount(user: FirebaseUser) {
        try {
            user.delete().await()
        } catch (e: Exception) {
            log("signUp cleanup failed: ${AuthErrorMapper.map(e).name}")
        }
        auth.signOut()
    }

    private inline fun <T> runCatchingAuth(operation: String, block: () -> AuthResult<T>): AuthResult<T> =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(operation, e)
        }

    private fun failed(operation: String, error: Throwable): AuthResult.Failure =
        failed(operation, AuthErrorMapper.map(error))

    private fun failed(operation: String, error: AuthError): AuthResult.Failure {
        log("$operation failed: ${error.name}")
        return AuthResult.Failure(error)
    }

    private companion object {
        const val USERS = "users"
        const val COMPLETE_SIGN_UP = "completeSignUp"
        const val ROLE_CLAIM = "role"
        const val TAG = "AuthRepository"

        fun debugLog(message: String) {
            // Release builds log nothing (design doc 4.5).
            if (BuildConfig.DEBUG) Log.w(TAG, message)
        }
    }
}

/** The error's type name only, e.g. "Network", safe to log. */
internal val AuthError.name: String get() = this::class.simpleName ?: "AuthError"
