package io.github.kanakaiah.remora.ui.practice

import android.icu.text.BreakIterator
import java.util.Locale

/** Reading blocks at sentences, commas, and semicolons; preserve every source character. */
internal fun readingSentences(text: String): List<String> {
    val language = when {
        text.any { it in '\u0C00'..'\u0C7F' } -> "te"
        text.any { it in '\u0B80'..'\u0BFF' } -> "ta"
        else -> "en"
    }
    // ICU's standard suppression list keeps common abbreviations inside a sentence.
    val locale = Locale.forLanguageTag(if (language == "en") "en-u-ss-standard" else language)
    val iterator = BreakIterator.getSentenceInstance(locale)
    iterator.setText(text)
    val result = mutableListOf<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        // Retain source whitespace and punctuation; layout adds the visible separation.
        val slice = text.substring(start, end)
        // ICU's English list omits "St."; keep the scripture title with the name.
        val followsSaintTitle = language == "en" && result.isNotEmpty() &&
            Regex("\\bSt\\.$").containsMatchIn(result.last().trimEnd()) &&
            slice.trimStart().firstOrNull()?.isUpperCase() == true
        if (result.isNotEmpty() && (slice.isBlank() || result.last().isBlank() || followsSaintTitle)) {
            result[result.lastIndex] += slice
        } else {
            result += slice
        }
        start = end
        end = iterator.next()
    }
    return result.ifEmpty { listOf(text) }.flatMap(::readingClauses)
}

private fun readingClauses(text: String): List<String> {
    val blocks = mutableListOf<String>()
    var start = 0
    var index = 0
    while (index < text.length) {
        val punctuation = text[index]
        // Keep grouped numbers and numeric references together (for example 1,000).
        val numericComma = punctuation == ',' && text.getOrNull(index - 1)?.isDigit() == true &&
            text.getOrNull(index + 1)?.isDigit() == true
        if ((punctuation == ',' && !numericComma) || punctuation == ';') {
            var end = index + 1
            // Closing quotes and adjacent punctuation belong to the preceding phrase.
            while (end < text.length && text[end] in ",;.!?\"'\u201d\u2019)]") end++
            while (end < text.length && text[end].isWhitespace()) end++
            blocks += text.substring(start, end)
            start = end
            index = end
        } else {
            index++
        }
    }
    if (start < text.length) blocks += text.substring(start)
    return blocks.ifEmpty { listOf(text) }
}
