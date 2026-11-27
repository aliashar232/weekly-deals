package ca.weeklydeals.app.data.export

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import ca.weeklydeals.app.data.local.ChainVerification
import ca.weeklydeals.app.data.local.NoteHashChain
import ca.weeklydeals.app.data.local.dao.NoteExportSnapshot
import ca.weeklydeals.app.data.local.entity.NotePhotoEntity
import ca.weeklydeals.app.data.local.entity.NoteType
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

internal const val TIMELINE_VERIFICATION_NOTE =
    "These entries were written on this phone. The check below shows whether any entry changed " +
        "after it was saved. To give this timeline an outside date, share it with a trusted " +
        "advocate or legal clinic soon after writing."

internal data class TimelineVerificationSummary(
    val entryCount: Int,
    val firstEntryIso: String,
    val lastEntryIso: String,
    val finalChainHash: String,
    val verification: ChainVerification,
    val exportedAtIso: String,
    val appVersion: String,
) {
    fun verificationResultText(): String = when (verification) {
        is ChainVerification.Intact -> {
            val noun = if (verification.verifiedCount == 1) "entry" else "entries"
            "Record intact - ${verification.verifiedCount} $noun verified"
        }
        is ChainVerification.Broken ->
            "Changed after saving: entry ${verification.firstBrokenIndex}"
    }

    fun summaryLines(): List<String> = listOf(
        TIMELINE_VERIFICATION_NOTE,
        "Entries in this export: $entryCount",
        "First entry (UTC): $firstEntryIso",
        "Last entry (UTC): $lastEntryIso",
        "Verification result: ${verificationResultText()}",
        "Final chain hash: $finalChainHash",
        "Exported at (UTC): $exportedAtIso",
        "App version: $appVersion",
    )

    companion object {
        fun from(
            snapshot: NoteExportSnapshot,
            verification: ChainVerification,
            generatedAt: Long,
            appVersion: String,
        ): TimelineVerificationSummary {
            val ordered = snapshot.entries.sortedWith(compareBy({ it.createdAt }, { it.id }))
            val firstIso = ordered.firstOrNull()?.let { it.createdAtIso.ifEmpty { stamp(it.createdAt) } }.orEmpty()
            val lastIso = ordered.lastOrNull()?.let { it.createdAtIso.ifEmpty { stamp(it.createdAt) } }.orEmpty()
            val finalHash = when (verification) {
                is ChainVerification.Intact -> verification.finalChainHash
                is ChainVerification.Broken -> verification.finalChainHash
            }
            return TimelineVerificationSummary(
                entryCount = ordered.size,
                firstEntryIso = firstIso,
                lastEntryIso = lastIso,
                finalChainHash = finalHash,
                verification = verification,
                exportedAtIso = stamp(generatedAt),
                appVersion = appVersion.ifBlank { "1.0" },
            )
        }
    }
}

internal fun entryMetadataLines(entry: ca.weeklydeals.app.data.local.entity.NoteEntity): List<String> = buildList {
    val createdIso = entry.createdAtIso.ifEmpty { stamp(entry.createdAt) }
    val shortHash = NoteHashChain.shortHash(entry.chainHash)
    add("Entry ID: ${entry.id}")
    add("Recorded (ISO UTC): $createdIso")
    if (entry.editedAtIso != null) {
        add("Edited (ISO UTC): ${entry.editedAtIso}")
    } else if (entry.updatedAt > entry.createdAt) {
        add("Last updated (UTC): ${stamp(entry.updatedAt)}")
    }
    if (shortHash.isNotEmpty()) {
        add("Entry hash (short): $shortHash")
    }
}

/** All timestamps below are the stored instants, displayed explicitly as UTC. */
internal suspend fun writeEvidencePdf(
    selection: EvidenceSelection,
    snapshot: NoteExportSnapshot,
    generatedAt: Long,
    photo: suspend (String) -> NotePhotoEntity?,
    output: OutputStream,
    verification: ChainVerification = NoteHashChain.verifyChain(snapshot.entries),
    appVersion: String = "1.0",
) {
    if (snapshot.entries.isEmpty()) throw NoEvidenceEntries()
    val summary = TimelineVerificationSummary.from(snapshot, verification, generatedAt, appVersion)
    val pdf = PdfDocument()
    val pages = EvidencePages(pdf)
    try {
        pages.text("Timeline record", 22f, bold = true)
        pages.text("Created: ${stamp(generatedAt)}", 10f)
        pages.text("Selected creation dates: ${selection.firstDay} to ${selection.lastDay} (${selection.zone.id})", 10f)
        pages.text("Entry types: " + selection.types.sortedBy { it.ordinal }.joinToString { if (it == NoteType.NOTE) "Notes" else "Security events" }, 10f)
        pages.text("${snapshot.entries.size} entries. ${snapshot.photos.size} attached photos.", 10f)
        pages.text("Timestamps below are UTC. Photo times show when the photo was attached, not when it was taken.", 10f)
        val attachments = snapshot.photos.groupBy { it.noteId }
        snapshot.entries.forEachIndexed { index, entry ->
            coroutineContext.ensureActive()
            pages.gap(14f)
            pages.text("${index + 1}. ${if (entry.type == NoteType.NOTE) "Note" else "Security event"}", 15f, bold = true)
            pages.text(entry.title.ifBlank { "Untitled entry" }, 13f, bold = true)
            entryMetadataLines(entry).forEach { line ->
                pages.text(line, if (line.startsWith("Entry ID:") || line.startsWith("Entry hash")) 9f else 10f)
            }
            pages.text(entry.body, 11f)
            attachments[entry.id].orEmpty().forEachIndexed { photoIndex, metadata ->
                coroutineContext.ensureActive()
                val image = checkNotNull(photo(metadata.id)) { "An attachment is no longer available." }
                try {
                    check(image.noteId == entry.id && image.createdAt == metadata.createdAt)
                    pages.text("Photo ${photoIndex + 1} - attached: ${stamp(metadata.createdAt)}", 10f)
                    pages.image(image.bytes)
                } finally { image.bytes.fill(0) }
            }
        }
        pages.newPage()
        pages.text("Timeline verification summary", 18f, bold = true)
        pages.gap(8f)
        summary.summaryLines().forEachIndexed { idx, line ->
            pages.text(line, if (idx == 0) 10.5f else 10f)
        }
        pages.finish()
        coroutineContext.ensureActive()
        pdf.writeTo(output)
    } finally {
        pages.finish()
        pdf.close()
    }
}

private fun stamp(millis: Long): String = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(millis))

private class EvidencePages(private val pdf: PdfDocument) {
    private var page: PdfDocument.Page? = null
    private var number = 0
    private var y = MARGIN
    private var photoPixels = 0L

    fun gap(height: Float) { y += height }

    fun newPage() {
        finish()
    }

    fun text(value: String, size: Float, bold: Boolean = false) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = size
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, WIDTH - 2 * MARGIN.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        for (line in 0 until layout.lineCount) {
            val height = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
            val canvas = room(height)
            // Draw the shaped layout, preserving Unicode, bidirectional text, and explicit newlines.
            val save = canvas.save()
            canvas.clipRect(MARGIN, y, WIDTH - MARGIN, y + height)
            canvas.translate(MARGIN, y - layout.getLineTop(line))
            layout.draw(canvas)
            canvas.restoreToCount(save)
            y += height
        }
        y += 7f
    }

    fun image(bytes: ByteArray) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unreadable photo." }
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (bounds.outWidth / inSampleSize > 1024 || bounds.outHeight / inSampleSize > 1024) inSampleSize *= 2
        }
        val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
        try {
            // PdfDocument can retain image data until writeTo; bound native image memory too.
            photoPixels += bitmap.width.toLong() * bitmap.height
            if (photoPixels > 16_000_000L) throw EvidenceExportTooLarge()
            val scale = minOf((WIDTH - 2 * MARGIN) / bitmap.width, 380f / bitmap.height, 1f)
            val width = bitmap.width * scale
            val height = bitmap.height * scale
            room(height).drawBitmap(bitmap, null, RectF(MARGIN, y, MARGIN + width, y + height), Paint(Paint.FILTER_BITMAP_FLAG))
            y += height + 12f
        } finally { bitmap.recycle() }
    }

    private fun room(height: Float): Canvas {
        if (page != null && y + height <= HEIGHT - MARGIN) return page!!.canvas
        finish()
        if (++number > MAX_PAGES) throw EvidenceExportTooLarge()
        page = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create())
        page!!.canvas.drawColor(Color.WHITE)
        y = MARGIN
        return page!!.canvas
    }

    fun finish() {
        page?.let {
            it.canvas.drawText("Timeline record - page $number", MARGIN, HEIGHT - 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = Color.DKGRAY })
            pdf.finishPage(it)
        }
        page = null
    }

    companion object {
        const val WIDTH = 612
        const val HEIGHT = 792
        const val MARGIN = 48f
        const val MAX_PAGES = 100
    }
}

/** A bounded output buffer that can be wiped, including its backing array. */
internal class EvidencePdfBuffer : ByteArrayOutputStream() {
    override fun write(value: Int) { limit(1); super.write(value) }
    override fun write(bytes: ByteArray, offset: Int, length: Int) { limit(length); super.write(bytes, offset, length) }
    private fun limit(extra: Int) { if (extra > MAX_BYTES - count) throw EvidenceExportTooLarge() }
    fun wipe() { buf.fill(0); reset() }
    companion object { const val MAX_BYTES = 24 * 1024 * 1024 }
}
