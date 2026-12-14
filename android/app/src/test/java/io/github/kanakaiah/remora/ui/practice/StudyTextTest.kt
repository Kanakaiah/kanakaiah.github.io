package io.github.kanakaiah.remora.ui.practice

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import io.github.kanakaiah.remora.data.model.UserMemoryVerse

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class StudyTextTest {
    @Test fun sentencesKeepCommasAndSemicolonsInContextWithoutChangingText() {
        val source = "In the beginning was the Word, and the Word was with God; and the Word was God. He was there."
        val parts = studyThoughts(source)
        assertEquals(source, parts.joinToString(""))
        assertEquals(2, parts.size)
        assertTrue(parts.first().contains("; and"))
    }
    @Test fun initialsKeepCombiningVowelsTogether() {
        assertEquals("దే,", initialCue("దేవుడు,"))
        assertEquals("ஆ.", initialCue("ஆதியில்."))
        assertEquals("B,", initialCue("Blessed,"))
    }
    @Test fun referenceAcceptsAbbreviationsButNotMissingRangeOrWrongBook() {
        val verse = UserMemoryVerse(bookId = 43, bookNameEn = "John", bookNameTe = "యోహాను", chapter = 3, verse = 16, endVerse = 17)
        assertTrue(referenceMatches("Jn 3:16-17", verse))
        assertTrue(referenceMatches("John 3:16–17", verse))
        assertFalse(referenceMatches("Jn 3:16", verse))
        assertFalse(referenceMatches("1 Jn 3:16-17", verse))
    }
}
