package ca.weeklydeals.app.ui.export

import android.net.Uri
import ca.weeklydeals.app.data.export.*
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EvidenceExportViewModelTest {
    private val selection = EvidenceSelection.parse("2026-11-01", "2026-11-07", true, true)!!
    private val pdf = SharedEvidencePdf(mockk<Uri>(), 2, 1)
    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `invalid and incorrect PINs never read or export evidence`() = runTest {
        var checks = 0
        var exports = 0
        val vm = EvidenceExportViewModel({ checks++; false }, { exports++; pdf }, {})
        vm.submit("12", selection)
        assertEquals(EvidenceExportError.PIN_FORMAT, vm.state.value.error)
        vm.submit("123456", selection)
        assertEquals(EvidenceExportError.WRONG_PIN, vm.state.value.error)
        assertEquals(1, checks)
        assertEquals(0, exports)
    }
    @Test fun `verification finishes before export and duplicate taps do nothing`() = runTest {
        val verified = CompletableDeferred<Boolean>()
        val order = mutableListOf<String>()
        val vm = EvidenceExportViewModel({ order += "verify"; verified.await() }, { order += "export"; pdf }, {})
        vm.submit("123456", selection)
        vm.submit("123456", selection)
        assertEquals(listOf("verify"), order)
        assertTrue(vm.state.value.busy)
        verified.complete(true)
        assertEquals(listOf("verify", "export"), order)
        assertEquals(pdf, vm.takeForSharing())
        assertNull(vm.takeForSharing())
    }
    @Test fun `verification exception never exports`() = runTest {
        var exported = false
        val vm = EvidenceExportViewModel({ throw IllegalStateException() }, { exported = true; pdf }, {})
        vm.submit("123456", selection)
        assertFalse(exported)
        assertEquals(EvidenceExportError.VERIFY_FAILED, vm.state.value.error)
    }
    @Test fun `empty large and failed exports expose actionable states`() = runTest {
        listOf(NoEvidenceEntries() to EvidenceExportError.EMPTY, EvidenceExportTooLarge() to EvidenceExportError.TOO_LARGE,
            IllegalStateException() to EvidenceExportError.EXPORT_FAILED).forEach { (exception, error) ->
            val vm = EvidenceExportViewModel({ true }, { throw exception }, {})
            vm.submit("123456", selection)
            assertFalse(vm.state.value.busy)
            assertEquals(error, vm.state.value.error)
            assertNull(vm.takeForSharing())
        }
    }
    @Test fun `leaving during verification cancels export and clears state`() = runTest {
        val verified = CompletableDeferred<Boolean>()
        var exported = false
        val vm = EvidenceExportViewModel({ verified.await() }, { exported = true; pdf }, {})
        vm.submit("123456", selection)
        vm.close()
        verified.complete(true)
        assertFalse(exported)
        assertEquals(EvidenceExportState(), vm.state.value)
    }
    @Test fun `leaving with a pending PDF discards it but handed off PDF remains available`() = runTest {
        val discarded = mutableListOf<SharedEvidencePdf>()
        val vm = EvidenceExportViewModel({ true }, { pdf }, discarded::add)
        vm.submit("123456", selection)
        vm.close()
        assertEquals(listOf(pdf), discarded)
        vm.submit("123456", selection)
        assertEquals(pdf, vm.takeForSharing())
        vm.close()
        assertEquals(1, discarded.size)
    }
    @Test fun `failed share removes the export and next attempt verifies again`() = runTest {
        var verified = 0
        var discarded = 0
        val vm = EvidenceExportViewModel({ verified++; true }, { pdf }, { discarded++ })
        vm.submit("123456", selection)
        vm.shareFailed(vm.takeForSharing()!!)
        assertEquals(EvidenceExportError.SHARE_FAILED, vm.state.value.error)
        assertEquals(1, discarded)
        vm.submit("123456", selection)
        assertEquals(2, verified)
    }
}
