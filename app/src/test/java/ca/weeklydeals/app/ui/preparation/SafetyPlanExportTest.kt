package ca.weeklydeals.app.ui.preparation

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.DocumentsContract
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SafetyPlanExportTest {
    @Test fun `contact picker requests phone rows and accepts only a successful result`() {
        val contract = PickPhoneContact()
        val uri = Uri.parse("content://contacts/phones/1")
        val intent = contract.createIntent(RuntimeEnvironment.getApplication(), Unit)

        assertEquals(Intent.ACTION_PICK, intent.action)
        assertEquals(Phone.CONTENT_TYPE, intent.type)
        assertEquals(uri, contract.parseResult(Activity.RESULT_OK, Intent().setData(uri)))
        assertNull(contract.parseResult(Activity.RESULT_CANCELED, Intent().setData(uri)))
        assertNull(contract.parseResult(Activity.RESULT_OK, null))
        assertNull(contract.parseResult(Activity.RESULT_OK, Intent()))
    }

    @Test fun `picked contact reads name and number then closes the cursor`() = runTest {
        val resolver = mockk<ContentResolver>()
        val uri = Uri.parse("content://contacts/phones/1")
        lateinit var cursor: MatrixCursor
        every { resolver.query(uri, any(), null, null, null) } answers {
            val projection = secondArg<Array<String>>()
            assertArrayEquals(arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), projection)
            MatrixCursor(projection).apply {
                addRow(arrayOf("Alex Example", "+15555550123"))
                cursor = this
            }
        }

        assertEquals(PickedContact("Alex Example", "+15555550123"), readPickedContact(resolver, uri))
        assertTrue(cursor.isClosed)
    }

    @Test fun `picked contact returns null for empty missing or inaccessible rows`() = runTest {
        val resolver = mockk<ContentResolver>()
        val empty = Uri.parse("content://contacts/empty")
        val missing = Uri.parse("content://contacts/missing")
        val denied = Uri.parse("content://contacts/denied")
        every { resolver.query(empty, any(), null, null, null) } answers {
            MatrixCursor(secondArg<Array<String>>())
        }
        every { resolver.query(missing, any(), null, null, null) } returns null
        every { resolver.query(denied, any(), null, null, null) } throws SecurityException("denied")

        assertNull(readPickedContact(resolver, empty))
        assertNull(readPickedContact(resolver, missing))
        assertNull(readPickedContact(resolver, denied))
    }

    @Test fun `failed PDF exports remove the partial destination`() = runTest {
        val resolver = mockk<ContentResolver>()
        val uri = Uri.parse("content://documents/plan")
        every { resolver.openOutputStream(uri, "wt") } throws IOException("storage full")
        mockkStatic(DocumentsContract::class)
        every { DocumentsContract.deleteDocument(resolver, uri) } returns true
        try {
            assertFalse(exportPlanPdf(resolver, uri, "Plan", emptyList()))
            every { resolver.openOutputStream(uri, "wt") } returns null
            assertFalse(exportPlanPdf(resolver, uri, "Plan", emptyList()))
            verify(exactly = 2) { DocumentsContract.deleteDocument(resolver, uri) }
        } finally {
            unmockkStatic(DocumentsContract::class)
        }
    }
}
