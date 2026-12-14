package io.github.kanakaiah.remora.ui.practice

import android.icu.text.BreakIterator
import java.util.Locale

/** Conservative fallback: complete sentences, never automatic breaks at every comma. */
internal fun studyThoughts(text: String): List<String> {
    if (text.isBlank()) return listOf(text)
    val iterator = BreakIterator.getSentenceInstance(Locale.forLanguageTag("en-u-ss-standard"))
    iterator.setText(text)
    val parts = mutableListOf<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        val part = text.substring(start, end)
        if (parts.lastOrNull()?.trimEnd()?.endsWith("St.") == true) parts[parts.lastIndex] += part else parts += part
        start = end
        end = iterator.next()
    }
    return parts.ifEmpty { listOf(text) }
}

/** Keep vowel signs and other combining characters attached to the initial. */
internal fun initialCue(word: String): String {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(word)
    var start = iterator.first()
    var end = iterator.next()
    val out = StringBuilder()
    var found = false
    while (end != BreakIterator.DONE) {
        val cluster = word.substring(start, end)
        if (cluster.any { it.isLetterOrDigit() }) { if (!found) out.append(cluster); found = true } else out.append(cluster)
        start = end
        end = iterator.next()
    }
    return out.toString()
}
