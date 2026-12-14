package io.github.kanakaiah.remora

import androidx.test.platform.app.InstrumentationRegistry
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.db.UserDatabaseHelper
import io.github.kanakaiah.remora.data.repository.BibleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KeyCollectionImportTest {
    @Test fun repair129PassagesImportsAllBooksAndBothPhilemonReferences() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".uitest"))
        val repository = BibleRepository(context)
        val savedData = repository.exportUserDataJson()
        repository.clearAllUserData()
        try {
            repository.saveAppSettings(repository.getAppSettings().copy(bibleVersion = "BSB"))
            val entries = BibleDatabaseHelper(context).getPresetVerseEntries("key_verses_66")
            assertEquals(207, entries.size)
            val legacy = entries.filter { it.bookId !in 18..39 && !(it.bookId == 57 && it.startVerse == 16) }
            assertEquals(129, legacy.size)
            legacy.forEach { repository.addUserVerse(it.bookId, it.chapter, it.startVerse, it.endVerse) }
            val userDb = UserDatabaseHelper.getInstance(context)
            val id = userDb.getUserVerses().first().id
            repository.gradeUserVerse(id, 4)
            val before = userDb.getUserVerses().single { it.id == id }
            assertEquals(78, repository.addPresetCollection("key_verses_66"))
            val verses = userDb.getUserVerses()
            assertEquals(207, verses.size)
            assertEquals((1..66).toSet(), verses.map { it.bookId }.toSet())
            assertEquals(before, verses.single { it.id == id })
            val topic = repository.getTopics().single { it.name == "Key Verses (66 Books)" }
            assertTrue(verses.all { topic.id in userDb.getTopicIdsForVerse(it.id) })
            assertTrue(verses.any { it.bookId == 57 && it.verse == 16 })
            assertEquals(0, repository.addPresetCollection("key_verses_66"))
        } finally {
            check(repository.restoreUserDataJson(savedData))
        }
    }
}
