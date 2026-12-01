package ca.weeklydeals.app.ui.chapter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.chapter.ChapterState
import ca.weeklydeals.app.data.chapter.SaferSpacesLetter
import ca.weeklydeals.app.data.chapter.SaferSpacesLetterInput
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import java.time.LocalDate

internal val housingChecklistItems = listOf(
    ChapterChecklistItem("housing_locks", R.string.chapter_housing_check_locks),
    ChapterChecklistItem("housing_mail", R.string.chapter_housing_check_mail),
    ChapterChecklistItem("housing_school", R.string.chapter_housing_check_school),
    ChapterChecklistItem("housing_location", R.string.chapter_housing_check_location),
    ChapterChecklistItem("housing_utilities", R.string.chapter_housing_check_utilities),
)

@Composable
internal fun HousingMovingScreen(
    state: ChapterState,
    onToggleChecklist: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    var tenantName by remember { mutableStateOf("") }
    var rentalAddress by remember { mutableStateOf("") }
    var landlordName by remember { mutableStateOf("") }
    var copiedNotice by remember { mutableStateOf(false) }

    val template = stringResource(R.string.chapter_housing_letter_template)
    val fallbackLandlord = stringResource(R.string.chapter_housing_letter_fallback_landlord)
    val fallbackAddress = stringResource(R.string.chapter_housing_letter_fallback_address)
    val fallbackTenant = stringResource(R.string.chapter_housing_letter_fallback_tenant)
    val shareTitle = stringResource(R.string.chapter_housing_letter_share_title)
    val clipboardLabel = stringResource(R.string.chapter_housing_letter_clip_label)

    // Observed, so the letter's date follows a language change without leaving the screen.
    val locale = LocalConfiguration.current.locales[0]
    val terminationDateText = remember(today, locale) {
        SaferSpacesLetter.formatDate(SaferSpacesLetter.terminationDate(today), locale)
    }
    val letterText = remember(tenantName, rentalAddress, landlordName, today, template, locale) {
        SaferSpacesLetter.generate(
            input = SaferSpacesLetterInput(
                tenantName = tenantName,
                rentalAddress = rentalAddress,
                landlordName = landlordName,
                noticeDate = today,
            ),
            template = template,
            fallbackLandlord = fallbackLandlord,
            fallbackAddress = fallbackAddress,
            fallbackTenant = fallbackTenant,
            locale = locale,
        )
    }

    ChapterModuleScaffold(
        titleRes = R.string.chapter_housing_title,
        introRes = R.string.chapter_housing_intro,
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "safer_spaces_info") {
            ChapterInfoCard(
                titleRes = R.string.chapter_housing_safer_title,
                bodyRes = R.string.chapter_housing_safer_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_housing_safer_open,
                        url = "https://www.alberta.ca/safer-spaces-certificate",
                    ),
                ),
            )
        }

        item(key = "lease_letter_generator") {
            ChapterCard {
                Text(
                    text = stringResource(R.string.chapter_housing_letter_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsGreen,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    color = DealsSoftGreen,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, DealsGreen.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().testTag("saferSpacesBanner"),
                ) {
                    Text(
                        text = stringResource(R.string.chapter_housing_letter_banner),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsText,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                OutlinedTextField(
                    value = tenantName,
                    onValueChange = { tenantName = it.take(120); copiedNotice = false },
                    label = { Text(stringResource(R.string.chapter_housing_letter_tenant_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("letterTenantInput"),
                )
                OutlinedTextField(
                    value = rentalAddress,
                    onValueChange = { rentalAddress = it.take(200); copiedNotice = false },
                    label = { Text(stringResource(R.string.chapter_housing_letter_address_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("letterAddressInput"),
                )
                OutlinedTextField(
                    value = landlordName,
                    onValueChange = { landlordName = it.take(120); copiedNotice = false },
                    label = { Text(stringResource(R.string.chapter_housing_letter_landlord_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("letterLandlordInput"),
                )
                Text(
                    text = stringResource(R.string.chapter_housing_letter_date_line, terminationDateText),
                    style = MaterialTheme.typography.bodySmall,
                    color = DealsMuted,
                )
                Surface(
                    color = DealsSoftGreen.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DealsBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = letterText,
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsText,
                        modifier = Modifier.padding(12.dp).testTag("letterPreview"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText(clipboardLabel, letterText))
                            copiedNotice = true
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("letterCopyButton"),
                    ) {
                        Text(stringResource(R.string.chapter_housing_letter_copy))
                    }
                    Button(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, letterText)
                            }
                            launchExternalLink(context, Intent.createChooser(sendIntent, shareTitle))
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("letterShareButton"),
                    ) {
                        Text(stringResource(R.string.chapter_housing_letter_share))
                    }
                }
                if (copiedNotice) {
                    Text(
                        text = stringResource(R.string.chapter_housing_letter_copied),
                        style = MaterialTheme.typography.bodySmall,
                        color = DealsGreen,
                    )
                }
            }
        }

        item(key = "safe_move_checklist") {
            ChapterChecklistCard(
                titleRes = R.string.chapter_housing_checklist_title,
                items = housingChecklistItems,
                checkedIds = state.checkedIds,
                onToggle = onToggleChecklist,
            )
        }

        item(key = "second_stage_housing") {
            ChapterInfoCard(
                titleRes = R.string.chapter_housing_second_stage_title,
                bodyRes = R.string.chapter_housing_second_stage_body,
                actions = listOf(
                    ChapterActionLink(
                        labelRes = R.string.chapter_housing_acws_call,
                        phone = "1-866-331-3933",
                    ),
                ),
            )
        }
    }
}
