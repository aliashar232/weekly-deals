package ca.weeklydeals.app.data.weather

/** Bundled sample forecast shown when there is neither a connection nor a cached forecast. */
object DemoWeather {
    val EDMONTON = WeatherPlace("Edmonton", "Alberta, Canada", 53.5461, -113.4938)

    private val hourlyTemps = listOf(-4, -4, -5, -5, -6, -6, -7, -7, -8, -8, -8, -7, -6, -5, -4, -3, -3, -2, -2, -3, -3, -4, -4, -5)
    private val hourlyCodes = listOf(3, 3, 3, 2, 2, 1, 1, 0, 0, 0, 1, 2, 2, 3, 3, 3, 71, 71, 3, 3, 2, 2, 1, 1)
    private val days = listOf("2026-11-17", "2026-11-18", "2026-11-19", "2026-11-20", "2026-11-21", "2026-11-22", "2026-11-23")
    private val mins = listOf(-9, -8, -10, -12, -7, -5, -6)
    private val maxs = listOf(-3, -1, -4, -6, -2, 0, -1)
    private val dayCodes = listOf(3, 71, 2, 0, 73, 3, 1)
    private val dayPrecip = listOf(20, 60, 10, 0, 75, 30, 10)

    fun forecast(nowMillis: Long): WeatherForecast = WeatherForecast(
        place = EDMONTON,
        current = CurrentConditions(temperatureC = -4.0, feelsLikeC = -9.0, humidityPct = 74, windKmh = 12.0, code = 3),
        hourly = hourlyTemps.indices.map { i ->
            HourlyPoint(
                time = "%02d:00".format((14 + i) % 24),
                temperatureC = hourlyTemps[i].toDouble(),
                code = hourlyCodes[i],
                precipitationPct = if (hourlyCodes[i] == 71) 50 else 0,
            )
        },
        daily = days.indices.map { i ->
            DailyPoint(days[i], mins[i].toDouble(), maxs[i].toDouble(), dayCodes[i], dayPrecip[i])
        },
        fetchedAtMillis = nowMillis,
    )
}
