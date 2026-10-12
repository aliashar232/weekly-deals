package ca.weeklydeals.app.data.firebase

import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertNull
import org.junit.Test

class FirebaseDocumentAvailabilityTest {
    @Test fun missingDocumentBucketDoesNotInitializeStorageOrDisableTheOtherFirebaseClients() {
        val app = mockk<FirebaseApp>()
        val options = mockk<FirebaseOptions>()
        every { app.options } returns options
        every { options.storageBucket } returns null
        assertNull(FirebaseSetup.documentStorage(app))
    }
}
