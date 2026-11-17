package ca.weeklydeals.app

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.*
import ca.weeklydeals.app.data.remote.DocumentCase
import ca.weeklydeals.app.data.remote.SharedDocument
import ca.weeklydeals.app.ui.archive.*
import ca.weeklydeals.app.ui.documents.*
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentsArchiveScreenTest {
    @get:Rule val ui = createComposeRule()
    private val document = DocumentEntity("document", DocCategory.LEGAL, "fictional.txt", "text/plain", "encrypted-path", "checksum", 100, false, 1, sensitive = true)
    @Test fun importAndSavedDocumentsOfferAnExplicitPrivateChoiceWithoutSharing() {
        var shared = false
        var revoked = false
        ui.setContent { WeeklyDealsTheme {
            DocumentsScreen(DocumentsUiState(documents = listOf(document), role = Role.SURVIVOR,
                verifiedIds = setOf(document.id), cases = listOf(DocumentCase("case", "authorized-admin"))),
                android.net.Uri.parse("content://fictional/document"), {}, { _, _, _ -> }, {}, {}, {},
                onShare = { _, _, _ -> shared = true }, onRevoke = { revoked = true },
                onPreview = {}, onPreviewShared = {}, onClosePreview = {})
        } }
        ui.onNodeWithTag("privateDocumentImport").performScrollTo().assertIsSelected().performClick()
        ui.onNodeWithTag("keepPrivate-document").performScrollTo().assertIsSelected().performClick()
        ui.onNodeWithTag("shareDocument-document").performScrollTo().assertIsOff()
        ui.runOnIdle { assertFalse(shared); assertFalse(revoked) }
    }
    @Test fun sharingRequiresTheOwnersExplicitConfirmationForTheSelectedAdmin() {
        var shared = false
        ui.setContent { WeeklyDealsTheme {
            DocumentsScreen(DocumentsUiState(documents = listOf(document), role = Role.SURVIVOR,
                cases = listOf(DocumentCase("case", "authorized-admin"))), null, {}, { _, _, _ -> }, {}, {}, {},
                onShare = { id, case, _ -> assertEquals("document", id); assertEquals("authorized-admin", case?.partnerUid); shared = true },
                onRevoke = {}, onPreview = {}, onPreviewShared = {}, onClosePreview = {})
        } }
        ui.onNodeWithTag("shareDocument-document").performScrollTo().assertIsOff().performClick()
        ui.runOnIdle { assertFalse(shared) }
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithTag("shareDocument-document").performClick()
        ui.onNodeWithTag("confirmShareDocument").performClick()
        ui.runOnIdle { assertTrue(shared) }
    }
    @Test fun adminViewShowsAuthorizedDocumentsAndNoLocalPrivateDocuments() {
        ui.setContent { WeeklyDealsTheme {
            DocumentsScreen(DocumentsUiState(documents = listOf(document), role = Role.ADMIN,
                shared = listOf(SharedDocument("shared", "owner", "authorized.pdf", "application/pdf", "LEGAL", "case", "path", "wrapped"))),
                null, {}, { _, _, _ -> }, {}, {}, {}, { _, _, _ -> }, {}, {}, {}, {})
        } }
        ui.onNodeWithText("authorized.pdf").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("fictional.txt").assertDoesNotExist()
        ui.onNodeWithTag("pickDocument").assertDoesNotExist()
    }
    @Test fun archiveOpensReadOnlyAndPermanentDeletionRequiresConfirmation() {
        var state by mutableStateOf(ArchiveUiState(conversations = listOf(ConversationEntity("thread", ConversationKind.TRUSTED, true))))
        var deleted = false
        ui.setContent { WeeklyDealsTheme {
            ArchiveScreen(state, mapOf("thread" to "Morgan"), onOpen = { id -> state = state.copy(selected = id,
                messages = listOf(MessageEntity("message", id, true, "Archived history", 1))) },
                onClose = { state = state.copy(selected = null) }, onDelete = { deleted = true; state = ArchiveUiState() })
        } }
        ui.onNodeWithTag("openArchive-thread").performClick()
        ui.onNodeWithText("Archived history").assertIsDisplayed()
        ui.onNodeWithTag("chatMessageInput").assertDoesNotExist()
        ui.onNodeWithText("Back to archive list").performClick()
        ui.onNodeWithTag("deleteArchive-thread").performClick()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle { assertFalse(deleted) }
        ui.onNodeWithTag("deleteArchive-thread").performClick()
        ui.onNodeWithTag("confirmDeleteArchive").performClick()
        ui.runOnIdle { assertTrue(deleted) }
        ui.onNodeWithText("No archived conversations.").assertIsDisplayed()
    }
}
