package ca.weeklydeals.app.data.remote

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AndroidConversationMessageCipherTest {
    @Test
    fun pairedDevicesCanExchangeCiphertextButOtherConversationCannotReadIt() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nonce = UUID.randomUUID().toString()
        val alice = AndroidConversationMessageCipher(context) { "alice-$nonce" }
        val bob = AndroidConversationMessageCipher(context) { "bob-$nonce" }
        val conversationId = "conversation-$nonce"
        alice.rememberPeerKey(conversationId, bob.publicKeyForCurrentUser())
        bob.rememberPeerKey(conversationId, alice.publicKeyForCurrentUser())

        val message = "The phrase is bluebird."
        val encrypted = alice.encrypt(conversationId, message)
        assertNotEquals(message, encrypted)
        assertEquals(message, bob.decrypt(conversationId, encrypted))

        val reply = bob.encrypt(conversationId, "I understand.")
        assertEquals("I understand.", alice.decrypt(conversationId, reply))
        assertThrows(IllegalStateException::class.java) {
            runBlocking { bob.decrypt("another-conversation", encrypted) }
        }
        Unit
    }
}
