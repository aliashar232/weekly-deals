package ca.weeklydeals.app.ui.wallet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date

/** Survivor-only hidden-space wallet prototype; integration with payments is a separate story. */
@Composable
fun WalletScreen(
    state: WalletUiState,
    onAmountChange: (String) -> Unit,
    onAddTestFunds: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize().background(Color.White).statusBarsPadding()
        .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.wallet_title), Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall, color = DealsGreen)
            TextButton(onClick = onBack, modifier = Modifier.testTag("walletBack")) {
                Text(stringResource(R.string.wallet_back))
            }
        }
        Surface(shape = RoundedCornerShape(12.dp), color = DealsSoftGreen) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.wallet_test_mode), color = DealsGreen, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.wallet_test_description), color = DealsText)
                Text(stringResource(R.string.wallet_session_only), color = DealsMuted,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        when {
            state.loading -> Column(Modifier.fillMaxWidth().heightIn(min = 180.dp).testTag("walletLoading"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = DealsGreen)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.wallet_loading), color = DealsMuted)
            }
            state.loadError -> Column(Modifier.testTag("walletError"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.wallet_load_error), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.wallet_retry)) }
            }
            else -> {
                Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, DealsBorder)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.wallet_balance), color = DealsMuted)
                        Text(formatCad(state.snapshot.balanceCents), style = MaterialTheme.typography.headlineLarge,
                            color = DealsGreen, modifier = Modifier.testTag("walletBalance"))
                    }
                }
                Text(stringResource(R.string.wallet_add_heading), style = MaterialTheme.typography.titleMedium, color = DealsText)
                OutlinedTextField(value = state.amount, onValueChange = onAmountChange,
                    modifier = Modifier.fillMaxWidth().testTag("walletAmount"), enabled = !state.adding,
                    label = { Text(stringResource(R.string.wallet_amount_label)) },
                    placeholder = { Text(stringResource(R.string.wallet_amount_placeholder)) }, singleLine = true,
                    isError = state.feedback == WalletActionFeedback.INVALID_AMOUNT,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Button(onClick = onAddTestFunds, enabled = !state.adding,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("walletAddTestFunds"),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen)) {
                    Text(stringResource(if (state.adding) R.string.wallet_adding else R.string.wallet_add))
                }
                state.feedback?.let { feedback ->
                    val message = when (feedback) {
                        WalletActionFeedback.INVALID_AMOUNT -> R.string.wallet_amount_invalid
                        WalletActionFeedback.ADDED -> R.string.wallet_add_success
                        WalletActionFeedback.ERROR -> R.string.wallet_add_error
                    }
                    Text(stringResource(message), modifier = Modifier.testTag("walletFeedback")
                        .semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (feedback == WalletActionFeedback.ADDED) DealsGreen else MaterialTheme.colorScheme.error)
                }
                Text(stringResource(R.string.wallet_history), style = MaterialTheme.typography.titleMedium, color = DealsText)
                if (state.snapshot.history.isEmpty()) {
                    Text(stringResource(R.string.wallet_history_empty), color = DealsMuted, modifier = Modifier.testTag("walletEmpty"))
                } else state.snapshot.history.forEach { entry ->
                    Surface(modifier = Modifier.fillMaxWidth().testTag("walletTransaction-${entry.id}"),
                        shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, DealsBorder)) {
                        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.wallet_test_credit), color = DealsText)
                                Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.createdAt)),
                                    style = MaterialTheme.typography.bodySmall, color = DealsMuted)
                            }
                            Text(formatCad(entry.amountCents), color = DealsGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private fun formatCad(cents: Long): String = NumberFormat.getCurrencyInstance().apply {
    currency = Currency.getInstance("CAD")
}.format(BigDecimal.valueOf(cents, 2))
