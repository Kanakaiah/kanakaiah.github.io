package io.github.kanakaiah.remora.ui.today

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.db.UserDatabaseHelper
import io.github.kanakaiah.remora.data.repository.BibleRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TodayViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var application: Application
    private lateinit var bibleDbHelper: BibleDatabaseHelper
    private lateinit var userDbHelper: UserDatabaseHelper
    private lateinit var repository: BibleRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        application = ApplicationProvider.getApplicationContext()
        application.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        application.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
        val prefs = application.getSharedPreferences("user_db_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        bibleDbHelper = BibleDatabaseHelper(application)
        userDbHelper = UserDatabaseHelper(application)
        repository = BibleRepository(bibleDbHelper, userDbHelper, testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        if (::bibleDbHelper.isInitialized) bibleDbHelper.close()
        if (::userDbHelper.isInitialized) userDbHelper.close()
        application.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        application.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
    }

    @Test
    fun collectionProgressRemainsUntilLibraryIsReady() = runTest(testDispatcher) {
        repository.saveAppSettings(repository.getAppSettings().copy(bibleVersion = "BSB"))
        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()
        val states = mutableListOf<TodayUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect { states.add(it) }
        }
        viewModel.addCollection("well_known")
        assertNotNull(viewModel.uiState.value.addingProgress)
        viewModel.addCollection("top_100") // Ignore a second tap while busy.
        advanceUntilIdle()
        assertTrue(states.any { it.addingProgress?.stage == "Saving passages" })
        assertTrue(states.any { it.addingProgress?.stage == "Refreshing your library" })
        val started = states.indexOfFirst { it.addingProgress != null }
        val completed = states.drop(started).first { it.addingProgress == null }
        assertFalse(completed.isLoading)
        // The preset includes both 2 Cor 5:17 and 5:17-19; the latter covers both.
        assertEquals(74, completed.verses.size)
        assertEquals(74, completed.collections.first { it.name == "Well-Known" }.totalCount)
        assertTrue(completed.collections.any { it.name == "Well-Known" })
        assertFalse(completed.collections.any { it.name == "Top 100" })
        assertTrue(completed.messageBanner.orEmpty().contains("74 passages"))
    }

    @Test
    fun clearedSearchDoesNotReturnStaleResults() = runTest(testDispatcher) {
        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()
        viewModel.searchVersesForDialog("Genesis 1:1", "BSB")
        viewModel.searchVersesForDialog("", "BSB")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.searchResults.isEmpty())
        assertFalse(viewModel.uiState.value.isSearchingInDialog)
        assertNull(viewModel.uiState.value.searchError)
    }

    @Test
    fun invalidPassagesAreNotAddedOrPresentedAsSearchResults() = runTest(testDispatcher) {
        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()
        viewModel.searchVersesForDialog("Genesis 1:1-999999999", "BSB")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.searchResults.isEmpty())
        assertNotNull(viewModel.uiState.value.searchError)
        viewModel.addVerse(1, 1, 999)
        advanceUntilIdle()
        assertTrue(userDbHelper.getUserVerses().isEmpty())
        assertEquals("Check the book, chapter, and verse range.", viewModel.uiState.value.addError)
    }

    @Test
    fun manualEntryDoesNotSilentlyDiscardExtraReferences() = runTest(testDispatcher) {
        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()
        viewModel.addManualVerse("Genesis 1:1; Genesis 1:2")
        advanceUntilIdle()
        assertTrue(userDbHelper.getUserVerses().isEmpty())
        assertEquals("Enter one valid passage at a time.", viewModel.uiState.value.addError)
        viewModel.addManualVerse("Genesis 1:1; nonsense")
        advanceUntilIdle()
        assertTrue(userDbHelper.getUserVerses().isEmpty())
        assertEquals("Enter one valid passage at a time.", viewModel.uiState.value.addError)
    }

    @Test
    fun testVerseDetailModalSelectionAndPagination() = runTest(testDispatcher) {
        // Seed 3 verses
        repository.addUserVerse(1, 1, 1)
        repository.addUserVerse(1, 1, 2)
        repository.addUserVerse(1, 1, 3)
        advanceUntilIdle()

        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(3, state.verses.size)
        assertNull("Initially no verse selected for detail", state.selectedVerseForDetail)

        // Select 1st verse
        viewModel.selectVerseForDetail(state.filteredVerses[0])
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.selectedVerseForDetail?.verse)

        // Next verse -> 2nd verse
        viewModel.selectNextVerse()
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.selectedVerseForDetail?.verse)

        // Next verse -> 3rd verse
        viewModel.selectNextVerse()
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.selectedVerseForDetail?.verse)

        // Next verse at boundary remains at 3rd verse
        viewModel.selectNextVerse()
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.selectedVerseForDetail?.verse)

        // Previous verse -> 2nd verse
        viewModel.selectPreviousVerse()
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.selectedVerseForDetail?.verse)

        // Dismiss modal
        viewModel.selectVerseForDetail(null)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.selectedVerseForDetail)
    }

    @Test
    fun testRemoveVerseClearsDetailModal() = runTest(testDispatcher) {
        repository.addUserVerse(43, 3, 16)
        advanceUntilIdle()

        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()

        val verse = viewModel.uiState.value.filteredVerses.first()
        viewModel.selectVerseForDetail(verse)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.selectedVerseForDetail)

        // Delete currently inspected verse
        viewModel.removeVerse(verse.id)
        advanceUntilIdle()

        assertNull("Detail modal should be closed upon deleting the verse", viewModel.uiState.value.selectedVerseForDetail)
        assertTrue(viewModel.uiState.value.verses.isEmpty())
    }

    @Test
    fun testShapeMeterAndDueAnchorsComputation() = runTest(testDispatcher) {
        val now = System.currentTimeMillis()
        // Grade Genesis ch 1 to secure (score 5 multiple times or direct db update)
        repository.gradeChapterAnchor(bookId = 1, chapter = 1, score = 5)
        // Force rep 6 and nextDueDate in the past
        val db = userDbHelper.writableDatabase
        db.execSQL("UPDATE chapter_progress SET repetition = 6, attempts = 2, next_due_date = ${now - 5000} WHERE book_id = 1 AND chapter = 1")

        // Seed due theme progress for Matthew (bookId 40)
        repository.gradeThemeProgress(bookId = 40, score = 4)
        db.execSQL("UPDATE theme_progress SET attempts = 1, next_due_date = ${now - 5000} WHERE book_id = 40")
        advanceUntilIdle()

        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, state.totalSecureChapters)
        assertEquals(1, state.masteryByBook[1]?.secure)
        assertEquals(1, state.dueChaptersByBook[1])
        assertEquals(1, state.dueThemesCount)
    }

    @Test
    fun collectionCompletionSeparatesNewAndAlreadySavedPassages() = runTest(testDispatcher) {
        repository.saveAppSettings(repository.getAppSettings().copy(bibleVersion = "BSB"))
        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()
        viewModel.addCollection("key_verses_66")
        advanceUntilIdle()
        assertEquals("Key Verses (66 Books): 207 passages · 207 new · 0 already saved.", viewModel.uiState.value.messageBanner)
        assertNull(viewModel.uiState.value.addingProgress)
        viewModel.addCollection("key_verses_66")
        advanceUntilIdle()
        assertEquals("Key Verses (66 Books): 207 passages · 0 new · 207 already saved.", viewModel.uiState.value.messageBanner)
    }

    @Test
    fun testTopicsManagementAndFiltering() = runTest(testDispatcher) {
        // Create topic
        val topic = repository.createTopic("Faith")
        repository.addUserVerse(1, 1, 1) // Genesis 1:1
        repository.addUserVerse(1, 1, 2) // Genesis 1:2
        advanceUntilIdle()

        val allVerses = repository.getUserMemoryVerses()
        val v1 = allVerses.first { it.verse == 1 }
        val v2 = allVerses.first { it.verse == 2 }

        // Tag v1 with Faith
        repository.toggleVerseTopic(v1.id, topic.id)
        advanceUntilIdle()

        val viewModel = TodayViewModel(application, repository)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.topics.size)
        assertEquals("Faith", viewModel.uiState.value.topics[0].name)
        assertEquals(2, viewModel.uiState.value.filteredVerses.size)

        // Filter by topic "Faith"
        viewModel.selectTopic(topic.id)
        advanceUntilIdle()

        val filteredByTopic = viewModel.uiState.value.filteredVerses
        assertEquals(1, filteredByTopic.size)
        assertEquals(1, filteredByTopic[0].verse)
        assertEquals(listOf(topic.id), filteredByTopic[0].topicIds)

        // Reset topic filter
        viewModel.selectTopic(null)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.filteredVerses.size)

        // Rename topic
        viewModel.renameTopic(topic.id, "Trust & Faith")
        advanceUntilIdle()
        assertEquals("Trust & Faith", viewModel.uiState.value.topics[0].name)

        // Select topic, then delete it
        viewModel.selectTopic(topic.id)
        advanceUntilIdle()
        assertEquals(topic.id, viewModel.uiState.value.selectedTopicId)

        viewModel.deleteTopic(topic.id)
        advanceUntilIdle()

        // Topic should be gone and selectedTopicId cleared
        assertTrue(viewModel.uiState.value.topics.isEmpty())
        assertNull(viewModel.uiState.value.selectedTopicId)
    }
}

