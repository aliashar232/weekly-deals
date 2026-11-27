package ca.weeklydeals.app.ui.chapter

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterModule
import ca.weeklydeals.app.data.chapter.ChapterRepository
import ca.weeklydeals.app.data.chapter.ChapterState
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText

private data class ModuleTile(
    val module: ChapterModule,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    val checklistIds: List<String>,
)

@Composable
fun NextChapterRoute(
    repository: ChapterRepository?,
    onBackToDashboard: () -> Unit,
    initialModule: ChapterModule? = null,
    onConsumedInitialModule: () -> Unit = {},
    evidenceExportContent: (@Composable (Modifier) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (repository == null) {
        Column(
            modifier = modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = onBackToDashboard) {
                Text(stringResource(R.string.hidden_root_your_space_63050c))
            }
            Text(
                text = stringResource(R.string.chapter_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = DealsMuted,
            )
        }
        return
    }

    val state by repository.state.collectAsState()
    var activeModule by remember { mutableStateOf<ChapterModule?>(initialModule) }
    val reminderContext = androidx.compose.ui.platform.LocalContext.current
    val reminderScheduler = remember(reminderContext) { ca.weeklydeals.app.data.reminders.PrivateReminderScheduler(reminderContext.applicationContext) }
    // Back from a module returns to the Next Chapter hub, not to Home.
    androidx.activity.compose.BackHandler(enabled = activeModule != null) { activeModule = null }
    var showEvidenceExport by remember { mutableStateOf(false) }

    LaunchedEffect(initialModule) {
        if (initialModule != null) {
            activeModule = initialModule
            showEvidenceExport = false
            onConsumedInitialModule()
        }
    }

    if (showEvidenceExport && evidenceExportContent != null) {
        Column(modifier = modifier.fillMaxSize()) {
            TextButton(
                onClick = { showEvidenceExport = false },
                modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.chapter_back_legal))
            }
            evidenceExportContent(Modifier.weight(1f).fillMaxWidth())
        }
        return
    }

    when (activeModule) {
        null -> NextChapterHubScreen(
            state = state,
            onOpenModule = { activeModule = it },
            onBack = onBackToDashboard,
            modifier = modifier,
        )
        ChapterModule.MoneyBenefits -> MoneyBenefitsScreen(
            state = state,
            onToggleChecklist = repository::toggleChecklist,
            onSaveSavingsGoal = repository::updateSavingsGoal,
            onBack = { activeModule = null },
            modifier = modifier,
        )
        ChapterModule.HousingMoving -> HousingMovingScreen(
            state = state,
            onToggleChecklist = repository::toggleChecklist,
            onBack = { activeModule = null },
            modifier = modifier,
        )
        ChapterModule.LegalCourt -> LegalCourtScreen(
            state = state,
            upcomingCourtDates = repository.upcomingCourtDates(),
            onToggleChecklist = repository::toggleChecklist,
            onAddCourtDate = { date, label ->
                val before = repository.state.value.courtDates.map { it.id }.toSet()
                val added = repository.addCourtDate(date, label)
                if (added) {
                    repository.state.value.courtDates.firstOrNull { it.id !in before }?.let { item ->
                        ca.weeklydeals.app.data.reminders.CourtDateReminders.remindAt(date, System.currentTimeMillis())?.let { at ->
                            reminderScheduler.schedule(ca.weeklydeals.app.data.reminders.CourtDateReminders.reminderId(item.id), at, item.label)
                        }
                    }
                }
                added
            },
            onRemoveCourtDate = { id ->
                reminderScheduler.cancel(ca.weeklydeals.app.data.reminders.CourtDateReminders.reminderId(id))
                repository.removeCourtDate(id)
            },
            onPrepareEvidence = if (evidenceExportContent != null) ({ showEvidenceExport = true }) else null,
            onBack = { activeModule = null },
            modifier = modifier,
        )
        ChapterModule.FreshStart -> FreshStartScreen(
            state = state,
            recentWellbeing = repository.recentWellbeing(),
            onToggleChecklist = repository::toggleChecklist,
            onRecordWellbeing = { mood, note -> repository.recordWellbeing(mood, note) },
            onAddGoal = repository::addPersonalGoal,
            onToggleGoal = repository::togglePersonalGoal,
            onRemoveGoal = repository::removePersonalGoal,
            onBack = { activeModule = null },
            modifier = modifier,
        )
        ChapterModule.ChildrenPets -> ChildrenPetsScreen(
            state = state,
            onToggleChecklist = repository::toggleChecklist,
            onSaveSafeWord = repository::updateChildSafeWord,
            onBack = { activeModule = null },
            modifier = modifier,
        )
    }
}

@Composable
private fun NextChapterHubScreen(
    state: ChapterState,
    onOpenModule: (ChapterModule) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val modules = remember {
        listOf(
            ModuleTile(
                module = ChapterModule.MoneyBenefits,
                titleRes = R.string.chapter_money_title,
                summaryRes = R.string.chapter_money_summary,
                checklistIds = moneyChecklistItems.map { it.id },
            ),
            ModuleTile(
                module = ChapterModule.HousingMoving,
                titleRes = R.string.chapter_housing_title,
                summaryRes = R.string.chapter_housing_summary,
                checklistIds = housingChecklistItems.map { it.id },
            ),
            ModuleTile(
                module = ChapterModule.LegalCourt,
                titleRes = R.string.chapter_legal_title,
                summaryRes = R.string.chapter_legal_summary,
                checklistIds = legalChecklistItems.map { it.id },
            ),
            ModuleTile(
                module = ChapterModule.FreshStart,
                titleRes = R.string.chapter_fresh_title,
                summaryRes = R.string.chapter_fresh_summary,
                checklistIds = freshDigitalChecklistItems.map { it.id } + warriorsIntakeItems.map { it.id },
            ),
            ModuleTile(
                module = ChapterModule.ChildrenPets,
                titleRes = R.string.chapter_children_title,
                summaryRes = R.string.chapter_children_summary,
                checklistIds = childrenChecklistItems.map { it.id } + petsChecklistItems.map { it.id },
            ),
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TextButton(
            onClick = onBack,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .heightIn(min = 48.dp)
                .testTag("chapterBackHome"),
        ) {
            Text(stringResource(R.string.hidden_root_your_space_63050c))
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hub_intro") {
                Surface(
                    color = DealsSoftGreen,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.chapter_hub_heading),
                            style = MaterialTheme.typography.titleLarge,
                            color = DealsGreen,
                        )
                        Text(
                            text = stringResource(R.string.chapter_hub_intro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DealsText,
                        )
                    }
                }
            }
            items(modules, key = { it.module.name }) { tile ->
                val done = tile.checklistIds.count { it in state.checkedIds }
                Surface(
                    color = DealsPanel,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, DealsBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp)
                        .clickable { onOpenModule(tile.module) }
                        .testTag("chapterModule_${tile.module.name}"),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(tile.titleRes),
                                style = MaterialTheme.typography.titleMedium,
                                color = DealsGreen,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (tile.checklistIds.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.chapter_checklist_progress, done, tile.checklistIds.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DealsMuted,
                                )
                            }
                        }
                        Text(
                            text = stringResource(tile.summaryRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DealsText,
                        )
                    }
                }
            }
            item(key = "hub_disclaimer") {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.chapter_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        }
    }
}
