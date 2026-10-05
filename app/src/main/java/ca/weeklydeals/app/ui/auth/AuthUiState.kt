package ca.weeklydeals.app.ui.auth

/** Ephemeral presentation state supplied by the host; this does not authenticate an account. */
enum class AuthStatus { Idle, Loading, Error, Success }

data class AuthUiState(
    val status: AuthStatus = AuthStatus.Idle,
    val message: String? = null,
)
