package ca.weeklydeals.app

import android.Manifest
import android.media.MediaPlayer
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.repository.ProfileRepository
import ca.weeklydeals.app.data.voice.VoiceCrypto
import ca.weeklydeals.app.ui.profile.ProfileScreen
import ca.weeklydeals.app.ui.profile.ProfileUiState
import ca.weeklydeals.app.ui.theme.WeeklyDealsTheme
import ca.weeklydeals.app.ui.voice.MemoryAudio
import ca.weeklydeals.app.ui.voice.VoiceRecorder
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EmergencyVoiceTest {
    @get:Rule val ui = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun emergencyAddressEditorDefaultsPrivateAndStoresSharingChoiceInEncryptedDatabase() {
        val filename = "emergency-profile-${UUID.randomUUID()}.db"
        val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val db = DealsDatabase.open(context, key, filename)
        try {
            val repository = ProfileRepository(db.profileDao)
            ui.setContent { WeeklyDealsTheme {
                ProfileScreen(ProfileUiState(role = Role.SURVIVOR, loading = false), onSave = { profile ->
                    runBlocking { repository.update(profile.situationSummary, profile.documentsToGather, profile.medicalInfo,
                        profile.sharedFields, emergencyAddress = profile.emergencyAddress) }
                }, onReload = {}, onRetryPublish = {})
            } }
            ui.onNodeWithTag("profile-emergencyAddress").performScrollTo().performTextInput("123 Test Lane")
            ui.onNodeWithTag("share-emergencyAddress").performScrollTo().assertIsOff()
            ui.onNodeWithTag("saveProfile").performScrollTo().performClick()
            assertTrue(runBlocking { repository.sharedProjection(repository.get()!!).isEmpty() })
            ui.onNodeWithTag("share-emergencyAddress").performScrollTo().performClick()
            ui.onNodeWithTag("saveProfile").performScrollTo().performClick()
            assertEquals(mapOf("emergencyAddress" to "123 Test Lane"), runBlocking { repository.sharedProjection(repository.get()!!) })
        } finally { db.close(); context.deleteDatabase(filename); key.fill(0) }
    }

    @Test fun nativeRecorderProducesPlayableM4aInRamAndItsEncryptedPacketRoundTrips() {
        org.junit.Assume.assumeTrue(context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_MICROPHONE))
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        ui.setContent { Text("Voice recorder integration test") }
        val recorder = VoiceRecorder(context, durationLimitMs = 1200)
        val completed = java.util.concurrent.CountDownLatch(1)
        var clip: Pair<ByteArray, Long>? = null
        try {
            ui.runOnIdle { recorder.start { clip = recorder.stop(); completed.countDown() } }
            assertTrue("Recorder must stop at the configured cap", completed.await(8, java.util.concurrent.TimeUnit.SECONDS))
            val recorded = checkNotNull(clip)
            assertTrue(recorded.second in 1..120000)
            assertTrue(recorded.first.isNotEmpty())
            val (envelope, packet) = VoiceCrypto.seal(recorded.first, "test-conversation", "test-sender", "test-voice-123", recorded.second)
            val opened = VoiceCrypto.open(envelope, packet)
            assertArrayEquals(recorded.first, opened)
            val source = MemoryAudio(opened)
            val player = MediaPlayer()
            try {
                player.setDataSource(source); player.prepare()
                assertTrue(player.duration in 1..5000)
                player.start(); android.os.SystemClock.sleep(200); player.pause()
                assertTrue(player.currentPosition >= 0)
            } finally { player.release(); source.close(); packet.fill(0) }
        } finally { recorder.close(); clip?.first?.fill(0) }
    }
}
