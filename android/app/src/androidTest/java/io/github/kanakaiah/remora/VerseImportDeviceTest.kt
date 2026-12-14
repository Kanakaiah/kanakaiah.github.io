package io.github.kanakaiah.remora

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.LargeTest
import io.github.kanakaiah.remora.data.db.UserDatabaseHelper
import io.github.kanakaiah.remora.data.repository.BibleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Live translation acceptance check: requires internet and the isolated test app. */
@LargeTest
class VerseImportDeviceTest {
    @Test fun lsbExamplesAndUncachedCollectionUseCleanTextAndReportDownloads() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".uitest")) { "Run only with -PisolatedUiTests=true" }
        val repository = BibleRepository(context)
        val originalSettings = repository.getAppSettings()
        repository.clearAllUserData()
        try {
            repository.saveAppSettings(originalSettings.copy(bibleVersion = "LSB"))
            val cases = listOf(
                Triple(19, 14, "The wicked fool"),
                Triple(19, 32, "How blessed"),
                Triple(43, 1, "In the beginning")
            )
            for ((book, chapter, beginning) in cases) {
                val end = if (chapter == 32) 2 else 1
                val verses = repository.fetchVerseRange("LSB", book, chapter, 1, end)
                assertEquals("Live LSB passage available", end, verses.size)
                assertTrue(verses.first().second.startsWith(beginning))
                repository.addUserVerse(book, chapter, 1, end.takeIf { it > 1 })
                val saved = repository.getUserMemoryVerses().first { it.bookId == book && it.chapter == chapter }
                assertEquals(verses.joinToString(" ") { it.second }, saved.textEn)
            }
            repository.clearAllUserData()
            assertEquals(74, repository.addPresetCollection("well_known"))
            val progress = mutableListOf<Pair<Int, Int>>()
            val started = System.currentTimeMillis()
            val library = repository.getUserMemoryVerses { current, total -> progress.add(current to total) }
            assertEquals(74, library.size)
            assertTrue("Uncached import must report download progress", progress.isNotEmpty())
            assertEquals(0, progress.first().first)
            val total = progress.first().second
            assertEquals((0..total).toList(), progress.map { it.first })
            assertTrue(library.all { !it.textEn.isNullOrBlank() && !it.textEn!!.contains("<b>") })
            val keys = library.flatMap { passage ->
                (passage.verse..(passage.endVerse ?: passage.verse)).map { Triple(passage.bookId, passage.chapter, it) }
            }.distinct()
            assertEquals("Every passage must have selected-version text cached", keys.size,
                UserDatabaseHelper.getInstance(context).getCachedVerseTexts("LSB", keys).size)
            android.util.Log.i("VerseImportCheck", "74 unique passages from 75 entries; $total chapters; ${System.currentTimeMillis() - started}ms")
        } finally {
            repository.clearAllUserData()
            repository.saveAppSettings(originalSettings)
        }
    }
}
