package ca.weeklydeals.app.ui.admin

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
import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.theme.DealsIsDark
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState

/** One marker on an admin map. */
data class MapPin(val id: String, val title: String, val latitude: Double, val longitude: Double)

/** Draws the map; a slot so UI tests can swap it out (Google Maps needs Play services and a key). */
typealias AdminMapContent = @Composable (pins: List<MapPin>, modifier: Modifier) -> Unit

/**
 * Google Map with a marker per pin; the camera follows the pins. Renders blank without a Maps
 * key, so screens always show the coordinates as text too.
 */
@Composable
fun AdminMap(pins: List<MapPin>, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.admin_map_description, pins.size)
    val camera = rememberCameraPositionState()
    var loaded by remember { mutableStateOf(false) }
    val positions = pins.map { LatLng(it.latitude, it.longitude) }
    val context = LocalContext.current
    val dark = DealsIsDark
    val properties = remember(dark) {
        MapProperties(mapStyleOptions = if (dark) MapStyleOptions.loadRawResourceStyle(context, R.raw.map_dark) else null)
    }
    LaunchedEffect(loaded, positions) {
        if (!loaded || positions.isEmpty()) return@LaunchedEffect
        val update = if (positions.size == 1) {
            CameraUpdateFactory.newLatLngZoom(positions.first(), SINGLE_PIN_ZOOM)
        } else {
            val bounds = LatLngBounds.builder().apply { positions.forEach(::include) }.build()
            CameraUpdateFactory.newLatLngBounds(bounds, BOUNDS_PADDING_PX)
        }
        // Throws if the map has no size yet; the next change tries again.
        try {
            camera.animate(update)
        } catch (_: IllegalStateException) {
        }
    }
    Box(modifier.semantics { contentDescription = description }) {
        GoogleMap(modifier = Modifier.matchParentSize(), cameraPositionState = camera, properties = properties, onMapLoaded = { loaded = true }) {
            pins.forEach { pin ->
                key(pin.id) {
                    val position = LatLng(pin.latitude, pin.longitude)
                    val markerState = rememberMarkerState(key = pin.id, position = position)
                    LaunchedEffect(position) { markerState.position = position }
                    Marker(state = markerState, title = pin.title)
                }
            }
        }
    }
}

private const val SINGLE_PIN_ZOOM = 15f
private const val BOUNDS_PADDING_PX = 120
