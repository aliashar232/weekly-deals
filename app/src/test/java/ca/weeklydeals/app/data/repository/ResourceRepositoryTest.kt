package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.local.entity.ResourceSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ResourceRepositoryTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: ResourceRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ResourceRepository(db.resourceDao) { 1_000L }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun assertIllegalArgument(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `seedDefaults inserts six rows once and is idempotent`() = runTest {
        assertEquals(6, repository.seedDefaults())
        assertEquals(6, db.resourceDao.defaultCount())

        assertEquals(0, repository.seedDefaults())
        assertEquals(6, db.resourceDao.defaultCount())
        assertEquals(6, repository.observeAll().first().size)
    }

    @Test
    fun `seeded rows match DEFAULTS exactly and are all DEFAULT source`() = runTest {
        repository.seedDefaults()

        val stored = repository.observeAll().first()

        assertEquals(ResourceRepository.DEFAULTS.sortedBy { it.id }, stored.sortedBy { it.id })
        assertEquals(
            ResourceRepository.DEFAULTS.map { it.id to it.name }.toSet(),
            stored.map { it.id to it.name }.toSet(),
        )
        assertTrue(stored.all { it.source == ResourceSource.DEFAULT })
    }

    @Test
    fun `add stores a USER resource that appears in observeAll`() = runTest {
        repository.seedDefaults()

        val added = repository.add("My lawyer", ResourceCategory.LEGAL, phone = "+17805550123")

        val stored = repository.get(added.id)
        assertNotNull(stored)
        assertEquals(ResourceSource.USER, stored!!.source)
        assertEquals("My lawyer", stored.name)
        assertEquals("+17805550123", stored.phone)
        assertEquals(ResourceCategory.LEGAL, stored.category)
        assertTrue(repository.observeAll().first().any { it.id == added.id && it.source == ResourceSource.USER })
        assertEquals(6, db.resourceDao.defaultCount())
    }

    @Test
    fun `update on a DEFAULT row throws and leaves the stored row untouched`() = runTest {
        repository.seedDefaults()
        val original = ResourceRepository.DEFAULTS.first { it.id == "default-fvil" }

        assertIllegalArgument {
            repository.update(original.copy(name = "Changed", phone = "000-0000", source = ResourceSource.USER))
        }

        val stored = repository.get(original.id)
        assertEquals(original, stored)
        assertEquals(original.name, stored!!.name)
        assertEquals(original.phone, stored.phone)
        assertEquals(ResourceSource.DEFAULT, stored.source)
    }

    @Test
    fun `remove on a DEFAULT row throws and keeps the row`() = runTest {
        repository.seedDefaults()
        val original = ResourceRepository.DEFAULTS.first()

        assertIllegalArgument { repository.remove(original.id) }

        assertEquals(original, repository.get(original.id))
        assertEquals(6, db.resourceDao.defaultCount())
    }

    @Test
    fun `update on an unknown id throws and creates no row`() = runTest {
        val added = repository.add("My lawyer", ResourceCategory.LEGAL, phone = "+17805550123")

        assertIllegalArgument { repository.update(added.copy(id = "no-such-resource")) }

        assertEquals(null, repository.get("no-such-resource"))
        assertEquals(listOf(added), repository.observeAll().first())
    }

    @Test
    fun `update on a USER row succeeds and keeps the USER source`() = runTest {
        repository.seedDefaults()
        val added = repository.add("My lawyer", ResourceCategory.LEGAL, phone = "+17805550123")

        // Even an attempt to promote the row to DEFAULT is stored as USER.
        val updated = repository.update(added.copy(name = "My new lawyer", phone = "+17805550199", source = ResourceSource.DEFAULT))

        assertEquals(ResourceSource.USER, updated.source)
        val stored = repository.get(added.id)
        assertEquals("My new lawyer", stored!!.name)
        assertEquals("+17805550199", stored.phone)
        assertEquals(ResourceSource.USER, stored.source)
        assertEquals(6, db.resourceDao.defaultCount())
    }

    @Test
    fun `remove deletes a USER row`() = runTest {
        val added = repository.add("My lawyer", ResourceCategory.LEGAL, phone = "+17805550123")

        repository.remove(added.id)

        assertEquals(null, repository.get(added.id))
    }
}
