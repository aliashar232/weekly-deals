package ca.weeklydeals.app.ui.documents

import ca.weeklydeals.app.R
import ca.weeklydeals.app.ui.text.UiText
import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.remote.DocumentCase
import ca.weeklydeals.app.data.remote.FirebaseDocumentSharing
import ca.weeklydeals.app.data.remote.SharedDocument
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentsStaffViewModelTest {
    private val store = ViewModelStore()
    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun close() { store.clear(); Dispatchers.resetMain() }

    @Test fun staffCanReviewAuthorizedDownloadsWithoutOpeningAnyLocalVaultAndExitWipesBytes() = runTest {
        val sharing = mockk<FirebaseDocumentSharing>()
        val case = DocumentCase("case", "owner")
        val shared = SharedDocument("doc", "owner", "shared.txt", "text/plain", "LEGAL", "case", "path", "wrapped")
        val bytes = "AUTHORIZED SHARED CONTENT".toByteArray()
        coEvery { sharing.refreshCases() } returns listOf(case)
        coEvery { sharing.sharedDocuments() } returns listOf(shared)
        coEvery { sharing.download(shared) } returns bytes
        val model = DocumentsViewModel(RuntimeEnvironment.getApplication(), null, sharing) { Role.ADMIN }
        store.put("staff", model)
        assertEquals(Role.ADMIN, model.state.value.role)
        assertTrue(model.state.value.documents.isEmpty())
        assertEquals(listOf(case), model.state.value.cases)
        assertEquals(listOf(shared), model.state.value.shared)
        assertNull(model.state.value.error)
        coVerify(exactly = 0) { sharing.ownerSharedIds() }
        model.previewShared(shared)
        assertArrayEquals(bytes, model.state.value.preview!!.bytes)
        store.clear()
        assertTrue(bytes.all { it == 0.toByte() })
    }

    @Test fun trustedContactOpensSharedDocumentsWithoutTheSupportCaseCallable() = runTest {
        val sharing = mockk<FirebaseDocumentSharing>()
        val shared = SharedDocument("doc", "owner", "shared.txt", "text/plain", "LEGAL", "", "path", "", "wrapped-for-me")
        val bytes = "SHARED WITH A TRUSTED CONTACT".toByteArray()
        coEvery { sharing.sharedDocuments() } returns listOf(shared)
        coEvery { sharing.download(shared) } returns bytes
        val model = DocumentsViewModel(RuntimeEnvironment.getApplication(), null, sharing) { Role.TRUSTED }
        store.put("trusted", model)
        assertEquals(listOf(shared), model.state.value.shared)
        model.previewShared(shared)
        assertArrayEquals(bytes, model.state.value.preview!!.bytes)
        assertNull(model.state.value.error)
        coVerify(exactly = 0) { sharing.refreshCases() }
    }

    @Test fun vaultOnlyCallsReportAnErrorInStaffMode() = runTest {
        val sharing = mockk<FirebaseDocumentSharing>()
        coEvery { sharing.refreshCases() } returns emptyList()
        coEvery { sharing.sharedDocuments() } returns emptyList()
        val model = DocumentsViewModel(RuntimeEnvironment.getApplication(), null, sharing) { Role.ADMIN }
        store.put("staff", model)
        model.preview("doc")
        assertEquals(UiText.Resource(R.string.hidden_document_vault_locked), model.state.value.error)
        assertNull(model.state.value.preview)
        assertFalse(model.state.value.busy)
        model.revoke("doc")
        assertEquals(UiText.Resource(R.string.hidden_document_vault_locked), model.state.value.error)
        coVerify(exactly = 0) { sharing.revoke(any()) }
    }
}
