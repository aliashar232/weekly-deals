package ca.weeklydeals.app.data.documents

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Temporary file handling for "Take a photo" in Documents (story 117). The camera writes only to
 * this app's private cache folder, never to the gallery or MediaStore. The picture is then imported
 * into the encrypted document store and the temporary file is deleted straight away.
 */
object SecureCapture {
    const val FOLDER = "capture"
    private const val SUFFIX = ".jpg"

    fun authority(context: Context): String = context.packageName + ".securecapture"

    private fun folder(cacheDir: File): File = File(cacheDir, FOLDER)

    /** A new empty temporary file with a neutral name, inside the private capture folder. */
    fun newCaptureFile(cacheDir: File, now: Long = System.currentTimeMillis()): File {
        val dir = folder(cacheDir)
        check(dir.isDirectory || dir.mkdirs()) { "Could not prepare the capture folder." }
        return File.createTempFile("photo-$now-", SUFFIX, dir)
    }

    fun uriFor(context: Context, file: File): Uri = FileProvider.getUriForFile(context, authority(context), file)

    /** Deletes every leftover capture. Safe to call at any time, including when the folder is missing. */
    fun purge(cacheDir: File) {
        folder(cacheDir).listFiles()?.forEach { it.delete() }
    }

    /** True when [file] is a capture inside the private folder (so only those are ever deleted). */
    fun isCapture(cacheDir: File, file: File): Boolean =
        file.canonicalFile.parentFile == folder(cacheDir).canonicalFile
}
