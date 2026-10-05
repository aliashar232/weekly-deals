package ca.weeklydeals.app.ui.auth

import android.util.Patterns
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

enum class AuthMode { Login, CreateAccount }

/** UI-only account forms. Passwords and PIN inputs are never persisted. */
@Composable
fun AuthScreen(
    mode: AuthMode,
    onBack: () -> Unit,
    onSwitchMode: (AuthMode) -> Unit,
    onCreateAccount: (email: String, password: String, pin: String) -> Unit,
    onLogin: (email: String, password: String) -> Unit,
    uiState: AuthUiState = AuthUiState(),
    onContinue: () -> Unit = {},
    onDismissError: () -> Unit = {},
) {
    AuthScreenContent(
        mode = mode,
        onBack = onBack,
        onSwitchMode = onSwitchMode,
        onCreateAccount = onCreateAccount,
        onLogin = onLogin,
        uiState = uiState,
        onContinue = onContinue,
        onDismissError = onDismissError,
    )
}

private data class AuthFormInput(
    val email: String = "",
    val password: String = "",
    val confirmedPassword: String = "",
    val pin: String = "",
    val confirmedPin: String = "",
)

@Composable
private fun AuthScreenContent(
    mode: AuthMode,
    onBack: () -> Unit,
    onSwitchMode: (AuthMode) -> Unit,
    onCreateAccount: (email: String, password: String, pin: String) -> Unit,
    onLogin: (email: String, password: String) -> Unit,
    uiState: AuthUiState,
    onContinue: () -> Unit,
    onDismissError: () -> Unit,
    initialInput: AuthFormInput = AuthFormInput(),
) {
    val creatingAccount = mode == AuthMode.CreateAccount
    // Deliberately use remember: credentials must not enter saved instance state.
    var email by remember(mode) { mutableStateOf(initialInput.email) }
    var password by remember(mode) { mutableStateOf(initialInput.password) }
    var confirmedPassword by remember(mode) { mutableStateOf(initialInput.confirmedPassword) }
    var pin by remember(mode) { mutableStateOf(initialInput.pin) }
    var confirmedPin by remember(mode) { mutableStateOf(initialInput.confirmedPin) }
    var submitted by remember(mode) { mutableStateOf(false) }
    var showResetInfo by remember(mode) { mutableStateOf(false) }
    // Block a second submit in the same event before the host can publish Loading.
    // Ongoing busy state belongs to the host, including immediate rejection in Error.
    var submissionPending by remember(mode) { mutableStateOf(false) }
    val loading = uiState.status == AuthStatus.Loading || submissionPending
    val focusManager = LocalFocusManager.current

    LaunchedEffect(submissionPending) {
        if (submissionPending) submissionPending = false
    }

    LaunchedEffect(mode, uiState.status) {
        if (uiState.status == AuthStatus.Success) {
            focusManager.clearFocus()
            password = ""
            confirmedPassword = ""
            pin = ""
            confirmedPin = ""
            showResetInfo = false
        }
    }

    val dismissErrorOnEdit: () -> Unit = {
        if (uiState.status == AuthStatus.Error) onDismissError()
    }

    val emailError = if (!Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
        "Enter a valid email address."
    } else null
    val passwordError = when {
        password.isBlank() -> "Enter your password."
        creatingAccount && password.length < 8 -> "Use at least 8 characters."
        else -> null
    }
    val passwordConfirmationError = if (confirmedPassword != password || confirmedPassword.isEmpty()) {
        "Passwords must match."
    } else null
    val pinError = if (pin.length != 6 || pin.any { it !in '0'..'9' }) {
        "Enter a six-digit PIN."
    } else null
    val pinConfirmationError = if (confirmedPin != pin || confirmedPin.isEmpty()) {
        "PINs must match."
    } else null

    val submit: () -> Unit = {
        if (!submissionPending && uiState.status != AuthStatus.Loading && uiState.status != AuthStatus.Success) {
            submitted = true
            val valid = emailError == null && passwordError == null &&
                (!creatingAccount || (passwordConfirmationError == null &&
                    pinError == null && pinConfirmationError == null))
            if (valid) {
                submissionPending = true
                focusManager.clearFocus()
                if (creatingAccount) onCreateAccount(email.trim(), password, pin)
                else onLogin(email.trim(), password)
            }
        }
    }

    key(mode) {
        val scrollState = rememberScrollState()
        LaunchedEffect(uiState.status) {
            if (uiState.status == AuthStatus.Error || uiState.status == AuthStatus.Success) {
                scrollState.scrollTo(0)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 24.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                AuthSymbol(AuthSymbolKind.Back, contentDescription = "Back to Weekly Deals")
            }
            if (uiState.status == AuthStatus.Success) {
                AuthSuccess(creatingAccount = creatingAccount, onContinue = onContinue)
            } else {
                Spacer(Modifier.height(if (creatingAccount) 8.dp else 20.dp))
                Text(
                    text = if (creatingAccount) "Create account" else "Welcome back",
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (creatingAccount) DealsText else DealsGreen,
                )
                Text(
                    text = if (creatingAccount) "Set up your account to get started." else "Log in to your account",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(if (creatingAccount) 24.dp else 32.dp))
                if (uiState.status == AuthStatus.Error) {
                    AuthErrorBanner(
                        message = uiState.message?.takeIf { it.isNotBlank() }
                            ?: "Something went wrong. Please try again.",
                    )
                    Spacer(Modifier.height(16.dp))
                }
                AuthField(
                    label = "Email address",
                    value = email,
                    onValueChange = {
                        email = it
                        dismissErrorOnEdit()
                    },
                    enabled = !loading,
                    placeholder = "Enter your email",
                    error = emailError.takeIf { submitted },
                    keyboardType = KeyboardType.Email,
                    leadingIcon = if (!creatingAccount) {
                        { AuthSymbol(AuthSymbolKind.Email) }
                    } else null,
                )
                Spacer(Modifier.height(16.dp))
                AuthField(
                    label = "Password",
                    value = password,
                    onValueChange = {
                        password = it
                        dismissErrorOnEdit()
                    },
                    enabled = !loading,
                    placeholder = "Enter your password",
                    error = passwordError.takeIf { submitted },
                    secret = true,
                    keyboardType = KeyboardType.Password,
                    imeAction = if (creatingAccount) ImeAction.Next else ImeAction.Done,
                    onDone = submit,
                    leadingIcon = if (!creatingAccount) {
                        { AuthSymbol(AuthSymbolKind.Lock) }
                    } else null,
                )
                if (creatingAccount) {
                    Spacer(Modifier.height(16.dp))
                    AuthField(
                        label = "Confirm password",
                        value = confirmedPassword,
                        onValueChange = {
                            confirmedPassword = it
                            dismissErrorOnEdit()
                        },
                        enabled = !loading,
                        placeholder = "Re-enter your password",
                        error = passwordConfirmationError.takeIf { submitted },
                        secret = true,
                        keyboardType = KeyboardType.Password,
                    )
                    Spacer(Modifier.height(16.dp))
                    AuthField(
                        label = "Privacy PIN",
                        value = pin,
                        onValueChange = {
                            pin = it.filter { character -> character in '0'..'9' }.take(6)
                            dismissErrorOnEdit()
                        },
                        enabled = !loading,
                        placeholder = "Six-digit PIN",
                        error = pinError.takeIf { submitted },
                        secret = true,
                        keyboardType = KeyboardType.NumberPassword,
                    )
                    Spacer(Modifier.height(16.dp))
                    AuthField(
                        label = "Confirm PIN",
                        value = confirmedPin,
                        onValueChange = {
                            confirmedPin = it.filter { character -> character in '0'..'9' }.take(6)
                            dismissErrorOnEdit()
                        },
                        enabled = !loading,
                        placeholder = "Re-enter your PIN",
                        error = pinConfirmationError.takeIf { submitted },
                        secret = true,
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                        onDone = submit,
                    )
                    Text(
                        "Enter # followed by your PIN in the search bar to open your private space.",
                        color = DealsMuted,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(18.dp))
                } else {
                    TextButton(
                        onClick = { showResetInfo = true },
                        enabled = !loading,
                        modifier = Modifier.align(Alignment.End),
                        colors = ButtonDefaults.textButtonColors(contentColor = DealsGreen),
                    ) {
                        Text("Forgot password?", fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Box(
                    modifier = Modifier.fillMaxWidth().then(
                        if (loading) Modifier.testTag("authLoading") else Modifier,
                    ),
                ) {
                    Button(
                        onClick = submit,
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth().testTag("authSubmit"),
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DealsGreen,
                            contentColor = Color.White,
                            disabledContainerColor = DealsGreen,
                            disabledContentColor = Color.White,
                        ),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            text = if (loading) {
                                if (creatingAccount) "Creating account..." else "Logging in..."
                            } else {
                                if (creatingAccount) "Create account" else "Log in"
                            },
                            modifier = Modifier.padding(vertical = 5.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (creatingAccount) "Already have an account?" else "New here?",
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsText,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    TextButton(
                        onClick = {
                            focusManager.clearFocus()
                            onSwitchMode(if (creatingAccount) AuthMode.Login else AuthMode.CreateAccount)
                        },
                        enabled = !loading,
                        colors = ButtonDefaults.textButtonColors(contentColor = DealsGreen),
                    ) {
                        Text(if (creatingAccount) "Sign in" else "Create account", fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (showResetInfo) {
        AlertDialog(
            onDismissRequest = { showResetInfo = false },
            title = { Text("Password reset") },
            text = { Text("Password reset is not connected in this UI prototype. No reset email has been sent.") },
            confirmButton = {
                TextButton(onClick = { showResetInfo = false }) { Text("OK", color = DealsGreen) }
            },
            containerColor = Color.White,
        )
    }
}

@Composable
private fun AuthErrorBanner(message: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("authError")
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun AuthSuccess(creatingAccount: Boolean, onContinue: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("authSuccess")
            .padding(top = 72.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(80.dp)) {
            drawCircle(DealsSoftGreen)
            val checkmark = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.5f)
                lineTo(size.width * 0.44f, size.height * 0.66f)
                lineTo(size.width * 0.73f, size.height * 0.35f)
            }
            drawPath(checkmark, color = DealsGreen, style = Stroke(width = 3.dp.toPx()))
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = if (creatingAccount) "Account created" else "Logged in",
            color = DealsGreen,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "You're ready to continue to Weekly Deals.",
            color = DealsMuted,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth().testTag("authContinue"),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = Color.White),
        ) {
            Text(
                "Continue to Weekly Deals",
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun AuthField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    error: String? = null,
    secret: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = DealsText,
            modifier = Modifier.padding(bottom = 5.dp),
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(label)
                .semantics { contentDescription = label },
            textStyle = MaterialTheme.typography.bodyMedium,
            placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = leadingIcon,
            trailingIcon = if (secret) {
                { PasswordVisibilityToggle(visible = visible, label = label, enabled = enabled, onClick = { visible = !visible }) }
            } else null,
            visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                onDone = { onDone() },
            ),
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            shape = RoundedCornerShape(6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = DealsText,
                unfocusedTextColor = DealsText,
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedBorderColor = DealsGreen,
                unfocusedBorderColor = DealsBorder,
                cursorColor = DealsGreen,
                focusedPlaceholderColor = DealsMuted,
                unfocusedPlaceholderColor = DealsMuted,
                disabledTextColor = DealsText,
                disabledContainerColor = Color.White,
                disabledBorderColor = DealsBorder,
                disabledPlaceholderColor = DealsMuted,
            ),
        )
    }
}

private enum class AuthSymbolKind { Back, Email, Lock }

/** Small local drawings keep the mockup independent of an icon library. */
@Composable
private fun AuthSymbol(kind: AuthSymbolKind, contentDescription: String? = null) {
    Canvas(
        Modifier.size(20.dp).then(
            if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription }
            else Modifier,
        ),
    ) {
        val strokeWidth = 1.6.dp.toPx()
        val stroke = Stroke(width = strokeWidth)
        val width = size.width
        val height = size.height
        when (kind) {
            AuthSymbolKind.Back -> {
                drawLine(DealsMuted, Offset(width * 0.15f, height * 0.5f), Offset(width * 0.9f, height * 0.5f), strokeWidth)
                drawLine(DealsMuted, Offset(width * 0.15f, height * 0.5f), Offset(width * 0.48f, height * 0.17f), strokeWidth)
                drawLine(DealsMuted, Offset(width * 0.15f, height * 0.5f), Offset(width * 0.48f, height * 0.83f), strokeWidth)
            }
            AuthSymbolKind.Email -> {
                drawRoundRect(
                    color = DealsMuted,
                    topLeft = Offset(width * 0.08f, height * 0.2f),
                    size = Size(width * 0.84f, height * 0.6f),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = stroke,
                )
                drawPath(
                    Path().apply {
                        moveTo(width * 0.1f, height * 0.24f)
                        lineTo(width * 0.5f, height * 0.54f)
                        lineTo(width * 0.9f, height * 0.24f)
                    },
                    color = DealsMuted,
                    style = stroke,
                )
            }
            AuthSymbolKind.Lock -> {
                drawRoundRect(
                    color = DealsMuted,
                    topLeft = Offset(width * 0.2f, height * 0.43f),
                    size = Size(width * 0.6f, height * 0.48f),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = stroke,
                )
                drawPath(
                    Path().apply {
                        moveTo(width * 0.32f, height * 0.43f)
                        lineTo(width * 0.32f, height * 0.28f)
                        cubicTo(width * 0.32f, height * 0.02f, width * 0.68f, height * 0.02f, width * 0.68f, height * 0.28f)
                        lineTo(width * 0.68f, height * 0.43f)
                    },
                    color = DealsMuted,
                    style = stroke,
                )
                drawLine(DealsMuted, Offset(width * 0.5f, height * 0.62f), Offset(width * 0.5f, height * 0.76f), strokeWidth)
            }
        }
    }
}

/** Drawn locally to avoid adding the material-icons dependency. */
@Composable
private fun PasswordVisibilityToggle(visible: Boolean, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics {
            contentDescription = "${if (visible) "Hide" else "Show"} ${label.lowercase()}"
        },
    ) {
        Canvas(Modifier.size(20.dp)) {
            val stroke = Stroke(width = 1.6.dp.toPx())
            val eye = Path().apply {
                moveTo(size.width * 0.08f, size.height * 0.5f)
                cubicTo(size.width * 0.28f, size.height * 0.12f, size.width * 0.72f, size.height * 0.12f, size.width * 0.92f, size.height * 0.5f)
                cubicTo(size.width * 0.72f, size.height * 0.88f, size.width * 0.28f, size.height * 0.88f, size.width * 0.08f, size.height * 0.5f)
                close()
            }
            drawPath(eye, DealsMuted, style = stroke)
            drawCircle(DealsMuted, radius = size.width * 0.14f, style = stroke)
            if (!visible) {
                drawLine(
                    color = Color.White,
                    start = Offset(size.width * 0.08f, size.height * 0.04f),
                    end = Offset(size.width * 0.92f, size.height * 0.88f),
                    strokeWidth = 4.dp.toPx(),
                )
                drawLine(
                    color = DealsMuted,
                    start = Offset(size.width * 0.08f, size.height * 0.08f),
                    end = Offset(size.width * 0.92f, size.height * 0.92f),
                    strokeWidth = stroke.width,
                )
            }
        }
    }
}

@Preview(name = "Create account · Idle", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun CreateAccountPreview() {
    WeeklyDealsTheme {
        AuthScreen(AuthMode.CreateAccount, onBack = {}, onSwitchMode = {}, onCreateAccount = { _, _, _ -> }, onLogin = { _, _ -> })
    }
}

@Preview(name = "Login · Idle", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginPreview() {
    WeeklyDealsTheme {
        AuthScreen(AuthMode.Login, onBack = {}, onSwitchMode = {}, onCreateAccount = { _, _, _ -> }, onLogin = { _, _ -> })
    }
}

@Preview(name = "Create account · Loading", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun CreateAccountLoadingPreview() = AuthStatePreview(AuthMode.CreateAccount, AuthStatus.Loading)

@Preview(name = "Login · Loading", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginLoadingPreview() = AuthStatePreview(AuthMode.Login, AuthStatus.Loading)

@Preview(name = "Create account · Error", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun CreateAccountErrorPreview() = AuthStatePreview(AuthMode.CreateAccount, AuthStatus.Error)

@Preview(name = "Login · Error", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginErrorPreview() = AuthStatePreview(AuthMode.Login, AuthStatus.Error)

@Preview(name = "Create account · Success", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun CreateAccountSuccessPreview() = AuthStatePreview(AuthMode.CreateAccount, AuthStatus.Success)

@Preview(name = "Login · Success", group = "Authentication states", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginSuccessPreview() = AuthStatePreview(AuthMode.Login, AuthStatus.Success)

@Composable
private fun AuthStatePreview(mode: AuthMode, status: AuthStatus) {
    WeeklyDealsTheme {
        AuthScreenContent(
            mode = mode,
            onBack = {},
            onSwitchMode = {},
            onCreateAccount = { _, _, _ -> },
            onLogin = { _, _ -> },
            uiState = AuthUiState(
                status = status,
                message = if (status == AuthStatus.Error) "We couldn't connect. Please try again." else null,
            ),
            onContinue = {},
            onDismissError = {},
            // Fictional values are injected only by Android Studio preview functions.
            initialInput = AuthFormInput(
                email = "demo@example.com",
                password = "SamplePass123",
                confirmedPassword = "SamplePass123",
                pin = "123456",
                confirmedPin = "123456",
            ),
        )
    }
}
