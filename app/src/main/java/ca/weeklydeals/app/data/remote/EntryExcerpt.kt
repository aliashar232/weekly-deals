package ca.weeklydeals.app.data.remote

import ca.weeklydeals.app.data.local.entity.NoteType
import java.text.BreakIterator
import java.util.Locale

/** The exact text sent to one contact. This never contains photos or a link to the local record. */
data class SharedEntry(
    val id: String,
    val type: NoteType,
    val title: String,
    val body: String,
    val isExcerpt: Boolean = false,
)

/** Split paragraphs independently so even unpunctuated journal lists can be shared a line at a time. */
fun shareableSentences(body: String): List<String> = buildList {
    val iterator = BreakIterator.getSentenceInstance(Locale.getDefault())
    for (line in body.lineSequence()) {
        iterator.setText(line)
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val sentence = line.substring(start, end).trim()
            if (sentence.isNotEmpty()) add(sentence)
            start = end
            end = iterator.next()
        }
    }
}

/** Selections belong to a particular source body. A stale or empty selection cannot become a full share. */
fun SharedEntry.excerpt(sentences: List<String>, selected: Set<Int>): SharedEntry? {
    if (selected.isEmpty() || selected.any { it !in sentences.indices }) return null
    if (sentences != shareableSentences(body)) return null
    val selectedBody = sentences.filterIndexed { index, _ -> index in selected }.joinToString("\n")
    return copy(title = "", body = selectedBody, isExcerpt = true)
}
