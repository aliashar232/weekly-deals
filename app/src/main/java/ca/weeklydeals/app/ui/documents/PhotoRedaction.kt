package ca.weeklydeals.app.ui.documents

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.*

internal fun applyRedactions(source: Bitmap, rectangles: List<RectF>): Bitmap {
    require(rectangles.isNotEmpty())
    val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    canvas.drawBitmap(source, null, android.graphics.Rect(0, 0, output.width, output.height), null)
    val ink = Paint().apply { color = android.graphics.Color.BLACK }
    for (r in rectangles) canvas.drawRect(floor(r.left * output.width), floor(r.top * output.height),
        ceil(r.right * output.width), ceil(r.bottom * output.height), ink)
    return output
}

@Composable
internal fun PhotoRedaction(source: Bitmap, save: (Bitmap) -> Unit) {
    var masks by remember(source) { mutableStateOf(listOf<RectF>()) }
    var drag by remember(source) { mutableStateOf<RectF?>(null) }
    var preview by remember(source) { mutableStateOf<Bitmap?>(null) }
    val bitmap = remember(source, preview) { (preview ?: source).asImageBitmap() }
    Text(if (preview == null) "Drag over each detail you want to hide." else "Review the copy before saving it to Documents.")
    Canvas(Modifier.fillMaxWidth().heightIn(max = 440.dp).aspectRatio(source.width.toFloat() / source.height)
        .pointerInput(source, preview) {
            if (preview != null) return@pointerInput
            var start = Offset.Zero
            detectDragGestures(onDragStart = { start = it; drag = null }, onDragCancel = { drag = null },
                onDragEnd = { drag?.let { if (it.width() > 0 && it.height() > 0) masks = masks + it }; drag = null }) { change, _ ->
                change.consume()
                val end = change.position
                drag = RectF(min(start.x,end.x).div(size.width).coerceIn(0f,1f), min(start.y,end.y).div(size.height).coerceIn(0f,1f),
                    max(start.x,end.x).div(size.width).coerceIn(0f,1f), max(start.y,end.y).div(size.height).coerceIn(0f,1f))
            }
        }) {
        drawImage(bitmap, dstSize = IntSize(size.width.roundToInt(),size.height.roundToInt()))
        if (preview == null) (masks + listOfNotNull(drag)).forEach {
            drawRect(Color.Black, Offset(it.left * size.width,it.top * size.height), Size(it.width() * size.width,it.height() * size.height))
        }
    }
    if (preview == null) {
        TextButton(enabled = masks.isNotEmpty(), onClick = { masks = masks.dropLast(1) }) { Text("Undo last box") }
        Button(enabled = masks.isNotEmpty(), onClick = { preview = applyRedactions(source, masks) }) { Text("Preview redacted copy") }
    } else {
        TextButton(onClick = { preview = null }) { Text("Edit boxes") }
        Button(onClick = { preview?.let(save) }) { Text("Save private copy for sharing") }
    }
}
