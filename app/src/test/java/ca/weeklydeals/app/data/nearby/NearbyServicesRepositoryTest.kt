package ca.weeklydeals.app.data.nearby

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NearbyServicesRepositoryTest {

    private lateinit var db: DealsDatabase
    private var now = 1_000L
    private val here = SearchCenter(53.5461, -113.4938)

    private val nearHospital = place("osm:way/1", NearbyCategory.HOSPITAL, "Near Hospital", 53.5470, -113.4938)
    private val farHospital = place("osm:way/2", NearbyCategory.HOSPITAL, "Far Hospital", 53.6000, -113.4938)
    private val police = place("osm:node/3", NearbyCategory.POLICE, "Police", 53.5500, -113.4938)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun place(id: String, category: NearbyCategory, name: String?, lat: Double, lng: Double) =
        NearbyPlace(id, category, name, "1 Test Street", "780-555-0100", lat, lng)

    private class FakeSource(
        override val attribution: String,
        var answer: () -> List<NearbyPlace>,
    ) : NearbyPlacesSource {
        var calls = 0
        override suspend fun search(center: SearchCenter, radiusMeters: Int): List<NearbyPlace> {
            calls++
            return answer()
        }
    }

    private fun repository(vararg sources: NearbyPlacesSource, maxPerCategory: Int = 15) =
        NearbyServicesRepository(sources.toList(), db.nearbyPlaceDao, clock = { now }, maxPerCategory = maxPerCategory)

    @Test
    fun `a fresh search is sorted nearest first and cached`() = runTest {
        val source = FakeSource("OpenStreetMap") { listOf(farHospital, police, nearHospital) }
        val repo = repository(source)

        val outcome = repo.search(here) as NearbyOutcome.Fresh

        assertEquals(listOf(nearHospital, police, farHospital), outcome.search.places)
        assertEquals(1_000L, outcome.search.fetchedAt)
        assertEquals("OpenStreetMap", outcome.search.source)
        assertEquals(outcome.search, repo.cached())
    }

    @Test
    fun `each search replaces the cache, so only the last one is kept`() = runTest {
        val source = FakeSource("OpenStreetMap") { listOf(nearHospital, police) }
        val repo = repository(source)
        repo.search(here)

        now = 2_000L
        source.answer = { listOf(farHospital) }
        repo.search(here)

        val cached = repo.cached()!!
        assertEquals(listOf(farHospital), cached.places)
        assertEquals(2_000L, cached.fetchedAt)
        val rows = db.query("SELECT COUNT(*) FROM nearby_places", null).use { it.moveToFirst(); it.getInt(0) }
        assertEquals(1, rows)
    }

    @Test
    fun `Places goes first and Overpass is the fallback when it fails`() = runTest {
        val places = FakeSource("Google") { throw IOException("HTTP 403") }
        val overpass = FakeSource("OpenStreetMap") { listOf(police) }

        val outcome = repository(places, overpass).search(here) as NearbyOutcome.Fresh

        assertEquals(1, places.calls)
        assertEquals(1, overpass.calls)
        assertEquals("OpenStreetMap", outcome.search.source)
    }

    @Test
    fun `when Places answers Overpass is not asked`() = runTest {
        val places = FakeSource("Google") { listOf(nearHospital) }
        val overpass = FakeSource("OpenStreetMap") { listOf(police) }

        val outcome = repository(places, overpass).search(here) as NearbyOutcome.Fresh

        assertEquals("Google", outcome.search.source)
        assertEquals(0, overpass.calls)
    }

    @Test
    fun `offline returns the saved results with their time`() = runTest {
        val source = FakeSource("OpenStreetMap") { listOf(nearHospital, police) }
        val repo = repository(source)
        repo.search(here)

        now = 5_000L
        source.answer = { throw IOException("no connection") }
        val outcome = repo.search(here)

        assertEquals(NearbyOutcome.Saved(NearbySearch(listOf(nearHospital, police), 1_000L, "OpenStreetMap")), outcome)
    }

    @Test
    fun `offline with nothing saved fails`() = runTest {
        val outcome = repository(FakeSource("OpenStreetMap") { throw IOException("no connection") }).search(here)
        assertEquals(NearbyOutcome.Failed, outcome)
        assertNull(repository().cached())
    }

    @Test
    fun `tidy drops a hospital mapped twice and caps each category`() {
        val outline = place("osm:way/10", NearbyCategory.HOSPITAL, "Test General", 53.5470, -113.4938)
        val point = place("osm:node/11", NearbyCategory.HOSPITAL, "test general", 53.5471, -113.4939)
        val otherCampus = place("osm:node/12", NearbyCategory.HOSPITAL, "Test General", 53.6000, -113.4938)
        val unnamedA = place("osm:node/13", NearbyCategory.POLICE, null, 53.5462, -113.4938)
        val unnamedB = place("osm:node/14", NearbyCategory.POLICE, null, 53.5463, -113.4938)
        val repo = repository(maxPerCategory = 1)

        val tidy = repo.tidy(listOf(otherCampus, point, outline, outline, unnamedB, unnamedA), here)

        // Nearest of each kind; unnamed places are never merged, but the cap still applies.
        assertEquals(listOf(unnamedA, outline), tidy)
        val uncapped = repository().tidy(listOf(otherCampus, point, outline, unnamedB, unnamedA), here)
        assertEquals(listOf(unnamedA, unnamedB, outline, otherCampus), uncapped)
    }

    @Test
    fun `distance is about right for a kilometre north`() {
        val meters = distanceMeters(53.5461, -113.4938, 53.5551, -113.4938)
        assertTrue("was $meters", meters in 990.0..1010.0)
    }
}
