package ca.weeklydeals.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class DealsSymbol {
    Search, Arrow, Exit, Home, Deals, Heart, Cart, Settings, All, Produce, Dairy, Bakery, Holiday, Baby, Electronics,
    Mic, Stop,
}

/** Small, code-native icons keep the prototype independent of an external icon pack. */
@Composable
fun DealsIcon(symbol: DealsSymbol, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val outline = Stroke(1.8f, cap = StrokeCap.Round)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(tint, Offset(x1, y1), Offset(x2, y2), 1.8f, StrokeCap.Round)
            when (symbol) {
                DealsSymbol.Search -> {
                    drawCircle(tint, 6.3f, Offset(10f, 10f), style = outline)
                    line(15f, 15f, 21f, 21f)
                }
                DealsSymbol.Arrow -> { line(5f, 12f, 19f, 12f); line(13f, 6f, 19f, 12f); line(13f, 18f, 19f, 12f) }
                DealsSymbol.Mic -> {
                    drawRoundRect(tint, Offset(9f, 3f), Size(6f, 11f), CornerRadius(3f), style = outline)
                    drawArc(tint, 0f, 180f, false, Offset(5f, 4f), Size(14f, 14f), style = outline)
                    line(12f, 18f, 12f, 21f); line(9f, 21f, 15f, 21f)
                }
                DealsSymbol.Stop -> drawRoundRect(tint, Offset(6f, 6f), Size(12f, 12f), CornerRadius(2f))
                DealsSymbol.Exit -> {
                    drawRoundRect(tint, Offset(12f, 3f), Size(9f, 18f), CornerRadius(2f), style = outline)
                    line(12f, 3f, 12f, 8f); line(12f, 16f, 12f, 21f)
                    line(3f, 12f, 16f, 12f); line(11f, 7f, 16f, 12f); line(11f, 17f, 16f, 12f)
                }
                DealsSymbol.Home -> {
                    val path = Path().apply {
                        moveTo(3f, 10f); lineTo(12f, 3f); lineTo(21f, 10f)
                        lineTo(19f, 10f); lineTo(19f, 21f); lineTo(14f, 21f)
                        lineTo(14f, 14f); lineTo(10f, 14f); lineTo(10f, 21f)
                        lineTo(5f, 21f); lineTo(5f, 10f); close()
                    }
                    drawPath(path, tint)
                }
                DealsSymbol.Deals -> {
                    val path = Path().apply {
                        moveTo(3f, 12f); lineTo(12f, 3f); lineTo(21f, 3f)
                        lineTo(21f, 12f); lineTo(12f, 21f); close()
                    }
                    drawPath(path, tint, style = outline)
                    drawCircle(tint, 1.5f, Offset(17f, 7f))
                }
                DealsSymbol.Heart -> {
                    val path = Path().apply {
                        moveTo(12f, 21f); cubicTo(9f, 18f, 3f, 13f, 3f, 8f)
                        cubicTo(3f, 2f, 10f, 2f, 12f, 7f)
                        cubicTo(14f, 2f, 21f, 2f, 21f, 8f)
                        cubicTo(21f, 13f, 15f, 18f, 12f, 21f); close()
                    }
                    drawPath(path, tint, style = outline)
                }
                DealsSymbol.Settings -> {
                    val path = Path().apply {
                        repeat(32) { point ->
                            val angle = point * PI / 16 - PI / 32
                            val radius = if (point % 4 < 2) 10f else 8f
                            val x = 12f + radius * cos(angle).toFloat()
                            val y = 12f + radius * sin(angle).toFloat()
                            if (point == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                    drawPath(path, tint, style = outline)
                    drawCircle(tint, 3.5f, Offset(12f, 12f), style = outline)
                }
                DealsSymbol.All -> {
                    listOf(3f, 14f).forEach { x ->
                        listOf(3f, 14f).forEach { y ->
                            drawRoundRect(
                                tint, Offset(x, y), Size(7f, 7f), CornerRadius(1.5f),
                                style = outline,
                            )
                        }
                    }
                }
                DealsSymbol.Produce -> {
                    drawRoundRect(tint, Offset(5f, 7f), Size(14f, 15f), CornerRadius(6f), style = outline)
                    line(12f, 7f, 12f, 2f); line(12f, 5f, 17f, 3f)
                }
                DealsSymbol.Dairy -> {
                    drawRoundRect(tint, Offset(7f, 7f), Size(10f, 15f), CornerRadius(2f), style = outline)
                    drawRoundRect(tint, Offset(9f, 2f), Size(6f, 5f), CornerRadius(1f), style = outline)
                    line(8f, 13f, 16f, 13f)
                }
                DealsSymbol.Bakery -> {
                    drawRoundRect(tint, Offset(3f, 7f), Size(18f, 14f), CornerRadius(4f), style = outline)
                    line(7f, 4f, 9f, 9f); line(12f, 4f, 14f, 9f); line(17f, 4f, 19f, 9f)
                }
                DealsSymbol.Cart -> {
                    line(2f, 4f, 5f, 4f)
                    val basket = Path().apply {
                        moveTo(5f, 4f); lineTo(7.5f, 15f); lineTo(18.5f, 15f); lineTo(21f, 7f); lineTo(6f, 7f)
                    }
                    drawPath(basket, tint, style = outline)
                    drawCircle(tint, 1.6f, Offset(9f, 19.5f))
                    drawCircle(tint, 1.6f, Offset(17f, 19.5f))
                }
                // Category icons for the Amazon.ca catalogue (backlog #53).
                DealsSymbol.Holiday -> {
                    drawCircle(tint, 7f, Offset(12f, 14f), style = outline)
                    drawRoundRect(tint, Offset(9.5f, 4f), Size(5f, 3f), CornerRadius(1f), style = outline)
                    line(5.5f, 12f, 18.5f, 12f)
                }
                DealsSymbol.Baby -> {
                    drawRoundRect(tint, Offset(7f, 9f), Size(10f, 13f), CornerRadius(3f), style = outline)
                    drawRoundRect(tint, Offset(8.5f, 6f), Size(7f, 3f), CornerRadius(1f), style = outline)
                    line(10f, 6f, 12f, 2.5f); line(12f, 2.5f, 14f, 6f)
                    line(7f, 14f, 10f, 14f); line(7f, 18f, 10f, 18f)
                }
                DealsSymbol.Electronics -> {
                    drawArc(tint, 180f, 180f, false, Offset(4f, 4f), Size(16f, 16f), style = outline)
                    drawRoundRect(tint, Offset(3f, 12f), Size(4.5f, 8f), CornerRadius(1.5f))
                    drawRoundRect(tint, Offset(16.5f, 12f), Size(4.5f, 8f), CornerRadius(1.5f))
                }
            }
        }
    }
}
