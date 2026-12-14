package io.github.kanakaiah.remora.data.model

/** One atomic value, independent of review session state and translation choice. */
data class ReadingPosition(val bookId: Int, val chapter: Int, val verse: Int? = null) {
    fun encode(): String = "$bookId:$chapter" + (verse?.let { ":$it" } ?: "")

    companion object {
        const val STORAGE_KEY = "reader_position"

        fun decode(value: String?): ReadingPosition? {
            val parts = value?.split(':') ?: return null
            if (parts.size !in 2..3) return null
            val book = parts[0].toIntOrNull() ?: return null
            val chapter = parts[1].toIntOrNull() ?: return null
            val verse = if (parts.size == 3) parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return null else null
            return if (book > 0 && chapter > 0) ReadingPosition(book, chapter, verse) else null
        }
    }
}
