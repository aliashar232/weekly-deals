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
import ca.weeklydeals.app.ui.auth.AuthMode
import ca.weeklydeals.app.ui.auth.AuthScreen
import ca.weeklydeals.app.ui.auth.AuthStatus
import ca.weeklydeals.app.ui.auth.AuthUiState
import ca.weeklydeals.app.ui.cover.CoverScreen
import ca.weeklydeals.app.ui.cover.CoverStatus
import ca.weeklydeals.app.ui.cover.CoverTab
import ca.weeklydeals.app.ui.cover.CoverUiState
import ca.weeklydeals.app.ui.dashboard.DashboardScreen
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var backgroundExit: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WeeklyDealsTheme {
                WeeklyDealsApp(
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

/** UI prototype only. A future repository/authentication layer must replace these demo callbacks. */
@Composable
fun WeeklyDealsApp(
    onPrivacyChanged: (Boolean) -> Unit = {},
    registerBackgroundExit: ((() -> Unit)?) -> Unit = {},
) {
    // Private navigation and PIN deliberately are not saved or restored after process recreation.
    var screen by remember { mutableStateOf(Screen.Cover) }
    var demoPin by remember { mutableStateOf("482913") }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var promoCodeMiss by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(CoverTab.Home) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    var authUiState by remember { mutableStateOf(AuthUiState()) }
    var coverUiState by remember { mutableStateOf(CoverUiState()) }
    var pendingDemoPin by remember { mutableStateOf<String?>(null) }
    var authRequest by remember { mutableStateOf<Job?>(null) }
    var dealsRequest by remember { mutableStateOf<Job?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var featureNotice by remember { mutableStateOf<Job?>(null) }

    fun exitToCover() {
        authRequest?.cancel()
        dealsRequest?.cancel()
        featureNotice?.cancel()
        pendingDemoPin = null
        authUiState = AuthUiState()
        coverUiState = CoverUiState()
        query = ""
        submittedQuery = ""
        promoCodeMiss = false
        tab = CoverTab.Home
        screen = Screen.Cover
        snackbar.currentSnackbarData?.dismiss()
    }

    fun loadDemoDeals() {
        dealsRequest?.cancel()
        coverUiState = CoverUiState(CoverStatus.Loading)
        dealsRequest = scope.launch {
            delay(700)
            coverUiState = CoverUiState()
        }
    }

    fun openAccount(mode: AuthMode) {
        authRequest?.cancel()
        pendingDemoPin = null
        authUiState = AuthUiState()
        screen = if (mode == AuthMode.Login) Screen.Login else Screen.CreateAccount
    }

    fun submitDemoAccount(email: String, newPin: String? = null) {
        if (authUiState.status == AuthStatus.Loading) return
        val submittedScreen = screen
        if (submittedScreen != Screen.Login && submittedScreen != Screen.CreateAccount) return
        authRequest?.cancel()
        pendingDemoPin = null
        authUiState = AuthUiState(AuthStatus.Loading)
        // Local timing and a fictional error address demonstrate UI states; no request is sent.
        authRequest = scope.launch {
            delay(900)
            if (screen == submittedScreen) {
                if (email.equals("offline@example.com", ignoreCase = true)) {
                    authUiState = AuthUiState(AuthStatus.Error, "We couldn't connect. Please try again.")
                } else {
                    pendingDemoPin = newPin
                    authUiState = AuthUiState(AuthStatus.Success)
                }
            }
        }
    }

    LaunchedEffect(Unit) { loadDemoDeals() }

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
                    promoCodeMiss = promoCodeMiss,
                    onQueryChange = { query = it },
                    onSearch = {
                        dealsRequest?.cancel()
                        coverUiState = CoverUiState()
                        val input = query.trim()
                        if (Regex("^#[0-9]{6}$").matches(input)) {
                            query = ""
                            if (input == "#$demoPin") {
                                submittedQuery = ""
                                promoCodeMiss = false
                                screen = Screen.Dashboard
                            } else {
                                submittedQuery = ""
                                promoCodeMiss = true
                            }
                        } else {
                            promoCodeMiss = false
                            submittedQuery = input
                        }
                    },
                    tab = tab,
                    onTabChange = { tab = it; query = ""; submittedQuery = ""; promoCodeMiss = false },
                    savedIds = saved,
                    onToggleSaved = { id -> saved = if (id in saved) saved - id else saved + id },
                    onOpenAccount = { openAccount(AuthMode.CreateAccount) },
                    uiState = coverUiState,
                    onRetry = ::loadDemoDeals,
                    onClearSearch = { query = ""; submittedQuery = ""; promoCodeMiss = false },
                )
                Screen.Login, Screen.CreateAccount -> AuthScreen(
                    mode = if (screen == Screen.Login) AuthMode.Login else AuthMode.CreateAccount,
                    onBack = ::exitToCover,
                    onSwitchMode = ::openAccount,
                    onCreateAccount = { email, _, pin -> submitDemoAccount(email, pin) },
                    onLogin = { email, _ -> submitDemoAccount(email) },
                    uiState = authUiState,
                    onDismissError = {
                        if (authUiState.status == AuthStatus.Error) authUiState = AuthUiState()
                    },
                    onContinue = {
                        if (authUiState.status == AuthStatus.Success) {
                            pendingDemoPin?.let { demoPin = it }
                            exitToCover()
                        }
                    },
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
private fun AppPreview() { WeeklyDealsTheme { WeeklyDealsApp() } }
