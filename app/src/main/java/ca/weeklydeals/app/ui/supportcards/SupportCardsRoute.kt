package ca.weeklydeals.app.ui.supportcards

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterRepository
import ca.weeklydeals.app.ui.theme.DealsText

/** The two support cards. Ashar's "My plan" (#124) opens them through the same content slot. */
enum class SupportCard { PETS, SUBSTANCE }

/** Checklist ids for the pets card, stored with the encrypted Next Chapter state. */
internal val petCardChecklistIds = listOf(
    "petcard_vet_records" to R.string.support_pets_check_vet_records,
    "petcard_licence" to R.string.support_pets_check_licence,
    "petcard_microchip" to R.string.support_pets_check_microchip,
    "petcard_adoption" to R.string.support_pets_check_adoption,
    "petcard_medicines" to R.string.support_pets_check_medicines,
    "petcard_photo" to R.string.support_pets_check_photo,
)

/**
 * Pets (#130) and Substance support (#131). Contacts come from the bundled copy of
 * docs/copy/resources.json, so the cards render with no connection. [repository] is the unlocked
 * Next Chapter store; without it the checklist is shown but cannot be ticked.
 */
@Composable
fun SupportCardRoute(
    card: SupportCard,
    repository: ChapterRepository?,
    modifier: Modifier = Modifier,
    /** The dashboard header already names the card, so it is off by default. */
    showTitle: Boolean = false,
) {
    val context = LocalContext.current
    val resources = remember { runCatching { SupportResourcesParser.load(context.applicationContext) }.getOrNull() }
    if (resources == null) {
        Text(
            stringResource(R.string.support_load_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = DealsText,
            modifier = modifier.padding(20.dp).testTag("supportLoadFailed"),
        )
        return
    }
    val state = repository?.state?.collectAsStateWithLifecycle()?.value
    val checked = state?.checkedIds.orEmpty()
    when (card) {
        SupportCard.PETS -> PetsCard(resources, checked, repository?.let { it::toggleChecklist }, showTitle, modifier)
        SupportCard.SUBSTANCE -> SubstanceCard(resources, showTitle, modifier)
    }
}

@Composable
private fun PetsCard(
    resources: SupportResources,
    checkedIds: Set<String>,
    onToggle: ((String) -> Unit)?,
    showTitle: Boolean,
    modifier: Modifier,
) {
    ResourceChecklistCard(
        title = if (showTitle) stringResource(R.string.support_pets_title) else null,
        intro = stringResource(R.string.support_pets_intro),
        notes = listOf(
            stringResource(R.string.support_pets_note_order),
            stringResource(R.string.support_pets_note_microchip),
        ),
        sections = listOf(ResourceSection(heading = null, resources = resources.pets)),
        checklistTitle = stringResource(R.string.support_pets_checklist_title),
        checklist = petCardChecklistIds.map { (id, label) -> ChecklistEntry(id, stringResource(label)) },
        checkedIds = checkedIds,
        onToggle = onToggle,
        modifier = modifier,
    )
}

@Composable
private fun SubstanceCard(resources: SupportResources, showTitle: Boolean, modifier: Modifier) {
    val grouped = SupportResourcesParser.byChoice(resources.substanceUse)
    ResourceChecklistCard(
        title = if (showTitle) stringResource(R.string.support_substance_title) else null,
        intro = stringResource(R.string.support_substance_intro),
        notes = listOf(stringResource(R.string.support_substance_coercion)),
        sections = SubstanceChoice.entries.map { choice ->
            ResourceSection(heading = stringResource(choice.headingRes()), resources = grouped[choice].orEmpty())
        },
        modifier = modifier,
    )
}

private fun SubstanceChoice.headingRes(): Int = when (this) {
    SubstanceChoice.TREATMENT -> R.string.support_substance_treatment
    SubstanceChoice.HARM_REDUCTION -> R.string.support_substance_harm_reduction
    SubstanceChoice.HOUSING -> R.string.support_substance_housing
}
