package ca.weeklydeals.app.ui.nearby

import android.content.Intent
import android.net.Uri
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.nearby.NearbyCategory
import ca.weeklydeals.app.data.nearby.NearbyPlace
import ca.weeklydeals.app.ui.text.UiText
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NearbyLinksTest {

    private val place = NearbyPlace(
        id = "osm:way/1",
        category = NearbyCategory.HOSPITAL,
        name = "Test (General) Hospital",
        address = "1 Test St",
        phone = "+1 780-555-0100",
        latitude = 53.5603318,
        longitude = -113.4963279,
    )

    @Test
    fun `call opens the dialer with the number and never places the call`() {
        val intent = NearbyLinks.call(place)!!
        assertEquals(Intent.ACTION_DIAL, intent.action)
        assertEquals("tel", intent.data!!.scheme)
        assertEquals("+17805550100", intent.data!!.schemeSpecificPart)
    }

    @Test
    fun `call is unavailable without a usable number`() {
        assertNull(NearbyLinks.call(place.copy(phone = null)))
        assertNull(NearbyLinks.call(place.copy(phone = "ask at the desk")))
    }

    @Test
    fun `directions try Google Maps navigation, then a geo link any maps app can open`() {
        val (navigation, geo) = NearbyLinks.directions(place)

        assertEquals(Intent.ACTION_VIEW, navigation.action)
        assertEquals("google.navigation:q=53.560332,-113.496328", navigation.data.toString())
        assertEquals(NearbyLinks.GOOGLE_MAPS_PACKAGE, navigation.`package`)

        assertEquals(Intent.ACTION_VIEW, geo.action)
        assertNull(geo.`package`)
        val uri: Uri = geo.data!!
        assertEquals("geo", uri.scheme)
        assertTrue(uri.toString().startsWith("geo:53.560332,-113.496328?q="))
        // The label keeps the name but loses the brackets that end a geo label.
        assertEquals("53.560332,-113.496328?q=53.560332,-113.496328(Test  General  Hospital)", uri.schemeSpecificPart)
    }

    @Test
    fun `an unnamed place gets a plain geo point`() {
        val geo = NearbyLinks.directions(place.copy(name = null))[1]
        assertEquals("53.560332,-113.496328?q=53.560332,-113.496328", geo.data!!.schemeSpecificPart)
    }

    @Test
    fun `coordinates in links ignore the device locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("google.navigation:q=53.560332,-113.496328", NearbyLinks.directions(place)[0].data.toString())
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `distances read in metres under a kilometre, then kilometres`() {
        assertEquals(UiText.Resource(R.string.nearby_distance_meters, listOf(850)), formatDistance(847.0, Locale.US))
        assertEquals(UiText.Resource(R.string.nearby_distance_km, listOf("2.4")), formatDistance(2_412.0, Locale.US))
    }

    @Test
    fun `saved time shows only the time today and the date otherwise`() {
        val zone = ZoneId.of("America/Edmonton")
        val saved = LocalDateTime.of(2026, 11, 3, 15, 42).atZone(zone).toInstant().toEpochMilli()
        val sameDay = LocalDateTime.of(2026, 11, 3, 18, 0).atZone(zone).toInstant().toEpochMilli()
        val nextDay = LocalDateTime.of(2026, 11, 4, 9, 0).atZone(zone).toInstant().toEpochMilli()

        val today = formatSavedAt(saved, sameDay, zone, Locale.US) as UiText.Resource
        assertEquals(R.string.nearby_saved_from, today.id)
        assertEquals("3:42 PM", (today.args.single() as String).replace(' ', ' '))

        val earlier = formatSavedAt(saved, nextDay, zone, Locale.US) as UiText.Resource
        assertTrue((earlier.args.single() as String).startsWith("Nov 3, 2026"))
    }
}
