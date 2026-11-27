package ca.weeklydeals.app.ui.nearby

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.nearby.NearbyCategory
import ca.weeklydeals.app.data.nearby.NearbyPlace
import ca.weeklydeals.app.data.nearby.SearchCenter
import ca.weeklydeals.app.data.nearby.distanceFrom
import ca.weeklydeals.app.ui.location.LOCATION_RATIONALE_TEXT
import ca.weeklydeals.app.ui.location.LOCATION_RATIONALE_TITLE
import ca.weeklydeals.app.ui.location.LocationPermissionStatus
import ca.weeklydeals.app.ui.text.UiText
import ca.weeklydeals.app.ui.theme.DealsBorder
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsHospital
import ca.weeklydeals.app.ui.theme.DealsMuted
import ca.weeklydeals.app.ui.theme.DealsPanel
import ca.weeklydeals.app.ui.theme.DealsPolice
import ca.weeklydeals.app.ui.theme.DealsSafePlace
import ca.weeklydeals.app.ui.theme.DealsSoftGreen
import ca.weeklydeals.app.ui.theme.DealsText
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

private val MinTouchTarget = 48.dp
private const val MAP_HEIGHT_DP = 220

/** Callbacks for [NearbyServicesScreen]; the route binds them to the ViewModel. */
data class NearbyServicesActions(
    val onToggleHospitals: () -> Unit = {},
    val onTogglePolice: () -> Unit = {},
    val onToggleSafePlaces: () -> Unit = {},
    val onSearchAgain: () -> Unit = {},
    val onAllowLocation: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onRationaleAccept: () -> Unit = {},
    val onRationaleDismiss: () -> Unit = {},
    val onSelect: (String?) -> Unit = {},
    /** Opens the first intent an app on the phone can handle (Call, Get directions). */
    val onOpen: (List<Intent>) -> Unit = {},
)

/**
 * Stateless Nearby services screen (backlog 48.2–48.4): filters, the map, and the same places
 * as a list with Call and Get directions. The list is the accessible view and still works when
 * the map can't draw (no Maps key or no Play services).
 */
@Composable
fun NearbyServicesScreen(
    state: NearbyServicesUiState,
    actions: NearbyServicesActions,
    modifier: Modifier = Modifier,
    mapContent: NearbyMapContent = { model, onSelect, mapModifier -> NearbyMap(model, onSelect, mapModifier) },
    now: Long = System.currentTimeMillis(),
) {
    val visible = state.visiblePlaces
    val listState = rememberLazyListState()
    // A marker tap brings its card into view (the header rows come first).
    LaunchedEffect(state.selectedId) {
        val index = visible.indexOfFirst { it.id == state.selectedId }
        if (index >= 0) listState.animateScrollToItem(index + LIST_HEADER_ITEMS)
    }
    Column(modifier.fillMaxSize().testTag("nearbyServicesScreen")) {
        FilterRow(state, actions, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        mapContent(
            NearbyMapModel(state.center, state.centerIsLastKnown, visible, state.selectedId),
            { id -> actions.onSelect(id) },
            Modifier.fillMaxWidth().height(MAP_HEIGHT_DP.dp).testTag("nearbyMap"),
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("nearbyList"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "status") { StatusBlock(state, actions, now) }
            item(key = "heading") {
                Text(
                    stringResource(R.string.nearby_list_heading),
                    style = MaterialTheme.typography.titleMedium,
                    color = DealsText,
                    modifier = Modifier.semantics { heading() },
                )
            }
            if (visible.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(
                            if (state.places.isNotEmpty()) R.string.nearby_filtered_empty else R.string.nearby_nothing_yet,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DealsMuted,
                        modifier = Modifier.testTag("nearbyEmpty"),
                    )
                }
            }
            items(visible, key = { it.id }) { place ->
                PlaceCard(
                    place = place,
                    center = state.center,
                    selected = place.id == state.selectedId,
                    onSelect = { actions.onSelect(place.id) },
                    onOpen = actions.onOpen,
                )
            }
            item(key = "footer") { Footer(state.source) }
        }
    }

    if (state.showRationale) {
        AlertDialog(
            onDismissRequest = actions.onRationaleDismiss,
            title = { Text(LOCATION_RATIONALE_TITLE.asString()) },
            text = { Text(LOCATION_RATIONALE_TEXT.asString()) },
            confirmButton = {
                TextButton(
                    onClick = actions.onRationaleAccept,
                    modifier = Modifier.heightIn(min = MinTouchTarget).testTag("nearbyRationaleContinue"),
                ) { Text(stringResource(R.string.hidden_continue_2e02), color = DealsGreen) }
            },
            dismissButton = {
                TextButton(
                    onClick = actions.onRationaleDismiss,
                    modifier = Modifier.heightIn(min = MinTouchTarget).testTag("nearbyRationaleDismiss"),
                ) { Text(stringResource(R.string.hidden_not_now_e457), color = DealsMuted) }
            },
            modifier = Modifier.testTag("nearbyRationaleDialog"),
        )
    }
}

/** Rows in the list before the first place: status and heading. */
private const val LIST_HEADER_ITEMS = 2

@Composable
private fun FilterRow(state: NearbyServicesUiState, actions: NearbyServicesActions, modifier: Modifier) {
    val filtersLabel = stringResource(R.string.nearby_filters_description)
    Row(
        modifier.fillMaxWidth().semantics { contentDescription = filtersLabel },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryChip(R.string.nearby_filter_hospitals, DealsHospital, state.showHospitals, actions.onToggleHospitals, "nearbyFilterHospitals")
        CategoryChip(R.string.nearby_filter_police, DealsPolice, state.showPolice, actions.onTogglePolice, "nearbyFilterPolice")
        CategoryChip(R.string.night_extras_nearby_filter_safe_places, DealsSafePlace, state.showSafePlaces, actions.onToggleSafePlaces, "nearbyFilterSafePlaces")
        Spacer(Modifier.weight(1f))
        TextButton(
            onClick = actions.onSearchAgain,
            enabled = state.available && !state.loading,
            modifier = Modifier.heightIn(min = MinTouchTarget).testTag("nearbySearchAgain"),
        ) { Text(stringResource(R.string.nearby_search_again), color = if (state.available && !state.loading) DealsGreen else DealsMuted) }
    }
}

@Composable
private fun CategoryChip(label: Int, dot: Color, selected: Boolean, onClick: () -> Unit, tag: String) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = { CategoryDot(dot) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = DealsSoftGreen,
            selectedLabelColor = DealsText,
            labelColor = DealsMuted,
        ),
        modifier = Modifier.heightIn(min = MinTouchTarget).testTag(tag),
    )
}

@Composable
private fun CategoryDot(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(12.dp)) { drawCircle(color) }
}

@Composable
private fun StatusBlock(state: NearbyServicesUiState, actions: NearbyServicesActions, now: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.nearby_emergency_note),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = DealsText,
        )
        if (state.loading) {
            val loading = stringResource(R.string.nearby_loading)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("nearbyLoading")) {
                CircularProgressIndicator(color = DealsGreen, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(loading, style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
            }
        }
        state.savedAt?.let { savedAt ->
            Text(
                formatSavedAt(savedAt, now).asString(),
                style = MaterialTheme.typography.labelLarge,
                color = DealsText,
                modifier = Modifier.testTag("nearbySavedNote"),
            )
        }
        state.message?.let { message ->
            Text(
                message.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = DealsText,
                modifier = Modifier.testTag("nearbyMessage").semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (state.available && !state.permissionGranted && !state.showRationale) {
            LocationOffCard(state.permission, actions)
        }
    }
}

@Composable
private fun LocationOffCard(permission: LocationPermissionStatus, actions: NearbyServicesActions) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DealsPanel,
        border = BorderStroke(1.dp, DealsBorder),
        modifier = Modifier.fillMaxWidth().testTag("nearbyLocationOff"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.nearby_location_off_title), style = MaterialTheme.typography.titleMedium, color = DealsText)
            Text(stringResource(R.string.nearby_location_off_text), style = MaterialTheme.typography.bodyMedium, color = DealsMuted)
            if (permission == LocationPermissionStatus.PERMANENTLY_DENIED) {
                OutlinedButton(
                    onClick = actions.onOpenSettings,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget).testTag("nearbyOpenSettings"),
                ) { Text(stringResource(R.string.hidden_open_settings_fd71), color = DealsGreen) }
            } else {
                Button(
                    onClick = actions.onAllowLocation,
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget).testTag("nearbyAllowLocation"),
                ) { Text(stringResource(R.string.nearby_allow_location)) }
            }
        }
    }
}

@Composable
private fun PlaceCard(
    place: NearbyPlace,
    center: SearchCenter?,
    selected: Boolean,
    onSelect: () -> Unit,
    onOpen: (List<Intent>) -> Unit,
) {
    val title = place.name ?: stringResource(
        when (place.category) {
            NearbyCategory.HOSPITAL -> R.string.nearby_unnamed_hospital
            NearbyCategory.POLICE -> R.string.nearby_unnamed_police
            NearbyCategory.SAFE_PLACE -> R.string.night_extras_nearby_unnamed_safe_place
        },
    )
    val call = NearbyLinks.call(place)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) DealsSoftGreen else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) DealsGreen else DealsBorder),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
            .testTag("nearbyPlace-${place.id}"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Tapping the details shows the place on the map; the buttons below act on it.
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinTouchTarget)
                    .clickable(role = Role.Button, onClick = onSelect),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryDot(
                        when (place.category) {
                            NearbyCategory.HOSPITAL -> DealsHospital
                            NearbyCategory.POLICE -> DealsPolice
                            NearbyCategory.SAFE_PLACE -> DealsSafePlace
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            when (place.category) {
                                NearbyCategory.HOSPITAL -> R.string.nearby_hospital
                                NearbyCategory.POLICE -> R.string.nearby_police
                                NearbyCategory.SAFE_PLACE -> R.string.night_extras_nearby_safe_place
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = DealsMuted,
                    )
                    center?.let {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "· " + formatDistance(place.distanceFrom(it)).asString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = DealsMuted,
                        )
                    }
                }
                Text(title, style = MaterialTheme.typography.titleMedium, color = DealsText)
                Text(
                    place.address ?: stringResource(R.string.nearby_no_address),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (place.address != null) DealsText else DealsMuted,
                )
                Text(
                    place.phone ?: stringResource(R.string.nearby_no_phone),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (place.phone != null) DealsText else DealsMuted,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val callLabel = stringResource(R.string.nearby_call_description, title)
                OutlinedButton(
                    onClick = { call?.let { onOpen(listOf(it)) } },
                    enabled = call != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = MinTouchTarget)
                        .semantics { contentDescription = callLabel }
                        .testTag("nearbyCall-${place.id}"),
                ) { Text(stringResource(R.string.nearby_call), color = if (call != null) DealsGreen else DealsMuted) }
                val directionsLabel = stringResource(R.string.nearby_directions_description, title)
                Button(
                    onClick = { onOpen(NearbyLinks.directions(place)) },
                    colors = ButtonDefaults.buttonColors(containerColor = DealsGreen),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = MinTouchTarget)
                        .semantics { contentDescription = directionsLabel }
                        .testTag("nearbyDirections-${place.id}"),
                ) { Text(stringResource(R.string.nearby_directions)) }
            }
        }
    }
}

@Composable
private fun Footer(source: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
        Text(stringResource(R.string.nearby_leaves_app), style = MaterialTheme.typography.bodySmall, color = DealsMuted)
        source?.let {
            Text(
                if (it == "OpenStreetMap") stringResource(R.string.nearby_source_osm) else stringResource(R.string.nearby_source_other, it),
                style = MaterialTheme.typography.bodySmall,
                color = DealsMuted,
                modifier = Modifier.testTag("nearbySource"),
            )
        }
    }
}

/** "850 m away" under a kilometre, otherwise "2.4 km away". */
fun formatDistance(meters: Double, locale: Locale = Locale.getDefault()): UiText =
    if (meters < 1_000) {
        UiText.Resource(R.string.nearby_distance_meters, listOf((meters / 10).roundToInt() * 10))
    } else {
        UiText.Resource(R.string.nearby_distance_km, listOf(String.format(locale, "%.1f", meters / 1_000)))
    }

/** "Saved results from 3:42 PM" for today, otherwise with the date. */
fun formatSavedAt(
    savedAt: Long,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): UiText {
    val at = Instant.ofEpochMilli(savedAt).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val formatter = if (at.toLocalDate() == today) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    }
    return UiText.Resource(R.string.nearby_saved_from, listOf(formatter.withLocale(locale).format(at)))
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun NearbyServicesScreenPreview() {
    WeeklyDealsTheme {
        NearbyServicesScreen(
            state = NearbyServicesUiState(
                permission = LocationPermissionStatus.PRECISE,
                center = SearchCenter(53.5461, -113.4938),
                places = listOf(
                    NearbyPlace("osm:way/1", NearbyCategory.HOSPITAL, "Test General Hospital", "1 Test Street, Edmonton", "780-555-0100", 53.55, -113.50),
                    NearbyPlace("osm:node/2", NearbyCategory.POLICE, null, null, null, 53.54, -113.48),
                ),
                source = "OpenStreetMap",
                savedAt = 0L,
            ),
            actions = NearbyServicesActions(),
            mapContent = { _, _, m -> Surface(m, color = DealsSoftGreen) {} },
            now = 0L,
        )
    }
}
