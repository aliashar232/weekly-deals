package ca.weeklydeals.app.ui.location

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.weeklydeals.app.data.location.SosQueue
import ca.weeklydeals.app.data.location.AlertCanceller
import ca.weeklydeals.app.data.location.LiveLocationPublisher
import ca.weeklydeals.app.data.location.LocationRepository
import ca.weeklydeals.app.data.location.LocationSharingControl
import ca.weeklydeals.app.data.location.LocationViewerSource

internal val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

/**
 * The dashboard's "Share location" destination (backlog 3.1–3.4). The getters return null while
 * locked or when Firebase is unavailable; the screen must still work offline with the local cache.
 *
 * Location permission is requested the first time the user taps "Update my location", never on
 * app start, after an in-app explanation that uses only the cover app's wording.
 */
@Composable
fun ShareLocationRoute(
    getLocationRepository: () -> LocationRepository?,
    getLiveLocationPublisher: () -> LiveLocationPublisher?,
    getSosQueue: () -> SosQueue?,
    modifier: Modifier = Modifier,
    getAlertCanceller: () -> AlertCanceller? = { null },
    getViewerSource: () -> LocationViewerSource? = { null },
    getSharingControl: () -> LocationSharingControl? = { null },
) {
    val repository = getLocationRepository()
    val publisher = getLiveLocationPublisher()
    val sender = getSosQueue()
    val canceller = getAlertCanceller()
    val viewerSource = getViewerSource()
    val sharingControl = getSharingControl()
    // A new unlock builds a new repository on a new database, so key the ViewModel on the
    // dependencies' identities rather than reusing one bound to a closed database.
    val key = "shareLocation:" + listOf(repository, publisher, sender, canceller).joinToString(":") {
        System.identityHashCode(it).toString()
    }
    val viewModel: ShareLocationViewModel = viewModel(key = key) {
        ShareLocationViewModel(
            repository,
            publisher,
            sender,
            canceller = canceller,
            viewerSource = viewerSource,
            sharingControl = sharingControl,
        )
    }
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

    // Re-check on every resume: the user may have changed the permission in Settings.
    LifecycleResumeEffect(viewModel) {
        val precise = context.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val granted = precise || context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        viewModel.onPermissionChecked(granted = granted, precise = precise)
        onPauseOrDispose { }
    }

    ShareLocationScreen(
        state = state,
        onUpdateClick = viewModel::onUpdateClicked,
        onRationaleAccept = viewModel::onRationaleAccepted,
        onRationaleDismiss = viewModel::onRationaleDismissed,
        onOpenSettings = { context.openAppSettings() },
        onStopSharing = viewModel::stopSharing,
        onSendAlertClick = viewModel::onSendAlertClicked,
        onAlertConfirm = viewModel::onAlertConfirmed,
        onAlertDismiss = viewModel::onAlertDismissed,
        modifier = modifier,
        onCancelAlertClick = viewModel::onCancelAlertClicked,
        onCancelAlertConfirm = viewModel::onCancelAlertConfirmed,
        onCancelAlertDismiss = viewModel::onCancelAlertDismissed,
        onSharingToggled = viewModel::onSharingToggled,
        onViewerToggled = viewModel::onViewerToggled,
        onAdminsToggled = viewModel::onAdminsToggled,
        onRetryViewers = viewModel::loadViewers,
        onCancelPreSendAlert = viewModel::onAlertCountdownCancelled,
    )
}

internal fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

internal fun Context.shouldShowLocationRationale(): Boolean {
    val activity = findActivity() ?: return false
    return LOCATION_PERMISSIONS.any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
}

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

internal fun Context.openAppSettings() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    if (findActivity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No settings screen on this device; nothing else to offer.
    }
}
