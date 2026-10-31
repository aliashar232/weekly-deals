package ca.weeklydeals.app.ui.preparation

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.DocumentsContract
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.result.contract.ActivityResultContract
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A heading and its lines, shared by the plan screen and the PDF so the two can't drift apart. */
data class PlanSection(val title: String, val lines: List<String>)

data class PickedContact(val name: String, val phone: String)

/** Android's picker for one phone number. Its result grants that one row, so no READ_CONTACTS. */
class PickPhoneContact : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit) =
        Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.data?.takeIf { resultCode == Activity.RESULT_OK }
}

internal suspend fun readPickedContact(resolver: ContentResolver, uri: Uri): PickedContact? =
    withContext(Dispatchers.IO) {
        runCatching {
            resolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { row ->
                if (row.moveToFirst()) PickedContact(row.getString(0).orEmpty(), row.getString(1).orEmpty()) else null
            }
        }.getOrNull()
    }

/**
 * Written straight to the place the survivor chose, so no copy is left in the app's own storage
 * (design doc 3.3.3.e). If it can't be finished, the part-written file is removed.
 */
internal suspend fun exportPlanPdf(resolver: ContentResolver, uri: Uri, title: String, sections: List<PlanSection>): Boolean =
    withContext(Dispatchers.IO) {
        val saved = runCatching {
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { writePlanPdf(title, sections, it) }
        }.isSuccess
        if (!saved) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        saved
    }

internal fun writePlanPdf(title: String, sections: List<PlanSection>, output: OutputStream) {
    val document = PdfDocument()
    try {
        PlanPages(document).run {
            text(title, PAGE_TITLE_SIZE, bold = true, spaceAfter = SECTION_GAP)
            sections.forEach { section ->
                text(section.title, HEADING_SIZE, bold = true, spaceAfter = LINE_GAP)
                section.lines.forEach { text(it, BODY_SIZE, bold = false, spaceAfter = LINE_GAP) }
                gap(SECTION_GAP)
            }
            finish()
        }
        document.writeTo(output)
    } finally {
        document.close()
    }
}

private class PlanPages(private val document: PdfDocument) {
    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var number = 0
    private var y = MARGIN

    fun gap(height: Float) {
        y += height
    }

    fun text(value: String, size: Float, bold: Boolean, spaceAfter: Float) {
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = size
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, CONTENT_WIDTH)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        for (line in 0 until layout.lineCount) {
            val height = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
            val target = canvasWithRoom(height)
            target.drawText(value, layout.getLineStart(line), layout.getLineEnd(line), MARGIN, y - layout.getLineAscent(line), paint)
            y += height
        }
        y += spaceAfter
    }

    /** Long answers run over to a new page line by line. */
    private fun canvasWithRoom(height: Float): Canvas {
        val current = canvas
        if (current != null && y + height <= PAGE_HEIGHT - MARGIN) return current
        finish()
        number += 1
        val next = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create())
        page = next
        canvas = next.canvas
        y = MARGIN
        return next.canvas
    }

    fun finish() {
        page?.let(document::finishPage)
        page = null
        canvas = null
    }
}

private const val PAGE_WIDTH = 612
private const val PAGE_HEIGHT = 792
private const val MARGIN = 54f
private const val CONTENT_WIDTH = PAGE_WIDTH - 108
private const val PAGE_TITLE_SIZE = 20f
private const val HEADING_SIZE = 14f
private const val BODY_SIZE = 11f
private const val LINE_GAP = 4f
private const val SECTION_GAP = 14f
