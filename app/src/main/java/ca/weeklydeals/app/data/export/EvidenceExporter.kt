package ca.weeklydeals.app.data.export

import android.content.Context
import ca.weeklydeals.app.data.repository.NoteRepository
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Call only after the privacy PIN is verified. Reading entries and rendering run off the UI thread. */
class EvidenceExporter(
    context: Context,
    private val notes: NoteRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val appVersion: String? = null,
) {
    private val app = context.applicationContext

    suspend fun create(selection: EvidenceSelection): SharedEvidencePdf {
        var bytes: ByteArray? = null
        var entries = 0
        var photos = 0
        var published = false
        val generatedAt = clock()
        try {
            withContext(Dispatchers.IO) {
                val snapshot = notes.exportSnapshot(selection.start, selection.end, selection.types)
                val verification = notes.verifyChain()
                val version = appVersion ?: runCatching {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName
                }.getOrNull().orEmpty().ifBlank { "1.0" }
                entries = snapshot.entries.size
                photos = snapshot.photos.size
                val output = EvidencePdfBuffer()
                try {
                    writeEvidencePdf(selection, snapshot, generatedAt, notes::getPhoto, output, verification, version)
                    bytes = output.toByteArray()
                } finally { output.wipe() }
            }
            coroutineContext.ensureActive()
            return EvidenceExports.publish(app, checkNotNull(bytes), entries, photos, generatedAt).also { published = true }
        } finally {
            // Also runs when cancellation happens at the IO dispatcher boundary.
            if (!published) bytes?.fill(0)
        }
    }
}
