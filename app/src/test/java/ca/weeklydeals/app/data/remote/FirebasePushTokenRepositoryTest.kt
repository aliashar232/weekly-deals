package ca.weeklydeals.app.data.remote

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebasePushTokenRepositoryTest {

    private val firestore = mockk<FirebaseFirestore>()
    private val messaging = mockk<FirebaseMessaging>()
    private val devices = mockk<CollectionReference>()
    private val device = mockk<DocumentReference>()
    private val repository = FirebasePushTokenRepository(firestore, messaging)

    @Test
    fun `the current token comes from FCM`() = runTest {
        every { messaging.token } returns Tasks.forResult("fake-token")

        assertEquals("fake-token", repository.currentToken())
    }

    @Test
    fun `saving writes only the token and server time under the owner's devices`() = runTest {
        val written = slot<Map<String, Any>>()
        every { firestore.collection("users/survivor-1/devices") } returns devices
        every { devices.document(FirebasePushTokenRepository.deviceId("fake-token")) } returns device
        every { device.set(capture(written)) } returns Tasks.forResult(null)

        repository.save("survivor-1", "fake-token")

        assertEquals(setOf("token", "updatedAt"), written.captured.keys)
        assertEquals("fake-token", written.captured["token"])
        assertTrue(written.captured["updatedAt"] is FieldValue)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `saving without an account is refused`() = runTest {
        repository.save("", "fake-token")
    }

    @Test
    fun `forgetting deletes the FCM token`() = runTest {
        every { messaging.deleteToken() } returns Tasks.forResult(null)

        repository.forget()

        verify { messaging.deleteToken() }
    }

    @Test
    fun `the device ID is stable for the same token`() {
        assertEquals(
            FirebasePushTokenRepository.deviceId("fake-token"),
            FirebasePushTokenRepository.deviceId("fake-token"),
        )
    }

    @Test
    fun `different tokens get different device IDs`() {
        assertNotEquals(
            FirebasePushTokenRepository.deviceId("fake-token-1"),
            FirebasePushTokenRepository.deviceId("fake-token-2"),
        )
    }

    @Test
    fun `the device ID is a valid document ID that does not contain the token`() {
        val id = FirebasePushTokenRepository.deviceId("fake-token")

        assertTrue(id.matches(Regex("^[0-9a-f]{64}$")))
        assertFalse(id.contains("fake-token"))
    }
}
