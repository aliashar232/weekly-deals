package ca.weeklydeals.app.data.onboarding

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
import ca.weeklydeals.app.data.repository.ContactRepository
import ca.weeklydeals.app.data.repository.ProfileRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Backlog 56.3: setup answers and progress live only in the encrypted database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomOnboardingRepositoryTest {
    private lateinit var db: DealsDatabase
    private lateinit var profiles: ProfileRepository
    private lateinit var contacts: ContactRepository
    private lateinit var repository: RoomOnboardingRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java).allowMainThreadQueries().build()
        profiles = ProfileRepository(db.profileDao)
        contacts = ContactRepository(db.contactDao)
        repository = RoomOnboardingRepository(db.onboardingDao, profiles, contacts)
    }

    @After fun tearDown() { db.close() }

    @Test fun aNewAccountStartsSetupAtTheFirstStep() = runTest {
        assertEquals(OnboardingProgress(), repository.load())
    }

    @Test fun anAccountWithProfileAnswersIsTreatedAsFinished() = runTest {
        profiles.update(situationSummary = "", documentsToGather = "", medicalInfo = "Test allergy")

        assertTrue(repository.load().finished)
    }

    @Test fun anAccountWithContactsIsTreatedAsFinished() = runTest {
        contacts.add(name = "Sam Rivera", phoneE164 = "+17805550142", relationship = "Friend")

        assertTrue(repository.load().finished)
    }

    @Test fun theFirstDecisionIsKeptEvenAfterSetupAddsContacts() = runTest {
        assertFalse(repository.load().finished)
        repository.addContact("Sam Rivera", "780-555-0142", "Friend")

        assertFalse(repository.load().finished)
    }

    @Test fun progressSurvivesAndIsClampedToKnownSteps() = runTest {
        repository.load()
        repository.saveProgress(OnboardingProgress(step = 2, savedForLater = true))
        assertEquals(2, repository.load().step)
        assertTrue(repository.load().savedForLater)

        repository.saveProgress(OnboardingProgress(step = 99))
        assertEquals(RoomOnboardingRepository.LAST_STEP, repository.load().step)
    }

    @Test fun theSituationGoesOnTheProfileWithoutTouchingOtherFieldsOrSharing() = runTest {
        profiles.update(situationSummary = "", documentsToGather = "", medicalInfo = "Test allergy", sharedFields = setOf("medicalInfo"))

        repository.saveSituation("Test situation")

        val profile = profiles.get()!!
        assertEquals("Test situation", profile.situationSummary)
        assertEquals("Test allergy", profile.medicalInfo)
        assertEquals(setOf("medicalInfo"), profile.sharedFields)
        assertEquals("Test situation", repository.load().situationSummary)
    }

    @Test fun documentsAreKeptAsTicksAndAsAReadableListOnTheProfile() = runTest {
        repository.saveDocuments(setOf("lease", "id", "unknown-key"), " In the blue folder ")

        val progress = repository.load()
        assertEquals(setOf("lease", "id"), progress.checkedDocuments)
        assertEquals(" In the blue folder ", progress.documentNotes)
        assertEquals("- ID or passport\n- Lease, mortgage or utility bills\nIn the blue folder", profiles.get()!!.documentsToGather)
    }

    @Test fun contactsAreValidatedAndSavedAsTrustedContacts() = runTest {
        repository.addContact("Sam Rivera", "780-555-0142", "Friend")
        assertTrue(runCatching { repository.addContact("No Phone", "555", "Friend") }.isFailure)

        val saved = contacts.observeAll().first().single()
        assertEquals("+17805550142", saved.phoneE164)
        assertEquals(listOf("Sam Rivera"), repository.contactNames())
    }
}
