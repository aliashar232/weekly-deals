package ca.weeklydeals.app.data.location

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import ca.weeklydeals.app.BuildConfig
import ca.weeklydeals.app.WeeklyDealsApplication
import ca.weeklydeals.app.data.auth.AuthState
import ca.weeklydeals.app.data.notifications.LocationSharingNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Shares the survivor's location in the background while sharing is on (57.3, design doc 2.7.3):
 * tracking runs only between [start] and [stop], and keeps going after Quick Exit, because that is
 * when it is needed. Each update goes to the audience saved at that moment ([LocationSharingLoop]).
 *
 * It is a `location` foreground service, which Android only lets an app start while it is on
 * screen, so [start] is called from the unlocked hidden app. Its required ongoing notification
 * uses cover wording ([LocationSharingNotifier]). It stops when the survivor turns sharing off,
 * chooses nobody, signs out or loses the location permission, and then deletes the shared
 * position. It is not sticky: after the process is killed it stays off until turned on again.
 */
class LocationSharingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var sharing: Job? = null

    private val container by lazy { (application as WeeklyDealsApplication).container }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startSharing()
            ACTION_STOP -> stopNow()
            else -> if (sharing == null) stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startSharing() {
        if (AndroidLocationPermissions(this).current() == LocationAccess.NONE) {
            fail("location permission missing")
            return
        }
        // Every startForegroundService call needs its own startForeground, even when already running.
        try {
            startForeground(
                LocationSharingNotifier.NOTIFICATION_ID,
                LocationSharingNotifier(this).sharing(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (e: ForegroundServiceStartNotAllowedException) {
            fail("not allowed to start in the background")
            return
        } catch (e: SecurityException) {
            fail("location foreground service refused")
            return
        }
        container.setLocationSharing(true)
        if (sharing != null) return
        container.connectFirebase()
        val publisher = container.liveLocationPublisher
        if (publisher == null) {
            fail("sharing unavailable")
            return
        }
        sharing = scope.launch {
            val loop = LocationSharingLoop(
                source = FusedLocationSource(this@LocationSharingService),
                permissions = AndroidLocationPermissions(this@LocationSharingService),
                publisher = publisher,
                audience = { container.privateSettingsStore.locationAudience() },
            )
            val reason = loop.run()
            if (BuildConfig.DEBUG) Log.w(TAG, "Sharing stopped: ${reason.name}")
            // Nobody may keep seeing a position that is no longer updated.
            try {
                publisher.stopSharing()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Offline: the screen's "Stop sharing" or the next start tries again.
            }
            stopNow()
        }
        // Sharing needs a signed-in survivor; stop once the account signs out.
        scope.launch {
            container.authManager.authState.first { it == AuthState.SignedOut }
            stopNow()
        }
    }

    private fun fail(reason: String) {
        if (BuildConfig.DEBUG) Log.w(TAG, "Sharing could not start: $reason")
        stopNow()
    }

    private fun stopNow() {
        sharing?.cancel()
        sharing = null
        container.setLocationSharing(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        sharing = null
        container.setLocationSharing(false)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ca.weeklydeals.app.location.START"
        const val ACTION_STOP = "ca.weeklydeals.app.location.STOP"
        private const val TAG = "LocationSharing"

        /** Call only while the app is in the foreground (Android's rule for location services). */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, LocationSharingService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LocationSharingService::class.java).setAction(ACTION_STOP))
        }
    }
}
