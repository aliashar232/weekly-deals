package ca.weeklydeals.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.UnavailableAuthRepository
import ca.weeklydeals.app.ui.auth.AuthCompletion
import ca.weeklydeals.app.ui.auth.AuthMode
import ca.weeklydeals.app.ui.auth.AuthScreen
import ca.weeklydeals.app.ui.auth.AuthViewModel
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

class MainActivity : ComponentActivity() {
    private var backgroundExit: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as WeeklyDealsApplication).container
        setContent {
            val authViewModel: AuthViewModel = viewModel { AuthViewModel(container.authManager) }
            WeeklyDealsTheme {
                WeeklyDealsApp(
                    authViewModel = authViewModel,
                    onPrivacyChanged = { privateScreen ->
                        if (privateScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    },
                    registerBackgroundExit = { backgroundExit = it },
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        backgroundExit?.invoke()
    }
}

private enum class Screen { Cover, Login, CreateAccount, Dashboard }

/**
 * Accounts are real (through [authViewModel]); the gate PIN is still kept in memory for the
 * session only, until the passcode-gate story stores it as design doc 3.3.4 describes.
 */
@Composable
fun WeeklyDealsApp(
    authViewModel: AuthViewModel,
    onPrivacyChanged: (Boolean) -> Unit = {},
    registerBackgroundExit: ((() -> Unit)?) -> Unit = {},
) {
    // Private navigation and PIN deliberately are not saved or restored after process recreation.
    var screen by remember { mutableStateOf(Screen.Cover) }
    var demoPin by remember { mutableStateOf("482913") }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(CoverTab.Home) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var featureNotice by remember { mutableStateOf<Job?>(null) }
    val authUi by authViewModel.state.collectAsStateWithLifecycle()
    val signedIn by authViewModel.signedIn.collectAsStateWithLifecycle()
    // The PIN chosen on Create Account, applied only once the account exists.
    var pendingPin by remember { mutableStateOf<String?>(null) }

    fun exitToCover() {
        featureNotice?.cancel()
        query = ""
        submittedQuery = ""
        tab = CoverTab.Home
        screen = Screen.Cover
        snackbar.currentSnackbarData?.dismiss()
        authViewModel.clearMessage()
    }

    LaunchedEffect(authUi.completed) {
        when (authUi.completed) {
            AuthCompletion.AccountCreated -> {
                pendingPin?.let { demoPin = it }
                pendingPin = null
                exitToCover()
            }
            is AuthCompletion.SignedIn -> exitToCover()
            null -> return@LaunchedEffect
        }
        authViewModel.completionHandled()
    }

    DisposableEffect(screen) {
        onPrivacyChanged(screen != Screen.Cover)
        onDispose { }
    }
    DisposableEffect(Unit) {
        registerBackgroundExit {
            if (screen != Screen.Cover) exitToCover()
        }
        onDispose { registerBackgroundExit(null) }
    }
    BackHandler(enabled = screen != Screen.Cover || tab != CoverTab.Home) { exitToCover() }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            when (screen) {
                Screen.Cover -> CoverScreen(
                    query = query,
                    submittedQuery = submittedQuery,
                    onQueryChange = { query = it },
                    onSearch = {
                        val input = query.trim()
                        if (Regex("^#[0-9]{6}$").matches(input)) {
                            query = ""
                            if (input == "#$demoPin") {
                                submittedQuery = ""
                                screen = Screen.Dashboard
                            } else {
                                // An unmatched query produces the same result as an ordinary empty search.
                                submittedQuery = "\u0000"
                            }
                        } else submittedQuery = input
                    },
                    tab = tab,
                    onTabChange = { tab = it; query = ""; submittedQuery = "" },
                    savedIds = saved,
                    onToggleSaved = { id -> saved = if (id in saved) saved - id else saved + id },
                    onOpenAccount = { screen = Screen.CreateAccount },
                    signedIn = signedIn,
                    onSignOut = authViewModel::signOut,
                )
                Screen.Login, Screen.CreateAccount -> AuthScreen(
                    mode = if (screen == Screen.Login) AuthMode.Login else AuthMode.CreateAccount,
                    onBack = ::exitToCover,
                    onSwitchMode = {
                        authViewModel.clearMessage()
                        screen = if (it == AuthMode.Login) Screen.Login else Screen.CreateAccount
                    },
                    onCreateAccount = { email, password, pin ->
                        pendingPin = pin
                        authViewModel.createAccount(email, password)
                    },
                    onLogin = authViewModel::logIn,
                    onForgotPassword = authViewModel::sendPasswordReset,
                    busy = authUi.busy,
                    message = authUi.message,
                )
                Screen.Dashboard -> DashboardScreen(
                    onQuickExit = ::exitToCover,
                    onFeatureSelected = { name ->
                        featureNotice?.cancel()
                        featureNotice = scope.launch { snackbar.showSnackbar("$name is not available in this prototype.") }
                    },
                )
            }
            if (screen == Screen.Dashboard) {
                SnackbarHost(snackbar, modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                    .padding(bottom = 76.dp))
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 820)
@Composable
private fun AppPreview() {
    val previewViewModel = remember { AuthViewModel(AuthManager(UnavailableAuthRepository)) }
    WeeklyDealsTheme { WeeklyDealsApp(authViewModel = previewViewModel) }
}
