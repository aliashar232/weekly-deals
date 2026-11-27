package ca.weeklydeals.app.data.duress

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ClipboardWiperTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val clipboard = context.getSystemService(ClipboardManager::class.java)

    @Test
    fun `wipe removes what the app copied`() {
        clipboard.setPrimaryClip(ClipData.newPlainText("number", "+17805550123"))
        assertTrue(clipboard.hasPrimaryClip())

        ClipboardWiper(context).wipe()

        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
        assertFalse("+17805550123" in text)
    }

    @Test
    fun `wipe without a clipboard is harmless`() {
        ClipboardWiper(null).wipe()
    }
}
