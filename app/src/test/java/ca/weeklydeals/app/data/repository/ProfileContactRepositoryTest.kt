package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.local.entity.ProfileEntity
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileContactRepositoryTest {
    private lateinit var db: DealsDatabase
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries().build()
    }
    @After fun close() { db.close() }

    @Test fun profileStartsPrivateAndOnlySelectedValuesLeaveDevice() = runTest {
        val repository = ProfileRepository(db.profileDao)
        val private = repository.update("Situation", "Documents", "PRIVATE medical")
        assertEquals(emptySet<String>(), private.sharedFields)
        assertEquals(emptyMap<String, String>(), repository.sharedProjection(private))
        repository.share(ProfileRepository.FIELD_SITUATION_SUMMARY, true)
        assertEquals(mapOf("situationSummary" to "Situation"), repository.sharedProjection(repository.get()!!))
        repository.share(ProfileRepository.FIELD_SITUATION_SUMMARY, false)
        assertEquals(emptyMap<String, String>(), repository.sharedProjection(repository.get()!!))
        assertEquals("PRIVATE medical", repository.get()!!.medicalInfo)
    }

    @Test fun invalidProfileDoesNotOverwriteSavedRow() = runTest {
        val repository = ProfileRepository(db.profileDao)
        repository.update("Saved", "", "")
        try { repository.update("x".repeat(4001), "", ""); fail("Expected invalid length") }
        catch (_: IllegalArgumentException) { }
        try { repository.update("", "", "", setOf("unknown")); fail("Expected invalid field") }
        catch (_: IllegalArgumentException) { }
        assertEquals("Saved", repository.get()!!.situationSummary)
    }

    @Test fun contactEditPreservesIdentityPairingAndOtherContacts() = runTest {
        val repository = ContactRepository(db.contactDao)
        val contact = repository.add("Morgan", "+15555550123", "Friend", sosRecipient = true)
        val other = repository.add("Other", "+15555550124", "Family")
        repository.setPaired(contact.id, "paired-uid")
        val edited = repository.get(contact.id)!!.copy(name = "Updated", email = "updated@example.test")
        repository.update(edited)
        assertEquals(edited, repository.get(contact.id))
        assertEquals(other, repository.get(other.id))
        assertEquals(listOf(edited), repository.sosRecipients())
    }

    @Test fun addAndEditHaveIdenticalValidationAndDeletedContactCannotReturn() = runTest {
        val repository = ContactRepository(db.contactDao)
        val contact = repository.add("Morgan", "+15555550123", "Friend")
        listOf(contact.copy(name = " "), contact.copy(relationship = " "),
            contact.copy(phoneE164 = "+05555550123"), contact.copy(email = "invalid")).forEach { invalid ->
            try { repository.update(invalid); fail("Expected invalid edit") } catch (_: IllegalArgumentException) { }
            try { repository.add(invalid.name, invalid.phoneE164, invalid.relationship, invalid.email); fail("Expected invalid add") }
            catch (_: IllegalArgumentException) { }
        }
        assertEquals(contact, repository.get(contact.id))
        repository.remove(contact.id)
        try { repository.update(contact); fail("Expected unknown contact") } catch (_: IllegalArgumentException) { }
        assertNull(repository.get(contact.id))
    }

    @Test fun deletingSelectedContactAlsoRemovesItFromSosRecipients() = runTest {
        val repository = ContactRepository(db.contactDao)
        val removed = repository.add("Delete", "+15555550123", "Friend", sosRecipient = true)
        val retained = repository.add("Keep", "+15555550124", "Friend", sosRecipient = true)
        repository.remove(removed.id)
        assertNull(repository.get(removed.id))
        assertEquals(listOf(retained), repository.sosRecipients())
    }

    @Test fun addAndEditNormalizeCommonPhoneFormatsToTheSameStoredNumber() = runTest {
        val repository = ContactRepository(db.contactDao)
        val forms = listOf("7805551234", "780-555-1234", "(780) 555-1234", "+17805551234", "+1 (780) 555-1234", "1-780-555-1234")
        forms.forEach { phone ->
            val contact = repository.add("Morgan", phone, "Friend")
            assertEquals("+17805551234", contact.phoneE164)
            repository.update(contact.copy(phoneE164 = phone))
            assertEquals("+17805551234", repository.get(contact.id)!!.phoneE164)
        }
        listOf("780555123", "78055512345", "+1780555123", "1234567890", "7801551234", "780abc1234", "++17805551234").forEach {
            assertFalse(it, ContactRepository.validPhone(it))
        }
        assertEquals("+442079460123", ContactRepository.normalizePhone("+44 20 7946 0123"))
    }

    @Test fun emergencyAddressRemainsPrivateUntilSelectedAndIsRemovedOnUnshare() = runTest {
        val repository = ProfileRepository(db.profileDao)
        val private = repository.update("summary", "documents", "medical", emergencyAddress = "Test address")
        assertEquals("Test address", private.emergencyAddress)
        assertFalse(repository.sharedProjection(private).containsKey("emergencyAddress"))
        val shared = repository.update("summary", "documents", "medical", setOf("emergencyAddress"), emergencyAddress = "Updated address")
        assertEquals(mapOf("emergencyAddress" to "Updated address"), repository.sharedProjection(shared))
        repository.share("emergencyAddress", false)
        assertTrue(repository.sharedProjection(repository.get()!!).isEmpty())
        assertEquals("Updated address", repository.get()!!.emergencyAddress)
    }
}
