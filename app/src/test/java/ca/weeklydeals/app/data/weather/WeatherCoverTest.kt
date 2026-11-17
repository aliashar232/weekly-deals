package ca.weeklydeals.app.data.weather

import android.content.Context
import android.content.SharedPreferences
import ca.weeklydeals.app.data.local.LocalDataEraser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private class FakeApi(
    var search: String = GEOCODING,
    var forecast: String = FORECAST,
    var fail: Boolean = false,
) : WeatherApi {
    var calls = 0
    override suspend fun searchJson(name: String): String {
        calls++
        if (fail) throw java.io.IOException("offline")
        return search
    }

    override suspend fun forecastJson(place: WeatherPlace): String {
        calls++
        if (fail) throw java.io.IOException("offline")
        return forecast
    }
}

private const val GEOCODING = """{"results":[
 {"name":"Edmonton","latitude":53.55014,"longitude":-113.46871,"country":"Canada","admin1":"Alberta"},
 {"name":"Bad","country":"Nowhere"}]}"""

private const val FORECAST = """{"current":{"time":"2026-11-17T14:00","temperature_2m":-3.1,"apparent_temperature":-8.0,
 "relative_humidity_2m":71,"wind_speed_10m":14.2,"weather_code":3},
 "hourly":{"time":["2026-11-17T14:00","2026-11-17T15:00","2026-11-17T16:00"],"temperature_2m":[-3.1,-3.5,null],
 "weather_code":[3,3,71],"precipitation_probability":[0,10,40]},
 "daily":{"time":["2026-11-17","2026-11-18"],"weather_code":[3,71],"temperature_2m_max":[-2.0,0.5],
 "temperature_2m_min":[-9.0,-7.5],"precipitation_probability_max":[20,60]}}"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeatherCoverTest {
    private lateinit var prefs: SharedPreferences
    private val place = WeatherPlace("Edmonton", "Alberta, Canada", 53.55014, -113.46871)

    @Before fun setUp() {
        prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences(CoverVariantStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    private fun repo(api: WeatherApi) = WeatherRepository(api, WeatherCache(prefs)) { 1_000L }

    // Cover variant persistence

    @Test fun `variant defaults to deals`() {
        assertEquals(CoverVariant.DEALS, CoverVariantStore(prefs).get())
    }

    @Test fun `weather choice persists across store instances and clears back to deals`() {
        CoverVariantStore(prefs).set(CoverVariant.WEATHER)
        assertEquals(CoverVariant.WEATHER, CoverVariantStore(prefs).get())
        CoverVariantStore(prefs).clear()
        assertEquals(CoverVariant.DEALS, CoverVariantStore(prefs).get())
    }

    @Test fun `a corrupt stored variant falls back to deals`() {
        prefs.edit().putString(CoverVariantStore.KEY, "SOMETHING_ELSE").commit()
        assertEquals(CoverVariant.DEALS, CoverVariantStore(prefs).get())
    }

    // Parsing

    @Test fun `geocoding results are parsed and incomplete entries skipped`() {
        val places = WeatherParser.parseGeocoding(GEOCODING)
        assertEquals(1, places.size)
        assertEquals("Edmonton", places[0].name)
        assertEquals("Alberta, Canada", places[0].region)
        assertEquals(53.55014, places[0].latitude, 0.00001)
    }

    @Test fun `geocoding without results or with garbage is empty`() {
        assertTrue(WeatherParser.parseGeocoding("""{"generationtime_ms":0.4}""").isEmpty())
        assertTrue(WeatherParser.parseGeocoding("not json").isEmpty())
    }

    @Test fun `forecast is parsed with hours trimmed to the clock and nulls read as zero`() {
        val f = WeatherParser.parseForecast(FORECAST, place, 5L)!!
        assertEquals(-3.1, f.current.temperatureC, 0.001)
        assertEquals(71, f.current.humidityPct)
        assertEquals(3, f.hourly.size)
        assertEquals("14:00", f.hourly[0].time)
        assertEquals(0.0, f.hourly[2].temperatureC, 0.001)
        assertEquals(2, f.daily.size)
        assertEquals(-7.5, f.daily[1].minC, 0.001)
        assertEquals(5L, f.fetchedAtMillis)
    }

    @Test fun `malformed or currentless forecast is null`() {
        assertNull(WeatherParser.parseForecast("{", place, 0))
        assertNull(WeatherParser.parseForecast("""{"hourly":{}}""", place, 0))
    }

    // Cache

    @Test fun `forecast round trips through the cache and a corrupt cache reads as null`() {
        val cache = WeatherCache(prefs)
        assertNull(cache.read())
        val f = WeatherParser.parseForecast(FORECAST, place, 9L)!!
        cache.write(f)
        assertEquals(f, cache.read())
        prefs.edit().putString(WeatherCache.KEY_FORECAST, "{broken").commit()
        assertNull(cache.read())
    }

    @Test fun `saved places are deduplicated newest first and capped`() {
        val cache = WeatherCache(prefs)
        repeat(10) { cache.savePlace(WeatherPlace("City$it", "", it.toDouble(), 1.0)) }
        cache.savePlace(WeatherPlace("City5", "", 5.0, 1.0))
        val saved = cache.savedPlaces()
        assertEquals(WeatherCache.MAX_SAVED, saved.size)
        assertEquals("City5", saved[0].name)
        assertEquals(1, saved.count { it.name == "City5" })
        cache.removePlace(saved[0])
        assertFalse(cache.savedPlaces().any { it.name == "City5" })
    }

    // Repository

    @Test fun `live forecast is cached and reported live`() = runBlocking {
        val result = repo(FakeApi()).forecast(place)
        assertEquals(WeatherSource.LIVE, result.source)
        assertNotNull(WeatherCache(prefs).read())
    }

    @Test fun `offline shows the cache, and bundled Edmonton data when there is none`() = runBlocking {
        val offline = repo(FakeApi(fail = true))
        val demo = offline.forecast(place)
        assertEquals(WeatherSource.DEMO, demo.source)
        assertEquals("Edmonton", demo.forecast.place.name)
        assertEquals(24, demo.forecast.hourly.size)
        assertEquals(7, demo.forecast.daily.size)
        repo(FakeApi()).forecast(place)
        assertEquals(WeatherSource.CACHED, offline.forecast(place).source)
    }

    @Test fun `unparseable live data falls back like an outage`() = runBlocking {
        assertEquals(WeatherSource.DEMO, repo(FakeApi(forecast = "{}")).forecast(place).source)
    }

    @Test fun `a rejected hidden code shows as city not found without touching the network`() = runBlocking {
        val api = FakeApi()
        val repository = repo(api)
        assertTrue(repository.lookup("\u0000").isEmpty())
        assertTrue(repository.lookup("   ").isEmpty())
        assertEquals(0, api.calls)
    }

    @Test fun `city search finds a city and a failing search is simply not found`() = runBlocking {
        assertEquals("Edmonton", repo(FakeApi()).lookup("Edmonton").single().name)
        assertTrue(repo(FakeApi(fail = true)).lookup("Edmonton").isEmpty())
        assertTrue(repo(FakeApi(search = """{}""")).lookup("Zzzzzz").isEmpty())
    }

    // Data Erase

    @Test fun `data erase preferences include the cover file and deleting it clears the cache and variant`() {
        assertTrue(CoverVariantStore.PREFS_NAME in LocalDataEraser.PREFERENCES)
        CoverVariantStore(prefs).set(CoverVariant.WEATHER)
        WeatherCache(prefs).write(WeatherParser.parseForecast(FORECAST, place, 1L)!!)
        WeatherCache(prefs).savePlace(place)
        val context = RuntimeEnvironment.getApplication()
        LocalDataEraser.PREFERENCES.forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
            context.deleteSharedPreferences(name)
        }
        val fresh = context.getSharedPreferences(CoverVariantStore.PREFS_NAME, Context.MODE_PRIVATE)
        assertEquals(CoverVariant.DEALS, CoverVariantStore(fresh).get())
        assertNull(WeatherCache(fresh).read())
        assertTrue(WeatherCache(fresh).savedPlaces().isEmpty())
    }
}
