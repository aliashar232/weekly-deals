package ca.weeklydeals.app.data.settings

import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import java.io.File
import javax.crypto.KeyGenerator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrivateSettingsStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val keys = WrapKeyProvider { key }
    private fun file() = File(folder.root, PrivateSettingsStore.FILE_NAME)
    private fun store() = PrivateSettingsStore(file(), keys)

    @Test fun `language and phrase survive reopening without storing plaintext`() = runTest {
        val first = store()
        first.setTriggerPhrase("  purple   umbrella ")
        first.setLanguage(HiddenAppLanguage.SPANISH)
        val second = store()
        second.load()
        assertEquals(PrivateSettingsState(HiddenAppLanguage.SPANISH, "purple umbrella"), second.state.value)
        assertFalse(file().readBytes().toString(Charsets.ISO_8859_1).contains("purple umbrella"))
    }

    @Test fun `clearing phrase preserves language`() = runTest {
        val first = store()
        first.setLanguage(HiddenAppLanguage.ENGLISH)
        first.setTriggerPhrase("blue sky")
        first.clearTriggerPhrase()
        assertEquals(PrivateSettingsState(HiddenAppLanguage.ENGLISH, ""), first.state.value)
    }

    @Test fun `invalid phrases cannot overwrite a saved phrase`() = runTest {
        val first = store()
        first.setTriggerPhrase("blue sky")
        listOf("", "a", "123456", "blue!", "a".repeat(41)).forEach {
            assertTrue(runCatching { first.setTriggerPhrase(it) }.isFailure)
        }
        assertEquals("blue sky", first.state.value.triggerPhrase)
        assertTrue(PrivateSettingsStore.isValidTriggerPhrase("paraguas morado"))
        assertTrue(PrivateSettingsStore.isValidTriggerPhrase("été calme"))
    }

    @Test fun `tampered ciphertext is rejected without replacing the saved state`() = runTest {
        val first = store()
        first.setLanguage(HiddenAppLanguage.SPANISH)
        val bytes = file().readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file().writeBytes(bytes)
        assertTrue(runCatching { first.load() }.isFailure)
        assertEquals(HiddenAppLanguage.SPANISH, first.state.value.language)
    }

    @Test fun `new store follows phone language`() = runTest {
        val first = store()
        first.load()
        assertEquals(HiddenAppLanguage.DEVICE, first.state.value.language)
        assertEquals(HiddenAppLanguage.DEVICE, HiddenAppLanguage.fromTag("unsupported"))
    }
}
