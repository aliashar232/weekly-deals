package ca.weeklydeals.app

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.location.LocationAudience
import ca.weeklydeals.app.data.location.LocationSharingService
import ca.weeklydeals.app.data.notifications.LocationSharingNotifier
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Backlog 57.3 on a real device: the background sharing service is declared and stops cleanly. */
@RunWith(AndroidJUnit4::class)
class LocationSharingServiceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val container get() = (context.applicationContext as WeeklyDealsApplication).container

    @Before
    fun setUp() {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it)
        }
        runBlocking { container.privateSettingsStore.setLocationAudience(LocationAudience(admins = true)) }
    }

    @After
    fun tearDown() {
        runBlocking { container.privateSettingsStore.setLocationAudience(LocationAudience()) }
    }

    @Test
    fun theServiceIsALocationForegroundServiceThatIsNotExported() {
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, LocationSharingService::class.java),
            PackageManager.ComponentInfoFlags.of(0),
        )
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, info.foregroundServiceType)
        assertFalse(info.exported)
        val requested = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
        ).requestedPermissions.orEmpty()
        assertTrue(Manifest.permission.FOREGROUND_SERVICE_LOCATION in requested)
    }

    /** Sharing needs a signed-in survivor: with nobody signed in it stops by itself, without a crash. */
    @Test
    fun startingWhileSignedOutStopsCleanlyAndLeavesNoNotice() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { LocationSharingService.start(it) }

            val manager = context.getSystemService(NotificationManager::class.java)
            val deadline = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < deadline &&
                (container.locationSharingControl.sharing.value ||
                    manager.activeNotifications.any { it.id == LocationSharingNotifier.NOTIFICATION_ID })
            ) {
                Thread.sleep(100)
            }

            assertFalse(container.locationSharingControl.sharing.value)
            assertTrue(manager.activeNotifications.none { it.id == LocationSharingNotifier.NOTIFICATION_ID })
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }
}
