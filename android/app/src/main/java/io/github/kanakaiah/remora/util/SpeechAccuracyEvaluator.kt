package io.github.kanakaiah.remora.util

enum class WordMatchStatus {
    MATCH,
    MISMATCH,
    UNREACHED
}

data class WordDiffItem(
    val word: String,
    val status: WordMatchStatus
)

object SpeechAccuracyEvaluator {

    /**
     * Normalizes a word by stripping non-letter/digit punctuation and lowercasing.
     * Supports both Latin and non-Latin alphabets (including Telugu Unicode characters).
     */
    fun normalize(word: String): String {
        return word.replace(Regex("[^\\p{L}\\p{M}\\p{Nd}]+"), "").lowercase()
    }

    /**
     * Calculates the word-by-word accuracy percentage (0 to 100) of spoken text
     * against target reference text, faithfully matching Remora's SpeechMode algorithm.
     */
    fun calculateAccuracy(spoken: String, target: String): Int {
        return CueUtils.scoreAttempt(target, spoken).accuracy
    }

    /**
     * Generates a diff item for each word in the target text:
     * - MATCH: Spoken token matches target token (green bold).
     * - MISMATCH: Spoken token does not match target token (red strikethrough).
     * - UNREACHED: Speaker stopped before reciting this word (muted).
     */
    fun generateWordDiff(spoken: String, target: String): List<WordDiffItem> {
        return CueUtils.scoreAttempt(target, spoken).words.map {
            WordDiffItem(it.word, when { it.ok -> WordMatchStatus.MATCH; it.missing -> WordMatchStatus.UNREACHED; else -> WordMatchStatus.MISMATCH })
        }
    }
}
