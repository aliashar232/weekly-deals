package ca.weeklydeals.app.ui.cover.weather

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.weeklydeals.app.data.weather.DemoWeather
import ca.weeklydeals.app.data.weather.WeatherCodes
import ca.weeklydeals.app.data.weather.WeatherPlace
import ca.weeklydeals.app.data.weather.WeatherRepository
import ca.weeklydeals.app.data.weather.WeatherResult
import ca.weeklydeals.app.data.weather.WeatherSource
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun WeatherCoverScreen(
    query: String,
    submittedQuery: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClearSearch: () -> Unit,
    repository: WeatherRepository?,
    modifier: Modifier = Modifier,
    signedIn: Boolean = false,
    onOpenAccount: (() -> Unit)? = null,
    onSignOut: () -> Unit = {},
    onResetPin: (() -> Unit)? = null,
) {
    var result by remember {
        mutableStateOf(repository?.lastKnown() ?: WeatherResult(DemoWeather.forecast(0L), WeatherSource.DEMO))
    }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchResults by remember { mutableStateOf<List<WeatherPlace>>(emptyList()) }
    var savedPlaces by remember(repository) { mutableStateOf(repository?.savedPlaces().orEmpty()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (repository != null) {
            try {
                result = repository.forecast(result.forecast.place)
            } catch (_: Throwable) {
                // keep old data until it returns; ignore failures
            }
        }
    }

    LaunchedEffect(submittedQuery) {
        if (submittedQuery.isEmpty()) {
            isSearching = false; searchError = null; searchResults = emptyList(); return@LaunchedEffect
        }
        if (submittedQuery.contains('\u0000') || repository == null) {
            isSearching = false; searchError = "City not found"; searchResults = emptyList(); return@LaunchedEffect
        }
        if (submittedQuery.isBlank()) {
            isSearching = false; searchError = null; searchResults = emptyList(); return@LaunchedEffect
        }

        isSearching = true; searchError = null; searchResults = emptyList()
        try {
            val places = repository.lookup(submittedQuery)
            if (places.isEmpty()) {
                searchError = "City not found"
            } else if (places.size == 1) {
                result = repository.forecast(places.first())
            } else {
                searchResults = places.take(5)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            searchError = "City not found"
        } finally {
            isSearching = false
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search for a city") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("weatherSearchField"),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = onClearSearch) { Text("x", fontSize = 18.sp) } }
            } else null,
            shape = RoundedCornerShape(12.dp),
        )

        if (isSearching) {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            }
        }

        if (searchError != null) {
            Text(
                text = searchError!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("weatherCityNotFound").padding(vertical = 6.dp),
            )
        }

        if (searchResults.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column {
                    searchResults.forEach { place ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("weatherSearchResult")
                                .clickable {
                                    scope.launch {
                                        isSearching = true
                                        try {
                                            val res = repository?.forecast(place)
                                            if (res != null) { result = res; searchResults = emptyList() }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Throwable) {
                                            searchError = "City not found"
                                        } finally {
                                            isSearching = false
                                        }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(place.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().background(
                        Brush.verticalGradient(
                            listOf(Color(0xFFBAE6FD), Color(0xFFE0F2FE), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        )
                    ).padding(16.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(result.forecast.place.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            WeatherGlyph(WeatherCodes.kind(result.forecast.current.code), Modifier.size(56.dp))
                            Spacer(Modifier.width(16.dp))
                            Text("${result.forecast.current.temperatureC.roundToInt()}°", fontSize = 64.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(WeatherCodes.describe(result.forecast.current.code), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Text("Feels like ${result.forecast.current.feelsLikeC.roundToInt()}°", style = MaterialTheme.typography.bodyMedium)
                            Text("Humidity ${result.forecast.current.humidityPct}%", style = MaterialTheme.typography.bodyMedium)
                            Text("Wind ${result.forecast.current.windKmh.roundToInt()} km/h", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hourly", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    items(result.forecast.hourly.take(24)) { point ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(point.time, style = MaterialTheme.typography.bodySmall)
                            WeatherGlyph(WeatherCodes.kind(point.code), Modifier.size(24.dp))
                            Text("${point.temperatureC.roundToInt()}°", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            if (point.precipitationPct > 0) {
                                Text("${point.precipitationPct}%", style = MaterialTheme.typography.labelSmall, color = Color(0xFF0284C7))
                            } else {
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("7-day forecast", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        result.forecast.daily.take(7).forEachIndexed { index, day ->
                            val forecastLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                            val weekday = if (index == 0) "Today" else {
                                try {
                                    LocalDate.parse(day.date).dayOfWeek.getDisplayName(TextStyle.SHORT, forecastLocale)
                                } catch (_: Throwable) {
                                    day.date
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(weekday, Modifier.width(64.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                WeatherGlyph(WeatherCodes.kind(day.code), Modifier.size(24.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (day.precipitationPct > 0) "${day.precipitationPct}%" else "", Modifier.width(44.dp), style = MaterialTheme.typography.bodySmall, color = Color(0xFF0284C7))
                                Spacer(Modifier.weight(1f))
                                Text("${day.minC.roundToInt()}° / ${day.maxC.roundToInt()}°", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                            if (index < result.forecast.daily.take(7).lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                }
            }

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saved cities", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val isCurrentSaved = savedPlaces.any {
                    it.key == result.forecast.place.key || (it.name == result.forecast.place.name && it.region == result.forecast.place.region)
                }
                if (!isCurrentSaved) {
                    Button(
                        onClick = {
                            repository?.savePlace(result.forecast.place)
                            savedPlaces = repository?.savedPlaces().orEmpty()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("weatherSaveCity"),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text("Save this city")
                    }
                }
                if (savedPlaces.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        savedPlaces.forEach { place ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        scope.launch {
                                            try {
                                                val fresh = repository?.forecast(place)
                                                if (fresh != null) result = fresh
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Throwable) {
                                                // ignore
                                            }
                                        }
                                    }
                                    .padding(vertical = 4.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(place.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        repository?.removePlace(place)
                                        savedPlaces = repository?.savedPlaces().orEmpty()
                                    },
                                ) {
                                    Text("x", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            if (onOpenAccount != null) {
                // Neutral account wording, same rules as the deals cover settings: no email, no role.
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Sync your saved cities", style = MaterialTheme.typography.bodySmall)
                    if (signedIn) {
                        Text("Signed in", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                        if (onResetPin != null) {
                            TextButton(onClick = onResetPin, modifier = Modifier.testTag("weatherResetPin")) { Text("Reset Privacy PIN") }
                        }
                        TextButton(onClick = onSignOut, modifier = Modifier.testTag("weatherLogOut")) { Text("Log out") }
                    } else {
                        TextButton(onClick = onOpenAccount, modifier = Modifier.testTag("weatherAccount")) { Text("Login / Sign up") }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Data: Open-Meteo.com",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                when (result.source) {
                    WeatherSource.CACHED -> {
                        Text(
                            text = "Showing last update",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    WeatherSource.DEMO -> {
                        Text(
                            text = "Showing sample data",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    WeatherSource.LIVE -> {}
                }
            }
        }
    }
}

@Composable
fun WeatherGlyph(kind: String, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        when (kind) {
            "sun" -> {
                drawCircle(Color(0xFFF59E0B), radius = w * 0.35f, center = Offset(w * 0.5f, h * 0.5f))
            }
            "cloud" -> {
                drawCloud(w, h, Color(0xFF94A3B8))
            }
            "rain" -> {
                drawCloud(w, h * 0.85f, Color(0xFF94A3B8))
                val rainColor = Color(0xFF38BDF8)
                val strokeW = (w * 0.06f).coerceAtLeast(1.5f)
                drawLine(rainColor, Offset(w * 0.35f, h * 0.72f), Offset(w * 0.28f, h * 0.92f), strokeW, StrokeCap.Round)
                drawLine(rainColor, Offset(w * 0.52f, h * 0.72f), Offset(w * 0.45f, h * 0.92f), strokeW, StrokeCap.Round)
                drawLine(rainColor, Offset(w * 0.69f, h * 0.72f), Offset(w * 0.62f, h * 0.92f), strokeW, StrokeCap.Round)
            }
            "snow" -> {
                drawCloud(w, h * 0.85f, Color(0xFF94A3B8))
                val dotRadius = (w * 0.05f).coerceAtLeast(1.5f)
                drawCircle(Color(0xFF7DD3FC), radius = dotRadius, center = Offset(w * 0.35f, h * 0.80f))
                drawCircle(Color(0xFF7DD3FC), radius = dotRadius, center = Offset(w * 0.52f, h * 0.88f))
                drawCircle(Color(0xFF7DD3FC), radius = dotRadius, center = Offset(w * 0.69f, h * 0.80f))
            }
            "storm" -> {
                drawCloud(w, h * 0.85f, Color(0xFF64748B))
                val boltPath = Path().apply {
                    moveTo(w * 0.54f, h * 0.62f); lineTo(w * 0.44f, h * 0.76f)
                    lineTo(w * 0.52f, h * 0.76f); lineTo(w * 0.40f, h * 0.95f)
                }
                drawPath(boltPath, Color(0xFFFBBF24), style = Stroke((w * 0.08f).coerceAtLeast(2f), cap = StrokeCap.Round))
            }
            "fog" -> {
                val fogColor = Color(0xFF94A3B8)
                val strokeW = (w * 0.07f).coerceAtLeast(2f)
                drawLine(fogColor, Offset(w * 0.20f, h * 0.35f), Offset(w * 0.80f, h * 0.35f), strokeW, StrokeCap.Round)
                drawLine(fogColor, Offset(w * 0.12f, h * 0.52f), Offset(w * 0.88f, h * 0.52f), strokeW, StrokeCap.Round)
                drawLine(fogColor, Offset(w * 0.25f, h * 0.69f), Offset(w * 0.75f, h * 0.69f), strokeW, StrokeCap.Round)
            }
            else -> drawCloud(w, h, Color(0xFF94A3B8))
        }
    }
}

private fun DrawScope.drawCloud(w: Float, h: Float, color: Color) {
    drawCircle(color, radius = w * 0.22f, center = Offset(w * 0.34f, h * 0.54f))
    drawCircle(color, radius = w * 0.28f, center = Offset(w * 0.54f, h * 0.44f))
    drawCircle(color, radius = w * 0.20f, center = Offset(w * 0.72f, h * 0.56f))
}

@Preview(showBackground = true)
@Composable
fun WeatherCoverScreenPreview() {
    WeatherCoverScreen(
        query = "",
        submittedQuery = "",
        onQueryChange = {},
        onSearch = {},
        onClearSearch = {},
        repository = null,
    )
}
