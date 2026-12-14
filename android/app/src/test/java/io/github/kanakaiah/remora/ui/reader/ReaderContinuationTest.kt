package io.github.kanakaiah.remora.ui.reader

import io.github.kanakaiah.remora.data.model.*
import org.junit.Assert.*
import org.junit.Test

class ReaderContinuationTest {
    private val genesis = Book(1, "genesis", "Genesis", "", null, "OT", "", 50)
    private val exodus = Book(2, "exodus", "Exodus", "", null, "OT", "", 40)
    private val jude = Book(65, "jude", "Jude", "", null, "NT", "", 1)
    private val revelation = Book(66, "revelation", "Revelation", "", null, "NT", "", 22)
    private val books = listOf(revelation, exodus, genesis, jude)

    @Test fun canonicalBoundariesWorkInBothDirectionsWithoutWrapping() {
        assertEquals(ReadingPosition(2, 1), adjacentReadingChapter(books, 1, 50, 1))
        assertEquals(ReadingPosition(1, 50), adjacentReadingChapter(books, 2, 1, -1))
        assertEquals(ReadingPosition(66, 1), adjacentReadingChapter(books, 65, 1, 1))
        assertEquals(ReadingPosition(65, 1), adjacentReadingChapter(books, 66, 1, -1))
        assertNull(adjacentReadingChapter(books, 1, 1, -1))
        assertNull(adjacentReadingChapter(books, 66, 22, 1))
        assertNull(adjacentReadingChapter(books, 1, 51, 1))
    }

    @Test fun longReadingWindowIsBoundedAndKeysRemainStable() {
        fun chapter(n: Int) = ReaderChapter(genesis, n, "BSB", listOf(Verse(n.toLong(), 1, n, 1, null, "Verse $n")))
        var window = listOf(chapter(1))
        for (n in 2..50) {
            val old = readerStream(window).associateBy { it.key }
            window = boundedChapterWindow(window + chapter(n), ReadingPosition(1, n - 1))
            assertTrue(window.size <= 5)
            assertTrue(window.any { it.chapter == n })
            assertTrue(window.any { it.chapter == n - 1 })
            readerStream(window).filter { it.key in old }.forEach { assertEquals(old[it.key], it) }
        }
        assertEquals(5, window.size)
        assertEquals(window.size, window.distinctBy { it.key }.size)
        val disconnected = ReaderChapter(revelation, 22, "BSB", emptyList())
        assertEquals(listOf(disconnected), mergeReadingWindow(window, disconnected, books))
    }

    @Test fun savedVerseRemainsBackwardCompatibleWithChapterOnlyPositions() {
        assertEquals(ReadingPosition(43, 3), ReadingPosition.decode("43:3"))
        assertEquals("43:3", ReadingPosition(43, 3).encode())
        assertEquals(ReadingPosition(43, 3, 16), ReadingPosition.decode(ReadingPosition(43, 3, 16).encode()))
        listOf("1:1:0", "1:1:no", "1:1:1:1", "0:1", "1:-1").forEach { assertNull(ReadingPosition.decode(it)) }
    }
}
