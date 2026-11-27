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

    @Test fun snapshotKeepsAddressHoursAndReminder() = runTest {
        repository.seedDefaults()
        val original = repository.observeDirectory().first().first()
        repository.saveOfflineCard(original.id, "Bring a pen")
        val saved = repository.observePersonal().first().single()
        assertEquals(original.address, saved.address)
        assertEquals(original.weeklyHours, saved.weeklyHours)
        assertEquals("Bring a pen", saved.privateReminder)
        assertEquals(1000L, saved.savedAt)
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
    fun `seedDefaults inserts bundled rows once and is idempotent`() = runTest {
        assertEquals(ResourceRepository.DEFAULTS.size, repository.seedDefaults())
        assertEquals(ResourceRepository.DEFAULTS.size, db.resourceDao.defaultCount())

        assertEquals(0, repository.seedDefaults())
        assertEquals(ResourceRepository.DEFAULTS.size, db.resourceDao.defaultCount())
        assertEquals(ResourceRepository.DEFAULTS.size, repository.observeAll().first().size)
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
        assertEquals(ResourceRepository.DEFAULTS.size, db.resourceDao.defaultCount())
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
        assertEquals(ResourceRepository.DEFAULTS.size, db.resourceDao.defaultCount())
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
        assertEquals(ResourceRepository.DEFAULTS.size, db.resourceDao.defaultCount())
    }

    @Test
    fun `remove deletes a USER row`() = runTest {
        val added = repository.add("My lawyer", ResourceCategory.LEGAL, phone = "+17805550123")

        repository.remove(added.id)

        assertEquals(null, repository.get(added.id))
    }

    @Test
    fun seedAddsMissingShelterWithoutOverwritingCachedDefaults() = runTest {
        ResourceRepository.DEFAULTS.filter { it.category != ResourceCategory.SHELTER }.forEach { db.resourceDao.insert(it) }
        val cached = ResourceRepository.DEFAULTS.first().copy(name = "Updated directory name")
        db.resourceDao.update(cached)
        assertEquals(2, repository.seedDefaults())
        assertEquals(cached, repository.get(cached.id))
        assertEquals(setOf("default-winhouse", "default-lurana"),
            repository.observeByCategory(ResourceCategory.SHELTER).first().map { it.id }.toSet())
    }

    @Test
    fun refreshUpdatesDefaultsAndPreservesPersonalResources() = runTest {
        repository.seedDefaults()
        val personal = repository.add("Personal service", ResourceCategory.LEGAL)
        val published = ResourceRepository.DEFAULTS.first().copy(name = "Published service", phone = "555-0100")
        val stale = published.copy(id = "old-cloud-entry", name = "Old directory service")
        db.resourceDao.insert(stale)
        val refreshed = ResourceRepository(db.resourceDao, directory = ca.weeklydeals.app.data.remote.ResourceDirectory { listOf(published) })
        assertTrue(refreshed.refreshDefaults())
        assertEquals(published, refreshed.get(published.id))
        assertEquals(personal, refreshed.get(personal.id))
        assertEquals(null, refreshed.get(stale.id))
        assertTrue(refreshed.observeByCategory(ResourceCategory.SHELTER).first().isNotEmpty())
    }

    @Test
    fun failedOrEmptyRefreshKeepsSavedDirectory() = runTest {
        repository.seedDefaults()
        val before = repository.observeAll().first()
        val failed = ResourceRepository(db.resourceDao, directory = ca.weeklydeals.app.data.remote.ResourceDirectory { error("Offline") })
        try { failed.refreshDefaults(); fail("Expected refresh failure") } catch (_: IllegalStateException) { }
        assertEquals(before, repository.observeAll().first())
        val empty = ResourceRepository(db.resourceDao, directory = ca.weeklydeals.app.data.remote.ResourceDirectory { emptyList() })
        assertEquals(false, empty.refreshDefaults())
        assertEquals(before, repository.observeAll().first())
    }

    @Test
    fun refreshCannotOverwritePersonalResourceAndRollsBack() = runTest {
        repository.seedDefaults()
        val personal = repository.add("Personal service", ResourceCategory.LEGAL)
        val before = repository.observeAll().first()
        val refreshed = ResourceRepository(db.resourceDao, directory = ca.weeklydeals.app.data.remote.ResourceDirectory {
            listOf(personal.copy(name = "Server entry", source = ResourceSource.DEFAULT))
        })
        assertIllegalArgument { refreshed.refreshDefaults() }
        assertEquals(before, repository.observeAll().first())
        assertEquals(personal, repository.get(personal.id))
    }

    @Test
    fun duplicateRemoteIdsAreRejectedWithoutChangingCache() = runTest {
        repository.seedDefaults()
        val before = repository.observeAll().first()
        val row = ResourceRepository.DEFAULTS.first()
        val refreshed = ResourceRepository(db.resourceDao, directory = ca.weeklydeals.app.data.remote.ResourceDirectory { listOf(row, row) })
        assertIllegalArgument { refreshed.refreshDefaults() }
        assertEquals(before, repository.observeAll().first())
    }


    @Test
    fun legacyBundledRowsGainVerifiedWebsites() = runTest {
        val bundled = ResourceRepository.DEFAULTS.first { it.id == "default-fvil" }
        db.resourceDao.insert(bundled.copy(website = null))
        repository.seedDefaults()
        assertEquals(bundled.website, repository.get(bundled.id)!!.website)
        assertEquals(bundled.phone, repository.get(bundled.id)!!.phone)
    }

    @Test
    fun `seeded Alberta and campus directory has no duplicates and covers all required services`() = runTest {
        repository.seedDefaults()
        val defaults = repository.observeDirectory().first()
        val ids = defaults.map { it.id }
        assertEquals("Duplicate default IDs found", ids.size, ids.distinct().size)
        assertEquals(21, defaults.size)
        assertEquals("Ontario-only line must not ship in an Alberta directory", null, defaults.firstOrNull { it.id == "default-awh" })

        val byId = defaults.associateBy { it.id }
        assertEquals("1-866-331-3933", byId["default-acws"]?.phone)
        assertEquals("310-1818", byId["default-fvil"]?.phone)
        assertEquals("1-877-644-9992", byId["default-alberta-supports"]?.phone)
        assertEquals("780-423-4121", byId["default-sace"]?.phone)
        assertEquals("780-479-0058", byId["default-winhouse"]?.phone)
        assertEquals("780-455-6880", byId["default-today-centre"]?.phone)
        assertEquals("780-482-4357", byId["default-distress"]?.phone)
        assertEquals("211", byId["default-211"]?.phone)
        assertEquals("https://warriorswayforward.ca/", byId["default-warriors-way-forward"]?.website)
        assertEquals("911", byId["default-911"]?.phone)
        assertEquals("1-866-403-8000", byId["default-ab-sexual-violence"]?.phone)
        assertEquals("1-855-443-5722", byId["default-ab-abuse-helpline"]?.phone)
        assertEquals("780-423-4567", byId["default-eps-nonemergency"]?.phone)

        val campus = repository.observeByCategory(ResourceCategory.CAMPUS).first()
        assertEquals(
            setOf("default-macewan-security", "default-macewan-osvper", "default-macewan-wellness"),
            campus.map { it.id }.toSet(),
        )
        assertEquals("780-497-5555", byId["default-macewan-security"]?.phone)
        assertEquals(null, byId["default-macewan-osvper"]?.phone)
        assertTrue(byId["default-macewan-osvper"]?.address?.contains("osvper@macewan.ca") == true)
        assertEquals(null, byId["default-macewan-wellness"]?.phone)
    }

    @Test
    fun `retired defaults are removed on seeding but personal entries stay`() = runTest {
        db.resourceDao.insert(ca.weeklydeals.app.data.local.entity.ResourceEntity(id = "default-awh", name = "Old", category = ResourceCategory.HOTLINE, phone = "1-866-863-0511", source = ResourceSource.DEFAULT))
        repository.seedDefaults()
        assertEquals(null, repository.get("default-awh"))
    }
}
