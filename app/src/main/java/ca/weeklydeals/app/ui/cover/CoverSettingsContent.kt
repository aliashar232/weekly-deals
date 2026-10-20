package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.ui.components.DealsIcon
import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

/**
 * Cover-app settings. Account status uses neutral wording: no email, no role. [onResetPin]
 * opens the forgotten Privacy PIN reset (#42.2); null hides it.
 */
@Composable
fun CoverSettingsContent(
    signedIn: Boolean,
    onOpenAccount: () -> Unit,
    onSignOut: () -> Unit,
    onResetPin: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp, bottom = 24.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.titleLarge, color = DealsText)
        Spacer(Modifier.height(28.dp))
        Text("Account", style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        Spacer(Modifier.height(8.dp))
        if (signedIn) {
            Text(
                "Signed in",
                modifier = Modifier.padding(vertical = 16.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = DealsText,
            )
            HorizontalDivider(color = DealsBorder)
            if (onResetPin != null) {
                SettingsRow("Reset Privacy PIN", onResetPin)
                HorizontalDivider(color = DealsBorder)
            }
            SettingsRow("Log out", onSignOut)
        } else {
            SettingsRow("Login / Sign up", onOpenAccount)
        }
        HorizontalDivider(color = DealsBorder)
        Spacer(Modifier.height(28.dp))
        Text("About", style = MaterialTheme.typography.titleMedium, color = DealsGreen)
        Spacer(Modifier.height(16.dp))
        Text(
            "Weekly Deals",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = DealsText,
        )
        Spacer(Modifier.height(4.dp))
        Text("Version 0.1", style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
    }
}

@Composable
private fun SettingsRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = DealsText,
        )
        DealsIcon(DealsSymbol.Arrow, DealsGreen, Modifier.size(20.dp))
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 600)
@Composable
private fun CoverSettingsPreview() {
    WeeklyDealsTheme {
        Surface(color = Color.White) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                CoverSettingsContent(signedIn = false, onOpenAccount = {}, onSignOut = {})
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 600)
@Composable
private fun CoverSettingsSignedInPreview() {
    WeeklyDealsTheme {
        Surface(color = Color.White) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                CoverSettingsContent(signedIn = true, onOpenAccount = {}, onSignOut = {})
            }
        }
    }
}
