package ca.weeklydeals.app.ui.documents

import androidx.lifecycle.ViewModelStore
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.auth.Role
import ca.weeklydeals.app.data.local.entity.DocumentEntity
import ca.weeklydeals.app.data.remote.FirebaseDocumentSharing
import ca.weeklydeals.app.data.repository.DocumentRepository
import ca.weeklydeals.app.ui.text.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Deleting a document (#117, design doc 3.3.3.e): cloud copy first, then the phone copy. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentsDeleteViewModelTest {
    private val store = ViewModelStore()
    private val repository = mockk<DocumentRepository>(relaxUnitFun = true)
    private val sharing = mockk<FirebaseDocumentSharing>(relaxUnitFun = true)

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun close() { store.clear(); Dispatchers.resetMain() }

    private fun document(shared: Boolean) = DocumentEntity(
        id = "doc-1", fileName = "photo.jpg", mimeType = "image/jpeg", encryptedPath = "/private/doc-1.bin",
        sha256 = "abc", sizeBytes = 10, shared = shared, createdAt = 1L,
    )

    private fun survivorModel(document: DocumentEntity?): DocumentsViewModel {
        val rows = listOfNotNull(document)
        coEvery { repository.observeAll() } returns flowOf(rows)
        coEvery { repository.get(any()) } returns document
        coEvery { sharing.refreshCases() } returns emptyList()
        coEvery { sharing.ownerSharedIds() } returns rows.filter { it.shared }.map { it.id }.toSet()
        coEvery { sharing.trustedContacts() } returns emptyList()
        return DocumentsViewModel(RuntimeEnvironment.getApplication(), repository, sharing) { Role.SURVIVOR }
            .also { store.put("survivor", it) }
    }

    @Test fun privateDocumentIsDeletedOnThePhoneWithoutCallingTheBackend() = runTest {
        val model = survivorModel(document(shared = false))
        model.delete("doc-1")
        coVerify(exactly = 1) { repository.delete("doc-1") }
        coVerify(exactly = 0) { sharing.revoke(any()) }
        assertEquals(UiText.Resource(R.string.documents_deleted), model.state.value.status)
        assertNull(model.state.value.error)
        assertFalse(model.state.value.busy)
    }

    @Test fun sharedDocumentIsRevokedOnlineBeforeThePhoneCopyIsDeleted() = runTest {
        val model = survivorModel(document(shared = true))
        model.delete("doc-1")
        coVerifyOrder {
            sharing.revoke("doc-1")
            repository.delete("doc-1")
        }
        assertFalse("doc-1" in model.state.value.confirmedShared)
        assertEquals(UiText.Resource(R.string.documents_deleted), model.state.value.status)
    }

    @Test fun failedRevokeKeepsThePhoneCopyAndShowsAnError() = runTest {
        val model = survivorModel(document(shared = true))
        coEvery { sharing.revoke("doc-1") } throws IllegalStateException("offline")
        model.delete("doc-1")
        coVerify(exactly = 0) { repository.delete(any()) }
        assertEquals(UiText.Resource(R.string.documents_delete_failed), model.state.value.error)
        assertFalse(model.state.value.busy)
    }

    @Test fun unknownDocumentIsIgnored() = runTest {
        val model = survivorModel(null)
        model.delete("missing")
        coVerify(exactly = 0) { repository.delete(any()) }
        coVerify(exactly = 0) { sharing.revoke(any()) }
        assertNull(model.state.value.error)
    }
}
