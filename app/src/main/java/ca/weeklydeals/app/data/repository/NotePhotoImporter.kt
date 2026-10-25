package ca.weeklydeals.app.data.repository

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes and downsizes a picked image before it enters the encrypted notes database. */
public object NotePhotoImporter {
    private const val MAX_DIMENSION = 1_600

    public suspend fun read(contentResolver: ContentResolver, id: String, uri: Uri): NotePhotoInput =
        withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The selected file is not a readable photo." }

            val sampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight)
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: error("Could not read the selected photo.")

            try {
                var compressed = ByteArray(0)
                for (quality in intArrayOf(88, 78, 68, 58, 48)) {
                    val output = ByteArrayOutputStream()
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                        "Could not prepare the selected photo."
                    }
                    compressed = output.toByteArray()
                    if (compressed.size <= NoteRepository.MAX_PHOTO_BYTES) break
                    compressed.fill(0)
                }
                require(compressed.size in 1..NoteRepository.MAX_PHOTO_BYTES) {
                    "Choose a smaller photo and try again."
                }
                NotePhotoInput(id, NoteRepository.JPEG_MIME_TYPE, compressed)
            } finally {
                bitmap.recycle()
            }
        }

    private fun calculateSampleSize(width: Int, height: Int): Int {
        var sampleSize = 1
        while (width / sampleSize > MAX_DIMENSION || height / sampleSize > MAX_DIMENSION) {
            sampleSize *= 2
        }
        return sampleSize
    }
}
