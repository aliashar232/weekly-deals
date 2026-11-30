package ca.weeklydeals.app.ui.logitnow

import android.net.Uri
import java.io.File

/**
 * A photo chosen for a saved "Log it now" entry, waiting to be attached (#125). Holds only the
 * entry id and where the picture is: [file] is the private SecureCapture cache file for camera
 * photos (deleted after attaching), or null for the photo picker.
 */
data class PendingEntryPhoto(val noteId: String, val uri: Uri, val file: File?)
