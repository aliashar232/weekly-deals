package ca.weeklydeals.app.ui.trusted

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.ui.components.DealsIcon
import ca.weeklydeals.app.ui.components.DealsSymbol
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme

/**
 * Trusted-person dashboard (#10, #31.3, design doc 3.2.5.b). Trusted accounts use no cover app
 * (design doc 3.2.4), so this screen has no disguise and no Quick Exit.
 *
 * [onSelectPerson] opens a person's detail view; [onBack] returns from it to the list.
 */
@Composable
fun TrustedDashboardScreen(
    state: TrustedDashboardUiState,
    onRefresh: () -> Unit,
    onSelectPerson: (pairingId: String) -> Unit,
    onBack: () -> Unit,
    onOpenMessages: (conversationId: String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = state.selectedPerson
    BackHandler(enabled = selected != null, onBack = onBack)

    Column(modifier.fillMaxSize().background(Color.White).statusBarsPadding()) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "People you support",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    color = DealsGreen,
                )
                TextButton(onClick = onSignOut, modifier = Modifier.testTag("trustedSignOut")) {
                    Text("Sign out", color = DealsGreen)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (selected != null) {
                TextButton(onClick = onBack, modifier = Modifier.testTag("trustedBack")) {
                    Text("Back to everyone", color = DealsGreen)
                }
            } else {
                Text(
                    "Survivors who connected with you",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DealsText,
                )
            }
        }
        if (selected != null) {
            PersonDetail(person = selected, onOpenMessages = onOpenMessages)
        } else {
            PeopleList(state = state, onRefresh = onRefresh, onSelectPerson = onSelectPerson)
        }
    }
}

@Composable
private fun PeopleList(
    state: TrustedDashboardUiState,
    onRefresh: () -> Unit,
    onSelectPerson: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Connected people", color = DealsText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (state.people.size == 1) "1 person" else "${state.people.size} people",
                    color = DealsMuted,
                    fontSize = 12.sp,
                )
            }
            OutlinedButton(
                onClick = onRefresh,
                enabled = !state.loading,
                modifier = Modifier.testTag("trustedRefresh"),
            ) {
                Text(if (state.loading) "Refreshing…" else "Refresh")
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            state.loading && state.people.isEmpty() -> PeopleLoading()
            state.error != null && state.people.isEmpty() -> PeopleError(state.error, onRefresh)
            state.people.isEmpty() -> PeopleEmpty()
            else -> state.people.forEach { person ->
                PersonCard(person = person, onClick = { onSelectPerson(person.pairingId) })
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun PersonCard(person: SupportedPersonUiModel, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onClick)
            .testTag("trustedPerson-${person.pairingId}"),
        shape = shape,
        color = Color.White,
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(person.label, color = DealsText, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    StatusChip(person.status)
                }
                Spacer(Modifier.height(4.dp))
                Text(person.lastSeen, color = DealsMuted, fontSize = 12.sp)
            }
            DealsIcon(DealsSymbol.Arrow, DealsGreen, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PersonDetail(person: SupportedPersonUiModel, onOpenMessages: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("trustedPersonDetail"),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(1.dp, DealsBorder),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        person.label,
                        modifier = Modifier.weight(1f),
                        color = DealsText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    StatusChip(person.status)
                }
                Spacer(Modifier.height(6.dp))
                Text(person.lastSeen, color = DealsMuted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onOpenMessages(person.conversationId) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trustedMessage"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                ) {
                    Text("Message")
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("What they've shared", color = DealsText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("Only the details they chose to share with you appear here.", color = DealsMuted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        if (person.sharedFields.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("trustedNothingShared"),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFFF7F9F6),
                border = BorderStroke(1.dp, DealsBorder),
            ) {
                Text(
                    "Nothing shared yet",
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    color = DealsMuted,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            person.sharedFields.forEach { field ->
                Surface(
                    modifier = Modifier.fillMaxWidth().testTag("trustedShared-${field.key}"),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, DealsBorder),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(field.label, color = DealsMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(field.value, color = DealsText, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun StatusChip(label: String) {
    Surface(shape = CircleShape, color = DealsSoftGreen) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            color = DealsGreen,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun PeopleLoading() {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).testTag("trustedLoading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = DealsGreen, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(12.dp))
        Text("Loading the people you support...", color = DealsMuted)
    }
}

@Composable
private fun PeopleError(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).padding(20.dp).testTag("trustedError"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Couldn't load people", color = DealsText, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(message, color = DealsMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry, modifier = Modifier.testTag("trustedRetry")) {
            Text("Try again")
        }
    }
}

@Composable
private fun PeopleEmpty() {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("trustedEmpty"),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFF7F9F6),
        border = BorderStroke(1.dp, DealsBorder),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("No one connected yet", color = DealsText, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                "A survivor appears here after their invite code is used to create your trusted account.",
                color = DealsMuted,
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
            )
        }
    }
}

private val previewPeople = listOf(
    SupportedPersonUiModel(
        pairingId = "pairing-1",
        conversationId = "conversation-1",
        label = "Person · 7f3a",
        status = CONNECTED_STATUS,
        lastSeen = "Last active 2 hours ago",
        sharedFields = listOf(
            SharedFieldUiModel("situationSummary", "Situation summary", "Planning to move next month."),
            SharedFieldUiModel("documentsToGather", "Documents to gather", "Passport, health card"),
        ),
    ),
    SupportedPersonUiModel(
        pairingId = "pairing-2",
        conversationId = "conversation-2",
        label = "Person · 91bc",
        status = CONNECTED_STATUS,
        lastSeen = LAST_SEEN_NOT_SHARED,
        sharedFields = emptyList(),
    ),
)

@Preview(name = "Trusted dashboard - list", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedDashboardListPreview() {
    WeeklyDealsTheme {
        TrustedDashboardScreen(
            state = TrustedDashboardUiState(people = previewPeople, loading = false),
            onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
        )
    }
}

@Preview(name = "Trusted dashboard - detail", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedDashboardDetailPreview() {
    WeeklyDealsTheme {
        TrustedDashboardScreen(
            state = TrustedDashboardUiState(people = previewPeople, loading = false, selectedPairingId = "pairing-1"),
            onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
        )
    }
}

@Preview(name = "Trusted dashboard - empty", showBackground = true, widthDp = 393, heightDp = 800)
@Composable
private fun TrustedDashboardEmptyPreview() {
    WeeklyDealsTheme {
        TrustedDashboardScreen(
            state = TrustedDashboardUiState(loading = false),
            onRefresh = {}, onSelectPerson = {}, onBack = {}, onOpenMessages = {}, onSignOut = {},
        )
    }
}
