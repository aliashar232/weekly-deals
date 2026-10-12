package ca.weeklydeals.app

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.weeklydeals.app.ui.documents.*
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.io.ByteArrayOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentPreviewRegressionTest {
    @get:Rule val ui = createComposeRule()

    @Test fun photoCanBeOpenedClosedAndOpenedAgainWithoutRecyclingTheDisplayedBitmap() {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        val preview = DocumentPreview("photo.png", "image/png", output.toByteArray())
        var open by mutableStateOf(false)
        ui.setContent { WeeklyDealsTheme {
            if (open) DocumentPreviewScreen(preview) { open = false }
            else androidx.compose.material3.Button(onClick = { open = true }) { androidx.compose.material3.Text("Preview") }
        } }
        repeat(2) {
            ui.onNodeWithText("Preview").performClick()
            ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Document preview").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("Document preview").assertIsDisplayed()
            ui.onNodeWithText("Close document").performClick()
        }
    }

    @Test fun pdfPagesRenderAndCanBeChangedAndClosed() {
        val pdf = android.graphics.pdf.PdfDocument()
        repeat(2) { index ->
            val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(200, 300, index + 1).create())
            page.canvas.drawColor(android.graphics.Color.WHITE)
            pdf.finishPage(page)
        }
        val output = ByteArrayOutputStream()
        pdf.writeTo(output); pdf.close()
        val preview = DocumentPreview("sample.pdf", "application/pdf", output.toByteArray())
        var open by mutableStateOf(true)
        ui.setContent { WeeklyDealsTheme {
            if (open) DocumentPreviewScreen(preview) { open = false }
            else androidx.compose.material3.Text("Preview closed")
        } }
        ui.waitUntil(10_000) { ui.onAllNodesWithText("1/2").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Next page").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("2/2").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Document preview").assertIsDisplayed()
        ui.onNodeWithText("Previous page").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("1/2").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Close document").performClick()
        ui.onNodeWithText("Preview closed").assertIsDisplayed()
    }

    @Test fun corruptPhotosPdfsAndUnsupportedFilesShowAnErrorAndRemainClosable() {
        var preview by mutableStateOf(DocumentPreview("broken.png", "image/png", byteArrayOf(1, 2, 3)))
        var closed = false
        ui.setContent { WeeklyDealsTheme { DocumentPreviewScreen(preview) { closed = true } } }
        listOf("image/png", "application/pdf", "application/octet-stream").forEach { type ->
            ui.runOnIdle { preview = DocumentPreview(type, type, byteArrayOf(1, 2, 3)) }
            ui.waitUntil(10_000) { ui.onAllNodesWithText("Preview unavailable.", substring = true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Preview unavailable.", substring = true).assertIsDisplayed()
            ui.onNodeWithText("Close document").performClick()
            ui.runOnIdle { assertTrue(closed); closed = false }
        }
    }
}
