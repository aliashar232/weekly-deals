package ca.weeklydeals.app.ui.cover

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale

/** Original vector illustrations stand in for a future retailer's product photographs. */
@Composable
fun ProductArtwork(productId: String, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        scale(size.width / 100f, size.height / 100f, pivot = Offset.Zero) {
            when (productId) {
                "strawberries" -> {
                    drawOval(Color(0xFFE0E4DE), Offset(9f, 80f), Size(82f, 10f))
                    listOf(Offset(29f, 31f), Offset(60f, 27f), Offset(46f, 55f), Offset(18f, 58f), Offset(69f, 57f)).forEachIndexed { i, p ->
                        val berry = Path().apply {
                            moveTo(p.x, p.y + 7f)
                            cubicTo(p.x - 15f, p.y - 3f, p.x - 18f, p.y + 14f, p.x - 10f, p.y + 27f)
                            cubicTo(p.x - 3f, p.y + 42f, p.x + 4f, p.y + 42f, p.x + 11f, p.y + 27f)
                            cubicTo(p.x + 20f, p.y + 12f, p.x + 15f, p.y - 3f, p.x, p.y + 7f); close()
                        }
                        drawPath(berry, if (i % 2 == 0) Color(0xFFE33C37) else Color(0xFFCD282B))
                        val leaf = Path().apply {
                            moveTo(p.x, p.y + 8f); lineTo(p.x - 13f, p.y + 1f); lineTo(p.x - 3f, p.y + 1f)
                            lineTo(p.x, p.y - 8f); lineTo(p.x + 4f, p.y + 1f); lineTo(p.x + 14f, p.y)
                            lineTo(p.x + 8f, p.y + 10f); close()
                        }
                        drawPath(leaf, Color(0xFF3C8045))
                        listOf(Offset(-6f, 15f), Offset(4f, 18f), Offset(-2f, 27f)).forEach {
                            drawOval(Color(0xFFFFD98A), Offset(p.x + it.x, p.y + it.y), Size(2f, 3f))
                        }
                    }
                }
                "milk" -> {
                    drawOval(Color(0xFFDFE2E0), Offset(23f, 85f), Size(55f, 7f))
                    val jug = Path().apply {
                        moveTo(40f, 19f); lineTo(60f, 19f); lineTo(66f, 31f)
                        cubicTo(82f, 38f, 82f, 45f, 82f, 58f); lineTo(82f, 84f)
                        quadraticTo(80f, 90f, 74f, 90f); lineTo(27f, 90f)
                        quadraticTo(20f, 90f, 21f, 82f); lineTo(25f, 43f)
                        quadraticTo(26f, 32f, 37f, 29f); close()
                    }
                    drawPath(jug, Color(0xFFFFFEF9)); drawPath(jug, Color(0xFFDBDFDA), style = Stroke(1.5f))
                    drawRoundRect(Color(0xFF4270AF), Offset(39f, 12f), Size(22f, 9f), CornerRadius(2f))
                    drawRoundRect(Color(0xFFECF0EB), Offset(65f, 40f), Size(9f, 18f), CornerRadius(4f))
                    drawRoundRect(Color(0xFFE0EAE1), Offset(27f, 58f), Size(31f, 22f), CornerRadius(2f))
                    drawLine(Color(0xFF23664C), Offset(32f, 64f), Offset(53f, 64f), 3f)
                    drawLine(Color(0xFF93AE9C), Offset(32f, 71f), Offset(48f, 71f), 2f)
                }
                else -> {
                    drawOval(Color(0xFFDFE2DE), Offset(20f, 86f), Size(61f, 7f))
                    val bag = Path().apply {
                        moveTo(40f, 12f); lineTo(60f, 12f); lineTo(56f, 27f)
                        cubicTo(78f, 29f, 81f, 56f, 79f, 86f); lineTo(21f, 86f)
                        cubicTo(18f, 53f, 23f, 31f, 43f, 27f); close()
                    }
                    drawPath(bag, Color(0xFFDDAC72)); drawPath(bag, Color(0xFFAB7643), style = Stroke(1f))
                    drawRoundRect(Color(0xFFAA442A), Offset(38f, 21f), Size(24f, 5f), CornerRadius(1f))
                    drawRoundRect(Color(0xFFFFF5DB), Offset(29f, 46f), Size(43f, 34f), CornerRadius(4f))
                    drawLine(Color(0xFF8F6540), Offset(36f, 56f), Offset(65f, 56f), 3f)
                    drawLine(Color(0xFF8F6540), Offset(39f, 63f), Offset(62f, 63f), 3f)
                    drawLine(Color(0xFFBB9368), Offset(37f, 71f), Offset(64f, 71f), 2f)
                    listOf(30f, 45f, 59f, 71f).forEach { drawCircle(Color(0xFFB1804E), 1.5f, Offset(it, 37f)) }
                }
            }
        }
    }
}
