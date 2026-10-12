package ca.weeklydeals.app.ui.documents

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
import kotlinx.coroutines.withContext

data class RenderedDocument(val bitmap: Bitmap?, val pages: Int = 1)

/** PDF input uses an anonymous RAM file descriptor, never a plaintext cache file. */
fun renderDocument(preview: DocumentPreview, pageNumber: Int): RenderedDocument {
    if (preview.type == "application/pdf") {
        val fd = Os.memfd_create("document-preview", 0)
        try {
            var offset = 0
            while (offset < preview.bytes.size) offset += Os.write(fd, preview.bytes, offset, preview.bytes.size - offset)
            Os.lseek(fd, 0, OsConstants.SEEK_SET)
            val descriptor = ParcelFileDescriptor.dup(fd)
            return PdfRenderer(descriptor).use { renderer ->
                require(renderer.pageCount > 0)
                renderer.openPage(pageNumber.coerceIn(0, renderer.pageCount - 1)).use { page ->
                    val scale = minOf(1024f / page.width, 1536f / page.height, 1f)
                    val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    RenderedDocument(bitmap, renderer.pageCount)
                }
            }
        } finally { Os.close(fd) }
    }
    if (preview.type.startsWith("image/")) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (bounds.outWidth / inSampleSize > 1536 || bounds.outHeight / inSampleSize > 1536) inSampleSize *= 2
        }
        return RenderedDocument(BitmapFactory.decodeByteArray(preview.bytes, 0, preview.bytes.size, options))
    }
    return RenderedDocument(null)
}

@Composable
fun DocumentPreviewScreen(preview: DocumentPreview, onClose: () -> Unit) {
    var page by remember(preview) { mutableIntStateOf(0) }
    val rendered by produceState<RenderedDocument?>(null, preview, page) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { renderDocument(preview, page) }.getOrNull() }
    }
    DisposableEffect(rendered?.bitmap) { onDispose { rendered?.bitmap?.recycle() } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(preview.name, style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onClose) { Text("Close document") }
        if (preview.type.startsWith("text/")) Text(String(preview.bytes, Charsets.UTF_8).take(20_000))
        else if (rendered?.bitmap != null) {
            Image(rendered!!.bitmap!!.asImageBitmap(), contentDescription = "Document preview", modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp))
            if (rendered!!.pages > 1) Row {
                TextButton(onClick = { page-- }, enabled = page > 0) { Text("Previous page") }
                Text("${page + 1}/${rendered!!.pages}")
                TextButton(onClick = { page++ }, enabled = page + 1 < rendered!!.pages) { Text("Next page") }
            }
        } else Text("Preview is loading or unavailable for this format. Document data is kept in memory; no plaintext file is exported.")
    }
}
