package ca.weeklydeals.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.ResourceCategory
import ca.weeklydeals.app.data.remote.ResourceDirectory
import ca.weeklydeals.app.data.repository.ResourceRepository
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResourcesPersistenceTest {
    @Test fun refreshedDirectoryAndPersonalServicesSurviveEncryptedStoreReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val filename = "resources-test-" + UUID.randomUUID() + ".db"
        val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        System.loadLibrary("sqlcipher")
        fun open() = Room.databaseBuilder(context, DealsDatabase::class.java, filename)
            .openHelperFactory(SupportOpenHelperFactory(key)).build()
        var db = open()
        try {
            val published = ResourceRepository.DEFAULTS.first().copy(name = "Published test service")
            val repository = ResourceRepository(db.resourceDao, directory = ResourceDirectory { listOf(published) })
            repository.seedDefaults()
            val personal = repository.add("Personal test service", ResourceCategory.LEGAL)
            assertTrue(repository.refreshDefaults())
            db.close()
            db = open()
            val offline = ResourceRepository(db.resourceDao)
            assertEquals(published, offline.get(published.id))
            assertEquals(personal, offline.get(personal.id))
            assertTrue(offline.observeByCategory(ResourceCategory.SHELTER).first().isNotEmpty())
        } finally {
            db.close()
            key.fill(0)
            context.deleteDatabase(filename)
        }
    }
}