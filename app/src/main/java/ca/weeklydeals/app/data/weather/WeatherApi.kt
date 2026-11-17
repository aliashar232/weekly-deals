package ca.weeklydeals.app.data.weather

/** Network access to Open-Meteo (no key needed). Implementations throw on any failure. */
interface WeatherApi {
    /** Raw JSON from https://geocoding-api.open-meteo.com/v1/search */
    suspend fun searchJson(name: String): String

    /** Raw JSON from https://api.open-meteo.com/v1/forecast for the place. */
    suspend fun forecastJson(place: WeatherPlace): String
}
