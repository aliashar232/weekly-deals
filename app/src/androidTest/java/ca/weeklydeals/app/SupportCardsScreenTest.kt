package ca.weeklydeals.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.chapter.ChapterRepository
import ca.weeklydeals.app.data.chapter.ChapterStore
import ca.weeklydeals.app.ui.resources.LocalPrivateBrowser
import ca.weeklydeals.app.ui.supportcards.SupportCard
import ca.weeklydeals.app.ui.supportcards.SupportCardRoute
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** #130/#131 on a device: both cards render from the bundled file, links stay in the app. */
@RunWith(AndroidJUnit4::class)
class SupportCardsScreenTest {
    @get:Rule val ui = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(context.cacheDir, "support-cards-${UUID.randomUUID()}.bin")
    private val key = ByteArray(32) { 7 }
    private val opened = mutableListOf<String>()

    @After fun tearDown() {
        file.delete()
    }

    private fun show(card: SupportCard, repository: ChapterRepository?) {
        ui.setContent {
            WeeklyDealsTheme {
                CompositionLocalProvider(LocalPrivateBrowser provides { url: String -> opened += url }) {
                    SupportCardRoute(card, repository)
                }
            }
        }
    }

    private fun scrollTo(tag: String) {
        ui.onNodeWithTag("resourceChecklistCard").performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun petsCardShowsProvidersWithConfirmTagsAndOpensWebsitesInTheApp() {
        show(SupportCard.PETS, ChapterRepository(ChapterStore(file, key.copyOf())))

        ui.onNodeWithText(context.getString(R.string.support_pets_intro)).assertIsDisplayed()
        ui.onNodeWithText(context.getString(R.string.support_pets_title)).assertDoesNotExist()
        scrollTo("supportResource_GEARS Guardian Angel Program")
        ui.onNodeWithTag("supportCall_GEARS Guardian Angel Program").assertDoesNotExist()
        scrollTo("supportWebsite_GEARS Guardian Angel Program")
        ui.onNodeWithTag("supportWebsite_GEARS Guardian Angel Program").performClick()

        ui.runOnIdle { assertEquals(listOf("https://edmontonanimalrescue.org/guardian-angel-program/"), opened) }
        scrollTo("supportCall_Alberta SPCA Pet Safekeeping Program")
        ui.onNodeWithText(context.getString(R.string.support_call, "780-447-3600 ext. 3750")).assertExists()
    }

    @Test
    fun petChecklistTicksAreKeptAfterReopening() {
        show(SupportCard.PETS, ChapterRepository(ChapterStore(file, key.copyOf())))
        scrollTo("supportCheck_petcard_microchip")
        ui.onNodeWithTag("supportCheck_petcard_microchip").performClick()
        ui.waitForIdle()

        val reopened = ChapterRepository(ChapterStore(file, key.copyOf()))
        assertTrue("petcard_microchip" in reopened.state.value.checkedIds)
    }

    @Test
    fun substanceCardHasThreeSeparateChoicesAndTheCoercionLine() {
        show(SupportCard.SUBSTANCE, null)

        ui.onNodeWithText(context.getString(R.string.support_substance_coercion)).assertExists()
        listOf(
            R.string.support_substance_treatment,
            R.string.support_substance_harm_reduction,
            R.string.support_substance_housing,
        ).forEachIndexed { index, heading ->
            scrollTo("resourceSection_$index")
            ui.onNodeWithText(context.getString(heading)).assertExists()
        }
        scrollTo("supportResource_National Overdose Response Service (NORS)")
        ui.onNodeWithTag("supportWebsite_National Overdose Response Service (NORS)").assertDoesNotExist()
    }
}
