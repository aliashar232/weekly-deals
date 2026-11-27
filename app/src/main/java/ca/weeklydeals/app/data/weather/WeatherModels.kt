package ca.weeklydeals.app.data.weather

/** Which public-looking cover the app shows while locked. Stored in plain preferences so it is readable while locked.
 * COMPANION (story #103) = no disguise after the survivor says "I'm safe now"; the PIN still guards the space. */
enum class CoverVariant { DEALS, WEATHER, COMPANION }

data class WeatherPlace(
    val name: String,
    /** Province/state and country, e.g. "Alberta, Canada". May be empty. */
    val region: String,
    val latitude: Double,
    val longitude: Double,
) {
    val label: String get() = if (region.isBlank()) name else "$name, $region"
    val key: String get() = "%.3f,%.3f".format(java.util.Locale.US, latitude, longitude)
}

data class CurrentConditions(
    val temperatureC: Double,
    val feelsLikeC: Double,
    val humidityPct: Int,
    val windKmh: Double,
    /** WMO weather code, see [WeatherCodes]. */
    val code: Int,
)

data class HourlyPoint(
    /** Local time "HH:mm" as returned by the API (timezone=auto). */
    val time: String,
    val temperatureC: Double,
    val code: Int,
    val precipitationPct: Int,
)

data class DailyPoint(
    /** ISO date, e.g. "2026-11-17". */
    val date: String,
    val minC: Double,
    val maxC: Double,
    val code: Int,
    val precipitationPct: Int,
)

data class WeatherForecast(
    val place: WeatherPlace,
    val current: CurrentConditions,
    /** Next 24 hours. */
    val hourly: List<HourlyPoint>,
    /** Up to 7 days, first is today. */
    val daily: List<DailyPoint>,
    val fetchedAtMillis: Long,
)

/** Where a forecast shown on screen came from. */
enum class WeatherSource { LIVE, CACHED, DEMO }

data class WeatherResult(val forecast: WeatherForecast, val source: WeatherSource)

/** Maps WMO weather codes to ordinary plain-language descriptions. */
object WeatherCodes {
    fun describe(code: Int): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        71 -> "Light snow"
        73 -> "Snow"
        75 -> "Heavy snow"
        77 -> "Snow grains"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Cloudy"
    }

    /** A short emoji-free glyph keyword the UI can map to a symbol: sun, cloud, rain, snow, storm, fog. */
    fun kind(code: Int): String = when (code) {
        0, 1 -> "sun"
        2, 3 -> "cloud"
        45, 48 -> "fog"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "rain"
        71, 73, 75, 77, 85, 86 -> "snow"
        95, 96, 99 -> "storm"
        else -> "cloud"
    }
}
