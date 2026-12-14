package io.github.kanakaiah.remora.data.model

data class UserMemoryVerse(
    val id: Long = 0,
    val bookId: Int,
    val bookKey: String = "",
    val bookNameEn: String = "",
    val bookNameTe: String = "",
    val bookNameTa: String? = null,
    val chapter: Int,
    val verse: Int,
    val endVerse: Int? = null,
    val textTe: String? = null,
    val textEn: String? = null,
    val textTa: String? = null,
    val status: String = "learning", // "learning" or "memorized"
    val repetition: Int = 0,
    val interval: Int = 1,
    val efactor: Double = 2.5,
    val nextDueDate: Long = 0L,
    val createdAt: Long = 0L,
    val lapses: Int = 0,
    val attempts: Int = 0,
    val topicIds: List<String> = emptyList(),
    val keyword: String? = null
) {
    val verseRef: String
        get() = if (endVerse != null && endVerse > verse) "$chapter:$verse-$endVerse" else "$chapter:$verse"

    fun fullRef(isEnglish: Boolean): String {
        val name = if (isEnglish) bookNameEn else bookNameTe
        return "$name $verseRef"
    }
}
