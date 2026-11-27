package ca.weeklydeals.app.data.export

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import java.io.FileNotFoundException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

data class SharedEvidencePdf(val uri: Uri, val entries: Int, val photos: Int)

/**
 * One short-lived PDF in memory. Nothing is written to unencrypted cache, external storage, or
 * Firebase. Android grants only the explicitly chosen reader access to this particular URI.
 * A seekable proxy descriptor supports PDF readers; a pipe would fail with PdfRenderer.
 * Already received/saved copies in another app cannot be recalled.
 */
object EvidenceExports {
    const val LIFETIME_MILLIS = 10 * 60_000L
    private data class Item(val context: Context, val uri: Uri, val displayName: String, val bytes: ByteArray, val until: Long)
    private var current: Item? = null
    private val expiry = Handler(Looper.getMainLooper())
    private val reader by lazy { Handler(HandlerThread("evidence-pdf-reader").apply { start() }.looper) }
    private var expire: Runnable? = null

    internal fun genericFileName(epochMillis: Long = System.currentTimeMillis()): String {
        val date = DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneOffset.UTC))
        return "receipt-$date.pdf"
    }

    /** Takes ownership of bytes. Only the most recent export remains readable. */
    @Synchronized
    internal fun publish(
        context: Context,
        bytes: ByteArray,
        entries: Int,
        photos: Int,
        generatedAt: Long = System.currentTimeMillis(),
    ): SharedEvidencePdf {
        require(bytes.isNotEmpty() && bytes.size <= EvidencePdfBuffer.MAX_BYTES)
        clearAll()
        val app = context.applicationContext
        val fileName = genericFileName(generatedAt)
        val uri = Uri.Builder().scheme("content").authority("${app.packageName}.evidence")
            .appendPath("export").appendPath(UUID.randomUUID().toString()).appendPath(fileName).build()
        current = Item(app, uri, fileName, bytes, SystemClock.elapsedRealtime() + LIFETIME_MILLIS)
        expire = Runnable { discard(uri) }.also { expiry.postDelayed(it, LIFETIME_MILLIS) }
        return SharedEvidencePdf(uri, entries, photos)
    }

    @Synchronized
    fun discard(uri: Uri) { if (current?.uri == uri) clearAll() }

    @Synchronized
    fun clearAll() {
        expire?.let(expiry::removeCallbacks)
        expire = null
        current?.let { item ->
            item.bytes.fill(0)
            runCatching { item.context.revokeUriPermission(item.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        current = null
    }

    @Synchronized
    internal fun size(uri: Uri): Int = item(uri).bytes.size

    @Synchronized
    internal fun displayName(uri: Uri): String = item(uri).displayName

    private fun item(uri: Uri): Item {
        val value = current
        if (value == null || value.uri != uri) throw FileNotFoundException("Export unavailable. Create a new export.")
        if (SystemClock.elapsedRealtime() >= value.until) {
            clearAll()
            throw FileNotFoundException("Export expired. Create a new export.")
        }
        return value
    }

    internal fun open(context: Context, uri: Uri): ParcelFileDescriptor {
        size(uri)
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = synchronized(this@EvidenceExports) {
                try { item(uri).bytes.size.toLong() } catch (_: FileNotFoundException) { throw ErrnoException("size", OsConstants.ENOENT) }
            }
            override fun onRead(offset: Long, size: Int, data: ByteArray): Int = synchronized(this@EvidenceExports) {
                val bytes = try { item(uri).bytes } catch (_: FileNotFoundException) { throw ErrnoException("read", OsConstants.ENOENT) }
                if (offset < 0) throw ErrnoException("read", OsConstants.EINVAL)
                if (offset >= bytes.size) return@synchronized 0
                val count = minOf(size, data.size, bytes.size - offset.toInt())
                bytes.copyInto(data, 0, offset.toInt(), offset.toInt() + count)
                count
            }
            override fun onRelease() = Unit
        }
        return context.getSystemService(StorageManager::class.java)
            .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, reader)
    }
}

/** Read-only, non-exported provider; access from other apps requires an explicit URI grant. */
class EvidenceExportProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/pdf"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        return EvidenceExports.open(checkNotNull(context), uri)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val size = EvidenceExports.size(uri)
        val displayName = EvidenceExports.displayName(uri)
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            val row = Array<Any?>(columns.size) { index -> when (columns[index]) {
                OpenableColumns.DISPLAY_NAME -> displayName
                OpenableColumns.SIZE -> size
                else -> null
            } }
            addRow(row)
        }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("Read only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Read only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("Read only")
}

internal fun evidenceShareIntent(uri: Uri): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "application/pdf"
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri("PDF", uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

internal fun evidencePreviewIntent(uri: Uri): Intent = Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri, "application/pdf")
    clipData = ClipData.newRawUri("PDF", uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
