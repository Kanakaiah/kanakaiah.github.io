package io.github.kanakaiah.remora

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LookupVersionSearchTest {
    @Test fun bsbLookupExcludesFootnotesAndHeadings() {
        val db = BibleDatabaseHelper.getInstance(ApplicationProvider.getApplicationContext())
        val verse3 = db.getVerses(43, 3).first { it.verse == 3 }
        val clean = db.bsbTextForLookup(43, 3, 3, verse3.textEn)!!
        assertTrue(clean.contains("born again"))
        assertFalse(clean.contains("born from above"))
        assertFalse(db.searchVersesInVersion("born from above", "BSB").any { it.bookId == 43 && it.chapter == 3 && it.verse == 3 })
        assertTrue(db.searchVersesInVersion("only Son", "BSB").any { it.bookId == 43 && it.chapter == 3 && it.verse == 16 })
        val verse21 = db.getVerses(43, 3).first { it.verse == 21 }
        assertFalse(db.bsbTextForLookup(43, 3, 21, verse21.textEn)!!.contains("John’s Testimony about Jesus"))
    }

    @Test fun bundledSearchUsesOnlySelectedTranslation() {
        val db = BibleDatabaseHelper.getInstance(ApplicationProvider.getApplicationContext())
        val examples = listOf(
            "BSB" to "Nicodemus",
            "TELIRV" to "నికోదేము",
            "TBSI" to "நிக்கொதேமு"
        )
        for ((version, word) in examples) {
            val results = db.searchVersesInVersion(word, version)
            assertTrue("$version should find John 3:1", results.any { it.bookId == 43 && it.chapter == 3 && it.verse == 1 })
            for ((otherVersion, _) in examples.filter { it.first != version }) {
                assertFalse("$otherVersion must not match $version text", db.searchVersesInVersion(word, otherVersion).any { it.bookId == 43 && it.chapter == 3 && it.verse == 1 })
            }
        }
    }
}
