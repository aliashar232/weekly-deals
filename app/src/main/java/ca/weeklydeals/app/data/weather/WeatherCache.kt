package ca.weeklydeals.app.data.weather

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * The last forecast and the cities the user saved, in the plain "display" preferences. Public
 * weather data plus city names only; Data Erase deletes the whole preferences file (13.2).
 */
class WeatherCache(private val prefs: SharedPreferences) {
    fun read(): WeatherForecast? {
        val encoded = prefs.getString(KEY_FORECAST, null) ?: return null
        return try {
            val o = JSONObject(encoded)
            val c = o.getJSONObject("current")
            WeatherForecast(
                place = placeOf(o.getJSONObject("place")),
                current = CurrentConditions(
                    c.getDouble("t"), c.getDouble("f"), c.getInt("h"), c.getDouble("w"), c.getInt("c"),
                ),
                hourly = o.getJSONArray("hourly").objects().map {
                    HourlyPoint(it.getString("time"), it.getDouble("t"), it.getInt("c"), it.getInt("p"))
                },
                daily = o.getJSONArray("daily").objects().map {
                    DailyPoint(it.getString("date"), it.getDouble("min"), it.getDouble("max"), it.getInt("c"), it.getInt("p"))
                },
                fetchedAtMillis = o.getLong("at"),
            )
        } catch (_: Exception) {
            null
        }
    }

    fun write(forecast: WeatherForecast) {
        val o = JSONObject()
            .put("place", jsonOf(forecast.place))
            .put(
                "current",
                JSONObject()
                    .put("t", forecast.current.temperatureC).put("f", forecast.current.feelsLikeC)
                    .put("h", forecast.current.humidityPct).put("w", forecast.current.windKmh)
                    .put("c", forecast.current.code),
            )
            .put(
                "hourly",
                JSONArray(
                    forecast.hourly.map {
                        JSONObject().put("time", it.time).put("t", it.temperatureC).put("c", it.code).put("p", it.precipitationPct)
                    },
                ),
            )
            .put(
                "daily",
                JSONArray(
                    forecast.daily.map {
                        JSONObject().put("date", it.date).put("min", it.minC).put("max", it.maxC)
                            .put("c", it.code).put("p", it.precipitationPct)
                    },
                ),
            )
            .put("at", forecast.fetchedAtMillis)
        prefs.edit().putString(KEY_FORECAST, o.toString()).apply()
    }

    fun savedPlaces(): List<WeatherPlace> {
        val encoded = prefs.getString(KEY_PLACES, null) ?: return emptyList()
        return try {
            JSONArray(encoded).objects().map(::placeOf)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Newest first, no duplicates, at most [MAX_SAVED]. */
    fun savePlace(place: WeatherPlace) {
        val updated = (listOf(place) + savedPlaces().filter { it.key != place.key }).take(MAX_SAVED)
        writePlaces(updated)
    }

    fun removePlace(place: WeatherPlace) = writePlaces(savedPlaces().filter { it.key != place.key })

    /** Removes the forecast and saved cities only; other keys in the file are left alone. */
    fun clear() {
        prefs.edit().remove(KEY_FORECAST).remove(KEY_PLACES).apply()
    }

    private fun writePlaces(places: List<WeatherPlace>) {
        prefs.edit().putString(KEY_PLACES, JSONArray(places.map(::jsonOf)).toString()).apply()
    }

    private fun jsonOf(p: WeatherPlace) =
        JSONObject().put("name", p.name).put("region", p.region).put("lat", p.latitude).put("lon", p.longitude)

    private fun placeOf(o: JSONObject) =
        WeatherPlace(o.getString("name"), o.getString("region"), o.getDouble("lat"), o.getDouble("lon"))

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    companion object {
        const val KEY_FORECAST = "wx_forecast"
        const val KEY_PLACES = "wx_places"
        const val MAX_SAVED = 8
    }
}
