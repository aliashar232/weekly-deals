package ca.weeklydeals.app.hardening

import ca.weeklydeals.app.ui.documents.InMemoryMediaDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InMemoryMediaDataSourceTest {
    private val data = byteArrayOf(1, 2, 3, 4, 5)

    @Test fun reportsSize() = assertEquals(5L, InMemoryMediaDataSource(data.copyOf()).size)

    @Test fun readsARangeFromAPosition() {
        val out = ByteArray(8)
        assertEquals(3, InMemoryMediaDataSource(data.copyOf()).readAt(2, out, 1, 3))
        assertArrayEquals(byteArrayOf(0, 3, 4, 5, 0, 0, 0, 0), out)
    }

    @Test fun readNearTheEndIsShortened() {
        val out = ByteArray(10)
        assertEquals(2, InMemoryMediaDataSource(data.copyOf()).readAt(3, out, 0, 10))
    }

    @Test fun readPastTheEndOrBeforeStartReturnsMinusOne() {
        val source = InMemoryMediaDataSource(data.copyOf())
        val out = ByteArray(4)
        assertEquals(-1, source.readAt(5, out, 0, 4))
        assertEquals(-1, source.readAt(-1, out, 0, 4))
    }

    @Test fun readNeverWritesOutsideTheBuffer() {
        val out = ByteArray(2)
        assertEquals(2, InMemoryMediaDataSource(data.copyOf()).readAt(0, out, 0, 10))
        assertEquals(-1, InMemoryMediaDataSource(data.copyOf()).readAt(0, out, 3, 1))
    }

    @Test fun closeWipesTheBytesAndStopsReads() {
        val copy = data.copyOf()
        val source = InMemoryMediaDataSource(copy)
        source.close()
        assertArrayEquals(ByteArray(5), copy)
        assertEquals(-1, source.readAt(0, ByteArray(2), 0, 2))
        assertEquals(-1L, source.size)
    }
}
