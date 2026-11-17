package ca.weeklydeals.app.data.weather

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Turns Open-Meteo JSON into the models. Malformed input yields an empty list or null, never a crash. */
object WeatherParser {
    fun parseGeocoding(json: String): List<WeatherPlace> = try {
        val results = JSONObject(json).optJSONArray("results") ?: JSONArray()
        buildList {
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (name.isEmpty() || !item.has("latitude") || !item.has("longitude")) continue
                val region = listOf(item.optString("admin1"), item.optString("country"))
                    .map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
                add(WeatherPlace(name, region, item.getDouble("latitude"), item.getDouble("longitude")))
            }
        }
    } catch (_: JSONException) {
        emptyList()
    }

    fun parseForecast(json: String, place: WeatherPlace, nowMillis: Long): WeatherForecast? = try {
        val root = JSONObject(json)
        val cur = root.getJSONObject("current")
        val current = CurrentConditions(
            temperatureC = cur.getDouble("temperature_2m"),
            feelsLikeC = cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m")),
            humidityPct = cur.optInt("relative_humidity_2m", 0),
            windKmh = cur.optDouble("wind_speed_10m", 0.0),
            code = cur.optInt("weather_code", 0),
        )
        val hourly = mutableListOf<HourlyPoint>()
        root.optJSONObject("hourly")?.let { h ->
            val times = h.optJSONArray("time") ?: JSONArray()
            for (i in 0 until minOf(24, times.length())) {
                hourly += HourlyPoint(
                    time = times.optString(i).substringAfter('T'),
                    temperatureC = number(h.optJSONArray("temperature_2m"), i),
                    code = number(h.optJSONArray("weather_code"), i).toInt(),
                    precipitationPct = number(h.optJSONArray("precipitation_probability"), i).toInt(),
                )
            }
        }
        val daily = mutableListOf<DailyPoint>()
        root.optJSONObject("daily")?.let { d ->
            val days = d.optJSONArray("time") ?: JSONArray()
            for (i in 0 until minOf(7, days.length())) {
                daily += DailyPoint(
                    date = days.optString(i),
                    minC = number(d.optJSONArray("temperature_2m_min"), i),
                    maxC = number(d.optJSONArray("temperature_2m_max"), i),
                    code = number(d.optJSONArray("weather_code"), i).toInt(),
                    precipitationPct = number(d.optJSONArray("precipitation_probability_max"), i).toInt(),
                )
            }
        }
        WeatherForecast(place, current, hourly, daily, nowMillis)
    } catch (_: JSONException) {
        null
    }

    /** A JSON null or a missing entry reads as 0. */
    private fun number(array: JSONArray?, index: Int): Double =
        if (array == null || array.isNull(index)) 0.0 else array.optDouble(index, 0.0)
}
