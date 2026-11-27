package ca.weeklydeals.app.ui.nearby

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.nearby.NearbyCategory
import ca.weeklydeals.app.data.nearby.NearbyPlace
import ca.weeklydeals.app.data.nearby.SearchCenter
import ca.weeklydeals.app.ui.theme.DealsGreen
import ca.weeklydeals.app.ui.theme.DealsIsDark
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState

/** What the map shows; a slot so UI tests can swap it out (Google Maps needs Play services and a key). */
data class NearbyMapModel(
    val center: SearchCenter?,
    val centerIsLastKnown: Boolean,
    val places: List<NearbyPlace>,
    val selectedId: String?,
)

typealias NearbyMapContent = @Composable (model: NearbyMapModel, onSelect: (String) -> Unit, modifier: Modifier) -> Unit

/**
 * Google Map centred on the survivor with a red marker per hospital and an azure one per police
 * station (48.2 / 48.3). Renders blank without a Maps key, which is why the screen always lists
 * the same places below it. The phone's own position is a circle drawn by the app rather than
 * the map's my-location layer, so the map never asks for location by itself.
 */
@Composable
fun NearbyMap(model: NearbyMapModel, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.nearby_map_description, model.places.size)
    val hereTitle = stringResource(if (model.centerIsLastKnown) R.string.nearby_last_location_here else R.string.nearby_you_are_here)
    // With no fix yet (location off), saved results still show where they are.
    val focus = model.center ?: model.places.firstOrNull()?.let { SearchCenter(it.latitude, it.longitude) }
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(focus?.toLatLng() ?: DEFAULT_CENTER, if (focus == null) CITY_ZOOM else NEARBY_ZOOM)
    }
    var loaded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val dark = DealsIsDark
    val properties = remember(dark) {
        MapProperties(mapStyleOptions = if (dark) MapStyleOptions.loadRawResourceStyle(context, R.raw.map_dark) else null)
    }
    val green = DealsGreen
    LaunchedEffect(loaded, focus) {
        val center = focus ?: return@LaunchedEffect
        if (!loaded) return@LaunchedEffect
        // Throws if the map has no size yet; the next change tries again.
        try {
            camera.animate(CameraUpdateFactory.newLatLngZoom(center.toLatLng(), NEARBY_ZOOM))
        } catch (_: IllegalStateException) {
        }
    }
    LaunchedEffect(loaded, model.selectedId) {
        val selected = model.places.firstOrNull { it.id == model.selectedId } ?: return@LaunchedEffect
        if (!loaded) return@LaunchedEffect
        try {
            camera.animate(CameraUpdateFactory.newLatLng(LatLng(selected.latitude, selected.longitude)))
        } catch (_: IllegalStateException) {
        }
    }
    Box(modifier.semantics { contentDescription = description }) {
        GoogleMap(
            modifier = Modifier.matchParentSize(),
            cameraPositionState = camera,
            properties = properties,
            uiSettings = MapUiSettings(mapToolbarEnabled = false, myLocationButtonEnabled = false),
            onMapLoaded = { loaded = true },
        ) {
            model.center?.let { center ->
                Circle(
                    center = center.toLatLng(),
                    radius = HERE_RADIUS_METERS,
                    fillColor = green.copy(alpha = 0.35f),
                    strokeColor = green,
                    strokeWidth = 4f,
                )
                key("here") {
                    val hereState = rememberMarkerState(key = "here", position = center.toLatLng())
                    LaunchedEffect(center) { hereState.position = center.toLatLng() }
                    Marker(
                        state = hereState,
                        title = hereTitle,
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN),
                    )
                }
            }
            model.places.forEach { place ->
                key(place.id) {
                    val position = LatLng(place.latitude, place.longitude)
                    val markerState = rememberMarkerState(key = place.id, position = position)
                    LaunchedEffect(position) { markerState.position = position }
                    Marker(
                        state = markerState,
                        title = place.name ?: categoryLabel(place.category),
                        snippet = place.address,
                        icon = BitmapDescriptorFactory.defaultMarker(
                            when (place.category) {
                                NearbyCategory.HOSPITAL -> BitmapDescriptorFactory.HUE_RED
                                NearbyCategory.POLICE -> BitmapDescriptorFactory.HUE_AZURE
                                NearbyCategory.SAFE_PLACE -> BitmapDescriptorFactory.HUE_GREEN
                            },
                        ),
                        onClick = {
                            onSelect(place.id)
                            // Keep the default: show the name and centre on the marker.
                            false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun categoryLabel(category: NearbyCategory): String = stringResource(
    when (category) {
        NearbyCategory.HOSPITAL -> R.string.nearby_unnamed_hospital
        NearbyCategory.POLICE -> R.string.nearby_unnamed_police
        NearbyCategory.SAFE_PLACE -> R.string.night_extras_nearby_unnamed_safe_place
    },
)

private fun SearchCenter.toLatLng() = LatLng(latitude, longitude)

/** Downtown Edmonton: the map's resting place before a location or any results are known. */
private val DEFAULT_CENTER = LatLng(53.5461, -113.4938)
private const val CITY_ZOOM = 10f
private const val NEARBY_ZOOM = 13f
private const val HERE_RADIUS_METERS = 60.0
