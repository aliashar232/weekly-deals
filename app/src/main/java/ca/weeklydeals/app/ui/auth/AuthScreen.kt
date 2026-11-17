package ca.weeklydeals.app.ui.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.auth.AuthManager
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

enum class AuthMode { Login, CreateAccount }

/**
 * Account forms. Passwords, PIN and invite code inputs are never persisted; [AuthViewModel] does the work.
 * Create Account picks an account type and takes an optional invite code (#10); an invite code
 * always makes a trusted account. Only a survivor account sets a Privacy PIN, so for a trusted
 * account the PIN fields are hidden and [onCreateAccount] gets an empty pin. Without an invite
 * code, it gets an empty invite code.
 */
@Composable
fun AuthScreen(
    mode: AuthMode,
    onBack: () -> Unit,
    onSwitchMode: (AuthMode) -> Unit,
    onCreateAccount: (email: String, password: String, pin: String, role: Role, inviteCode: String) -> Unit,
    onLogin: (email: String, password: String) -> Unit,
    onForgotPassword: (email: String) -> Unit,
    busy: Boolean = false,
    message: FormMessage? = null,
    mfaPending: Boolean = false,
    onSubmitMfaCode: (code: String) -> Unit = {},
    onCancelMfa: () -> Unit = {},
    /** Sign-up asks which look the locked app should have; null hides the choice. */
    onCoverChoice: ((ca.weeklydeals.app.data.weather.CoverVariant) -> Unit)? = null,
) {
    if (mfaPending && mode == AuthMode.Login) {
        MfaCodeStep(onBack = onBack, onSubmit = onSubmitMfaCode, onCancel = onCancelMfa, busy = busy, message = message)
        return
    }
    val creatingAccount = mode == AuthMode.CreateAccount
    // Deliberately use remember: credentials must not enter saved instance state.
    var email by remember(mode) { mutableStateOf("") }
    var password by remember(mode) { mutableStateOf("") }
    var confirmedPassword by remember(mode) { mutableStateOf("") }
    var pin by remember(mode) { mutableStateOf("") }
    var confirmedPin by remember(mode) { mutableStateOf("") }
    var accountRole by remember(mode) { mutableStateOf(Role.SURVIVOR) }
    var inviteCodeShown by remember(mode) { mutableStateOf(false) }
    var inviteCode by remember(mode) { mutableStateOf("") }
    var submitted by remember(mode) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val usingInvite = creatingAccount && inviteCode.isNotEmpty()
    val effectiveRole = if (usingInvite) Role.TRUSTED else accountRole
    val needsPin = creatingAccount && effectiveRole == Role.SURVIVOR

    val emailError = if (!AuthManager.isValidEmail(email)) {
        stringResource(R.string.auth_invalid_email)
    } else null
    val passwordError = when {
        password.isBlank() -> stringResource(R.string.auth_enter_password)
        creatingAccount && !AuthManager.isValidPassword(password) -> stringResource(R.string.auth_min_password_characters, AuthManager.MIN_PASSWORD_LENGTH)
        else -> null
    }
    val passwordConfirmationError = if (confirmedPassword != password || confirmedPassword.isEmpty()) {
        stringResource(R.string.auth_password_match)
    } else null
    val pinError = if (!AuthManager.isValidPin(pin)) {
        stringResource(R.string.auth_pin_six_digits)
    } else null
    val pinConfirmationError = if (confirmedPin != pin || confirmedPin.isEmpty()) {
        stringResource(R.string.auth_pin_match)
    } else null
    val inviteCodeError = when {
        creatingAccount && effectiveRole == Role.TRUSTED && inviteCode.isBlank() ->
            stringResource(R.string.auth_invite_required)
        usingInvite && !AuthManager.isValidInviteCode(inviteCode) ->
            stringResource(R.string.auth_invite_length_error, AuthManager.INVITE_CODE_LENGTH)
        else -> null
    }

    // Inputs stay filled after a failed attempt so they can be corrected; leaving the screen clears them.
    val submit: () -> Unit = submit@{
        if (busy) return@submit
        submitted = true
        val valid = emailError == null && passwordError == null &&
            (!creatingAccount || (passwordConfirmationError == null && inviteCodeError == null &&
                (!needsPin || (pinError == null && pinConfirmationError == null))))
        if (valid) {
            focusManager.clearFocus()
            if (creatingAccount) {
                onCreateAccount(
                    email.trim(),
                    password,
                    if (needsPin) pin else "",
                    effectiveRole,
                    if (usingInvite) inviteCode else "",
                )
            } else {
                onLogin(email.trim(), password)
            }
        }
    }

    key(mode) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 24.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                AuthSymbol(AuthSymbolKind.Back, contentDescription = stringResource(R.string.auth_back_cover))
            }
            Spacer(Modifier.height(if (creatingAccount) 8.dp else 20.dp))
            Text(
                text = if (creatingAccount) stringResource(R.string.auth_create_account) else stringResource(R.string.auth_welcome_back),
                fontSize = 28.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.Bold,
                color = if (creatingAccount) DealsText else DealsGreen,
            )
            Text(
                text = if (creatingAccount) stringResource(R.string.auth_create_intro) else stringResource(R.string.auth_login_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = DealsMuted,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (creatingAccount) {
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.auth_account_type), color = DealsText, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = effectiveRole == Role.SURVIVOR,
                        onClick = { accountRole = Role.SURVIVOR },
                        label = { Text(stringResource(R.string.auth_need_support)) },
                        enabled = !usingInvite,
                        modifier = Modifier.weight(1f).testTag("survivorAccountType"),
                    )
                    FilterChip(
                        selected = effectiveRole == Role.TRUSTED,
                        onClick = { accountRole = Role.TRUSTED },
                        label = { Text(stringResource(R.string.auth_trusted_contact)) },
                        enabled = !usingInvite,
                        modifier = Modifier.weight(1f).testTag("trustedAccountType"),
                    )
                }
            }
            Spacer(Modifier.height(if (creatingAccount) 24.dp else 32.dp))
            AuthField(
                label = stringResource(R.string.auth_email_label),
                tag = "Email address",
                value = email,
                onValueChange = { email = it },
                placeholder = stringResource(R.string.auth_email_placeholder),
                error = emailError.takeIf { submitted },
                keyboardType = KeyboardType.Email,
                leadingIcon = if (!creatingAccount) {
                    { AuthSymbol(AuthSymbolKind.Email) }
                } else null,
            )
            Spacer(Modifier.height(16.dp))
            AuthField(
                label = stringResource(R.string.auth_password_label),
                tag = "Password",
                value = password,
                onValueChange = { password = it },
                placeholder = stringResource(R.string.auth_password_placeholder),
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
                    label = stringResource(R.string.auth_confirm_password_label),
                tag = "Confirm password",
                    value = confirmedPassword,
                    onValueChange = { confirmedPassword = it },
                    placeholder = stringResource(R.string.auth_confirm_password_placeholder),
                    error = passwordConfirmationError.takeIf { submitted },
                    secret = true,
                    keyboardType = KeyboardType.Password,
                )
                Spacer(Modifier.height(16.dp))
                if (inviteCodeShown || accountRole == Role.TRUSTED || usingInvite) {
                    AuthField(
                        label = stringResource(R.string.auth_invite_label),
                        tag = "inviteCode",
                        value = inviteCode,
                        onValueChange = { value ->
                            inviteCode = value.uppercase()
                                .filter(AuthManager::isInviteCodeCharacter)
                                .take(AuthManager.INVITE_CODE_LENGTH)
                        },
                        placeholder = stringResource(R.string.auth_invite_placeholder, AuthManager.INVITE_CODE_LENGTH),
                        error = inviteCodeError.takeIf { submitted },
                        imeAction = if (needsPin) ImeAction.Next else ImeAction.Done,
                        onDone = submit,
                    )
                } else if (accountRole != Role.TRUSTED) {
                    TextButton(
                        onClick = { inviteCodeShown = true },
                        modifier = Modifier.testTag("inviteCodeToggle"),
                        colors = ButtonDefaults.textButtonColors(contentColor = DealsGreen),
                    ) {
                        Text(stringResource(R.string.auth_have_invite), fontSize = 12.sp)
                    }
                }
            }
            if (needsPin) {
                Spacer(Modifier.height(16.dp))
                AuthField(
                    label = stringResource(R.string.auth_pin_label),
                tag = "Privacy PIN",
                    value = pin,
                    onValueChange = { pin = it.filter { character -> character in '0'..'9' }.take(6) },
                    placeholder = stringResource(R.string.auth_pin_placeholder),
                    error = pinError.takeIf { submitted },
                    secret = true,
                    keyboardType = KeyboardType.NumberPassword,
                )
                Spacer(Modifier.height(16.dp))
                AuthField(
                    label = stringResource(R.string.auth_confirm_pin_label),
                tag = "Confirm PIN",
                    value = confirmedPin,
                    onValueChange = { confirmedPin = it.filter { character -> character in '0'..'9' }.take(6) },
                    placeholder = stringResource(R.string.auth_confirm_pin_placeholder),
                    error = pinConfirmationError.takeIf { submitted },
                    secret = true,
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done,
                    onDone = submit,
                )
                if (onCoverChoice != null) {
                    var cover by remember(mode) { mutableStateOf(ca.weeklydeals.app.data.weather.CoverVariant.DEALS) }
                    Spacer(Modifier.height(16.dp))
                    Text("App style", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = cover == ca.weeklydeals.app.data.weather.CoverVariant.DEALS,
                            onClick = { cover = ca.weeklydeals.app.data.weather.CoverVariant.DEALS; onCoverChoice(cover) },
                            label = { Text("Grocery deals") },
                            modifier = Modifier.testTag("coverChoiceDeals"),
                        )
                        FilterChip(
                            selected = cover == ca.weeklydeals.app.data.weather.CoverVariant.WEATHER,
                            onClick = { cover = ca.weeklydeals.app.data.weather.CoverVariant.WEATHER; onCoverChoice(cover) },
                            label = { Text("Weather") },
                            modifier = Modifier.testTag("coverChoiceWeather"),
                        )
                    }
                }
            }
            if (creatingAccount) {
                Spacer(Modifier.height(18.dp))
            } else {
                TextButton(
                    onClick = {
                        focusManager.clearFocus()
                        onForgotPassword(email.trim())
                    },
                    enabled = !busy,
                    modifier = Modifier.align(Alignment.End),
                    colors = ButtonDefaults.textButtonColors(contentColor = DealsGreen),
                ) {
                    Text(stringResource(R.string.auth_forgot_password), fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
            }
            if (message != null) {
                Text(
                    message.text.asString(),
                    color = if (message.isError) MaterialTheme.colorScheme.error else DealsGreen,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("authMessage"),
                )
            }
            Button(
                onClick = submit,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("authSubmit"),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = Color.White),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(vertical = 2.dp).size(20.dp).testTag("authBusy"),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(
                        if (creatingAccount) stringResource(R.string.auth_create_account) else stringResource(R.string.auth_log_in),
                        modifier = Modifier.padding(vertical = 5.dp),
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
                    if (creatingAccount) stringResource(R.string.auth_already_account) else stringResource(R.string.auth_new_here),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsText,
                    modifier = Modifier.weight(1f, fill = false),
                )
                TextButton(
                    onClick = {
                        focusManager.clearFocus()
                        onSwitchMode(if (creatingAccount) AuthMode.Login else AuthMode.CreateAccount)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = DealsGreen),
                ) {
                    Text(if (creatingAccount) stringResource(R.string.auth_sign_in) else stringResource(R.string.auth_create_account), fontSize = 12.sp)
                }
            }
        }
    }
}

/**
 * Second sign-in step for accounts with an authenticator app. Generic account wording only:
 * this screen is reachable from the cover.
 */
@Composable
private fun MfaCodeStep(
    onBack: () -> Unit,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
    busy: Boolean,
    message: FormMessage?,
) {
    var code by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val submit: () -> Unit = {
        if (!busy) {
            focusManager.clearFocus()
            onSubmit(code)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 24.dp)
            .testTag("authMfaStep"),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            AuthSymbol(AuthSymbolKind.Back, contentDescription = stringResource(R.string.auth_back_cover))
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.auth_verify_you),
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.Bold,
            color = DealsGreen,
        )
        Text(
            text = AuthMessages.MFA_PROMPT.asString(),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(32.dp))
        AuthField(
            label = stringResource(R.string.auth_verification_label),
                tag = "Verification code",
            value = code,
            onValueChange = { code = it.filter { character -> character in '0'..'9' }.take(AuthViewModel.MFA_CODE_LENGTH) },
            placeholder = stringResource(R.string.auth_verification_placeholder),
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done,
            onDone = submit,
        )
        Spacer(Modifier.height(18.dp))
        if (message != null) {
            Text(
                message.text.asString(),
                color = if (message.isError) MaterialTheme.colorScheme.error else DealsGreen,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("authMessage"),
            )
        }
        Button(
            onClick = submit,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("authMfaSubmit"),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DealsGreen, contentColor = Color.White),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(vertical = 2.dp).size(20.dp).testTag("authBusy"),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(stringResource(R.string.auth_verify), modifier = Modifier.padding(vertical = 5.dp), fontWeight = FontWeight.SemiBold)
            }
        }
        TextButton(
            onClick = {
                focusManager.clearFocus()
                onCancel()
            },
            enabled = !busy,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = DealsGreen),
        ) {
            Text(stringResource(R.string.auth_different_account), fontSize = 12.sp)
        }
    }
}

@Composable
private fun AuthField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    tag: String = label,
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
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics { contentDescription = label },
            textStyle = MaterialTheme.typography.bodyMedium,
            placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = leadingIcon,
            trailingIcon = if (secret) {
                { PasswordVisibilityToggle(visible = visible, label = label, onClick = { visible = !visible }) }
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
            ),
        )
    }
}

private enum class AuthSymbolKind { Back, Email, Lock }

/** Small local drawings keep the mockup independent of an icon library. */
@Composable
private fun AuthSymbol(kind: AuthSymbolKind, contentDescription: String? = null) {
    val muted = DealsMuted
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
                drawLine(muted, Offset(width * 0.15f, height * 0.5f), Offset(width * 0.9f, height * 0.5f), strokeWidth)
                drawLine(muted, Offset(width * 0.15f, height * 0.5f), Offset(width * 0.48f, height * 0.17f), strokeWidth)
                drawLine(muted, Offset(width * 0.15f, height * 0.5f), Offset(width * 0.48f, height * 0.83f), strokeWidth)
            }
            AuthSymbolKind.Email -> {
                drawRoundRect(
                    color = muted,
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
                    color = muted,
                    style = stroke,
                )
            }
            AuthSymbolKind.Lock -> {
                drawRoundRect(
                    color = muted,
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
                    color = muted,
                    style = stroke,
                )
                drawLine(muted, Offset(width * 0.5f, height * 0.62f), Offset(width * 0.5f, height * 0.76f), strokeWidth)
            }
        }
    }
}

/** Drawn locally to avoid adding the material-icons dependency. */
@Composable
private fun PasswordVisibilityToggle(visible: Boolean, label: String, onClick: () -> Unit) {
    val description = stringResource(if (visible) R.string.auth_hide_field else R.string.auth_show_field, label)
    val muted = DealsMuted
    IconButton(
        onClick = onClick,
        modifier = Modifier.semantics {
            contentDescription = description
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
            drawPath(eye, muted, style = stroke)
            drawCircle(muted, radius = size.width * 0.14f, style = stroke)
            if (!visible) {
                drawLine(
                    color = Color.White,
                    start = Offset(size.width * 0.08f, size.height * 0.04f),
                    end = Offset(size.width * 0.92f, size.height * 0.88f),
                    strokeWidth = 4.dp.toPx(),
                )
                drawLine(
                    color = muted,
                    start = Offset(size.width * 0.08f, size.height * 0.08f),
                    end = Offset(size.width * 0.92f, size.height * 0.92f),
                    strokeWidth = stroke.width,
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun CreateAccountPreview() {
    WeeklyDealsTheme {
        AuthScreen(
            AuthMode.CreateAccount, onBack = {}, onSwitchMode = {},
            onCreateAccount = { _, _, _, _, _ -> }, onLogin = { _, _ -> }, onForgotPassword = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun MfaStepPreview() {
    WeeklyDealsTheme {
        AuthScreen(
            AuthMode.Login, onBack = {}, onSwitchMode = {},
            onCreateAccount = { _, _, _, _, _ -> }, onLogin = { _, _ -> }, onForgotPassword = {},
            mfaPending = true,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginPreview() {
    WeeklyDealsTheme {
        AuthScreen(
            AuthMode.Login, onBack = {}, onSwitchMode = {},
            onCreateAccount = { _, _, _, _, _ -> }, onLogin = { _, _ -> }, onForgotPassword = {},
            message = FormMessage(AuthMessages.forError(ca.weeklydeals.app.data.auth.AuthError.InvalidCredentials)),
        )
    }
}
