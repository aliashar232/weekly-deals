package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceSource
import ca.weeklydeals.app.data.remote.dto.ResourceDto
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.*
import io.mockk.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class FirebaseResourceDataSourceTest {
    private val firestore = mockk<FirebaseFirestore>()
    private val collection = mockk<CollectionReference>()
    private val snapshot = mockk<QuerySnapshot>()
    private val document = mockk<DocumentSnapshot>()

    private fun source(dto: ResourceDto): FirebaseResourceDataSource {
        every { firestore.collection(FirestorePaths.RESOURCES) } returns collection
        every { collection.get(Source.SERVER) } returns Tasks.forResult(snapshot)
        every { snapshot.documents } returns listOf(document)
        every { document.id } returns "default-service"
        every { document.toObject(ResourceDto::class.java) } returns dto
        return FirebaseResourceDataSource(firestore)
    }

    @Test fun fetchReadsServerResourcesAndMapsDefaultFields() = runTest {
        val row = source(ResourceDto(" Example ", " shelter ", "555-0100", "https://example.org", "", true)).fetchDefaults().single()
        assertEquals("default-service", row.id)
        assertEquals("Example", row.name)
        assertEquals(ResourceCategory.SHELTER, row.category)
        assertEquals(ResourceSource.DEFAULT, row.source)
        assertNull(row.address)
        assertTrue(row.open24h)
        verify { collection.get(Source.SERVER) }
    }

    @Test fun invalidCategoryRejectsSnapshot() = runTest {
        try {
            source(ResourceDto(name = "Service", category = "INVALID")).fetchDefaults()
            fail("Expected invalid category to be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun missingNameRejectsSnapshot() = runTest {
        try {
            source(ResourceDto(name = "  ", category = "HOTLINE")).fetchDefaults()
            fail("Expected blank name to be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}