package ca.weeklydeals.app.ui.documents

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.compose.ui.res.stringResource

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

data class RenderedDocument(val bitmap: Bitmap?, val pages: Int = 1)

/** PDF input uses an anonymous RAM file descriptor, never a plaintext cache file. */
fun renderDocument(preview: DocumentPreview, pageNumber: Int): RenderedDocument {
    require(preview.bytes.isNotEmpty()) { "Document is empty" }
    val type = preview.type.substringBefore(';').trim().lowercase()
    if (type == "application/pdf") {
        val fd = Os.memfd_create("document-preview", 0)
        try {
            var offset = 0
            while (offset < preview.bytes.size) {
                val written = Os.write(fd, preview.bytes, offset, preview.bytes.size - offset)
                check(written > 0) { "Could not read PDF data" }
                offset += written
            }
            Os.lseek(fd, 0, OsConstants.SEEK_SET)
            return ParcelFileDescriptor.dup(fd).use { descriptor -> PdfRenderer(descriptor).use { renderer ->
                require(renderer.pageCount > 0)
                renderer.openPage(pageNumber.coerceIn(0, renderer.pageCount - 1)).use { page ->
                    val scale = minOf(1024f / page.width, 1536f / page.height, 1f)
                    val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    try { page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                    catch (error: Exception) { bitmap.recycle(); throw error }
                    RenderedDocument(bitmap, renderer.pageCount)
                }
            } }
        } finally { Os.close(fd) }
    }
    if (type.startsWith("image/")) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Photo is corrupt or unsupported" }
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (bounds.outWidth / inSampleSize > 1536 || bounds.outHeight / inSampleSize > 1536) inSampleSize *= 2
        }
        return RenderedDocument(requireNotNull(BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size, options)))
    }
    throw IllegalArgumentException("Unsupported preview format")
}

@Composable
fun DocumentPreviewScreen(preview: DocumentPreview, onClose: () -> Unit) {
    DocumentPreviewScreen(preview, onClose, null)
}

@Composable
fun DocumentPreviewScreen(preview: DocumentPreview, onClose: () -> Unit, onSaveRedacted: ((Bitmap) -> Unit)?) {
    var page by remember(preview) { mutableIntStateOf(0) }
    var loading by remember(preview, page) { mutableStateOf(true) }
    var failed by remember(preview, page) { mutableStateOf(false) }
    val type = preview.type.substringBefore(';').trim().lowercase()
    val rendered by produceState<RenderedDocument?>(null, preview, page) {
        value = null
        if (type.startsWith("text/") || type.startsWith("audio/")) { loading = false; return@produceState }
        // Closing the preview zeroes its source bytes. Decode an isolated copy so cancellation
        // cannot race the decoder; this copy is wiped even if the screen closes mid-render.
        val bytes = preview.bytes.copyOf()
        try {
            value = withContext(Dispatchers.IO) {
                try { renderDocument(preview.copy(bytes = bytes), page) }
                finally { bytes.fill(0) }
            }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { failed = true }
        finally { bytes.fill(0); loading = false }
    }
    // Published bitmaps can still be referenced by Compose's display lists after disposal.
    // Let Android reclaim them once those references are gone instead of recycling a drawn bitmap.
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(preview.name, style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onClose) { Text(stringResource(R.string.hidden_close_document_7866)) }
        if (type.startsWith("text/")) Text(String(preview.bytes, Charsets.UTF_8).take(20_000))
        else if (type.startsWith("audio/")) InMemoryAudioPlayer(preview.bytes)
        else if (rendered?.bitmap != null) {
            if (onSaveRedacted != null && type.startsWith("image/")) key(preview) {
                PhotoRedaction(rendered!!.bitmap!!, onSaveRedacted)
            } else Image(rendered!!.bitmap!!.asImageBitmap(), contentDescription = stringResource(R.string.hidden_document_preview_eef7), modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp))
            if (rendered!!.pages > 1) Row {
                TextButton(onClick = { page-- }, enabled = page > 0) { Text(stringResource(R.string.hidden_previous_page_81f5)) }
                Text(stringResource(R.string.hidden_document_page_number, page + 1, rendered!!.pages))
                TextButton(onClick = { page++ }, enabled = page + 1 < rendered!!.pages) { Text(stringResource(R.string.hidden_next_page_4bfc)) }
            }
        } else if (loading) Text(stringResource(R.string.hidden_loading_document_preview_f5b2))
        else if (failed) Text(stringResource(R.string.hidden_preview_unavailable_the_file_may_be_damaged_ae46))
        Text(stringResource(R.string.hidden_preview_stays_inside_this_app_no_plaintext_4b1f))
    }
}
