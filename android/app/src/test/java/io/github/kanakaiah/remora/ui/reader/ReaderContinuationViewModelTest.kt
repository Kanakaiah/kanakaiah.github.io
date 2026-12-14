package io.github.kanakaiah.remora.ui.reader

import android.app.Application
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.db.*
import io.github.kanakaiah.remora.data.model.*
import io.github.kanakaiah.remora.data.repository.BibleRepository
import io.github.kanakaiah.remora.data.service.KjvService
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import io.github.kanakaiah.remora.util.BackgroundListenState
import kotlinx.coroutines.flow.MutableStateFlow

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ReaderContinuationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var app: Application
    private lateinit var bible: BibleDatabaseHelper
    private lateinit var user: UserDatabaseHelper
    private lateinit var repository: BibleRepository
    private lateinit var vm: ReaderViewModel
    private val store = ViewModelStore()

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        app = ApplicationProvider.getApplicationContext()
        app.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        app.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
        bible = BibleDatabaseHelper(app)
        user = UserDatabaseHelper(app)
        user.saveAppSettings(AppSettings(bibleVersion = "BSB"))
        repository = BibleRepository(bible, user, dispatcher, KjvService(dispatcher))
        vm = ReaderViewModel(app, repository, KjvService(dispatcher))
        store.put("reader", vm)
    }

    @After fun cleanup() {
        store.clear()
        Dispatchers.resetMain()
        bible.close(); user.close()
        app.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        app.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
    }

    @Test fun prefetchDoesNotMoveReaderAndScrollDoesNotIssueNavigation() = runTest {
        advanceUntilIdle()
        val nav = vm.uiState.value.navigationId
        vm.prefetchChapter(1)
        vm.prefetchChapter(1)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.currentChapter)
        assertEquals(listOf(1, 2), vm.uiState.value.chapterWindow.map { it.chapter })
        assertNull(repository.getSessionState(ReadingPosition.STORAGE_KEY))
        vm.updateReadingPosition(1, 2, 3)
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.currentChapter)
        assertEquals(nav, vm.uiState.value.navigationId)
        assertEquals("1:2:3", repository.getSessionState(ReadingPosition.STORAGE_KEY))
        val restored = ReaderViewModel(app, repository, KjvService(dispatcher))
        store.put("restored", restored)
        advanceUntilIdle()
        assertEquals(3, restored.uiState.value.navigationVerse)
        assertEquals(2, restored.uiState.value.currentChapter)
    }

    @Test fun immerseCrossesChapterAndBookAndPreviousUsesActualLastVerse() = runTest {
        advanceUntilIdle()
        vm.selectBookAndChapterById(1, 50)
        advanceUntilIdle()
        vm.continueImmerse(1)
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.currentBook?.id)
        assertEquals(1, vm.uiState.value.currentChapter)
        assertEquals(1, vm.uiState.value.navigationVerse)
        vm.continueImmerse(-1)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.currentBook?.id)
        assertEquals(50, vm.uiState.value.currentChapter)
        assertEquals(vm.uiState.value.verses.last().verse, vm.uiState.value.navigationVerse)
        assertTrue(repository.getUserMemoryVerses().isEmpty())
    }

    @Test fun continuationSettingPersistsAndDoesNotDisableExplicitChapterNavigation() = runTest {
        advanceUntilIdle()
        vm.prefetchChapter(1); advanceUntilIdle()
        vm.setContinueChapters(false); advanceUntilIdle()
        vm.continueImmerse(1); vm.prefetchChapter(1); advanceUntilIdle()
        assertEquals(1, vm.uiState.value.currentChapter)
        assertEquals(1, vm.uiState.value.chapterWindow.size)
        assertFalse(repository.getAppSettings().continueChapters)
        vm.nextChapter(); advanceUntilIdle()
        assertEquals(2, vm.uiState.value.currentChapter)
        assertFalse(vm.uiState.value.continueChapters)
    }

    @Test fun rapidNavigationAndVersionChangeCannotKeepStalePrefetch() = runTest {
        advanceUntilIdle()
        vm.prefetchChapter(1)
        vm.selectBookAndChapterById(43, 3)
        vm.selectBookAndChapterById(65, 1)
        advanceUntilIdle()
        assertEquals(65, vm.uiState.value.currentBook?.id)
        assertEquals(listOf("65:1"), vm.uiState.value.chapterWindow.map { it.key })
        vm.prefetchChapter(1)
        vm.setBibleVersion("TELIRV")
        advanceUntilIdle()
        assertEquals("TELIRV", vm.uiState.value.activeVersion)
        assertTrue(vm.uiState.value.chapterWindow.all { it.version == "TELIRV" })
        assertEquals(listOf("65:1"), vm.uiState.value.chapterWindow.map { it.key })
    }

    @Test fun emptyChapterKeepsCurrentTextAndRetryCannotSkipIt() = runTest {
        advanceUntilIdle()
        bible.writableDatabase.execSQL("DELETE FROM verses WHERE book_id = 1 AND chapter = 2")
        val original = vm.uiState.value.verses
        vm.prefetchChapter(1); advanceUntilIdle()
        assertNotNull(vm.uiState.value.edgeErrors[1])
        assertEquals(original, vm.uiState.value.verses)
        vm.continueImmerse(1); advanceUntilIdle()
        assertEquals(1, vm.uiState.value.currentChapter)
        assertEquals(original, vm.uiState.value.verses)
        assertFalse(vm.uiState.value.isLoading)
        assertNotNull(vm.uiState.value.chapterError)
        vm.retryChapter(); advanceUntilIdle()
        assertEquals(1, vm.uiState.value.currentChapter)
        assertEquals(original, vm.uiState.value.verses)
    }

    @Test fun scrollingAndSelectingSameVerseNumberInAnotherChapterUsesThatChapter() = runTest {
        advanceUntilIdle()
        vm.prefetchChapter(1); advanceUntilIdle()
        vm.selectStreamVerse(1, 1, 1)
        vm.selectStreamVerse(1, 2, 1)
        assertEquals(2, vm.uiState.value.currentChapter)
        assertEquals(setOf(1), vm.uiState.value.selectedVerses)
        assertTrue(vm.formatSelectedVersesForClipboard().startsWith("Genesis 2:1"))
    }

    @Test fun listenFromHereQueuesRemainingVersesAndSelectionStaysBounded() = runTest {
        advanceUntilIdle()
        vm.startTts(fromVerse = 30)
        val remaining = shadowOf(app).nextStartedService
        assertArrayEquals(longArrayOf(30, 31), remaining.getLongArrayExtra("ids"))
        assertEquals("BSB", remaining.getStringExtra("readerVersion"))
        vm.toggleVerseSelection(2)
        vm.startTts()
        val selection = shadowOf(app).nextStartedService
        assertArrayEquals(longArrayOf(2), selection.getLongArrayExtra("ids"))
        assertNull(selection.getStringExtra("readerVersion"))
        vm.setContinueChapters(false); advanceUntilIdle()
        vm.startTts(fromVerse = 30)
        val stoppedAtBoundary = shadowOf(app).nextStartedService
        assertArrayEquals(longArrayOf(30, 31), stoppedAtBoundary.getLongArrayExtra("ids"))
        assertEquals("BSB", stoppedAtBoundary.getStringExtra("readerVersion"))
        assertFalse(stoppedAtBoundary.getBooleanExtra("continueChapters", true))
    }

    @Test fun actualAudioPositionFollowsAcrossChapterAndCanBeDetachedAndRejoined() = runTest {
        advanceUntilIdle()
        val speech = MutableStateFlow(BackgroundListenState())
        val reader = ReaderViewModel(app, repository, KjvService(dispatcher), speech)
        store.put("audio-reader", reader)
        advanceUntilIdle()
        speech.value = BackgroundListenState(playing = true, itemId = 1, source = "reader:1:2")
        advanceUntilIdle()
        assertEquals(2, reader.uiState.value.currentChapter)
        assertEquals(1, reader.uiState.value.activeTtsVerse)
        reader.pauseAudioFollow()
        speech.value = speech.value.copy(itemId = 3, source = "reader:1:3")
        advanceUntilIdle()
        assertEquals(2, reader.uiState.value.currentChapter)
        assertTrue(reader.uiState.value.isTtsSpeaking)
        assertEquals(ReadingPosition(1, 3, 3), reader.uiState.value.audioPosition)
        reader.returnToAudio(); advanceUntilIdle()
        assertEquals(3, reader.uiState.value.currentChapter)
        assertEquals(3, reader.uiState.value.activeTtsVerse)
        assertTrue(reader.uiState.value.followAudio)
    }
}
