package ca.weeklydeals.app.ui.dashboard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import ca.weeklydeals.app.data.local.entity.NoteEntity
import ca.weeklydeals.app.data.repository.*
import ca.weeklydeals.app.ui.entries.SharingDialog
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

@Composable
internal fun JournalBackupTools(repository: NoteRepository, exit: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Encrypted journal backup") }
    if (!open) return
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var reviewed by remember { mutableStateOf<List<NoteEntity>?>(null) }
    fun runJob(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Couldn’t complete the backup operation. Check the file and passphrase." }
            finally { busy = false }
        }
    }
    fun access(uri: Uri, saving: Boolean) = runJob {
        val secret = password.toCharArray()
        password = ""
        try {
            if (saving) {
                withContext(Dispatchers.IO) {
                    val file = JournalBackup.encode(repository.observeAll().first(), secret)
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(file) }
                }
                message = "Encrypted backup saved."
            } else {
                val rows = withContext(Dispatchers.IO) {
                    val bytes = requireNotNull(resolver.openInputStream(uri)).use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            require(out.size() + read <= JournalBackup.MAX_BYTES)
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }
                    JournalBackup.decode(bytes, secret)
                }
                val present = repository.observeAll().first().associateBy { it.id }
                val newRows = rows.filter { it.id !in present }
                val unchanged = rows.count { present[it.id]?.copy(shared = false) == it }
                val conflicts = rows.size - newRows.size - unchanged
                reviewed = newRows
                message = "${newRows.size} new · $unchanged duplicates · $conflicts existing entries with different text. Existing entries stay as they are."
            }
        } finally { secret.fill('\u0000') }
    }
    val output = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) access(uri, true)
    }
    val input = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) access(uri, false)
    }
    SharingDialog("Encrypted journal backup", { open = false }, exit) {
        Text("Back up note and incident text. Photos and sharing permissions stay on this device. Keep your passphrase to open the file later.")
        OutlinedTextField(password, { password = it.take(256) }, label = { Text("Backup passphrase (12+ characters)") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button(enabled = !busy && password.length >= 12, onClick = { reviewed = null; output.launch("backup.wdjb") }) { Text("Create backup") }
        OutlinedButton(enabled = !busy && password.length >= 12, onClick = { reviewed = null; input.launch(arrayOf("*/*")) }) { Text("Preview backup file") }
        if (busy) CircularProgressIndicator()
        if (message.isNotBlank()) Text(message)
        reviewed?.let { rows ->
            rows.take(12).forEach { Text(it.title.ifBlank { it.body.take(60) }) }
            Button(enabled = rows.isNotEmpty() && !busy, onClick = { runJob {
                val count = repository.restoreMissing(rows)
                reviewed = null
                message = "$count new entries restored."
            } }) { Text("Restore new entries") }
        }
    }
}
