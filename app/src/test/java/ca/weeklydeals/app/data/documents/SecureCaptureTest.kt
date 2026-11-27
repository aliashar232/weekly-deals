package ca.weeklydeals.app.data.documents

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecureCaptureTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun capture_file_lives_in_the_private_capture_folder() {
        val cache = temp.newFolder("cache")
        val file = SecureCapture.newCaptureFile(cache, now = 123L)
        assertTrue(file.isFile)
        assertEquals(File(cache, SecureCapture.FOLDER).canonicalFile, file.canonicalFile.parentFile)
        assertTrue(file.name.endsWith(".jpg"))
        assertTrue(SecureCapture.isCapture(cache, file))
    }

    @Test fun files_elsewhere_are_not_captures() {
        val cache = temp.newFolder("cache")
        val other = temp.newFile("elsewhere.jpg")
        assertFalse(SecureCapture.isCapture(cache, other))
    }

    @Test fun purge_removes_every_leftover() {
        val cache = temp.newFolder("cache")
        val a = SecureCapture.newCaptureFile(cache)
        val b = SecureCapture.newCaptureFile(cache)
        SecureCapture.purge(cache)
        assertFalse(a.exists())
        assertFalse(b.exists())
    }

    @Test fun purge_without_a_folder_is_harmless() {
        SecureCapture.purge(temp.newFolder("empty-cache"))
    }

    @Test fun two_captures_never_share_a_name() {
        val cache = temp.newFolder("cache")
        assertTrue(SecureCapture.newCaptureFile(cache, 1L).name != SecureCapture.newCaptureFile(cache, 1L).name)
    }
}
