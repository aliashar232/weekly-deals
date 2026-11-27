package ca.weeklydeals.app.ui.documents

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoRedactionTest {
    @Test fun `redaction masks only the selected pixels and leaves the source unchanged`() {
        val source = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            setPixel(3, 3, Color.RED)
        }

        val output = applyRedactions(source, listOf(RectF(0.25f, 0.25f, 0.75f, 0.75f)))

        assertNotSame(source, output)
        assertEquals(4, output.width)
        assertEquals(4, output.height)
        for (y in 0 until 4) for (x in 0 until 4) {
            val expected = if (x in 1..2 && y in 1..2) Color.BLACK else source.getPixel(x, y)
            assertEquals("Pixel ($x, $y)", expected, output.getPixel(x, y))
        }
        assertEquals(Color.RED, source.getPixel(3, 3))
        assertEquals(Color.WHITE, source.getPixel(1, 1))
    }

    @Test fun `fractional boxes expand outwards and out of bounds boxes are clipped`() {
        val source = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

        val output = applyRedactions(source, listOf(
            RectF(0.11f, 0.11f, 0.21f, 0.21f),
            RectF(-0.5f, -0.5f, 0.05f, 0.05f),
        ))

        assertEquals(Color.BLACK, output.getPixel(0, 0))
        assertEquals(Color.BLACK, output.getPixel(1, 1))
        assertEquals(Color.BLACK, output.getPixel(2, 2))
        assertEquals(Color.WHITE, output.getPixel(0, 1))
        assertEquals(Color.WHITE, output.getPixel(3, 3))
    }

    @Test fun `at least one redaction box is required`() {
        val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        assertThrows(IllegalArgumentException::class.java) { applyRedactions(source, emptyList()) }
    }
}
