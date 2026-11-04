package ca.weeklydeals.app.data.nearby

import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The optional Google Places (New) source; no key is needed because nothing is sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlacesNearbySourceTest {

    private val answer = """
        {
          "places": [
            {
              "id": "ChIJ-test-hospital",
              "types": ["hospital", "health", "point_of_interest", "establishment"],
              "primaryType": "hospital",
              "nationalPhoneNumber": "(780) 555-0100",
              "formattedAddress": "10240 Kingsway NW, Edmonton, AB T5H 3V9, Canada",
              "location": { "latitude": 53.5603318, "longitude": -113.4963279 },
              "displayName": { "text": "Royal Alexandra Hospital", "languageCode": "en" }
            },
            {
              "id": "ChIJ-test-police",
              "types": ["police", "point_of_interest", "establishment"],
              "formattedAddress": "9620 103A Ave NW, Edmonton, AB T5H 0H7, Canada",
              "location": { "latitude": 53.5444821, "longitude": -113.4886412 },
              "displayName": { "text": "Edmonton Police Service Downtown Division", "languageCode": "en" }
            },
            {
              "id": "ChIJ-test-pharmacy",
              "types": ["pharmacy", "store"],
              "location": { "latitude": 53.5, "longitude": -113.5 },
              "displayName": { "text": "Not a service we show" }
            },
            {
              "id": "ChIJ-no-location",
              "types": ["hospital"],
              "displayName": { "text": "Somewhere" }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `request asks for both types in one call, nearest first, from a rounded point`() {
        val body = JSONObject(PlacesRequest.body(SearchCenter(53.546123, -113.493845), 8000))

        val types = body.getJSONArray("includedTypes")
        assertEquals(listOf("hospital", "police"), (0 until types.length()).map { types.getString(it) })
        assertEquals(20, body.getInt("maxResultCount"))
        assertEquals("DISTANCE", body.getString("rankPreference"))
        val circle = body.getJSONObject("locationRestriction").getJSONObject("circle")
        assertEquals(53.546, circle.getJSONObject("center").getDouble("latitude"), 1e-9)
        assertEquals(-113.494, circle.getJSONObject("center").getDouble("longitude"), 1e-9)
        assertEquals(8000.0, circle.getDouble("radius"), 1e-9)
    }

    @Test
    fun `headers carry the key and a field mask limited to what the screen shows`() {
        val headers = PlacesRequest.headers("test-key")
        assertEquals("test-key", headers["X-Goog-Api-Key"])
        val mask = headers.getValue("X-Goog-FieldMask").split(',')
        assertEquals(
            listOf(
                "places.id", "places.displayName", "places.formattedAddress", "places.location",
                "places.nationalPhoneNumber", "places.primaryType", "places.types",
            ),
            mask,
        )
        assertTrue(headers.getValue("Content-Type").startsWith("application/json"))
    }

    @Test
    fun `android headers name the app and its signing certificate for a restricted key`() {
        val headers = PlacesRequest.androidHeaders("ca.weeklydeals.app", byteArrayOf(0x0A, 0xBC.toByte(), 0x01))
        assertEquals("ca.weeklydeals.app", headers["X-Android-Package"])
        assertEquals("0ABC01", headers["X-Android-Cert"])
        assertFalse(PlacesRequest.androidHeaders("ca.weeklydeals.app", null).containsKey("X-Android-Cert"))
    }

    @Test
    fun `parser maps types to categories and skips the rest`() {
        val places = PlacesParser.parse(answer)

        assertEquals(listOf("places:ChIJ-test-hospital", "places:ChIJ-test-police"), places.map { it.id })
        val hospital = places[0]
        assertEquals(NearbyCategory.HOSPITAL, hospital.category)
        assertEquals("Royal Alexandra Hospital", hospital.name)
        assertEquals("10240 Kingsway NW, Edmonton, AB T5H 3V9, Canada", hospital.address)
        assertEquals("(780) 555-0100", hospital.phone)
        assertEquals(53.5603318, hospital.latitude, 1e-9)
        val police = places[1]
        assertEquals(NearbyCategory.POLICE, police.category)
        assertNull(police.phone)
    }

    @Test
    fun `no matches is an empty object`() {
        assertEquals(emptyList<NearbyPlace>(), PlacesParser.parse("{}"))
    }

    @Test(expected = IOException::class)
    fun `an error page is an IOException`() {
        PlacesParser.parse("<html>quota exceeded</html>")
    }

    @Test
    fun `source posts to Nearby Search with the key and app headers`() = runTest {
        var url: String? = null
        var headers: Map<String, String> = emptyMap()
        val source = PlacesNearbySource(
            apiKey = "test-key",
            transport = { u, _, h ->
                url = u
                headers = h
                answer
            },
            androidHeaders = mapOf("X-Android-Package" to "ca.weeklydeals.app"),
            io = StandardTestDispatcher(testScheduler),
        )

        val places = source.search(SearchCenter(53.5, -113.5), 8000)

        assertEquals("https://places.googleapis.com/v1/places:searchNearby", url)
        assertEquals("test-key", headers["X-Goog-Api-Key"])
        assertEquals("ca.weeklydeals.app", headers["X-Android-Package"])
        assertEquals(2, places.size)
    }

    @Test
    fun `module uses Places only when a key is configured, always with Overpass after it`() {
        val transport = HttpTransport { _, _, _ -> "{}" }
        assertEquals(listOf("OpenStreetMap"), NearbyModule.sources("", transport).map { it.attribution })
        assertEquals(listOf("OpenStreetMap"), NearbyModule.sources("   ", transport).map { it.attribution })
        assertEquals(listOf("Google", "OpenStreetMap"), NearbyModule.sources("key", transport).map { it.attribution })
    }
}
