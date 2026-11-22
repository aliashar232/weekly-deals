package ca.weeklydeals.app.ui.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import ca.weeklydeals.app.ui.entries.ShareChoice
import ca.weeklydeals.app.ui.entries.SharingDialog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun timelineGroups(entries: List<JournalEntryUiModel>, zone: ZoneId) =
    entries.sortedWith(compareBy<JournalEntryUiModel> { it.createdAt }.thenBy { it.id })
        .groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }

@Composable
internal fun JournalTimeline(entries: List<JournalEntryUiModel>, quickExit: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Private timeline") }
    if (!open) return
    val zone = ZoneId.systemDefault()
    val groups = remember(entries, zone) { timelineGroups(entries, zone) }
    var day by remember { mutableStateOf<LocalDate?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var preview by remember { mutableStateOf(false) }
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val count = entries.count { it.id in selected }
    SharingDialog(if (preview) "Your chronological summary" else "Private timeline", { open = false }, quickExit) {
        if (groups.isEmpty()) Text("Your notes and incidents will appear here by date.")
        if (!preview && groups.isNotEmpty()) {
            var menu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { menu = true }) { Text(day?.format(dateFormat) ?: "All dates") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("All dates") }, onClick = { day = null; menu = false })
                    groups.keys.reversed().forEach { date ->
                        DropdownMenuItem(text = { Text(date.format(dateFormat)) }, onClick = { day = date; menu = false })
                    }
                }
            }
            Text("Select entries from any date to preview together. Your summary stays on this device.")
        }
        for ((date, records) in groups) {
            val visible = if (preview) records.filter { it.id in selected } else records.filter { day == null || day == date }
            if (visible.isEmpty()) continue
            Text(date.format(dateFormat), style = MaterialTheme.typography.titleMedium)
            visible.forEach { record ->
                if (preview) {
                    Text(record.title, style = MaterialTheme.typography.titleSmall)
                    Text(record.body)
                } else ShareChoice(record.title.ifBlank { record.body.take(60) }, record.id in selected) {
                    selected = if (record.id in selected) selected - record.id else selected + record.id
                }
            }
        }
        if (preview) TextButton(onClick = { preview = false }) { Text("Edit selection") }
        else Button(enabled = count > 0, onClick = { preview = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Preview selected entries ($count)")
        }
    }
}
