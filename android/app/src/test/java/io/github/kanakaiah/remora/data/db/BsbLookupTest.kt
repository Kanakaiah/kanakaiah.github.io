package io.github.kanakaiah.remora.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.repository.BibleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class BsbLookupTest {
    @Test fun notesAreExcludedAndSearchUsesCorrectedText() {
        val db = BibleDatabaseHelper.getInstance(ApplicationProvider.getApplicationContext<Context>())
        val verse3 = db.getVerses(43, 3).first { it.verse == 3 }
        val text = db.bsbTextForLookup(43, 3, 3, verse3.textEn)!!
        assertTrue(text.contains("born again"))
        assertFalse(text.contains("born from above"))
        assertFalse(db.searchVersesInVersion("born from above", "BSB").any { it.bookId == 43 && it.chapter == 3 && it.verse == 3 })
        assertTrue(db.searchVersesInVersion("only Son", "BSB").any { it.bookId == 43 && it.chapter == 3 && it.verse == 16 })
        val chapter = runBlocking { BibleRepository(db).getLookupChapter(43, 3, "BSB")!! }
        assertTrue(chapter.size == 36)
        assertFalse(chapter.first { it.verse == 3 }.textEn!!.contains("born from above"))
    }
}
