package io.github.kanakaiah.remora.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.db.UserDatabaseHelper
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class BibleRepositoryTest {

    private lateinit var context: Context
    private lateinit var repository: BibleRepository
    private lateinit var bibleDbHelper: BibleDatabaseHelper
    private lateinit var userDbHelper: UserDatabaseHelper

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        context.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
        val prefs = context.getSharedPreferences("user_db_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        bibleDbHelper = BibleDatabaseHelper(context)
        userDbHelper = UserDatabaseHelper(context)
        repository = BibleRepository(bibleDbHelper, userDbHelper)
    }

    @After
    fun tearDown() {
        if (::bibleDbHelper.isInitialized) bibleDbHelper.close()
        if (::userDbHelper.isInitialized) userDbHelper.close()
        context.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        context.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
    }

    @Test
    fun memoryRangesAndSavedVersesExcludeHeadings() = runTest {
        repository.saveAppSettings(repository.getAppSettings().copy(bibleVersion = "LSB"))
        val cases = listOf(
            Triple(19, 14, "<b>There Is No One Who Does Good</b><br/>For the choir director. Of David.The wicked fool says"),
            Triple(19, 32, "<b>You Forgave the Iniquity of My Sin</b><br/>Of David. A Maskil.How blessed is he"),
            Triple(43, 1, "<b>The Deity of Jesus Christ</b><br/>In the beginning was the Word")
        )
        for ((book, chapter, text) in cases) {
            userDbHelper.saveCachedVerses("LSB", book, chapter, listOf(
                io.github.kanakaiah.remora.data.model.Verse(book * 1000000L + chapter * 1000L + 1, book, chapter, 1, null, text),
                io.github.kanakaiah.remora.data.model.Verse(book * 1000000L + chapter * 1000L + 2, book, chapter, 2, null, "Second verse")
            ))
            repository.addUserVerse(book, chapter, 1, if (chapter == 32) 2 else null)
            val preview = repository.fetchVerseRange("LSB", book, chapter, 1, if (chapter == 32) 2 else 1).joinToString("\n\n") { it.second }
            assertFalse(preview.contains("<b>"))
            assertFalse(preview.contains("Of David"))
            val saved = repository.getUserMemoryVerses().first { it.bookId == book && it.chapter == chapter }
            assertEquals(preview, saved.textEn)
        }
    }

    @Test
    fun testRepositoryUserVerseLifecycle() = runTest {
        // Initially empty
        val initialVerses = repository.getUserMemoryVerses()
        assertTrue(initialVerses.isEmpty())

        // Add Genesis 1:1 (book_id = 1, chapter = 1, verse = 1)
        val added = repository.addUserVerse(1, 1, 1)
        assertTrue(added)

        val memoryVerses = repository.getUserMemoryVerses()
        assertEquals(1, memoryVerses.size)
        val v = memoryVerses[0]
        assertEquals(1, v.bookId)
        assertEquals("genesis", v.bookKey)
        assertEquals("Genesis", v.bookNameEn)
        assertEquals("ఆదికాండము", v.bookNameTe)
        assertEquals(1, v.chapter)
        assertEquals(1, v.verse)
        assertEquals("learning", v.status)
        assertNotNull("English text should be loaded from static db", v.textEn)
        assertNotNull("Telugu text should be loaded from static db", v.textTe)

        // Grade verse (score = 4)
        repository.gradeUserVerse(v.id, 4)
        val updated = repository.getUserMemoryVerses().first()
        assertEquals(1, updated.repetition)
        assertEquals(1, updated.interval)

        // Streak
        assertEquals(0, repository.getStreak())
        repository.setStreak(25)
        assertEquals(25, repository.getStreak())

        // Session state
        assertNull(repository.getSessionState("active_index"))
        repository.setSessionState("active_index", "3")
        assertEquals("3", repository.getSessionState("active_index"))

        // Remove verse
        repository.removeUserVerse(v.id)
        assertTrue(repository.getUserMemoryVerses().isEmpty())
    }

    @Test
    fun keyCollectionRepairsLegacyImportAcrossEveryBookWithoutResettingProgress() = runTest {
        repository.saveAppSettings(repository.getAppSettings().copy(bibleVersion = "BSB"))
        val entries = bibleDbHelper.getPresetVerseEntries("key_verses_66")
        assertEquals(207, entries.size)
        assertEquals((1..66).toSet(), entries.map { it.bookId }.toSet())
        assertEquals(207, repository.getPresetCollections().single { it.id == "key_verses_66" }.count)
        assertTrue(entries.any { it.bookId == 19 && it.chapter == 119 && it.startVerse == 11 })
        assertTrue(entries.any { it.bookId == 25 && it.chapter == 3 && it.startVerse == 22 && it.endVerse == 23 })
        assertTrue(entries.any { it.bookId == 57 && it.startVerse == 10 })
        assertTrue(entries.any { it.bookId == 57 && it.startVerse == 16 })
        val legacy = entries.filter { it.bookId !in 18..39 && !(it.bookId == 57 && it.startVerse == 16) }
        assertEquals(129, legacy.size)
        legacy.forEach { repository.addUserVerse(it.bookId, it.chapter, it.startVerse, it.endVerse) }
        val first = userDbHelper.getUserVerses().first()
        repository.gradeUserVerse(first.id, 4)
        val before = userDbHelper.getUserVerses().single { it.id == first.id }
        val progress = mutableListOf<Pair<Int, Int>>()
        assertEquals(78, repository.addPresetCollection("key_verses_66") { current, total -> progress += current to total })
        assertEquals(207 to 207, progress.last())
        assertEquals(207, userDbHelper.getUserVerses().size)
        assertEquals(before, userDbHelper.getUserVerses().single { it.id == first.id })
        val topic = repository.getTopics().single { it.name == "Key Verses (66 Books)" }
        assertTrue(userDbHelper.getUserVerses().all { topic.id in userDbHelper.getTopicIdsForVerse(it.id) })
        assertEquals(0, repository.addPresetCollection("key_verses_66"))
        assertEquals(207, userDbHelper.getUserVerses().size)
    }

    @Test
    fun invalidKeyReferenceFailsBeforeWritingAnyPassages() = runTest {
        bibleDbHelper.writableDatabase.execSQL("UPDATE guide_key_verses SET ref = 'invalid reference' WHERE id = (SELECT MAX(id) FROM guide_key_verses)")
        try {
            repository.addPresetCollection("key_verses_66")
            org.junit.Assert.fail("Malformed collection must not be partially imported")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message.orEmpty().contains("Cannot read key verse"))
        }
        assertTrue(userDbHelper.getUserVerses().isEmpty())
        assertTrue(repository.getTopics().isEmpty())
    }

    @Test
    fun testAddPresetCollection() = runTest {
        val collections = repository.getPresetCollections()
        assertTrue("Preset collections should not be empty", collections.isNotEmpty())

        val top100 = collections.find { it.id == "top100" } ?: collections.first()
        val inserted = repository.addPresetCollection(top100.id)
        assertTrue("Should have inserted preset verses", inserted > 0)

        val memoryVerses = repository.getUserMemoryVerses()
        assertEquals(inserted, memoryVerses.size)
        // Ensure book and verse texts are resolved
        val first = memoryVerses.first()
        assertTrue(first.bookNameEn.isNotEmpty())
    }

    @Test
    fun importingExistingPresetTagsOnlyItsPassagesInTheSelectedCollection() = runTest {
        val entries = bibleDbHelper.getPresetVerseEntries("top_100")
        assertTrue(entries.isNotEmpty())
        val keys = entries.map { Triple(it.bookId, it.chapter, it.startVerse) }.toSet()
        val unrelated = (1..31).map { Triple(1, 1, it) }.first { it !in keys && bibleDbHelper.getVerse(it.first, it.second, it.third) != null }
        val first = entries.first()
        repository.addUserVerse(first.bookId, first.chapter, first.startVerse, first.endVerse)
        repository.addUserVerse(unrelated.first, unrelated.second, unrelated.third)
        repository.addPresetCollection("top_100")
        val destination = repository.createTopic("Destination")
        val insertedAgain = repository.addPresetCollection("top_100", listOf(destination.id))
        assertEquals(0, insertedAgain)
        val verses = userDbHelper.getUserVerses()
        val matching = verses.first { it.bookId == first.bookId && it.chapter == first.chapter && it.verse == first.startVerse }
        val other = verses.first { it.bookId == unrelated.first && it.chapter == unrelated.second && it.verse == unrelated.third }
        assertTrue(userDbHelper.getTopicIdsForVerse(matching.id).contains(destination.id))
        assertFalse(userDbHelper.getTopicIdsForVerse(other.id).contains(destination.id))
    }

    @Test
    fun passagePreviewDoesNotSubstituteMissingTamilText() = runTest {
        val verse = bibleDbHelper.getVerse(1, 1, 1)!!
        val tamil = repository.fetchVerseRange("TBSI", 1, 1, 1, 1)
        if (verse.textTa == null) assertTrue(tamil.isEmpty())
        else assertEquals(1, tamil.size)
        assertEquals(2, repository.fetchVerseRange("BSB", 1, 1, 1, 2).size)
        assertTrue(repository.fetchVerseRange("BSB", 1, 1, 999, 999).isEmpty())
    }

    @Test
    fun testLoadBookGuideAndAnchors() = runTest {
        // Test Genesis (bookId = 1)
        val genesisGuide = repository.getBookGuide(1)
        assertNotNull("Genesis guide should exist in SQLite", genesisGuide)
        assertEquals("genesis", genesisGuide?.bookKey)
        assertEquals("Where Everything Began and Everything Broke", genesisGuide?.subtitle)
        assertEquals("11 → 14 → 11 → 14", genesisGuide?.structureFormula)
        assertNotNull(genesisGuide?.memorySentence)
        assertTrue(genesisGuide!!.memorySentence!!.contains("LIGHT"))

        // Blocks
        assertEquals(4, genesisGuide.blocks.size)
        assertEquals("PRIMEVAL", genesisGuide.blocks[0].label)

        // Key Verses
        assertTrue(genesisGuide.keyVerses.isNotEmpty())
        assertEquals("Genesis 1:1", genesisGuide.keyVerses[0].ref)

        // Anchors
        assertEquals(50, genesisGuide.anchors.size)
        val ch1Anchor = genesisGuide.anchors[0]
        assertEquals(1, ch1Anchor.chapter)
        assertEquals("LIGHT", ch1Anchor.word)
        assertNull("First anchor has no previous word", ch1Anchor.prevWord)
        assertEquals("GARDEN", ch1Anchor.nextWord)

        // Test Matthew (bookId = 40)
        val matthewGuide = repository.getBookGuide(40)
        assertNotNull("Matthew guide should exist", matthewGuide)
        assertEquals("matthew", matthewGuide?.bookKey)
        assertEquals(28, matthewGuide?.anchors?.size)
    }

    @Test
    fun testChapterAnchorProgressAndGrading() = runTest {
        val initialProgress = repository.getChapterProgress(1)
        assertTrue("Initially no chapter progress", initialProgress.isEmpty())

        // Grade chapter 1 with score 4 (Good)
        val graded = repository.gradeChapterAnchor(1, 1, 4)
        assertEquals(1, graded.bookId)
        assertEquals(1, graded.chapter)
        assertEquals(1, graded.repetition)
        assertEquals(1, graded.interval)
        assertTrue(graded.nextDueDate > System.currentTimeMillis())

        val fetchedProgress = repository.getChapterProgress(1)
        assertEquals(1, fetchedProgress.size)
        assertEquals(1, fetchedProgress[1]?.interval)

        // Grade chapter 1 again with score 5 (Easy) -> repetition becomes 2, interval becomes 8 (anchor profile)
        val secondGrade = repository.gradeChapterAnchor(1, 1, 5)
        assertEquals(2, secondGrade.repetition)
        assertEquals(8, secondGrade.interval)
    }

    @Test
    fun testCrossReferencesQuerying() = runTest {
        // Query OpenBible cross-references for Genesis 1:1 (bookId = 1, chapter = 1, verse = 1, minVotes = 4)
        val crossRefs = repository.getCrossReferences(1, 1, 1)
        assertTrue("Genesis 1:1 should have cross-references", crossRefs.isNotEmpty())
        assertEquals(61, crossRefs.size)

        val first = crossRefs[0]
        assertEquals(1, first.fromBookId)
        assertEquals(1, first.fromChapter)
        assertEquals(1, first.fromVerse)
        assertEquals("Exodus 20:11", first.toRef)
        assertEquals(2, first.toBookId) // Exodus is book 2
        assertEquals(20, first.toChapter)
        assertEquals(11, first.toVerse)
        assertNotNull("Target verse text in English should be populated", first.targetTextEn)

        val count = repository.getCrossReferenceCount(1, 1, 1)
        assertEquals(crossRefs.size, count)

        val chapterCounts = repository.getCrossReferenceCountsForChapter(1, 1)
        assertTrue("Chapter counts should have entry for verse 1", chapterCounts.containsKey(1))
        assertEquals(61, chapterCounts[1])

        // Verify Exodus 35:30 bidirectional connections + STEPBible original words
        val exod35_30 = repository.getVerseConnections(2, 35, 30, minVotes = 4)
        assertEquals(1, exod35_30.outgoing.size)
        assertEquals(4, exod35_30.incoming.size)
        assertEquals(4, exod35_30.originalWords.size)
        assertEquals("אוּרִי", exod35_30.originalWords[0].lemma)
        assertEquals("H1212G", exod35_30.originalWords[1].strongs)
        assertEquals("Bezalel", exod35_30.originalWords[1].gloss)

        val exod35_30AllVotes = repository.getVerseConnections(2, 35, 30, minVotes = 0)
        assertEquals(7, exod35_30AllVotes.outgoing.size)
        assertEquals(9, exod35_30AllVotes.incoming.size)
        assertTrue(exod35_30AllVotes.incoming.any { it.landingNote == "to Exodus 35:30–35" })
    }

    @Test
    fun testOtQuotes() = runTest {
        // Matthew 1:23 quotes Isaiah 7:14
        assertTrue("Matthew 1:23 should be an OT quote", repository.isOtQuote(40, 1, 23))
        org.junit.Assert.assertFalse("Matthew 1:1 is not an OT quote", repository.isOtQuote(40, 1, 1))

        // Matthew 2 quotes in verses 6, 15, 18, 23
        val ch2Quotes = repository.getOtQuotesForChapter(40, 2)
        assertEquals(4, ch2Quotes.size)
        assertTrue(ch2Quotes.contains(6))
        assertTrue(ch2Quotes.contains(15))
        assertTrue(ch2Quotes.contains(18))
        assertTrue(ch2Quotes.contains(23))
    }

    @Test
    fun testBookMastery() = runTest {
        // Initially Genesis has 50 chapters, all untouched
        val initialMastery = repository.getBookMastery(1)
        assertEquals(1, initialMastery.bookId)
        assertEquals(50, initialMastery.total)
        assertEquals(50, initialMastery.untouched)
        assertEquals(0, initialMastery.seen)
        assertEquals(0, initialMastery.learning)
        assertEquals(0, initialMastery.secure)
        assertEquals(0.0, initialMastery.securePct, 0.001)

        // Grade chapter 1 with score 4 -> learning
        repository.gradeChapterAnchor(1, 1, 4)
        val afterGrade1 = repository.getBookMastery(1)
        assertEquals(49, afterGrade1.untouched)
        assertEquals(1, afterGrade1.learning)

        // All book mastery map contains 66 books
        val allMastery = repository.getAllBookMastery()
        assertEquals(66, allMastery.size)
        assertTrue(allMastery.containsKey(1))
        assertTrue(allMastery.containsKey(66))
    }
}



