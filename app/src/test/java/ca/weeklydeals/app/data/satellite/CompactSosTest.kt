package ca.weeklydeals.app.data.satellite

import ca.weeklydeals.app.data.location.LocationReading
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric for the real org.json.
@RunWith(RobolectricTestRunner::class)
class CompactSosTest {

    private val id = "0f8fad5b-d9cb-469f-a165-70867728950e"

    @Test
    fun `from a reading keeps the id, rounds to five decimals and drops accuracy and time`() {
        val sos = CompactSos.from(id, LocationReading(53.546123456, -113.493849999, 12.0, 1_000L))

        assertEquals(CompactSos(id, 53.54612, -113.49385, "SOS - I need help."), sos)
        assertEquals(
            mapOf("clientAlertId" to id, "lat" to 53.54612, "lng" to -113.49385, "msg" to "SOS - I need help."),
            sos.toCallableData(),
        )
    }

    // 47.3: the survivor's message

    @Test
    fun `a chosen message is carried as is`() {
        val sos = CompactSos.from(id, null, "Please check on me. Don't call my phone.")

        assertEquals("Please check on me. Don't call my phone.", sos.toCallableData()["msg"])
    }

    @Test
    fun `every English preset is a valid message`() {
        listOf(
            CompactSos.DEFAULT_MESSAGE,
            "I can't talk. Please call 911 for me.",
            "I'm not safe. Please come to my location.",
            "Please check on me. Don't call my phone.",
        ).forEach { assertTrue(it, CompactSos.isValidMessage(it)) }
    }

    @Test
    fun `normalising drops accents, straightens apostrophes and tidies spaces`() {
        assertEquals("No puedo hablar. Llama al 911 por mi.", CompactSos.normaliseMessage("  No puedo   hablar.\nLlama al 911 por mí. "))
        assertEquals("Ven pronto, Senora", CompactSos.normaliseMessage("Ven pronto, Señora"))
        assertEquals("Don't call", CompactSos.normaliseMessage("Don’t call"))
        assertTrue(CompactSos.isValidMessage(CompactSos.normaliseMessage("Por favor, comprueba cómo estoy.")))
    }

    @Test
    fun `normalising cannot rescue quotes, emoji or an empty message`() {
        listOf("say \"hi\"", "help 🙏", "   ").forEach {
            assertFalse(it, CompactSos.isValidMessage(CompactSos.normaliseMessage(it)))
        }
    }

    @Test
    fun `without a reading or message those fields are left out`() {
        val data = CompactSos.from(id, null, message = null).toCallableData()

        assertEquals(mapOf("clientAlertId" to id), data)
    }

    @Test
    fun `the default compact SOS is tiny`() {
        val sos = CompactSos.from(id, LocationReading(-89.123456, -179.123456, 5.0, 1L))

        assertTrue(sos.wireBytes < 120)
    }

    @Test
    fun `the largest allowed payload still fits the wire budget`() {
        val sos = CompactSos("x".repeat(64), -89.12345, -179.12345, "W".repeat(CompactSos.MAX_MESSAGE_CHARS))

        assertTrue("${sos.wireBytes} bytes", sos.wireBytes <= CompactSos.MAX_WIRE_BYTES)
    }

    @Test
    fun `the message is a short plain-text code`() {
        listOf("", "S".repeat(101), "SOS\nhelp", "<b>SOS</b>", "say \"hi\"", "SOS é").forEach { message ->
            assertThrows(IllegalArgumentException::class.java) { CompactSos(id, message = message) }
        }
        assertEquals("Help, at home: (back door)!", CompactSos(id, message = "Help, at home: (back door)!").message)
    }

    @Test
    fun `an invalid id or half a position is refused`() {
        assertThrows(IllegalArgumentException::class.java) { CompactSos("short") }
        assertThrows(IllegalArgumentException::class.java) { CompactSos("bad/alert-id") }
        assertThrows(IllegalArgumentException::class.java) { CompactSos(id, latitude = 1.0) }
        assertThrows(IllegalArgumentException::class.java) { CompactSos(id, 91.0, 0.0) }
    }

    @Test
    fun `a last known position also carries the second it was taken, a fresh one does not`() {
        val reading = LocationReading(53.5, -113.5, 12.0, 1_800_000_000_999L)

        val lastKnown = CompactSos.from(id, reading, lastKnown = true)
        assertEquals(1_800_000_000L, lastKnown.recordedAtSeconds)
        assertEquals(1_800_000_000L, lastKnown.toCallableData()["at"])
        assertEquals(lastKnown, CompactSos.fromJson(lastKnown.toJson()))

        assertNull(CompactSos.from(id, reading).recordedAtSeconds)
        assertFalse("at" in CompactSos.from(id, reading).toCallableData())
        assertNull(CompactSos.from(id, null, lastKnown = true).recordedAtSeconds)
        assertThrows(IllegalArgumentException::class.java) { CompactSos(id, recordedAtSeconds = 1L) }
    }

    @Test
    fun `json round trip, and unreadable json is a JSONException`() {
        val sos = CompactSos(id, 53.5, -113.5, "SOS")
        assertEquals(sos, CompactSos.fromJson(sos.toJson()))
        val bare = CompactSos(id, message = null)
        assertEquals(bare, CompactSos.fromJson(bare.toJson()))
        assertNull(CompactSos.fromJson(bare.toJson()).latitude)
        assertFalse(JSONObject(bare.toJson()).has("msg"))

        assertThrows(JSONException::class.java) { CompactSos.fromJson("""{"clientAlertId":"short"}""") }
        assertThrows(JSONException::class.java) { CompactSos.fromJson("""{"lat":1}""") }
    }
}
