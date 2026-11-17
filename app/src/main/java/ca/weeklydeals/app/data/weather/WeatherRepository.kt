package ca.weeklydeals.app.data.weather

import kotlinx.coroutines.CancellationException

/**
 * Weather for the weather cover. Searching and loading never throw: a failed lookup reads as
 * "City not found" and a failed forecast falls back to the cache, then to bundled sample data.
 */
class WeatherRepository(
    private val api: WeatherApi,
    private val cache: WeatherCache,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun search(name: String): List<WeatherPlace> {
        if (name.isBlank()) return emptyList()
        return try {
            WeatherParser.parseGeocoding(api.searchJson(name.trim()))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * What the cover does with a submitted search. A rejected hidden-app code arrives as "\u0000"
     * (it never reaches the network) and, like blank text, is simply "City not found".
     */
    suspend fun lookup(submitted: String): List<WeatherPlace> =
        if (submitted.isBlank() || submitted.contains('\u0000')) emptyList() else search(submitted.trim())

    suspend fun forecast(place: WeatherPlace): WeatherResult {
        try {
            val live = WeatherParser.parseForecast(api.forecastJson(place), place, clock())
            if (live != null) {
                cache.write(live)
                return WeatherResult(live, WeatherSource.LIVE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to the cache.
        }
        return lastKnown()
    }

    /** The cached forecast, else bundled Edmonton sample data. No network. */
    fun lastKnown(): WeatherResult {
        cache.read()?.let { return WeatherResult(it, WeatherSource.CACHED) }
        return WeatherResult(DemoWeather.forecast(clock()), WeatherSource.DEMO)
    }

    fun savedPlaces(): List<WeatherPlace> = cache.savedPlaces()

    fun savePlace(place: WeatherPlace) = cache.savePlace(place)

    fun removePlace(place: WeatherPlace) = cache.removePlace(place)
}
