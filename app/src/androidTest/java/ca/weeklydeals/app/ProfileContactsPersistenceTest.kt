package ca.weeklydeals.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.ProfileRepository
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileContactsPersistenceTest {
    @Test fun editsAndDeletionSurviveEncryptedDatabaseReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val filename = "profile-contacts-test-${UUID.randomUUID()}.db"
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        System.loadLibrary("sqlcipher")
        fun open() = Room.databaseBuilder(context, DealsDatabase::class.java, filename)
            .openHelperFactory(SupportOpenHelperFactory(key)).build()
        var db = open()
        try {
            val profile = ProfileRepository(db.profileDao).update("Situation", "Documents", "PRIVATE",
                setOf(ProfileRepository.FIELD_SITUATION_SUMMARY))
            val contacts = ContactRepository(db.contactDao)
            val kept = contacts.add("Keep", "+15555550123", "Friend", sosRecipient = true)
            val deleted = contacts.add("Delete", "+15555550124", "Friend", sosRecipient = true)
            val edited = kept.copy(name = "Edited", email = "edited@example.test")
            contacts.update(edited)
            contacts.remove(deleted.id)
            db.close()
            db = open()
            assertEquals(profile, ProfileRepository(db.profileDao).get())
            val reopened = ContactRepository(db.contactDao)
            assertEquals(edited, reopened.get(kept.id))
            assertNull(reopened.get(deleted.id))
            assertEquals(listOf(edited), reopened.sosRecipients())
        } finally { db.close(); key.fill(0); context.deleteDatabase(filename) }
    }
}
