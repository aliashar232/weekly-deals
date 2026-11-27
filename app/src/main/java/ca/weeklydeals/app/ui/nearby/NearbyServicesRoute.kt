package ca.weeklydeals.app.ui.nearby

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.nearby.NearbyServices
import ca.weeklydeals.app.ui.location.LOCATION_PERMISSIONS
import ca.weeklydeals.app.ui.location.findActivity
import ca.weeklydeals.app.ui.location.hasPermission
import ca.weeklydeals.app.ui.location.openAppSettings
import ca.weeklydeals.app.ui.location.shouldShowLocationRationale

/**
 * The dashboard's "Nearby services" destination (backlog #48), also opened from the Safety
 * Plan's "See more services". The getters return null while locked.
 *
 * Location permission is asked for when the screen first opens without it, after the same
 * cover-worded explanation as Share location; saying no falls back to the last saved location
 * or the saved results.
 */
@Composable
fun NearbyServicesRoute(
    getLocationRepository: () -> LocationRepository?,
    getNearbyServices: () -> NearbyServices?,
    modifier: Modifier = Modifier,
    mapContent: NearbyMapContent = { model, onSelect, mapModifier -> NearbyMap(model, onSelect, mapModifier) },
) {
    val location = getLocationRepository()
    val services = getNearbyServices()
    // A new unlock builds new repositories on a new database; never reuse a closed one.
    val key = "nearbyServices:" + listOf(location, services).joinToString(":") { System.identityHashCode(it).toString() }
    val viewModel: NearbyServicesViewModel = viewModel(key = key) { NearbyServicesViewModel(location, services) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var rationaleBefore by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val precise = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val granted = precise || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        viewModel.onPermissionResult(
            granted = granted,
            precise = precise,
            rationaleBefore = rationaleBefore,
            rationaleAfter = context.shouldShowLocationRationale(),
        )
    }

    LaunchedEffect(state.requestPermission) {
        if (state.requestPermission) {
            viewModel.onPermissionRequestLaunched()
            rationaleBefore = context.shouldShowLocationRationale()
            launcher.launch(LOCATION_PERMISSIONS)
        }
    }

    // Checked on every resume: the user may have changed the permission in Settings.
    LifecycleResumeEffect(viewModel) {
        val precise = context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val granted = precise || context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        viewModel.onPermissionChecked(granted = granted, precise = precise)
        onPauseOrDispose { }
    }

    NearbyServicesScreen(
        state = state,
        actions = NearbyServicesActions(
            onToggleHospitals = viewModel::onToggleHospitals,
            onTogglePolice = viewModel::onTogglePolice,
            onToggleSafePlaces = viewModel::onToggleSafePlaces,
            onSearchAgain = viewModel::refresh,
            onAllowLocation = viewModel::onAllowLocationClicked,
            onOpenSettings = { context.openAppSettings() },
            onRationaleAccept = viewModel::onRationaleAccepted,
            onRationaleDismiss = viewModel::onRationaleDismissed,
            onSelect = viewModel::onPlaceSelected,
            onOpen = { intents -> context.openFirst(intents) },
        ),
        modifier = modifier,
        mapContent = mapContent,
    )
}

/** Starts the first intent some app can handle; leaving the app locks it, as with Resources. */
internal fun Context.openFirst(intents: List<Intent>): Boolean {
    for (intent in intents) {
        if (findActivity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Try the next one, e.g. no Google Maps: any maps app can open the geo: link.
        }
    }
    return false
}
