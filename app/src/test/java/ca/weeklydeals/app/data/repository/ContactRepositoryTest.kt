package ca.weeklydeals.app.data.repository

import androidx.room.Room
import ca.weeklydeals.app.data.local.DealsDatabase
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContactRepositoryTest {

    private lateinit var db: DealsDatabase
    private lateinit var repository: ContactRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), DealsDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ContactRepository(db.contactDao)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `add with sosRecipient true is returned by sosRecipients`() = runTest {
        val contact = repository.add(
            name = "Alex",
            phoneE164 = "+15551234567",
            relationship = "Friend",
            sosRecipient = true,
        )

        assertTrue(contact.sosRecipient)
        assertTrue(repository.get(contact.id)!!.sosRecipient)
        assertEquals(listOf(contact.id), repository.sosRecipients().map { it.id })
    }

    @Test
    fun `add defaults sosRecipient to false`() = runTest {
        val contact = repository.add(name = "Sam", phoneE164 = "+15557654321", relationship = "Sister")

        assertFalse(repository.get(contact.id)!!.sosRecipient)
        assertTrue(repository.sosRecipients().isEmpty())
    }
}
