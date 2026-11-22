package ca.weeklydeals.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.local.entity.NoteType
import ca.weeklydeals.app.ui.cover.BasketChallenge
import ca.weeklydeals.app.ui.dashboard.JournalEntryUiModel
import ca.weeklydeals.app.ui.dashboard.JournalTimeline
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShowcaseUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun timelinePreviewsOnlySelectedEntries() {
        fun row(id: String, body: String, at: Long) = JournalEntryUiModel(id,NoteType.NOTE,id,body,at,at)
        ui.setContent { WeeklyDealsTheme { JournalTimeline(listOf(row("Older","First sentence",1),row("Newer","Other text",86400001)), {}) } }
        ui.onNodeWithText("Private timeline").performClick()
        ui.onNodeWithText("Older").performScrollTo().performClick()
        ui.onNodeWithText("Preview selected entries (1)").performScrollTo().performClick()
        ui.onNodeWithText("First sentence").assertExists()
        ui.onNodeWithText("Other text").assertDoesNotExist()
    }

    @Test fun recipeAddsOnlyMissingPacksAndManualShelfNamesWinner() {
        ui.setContent { WeeklyDealsTheme { BasketChallenge() } }
        fun tap(text: String) = ui.onNodeWithText(text).performScrollTo().performClick()
        ui.onNodeWithText("Grocery basket challenge").performClick()
        tap("Build a recipe basket")
        ui.onAllNodesWithText("Already in my pantry")[0].performScrollTo().performClick()
        tap("Add missing packs to basket")
        ui.onNodeWithText("Basket total  $5.85").assertExists()
        tap("Scan a grocery shelf")
        val field = ui.onNode(hasSetTextAction() and hasText("Printed code, e.g. BOX-1"))
        for (code in listOf("BOX-1","PRICE-1","BOX-2","PRICE-2")) {
            field.performScrollTo().performTextReplacement(code)
            tap("Enter label manually")
        }
        ui.onNodeWithText("Best value · Oat squares", substring = true).assertExists()
    }
}
