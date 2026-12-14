package io.github.kanakaiah.remora.ui.reader

import io.github.kanakaiah.remora.data.db.ChapterProgressEntity
import io.github.kanakaiah.remora.data.model.*

/** Canonical navigation shared by silent reading and service-owned speech. */
fun adjacentReadingChapter(books: List<Book>, bookId: Int, chapter: Int, direction: Int): ReadingPosition? {
    require(direction == -1 || direction == 1)
    val ordered = books.sortedBy { it.id }
    val index = ordered.indexOfFirst { it.id == bookId }
    if (index < 0 || chapter !in 1..ordered[index].chapters) return null
    val next = chapter + direction
    if (next in 1..ordered[index].chapters) return ReadingPosition(bookId, next)
    return ordered.getOrNull(index + direction)?.let { ReadingPosition(it.id, if (direction > 0) 1 else it.chapters) }
}

data class ReaderChapter(
    val book: Book,
    val chapter: Int,
    val version: String,
    val verses: List<Verse>,
    val paragraphBreaks: Set<Int> = emptySet(),
    val crossRefCounts: Map<Int, Int> = emptyMap(),
    val otQuotes: Set<Int> = emptySet(),
    val anchor: ChapterAnchor? = null,
    val progress: ChapterProgressEntity? = null,
    val memorized: Set<Int> = emptySet()
) {
    val key: String get() = "${book.id}:$chapter"
    val position: ReadingPosition get() = ReadingPosition(book.id, chapter)
}

/** Five chapters at most; stable keys let LazyColumn retain its visible scroll anchor. */
internal fun boundedChapterWindow(chapters: List<ReaderChapter>, focus: ReadingPosition): List<ReaderChapter> {
    val sorted = chapters.distinctBy { it.key }.sortedWith(compareBy({ it.book.id }, { it.chapter }))
    val center = sorted.indexOfFirst { it.book.id == focus.bookId && it.chapter == focus.chapter }.coerceAtLeast(0)
    val start = (center - 2).coerceAtLeast(0).coerceAtMost((sorted.size - 5).coerceAtLeast(0))
    return sorted.drop(start).take(5)
}

internal fun mergeReadingWindow(window: List<ReaderChapter>, loaded: ReaderChapter, books: List<Book>): List<ReaderChapter> {
    val connected = window.any { it.key == loaded.key ||
        adjacentReadingChapter(books, it.book.id, it.chapter, 1) == loaded.position ||
        adjacentReadingChapter(books, it.book.id, it.chapter, -1) == loaded.position }
    return if (connected) boundedChapterWindow(window.filterNot { it.key == loaded.key } + loaded, loaded.position) else listOf(loaded)
}

internal data class ReaderStreamItem(val chapter: ReaderChapter, val paragraph: ReaderParagraph? = null, val footer: Boolean = false) {
    val key: String get() = "${chapter.key}:${paragraph?.id ?: if (footer) "end" else "heading"}"
}

internal fun readerStream(chapters: List<ReaderChapter>): List<ReaderStreamItem> = chapters.flatMap { chapter ->
    listOf(ReaderStreamItem(chapter)) + ParagraphBuilder.buildParagraphs(chapter.verses,
        chapter.paragraphBreaks, chapter.book.id == 19, chapter.version).map { ReaderStreamItem(chapter, it) } +
        ReaderStreamItem(chapter, footer = true)
}
