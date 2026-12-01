package ca.weeklydeals.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.DocCategory
import ca.weeklydeals.app.data.local.entity.DocumentEntity
import ca.weeklydeals.app.ui.documents.DocumentsScreen
import ca.weeklydeals.app.ui.documents.DocumentsUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Deleting a document needs the survivor's confirmation (#117, design doc 3.3.3.e and 4.2). */
@RunWith(AndroidJUnit4::class)
class DocumentsDeleteScreenTest {
    @get:Rule val ui = createComposeRule()
    private val document = DocumentEntity("document", DocCategory.PHOTO, "fictional.jpg", "image/jpeg", "encrypted-path", "checksum", 100, false, 1, sensitive = true)

    private fun show(role: Role, onDelete: ((String) -> Unit)?) = ui.setContent { WeeklyDealsTheme {
        DocumentsScreen(DocumentsUiState(documents = listOf(document), role = role, verifiedIds = setOf(document.id)),
            null, {}, { _, _, _ -> }, {}, {}, {}, onShare = { _, _, _ -> }, onRevoke = {},
            onPreview = {}, onPreviewShared = {}, onClosePreview = {}, onDelete = onDelete)
    } }

    @Test fun deleteAsksFirstAndCancelKeepsTheDocument() {
        var deleted: String? = null
        show(Role.SURVIVOR) { deleted = it }
        ui.onNodeWithTag("deleteDocument-document").performScrollTo().performClick()
        ui.onNodeWithText("Delete this document?").assertIsDisplayed()
        ui.runOnIdle { assertNull(deleted) }
        ui.onNodeWithTag("cancelDeleteDocument").performClick()
        ui.onNodeWithText("Delete this document?").assertDoesNotExist()
        ui.runOnIdle { assertNull(deleted) }
    }

    @Test fun confirmingDeletesThatDocument() {
        var deleted: String? = null
        show(Role.SURVIVOR) { deleted = it }
        ui.onNodeWithTag("deleteDocument-document").performScrollTo().performClick()
        ui.onNodeWithTag("confirmDeleteDocument").performClick()
        ui.runOnIdle { assertEquals("document", deleted) }
    }

    @Test fun noDeleteButtonWithoutAHandler() {
        show(Role.SURVIVOR, null)
        ui.onNodeWithText("fictional.jpg").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("deleteDocument-document").assertDoesNotExist()
    }
}
