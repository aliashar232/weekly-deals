package ca.weeklydeals.app.data.nearby

import java.io.IOException
import java.net.URLDecoder
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric for Android's org.json; the sample is a trimmed real-shaped Overpass answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OverpassNearbySourceTest {

    private val sample: String = javaClass.classLoader!!
        .getResourceAsStream("nearby/overpass-edmonton.json")!!.bufferedReader().use { it.readText() }

    @Test
    fun `query asks for hospitals and police around a rounded point, with centres for buildings`() {
        val query = OverpassQuery.build(SearchCenter(53.546123, -113.493845), 8000)
        assertEquals(
            "[out:json][timeout:25];(" +
                "nwr[\"amenity\"=\"hospital\"](around:8000,53.546,-113.494);" +
                "nwr[\"amenity\"=\"police\"](around:8000,53.546,-113.494);" +
                ");out center 60;",
            query,
        )
        // The exact fix never leaves the phone.
        assertFalse(query.contains("53.546123"))
        assertFalse(query.contains("113.493845"))
    }

    @Test
    fun `coarse rounding ignores the device locale`() {
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.FRANCE)
            assertEquals("-113.494", OverpassQuery.coarse(-113.493845))
        } finally {
            java.util.Locale.setDefault(previous)
        }
    }

    @Test
    fun `form body url-encodes the query as data`() {
        val query = OverpassQuery.build(SearchCenter(53.5, -113.5), 5000)
        val body = OverpassQuery.formBody(query)
        assertTrue(body.startsWith("data="))
        assertFalse(body.contains("\""))
        assertEquals(query, URLDecoder.decode(body.removePrefix("data="), "UTF-8"))
    }

    @Test
    fun `parser reads nodes, ways and relations with their details`() {
        val places = OverpassParser.parse(sample).associateBy { it.id }

        val police = places.getValue("osm:node/1530118210")
        assertEquals(NearbyCategory.POLICE, police.category)
        assertEquals("Downtown Division Police Station", police.name)
        assertEquals("9620 103A Avenue NW, Edmonton", police.address)
        // Only the first of several numbers.
        assertEquals("+1 780-555-0142", police.phone)
        assertEquals(53.5444821, police.latitude, 1e-9)
        assertEquals(-113.4886412, police.longitude, 1e-9)

        val royalAlex = places.getValue("osm:way/23849571")
        assertEquals(NearbyCategory.HOSPITAL, royalAlex.category)
        assertEquals("Royal Alexandra Hospital", royalAlex.name)
        assertEquals("10240 Kingsway NW, Edmonton", royalAlex.address)
        assertEquals("+1 780-555-0100", royalAlex.phone)
        assertEquals(53.5603318, royalAlex.latitude, 1e-9)

        val university = places.getValue("osm:relation/9184320")
        assertEquals("8440 112 Street NW, Edmonton, AB T6G 2B7", university.address)
        assertNull(university.phone)
    }

    @Test
    fun `parser keeps unnamed places but skips other amenities and elements without a position`() {
        val places = OverpassParser.parse(sample)
        val ids = places.map { it.id }.toSet()

        assertEquals(
            setOf("osm:node/1530118210", "osm:way/23849571", "osm:node/4411002233", "osm:relation/9184320", "osm:node/7700112233"),
            ids,
        )
        val unnamed = places.single { it.id == "osm:node/7700112233" }
        assertNull(unnamed.name)
        assertNull(unnamed.address)
        assertNull(unnamed.phone)
    }

    @Test
    fun `an empty answer is no places, not an error`() {
        assertEquals(emptyList<NearbyPlace>(), OverpassParser.parse("""{"version":0.6,"elements":[]}"""))
    }

    @Test
    fun `an error page is reported as an IOException`() {
        listOf("<html><body>rate_limited</body></html>", "{}", "").forEach { body ->
            try {
                OverpassParser.parse(body)
                fail("expected IOException for $body")
            } catch (expected: IOException) {
            }
        }
    }

    @Test
    fun `source posts the form to Overpass and parses the answer`() = runTest {
        var url: String? = null
        var sent: String? = null
        var headers: Map<String, String> = emptyMap()
        val source = OverpassNearbySource(
            transport = { u, body, h ->
                url = u
                sent = body
                headers = h
                sample
            },
            io = StandardTestDispatcher(testScheduler),
        )

        val places = source.search(SearchCenter(53.546, -113.494), 8000)

        assertEquals(OverpassNearbySource.DEFAULT_ENDPOINT, url)
        assertTrue(sent!!.startsWith("data="))
        assertEquals("application/x-www-form-urlencoded; charset=UTF-8", headers["Content-Type"])
        assertEquals(5, places.size)
        assertEquals("OpenStreetMap", source.attribution)
    }
}
