package ca.weeklydeals.app.data.settings

import ca.weeklydeals.app.data.crypto.WrapKeyProvider
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test fun `theme survives reopening and keeps the other settings`() = runTest {
        val first = store()
        first.setLanguage(HiddenAppLanguage.SPANISH)
        first.setTriggerPhrase("blue sky")
        first.setTheme(HiddenAppTheme.DARK)
        val second = store()
        second.load()
        assertEquals(PrivateSettingsState(HiddenAppLanguage.SPANISH, "blue sky", HiddenAppTheme.DARK), second.state.value)
    }

    @Test fun `a file saved before dark mode keeps its settings and follows the phone`() = runTest {
        writeLegacyFile("es", "purple umbrella")
        val opened = store()
        opened.load()
        assertEquals(PrivateSettingsState(HiddenAppLanguage.SPANISH, "purple umbrella", HiddenAppTheme.SYSTEM), opened.state.value)
        opened.setTheme(HiddenAppTheme.LIGHT)
        val reopened = store()
        reopened.load()
        assertEquals(PrivateSettingsState(HiddenAppLanguage.SPANISH, "purple umbrella", HiddenAppTheme.LIGHT), reopened.state.value)
    }

    @Test fun `new store follows the phone theme`() = runTest {
        val first = store()
        first.load()
        assertEquals(HiddenAppTheme.SYSTEM, first.state.value.theme)
        assertEquals(HiddenAppTheme.SYSTEM, HiddenAppTheme.fromTag("unsupported"))
    }

    @Test fun `theme choice decides dark from the phone only when following it`() {
        assertTrue(HiddenAppTheme.SYSTEM.isDark(phoneIsDark = true))
        assertFalse(HiddenAppTheme.SYSTEM.isDark(phoneIsDark = false))
        assertTrue(HiddenAppTheme.DARK.isDark(phoneIsDark = false))
        assertFalse(HiddenAppTheme.LIGHT.isDark(phoneIsDark = true))
    }

    // 47.3: the satellite SOS message

    @Test fun `the SOS message survives reopening, keeps the other settings and is not stored in plain text`() = runTest {
        val first = store()
        first.setLanguage(HiddenAppLanguage.SPANISH)
        first.setTriggerPhrase("blue sky")
        first.setTheme(HiddenAppTheme.DARK)
        first.setSosMessage("Please check on me. Don't call my phone.")
        val second = store()
        second.load()
        assertEquals(
            PrivateSettingsState(HiddenAppLanguage.SPANISH, "blue sky", HiddenAppTheme.DARK, "Please check on me. Don't call my phone."),
            second.state.value,
        )
        assertFalse(file().readBytes().toString(Charsets.ISO_8859_1).contains("check on me"))
    }

    @Test fun `the SOS message is read from the file without loading first`() = runTest {
        assertNull(store().sosMessage())
        store().setSosMessage("I'm not safe. Please come to my location.")

        val locked = store()
        assertEquals("I'm not safe. Please come to my location.", locked.sosMessage())
        assertEquals("", locked.state.value.sosMessage)
    }

    @Test fun `the SOS message is normalised, and one that can't be sent never replaces the saved one`() = runTest {
        val first = store()
        first.setSosMessage("  Ven  pronto,   por favor.  Estoy en  mi  casa ")
        assertEquals("Ven pronto, por favor. Estoy en mi casa", first.state.value.sosMessage)
        first.setSosMessage("Llama al 911 por mí")
        assertEquals("Llama al 911 por mi", first.state.value.sosMessage)

        listOf("", "   ", "say \"hi\"", "S".repeat(101)).forEach {
            assertTrue(runCatching { first.setSosMessage(it) }.isFailure)
        }
        assertEquals("Llama al 911 por mi", store().sosMessage())
    }

    @Test fun `a file saved before the SOS message keeps its settings and has no message`() = runTest {
        writeLegacyFile("es", "purple umbrella", theme = "dark")
        val opened = store()
        opened.load()
        assertEquals(PrivateSettingsState(HiddenAppLanguage.SPANISH, "purple umbrella", HiddenAppTheme.DARK, ""), opened.state.value)
        assertNull(opened.sosMessage())
        opened.setSosMessage("SOS - I need help.")
        val reopened = store()
        reopened.load()
        assertEquals(PrivateSettingsState(HiddenAppLanguage.SPANISH, "purple umbrella", HiddenAppTheme.DARK, "SOS - I need help."), reopened.state.value)
    }

    /**
     * The version 1 format, or version 2 with a [theme], frozen here so a later format change
     * cannot strand old files.
     */
    private fun writeLegacyFile(language: String, phrase: String, theme: String? = null) {
        val secret = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use {
                it.writeUTF(language)
                it.writeUTF(phrase)
                theme?.let(it::writeUTF)
            }
        }.toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val ciphertext = cipher.doFinal(secret)
        DataOutputStream(file().outputStream()).use {
            it.writeInt(0x44505354)
            it.writeByte(if (theme == null) 1 else 2)
            it.writeByte(cipher.iv.size)
            it.write(cipher.iv)
            it.write(ciphertext)
        }
    }

    @Test fun `new store follows phone language`() = runTest {
        val first = store()
        first.load()
        assertEquals(HiddenAppLanguage.DEVICE, first.state.value.language)
        assertEquals(HiddenAppLanguage.DEVICE, HiddenAppLanguage.fromTag("unsupported"))
    }
}
