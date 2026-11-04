package ca.weeklydeals.app.data.satellite

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkSnapshotTest {

    private val cellular = NetworkLink(cellular = true, internet = true)
    private val wifi = NetworkLink(cellular = false, internet = true)

    private fun snapshot(vararg links: NetworkLink, radio: Boolean = true, registered: Boolean = false) =
        NetworkSnapshot(hasCellularRadio = radio, registeredToOperator = registered, links = links.toList())

    @Test
    fun `cellular data means no satellite`() {
        assertFalse(snapshot(cellular, registered = true).needsSatellite)
        assertFalse(snapshot(cellular, wifi).needsSatellite)
    }

    @Test
    fun `no network at all needs the satellite channel and has no internet path`() {
        val none = snapshot()
        assertTrue(none.needsSatellite)
        assertFalse(none.hasAnyInternet)
    }

    @Test
    fun `wifi without cell service, as in the airplane-mode demo, uses the satellite channel over wifi`() {
        val demo = snapshot(wifi, registered = false)
        assertTrue(demo.needsSatellite)
        assertTrue(demo.hasAnyInternet)
    }

    @Test
    fun `carrier service behind an active wifi counts as a cell network`() {
        assertFalse(snapshot(wifi, registered = true).needsSatellite)
    }

    @Test
    fun `a cellular network without internet is not enough`() {
        assertTrue(snapshot(NetworkLink(cellular = true, internet = false), registered = true).needsSatellite)
    }

    @Test
    fun `a device without a cellular radio never uses the satellite channel`() {
        assertFalse(snapshot(radio = false).needsSatellite)
        assertFalse(snapshot(wifi, radio = false).needsSatellite)
    }
}
