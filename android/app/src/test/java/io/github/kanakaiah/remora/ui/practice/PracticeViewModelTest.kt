package io.github.kanakaiah.remora.ui.practice

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.db.UserDatabaseHelper
import io.github.kanakaiah.remora.data.model.DisplayLanguage
import io.github.kanakaiah.remora.data.repository.BibleRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
class PracticeViewModelTest {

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
    fun changingOrderStartsAtFirstVersePreservesExposureAndRestoresQueue() = runTest(testDispatcher) {
        repository.saveAppSettings(repository.getAppSettings().copy(bibleVersion = "BSB"))
        listOf(Triple(43, 3, 16), Triple(1, 2, 1), Triple(19, 23, 1), Triple(1, 1, 2), Triple(1, 1, 1))
            .forEach { (book, chapter, verse) -> repository.addUserVerse(book, chapter, verse) }
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        vm.nextVerse()
        val currentId = vm.uiState.value.currentVerse!!.id
        vm.recordImmersiveExposure(currentId, DisplayLanguage.ENGLISH, setOf(0, 1), 4)
        advanceUntilIdle()
        val exposure = vm.uiState.value.immersiveSeenByVerse
        val originalIds = vm.uiState.value.verses.map { it.id }.toSet()
        vm.setVerseOrder(PracticeVerseOrder.BIBLE)
        advanceUntilIdle()
        val sorted = vm.uiState.value
        assertEquals(listOf(Triple(1, 1, 1), Triple(1, 1, 2), Triple(1, 2, 1), Triple(19, 23, 1), Triple(43, 3, 16)),
            sorted.verses.map { Triple(it.bookId, it.chapter, it.verse) })
        assertEquals(0, sorted.currentIndex)
        assertEquals(sorted.verses.first().id, sorted.currentVerse!!.id)
        assertEquals(exposure, sorted.immersiveSeenByVerse)
        vm.setVerseOrder(PracticeVerseOrder.RANDOM)
        advanceUntilIdle()
        val shuffled = vm.uiState.value
        assertFalse(sorted.verses.map { it.id } == shuffled.verses.map { it.id })
        assertEquals(originalIds, shuffled.verses.map { it.id }.toSet())
        assertEquals(0, shuffled.currentIndex)
        assertEquals(shuffled.verses.first().id, shuffled.currentVerse!!.id)
        assertTrue(repository.getReviewLog().isEmpty())
        val restored = PracticeViewModel(application, repository)
        advanceUntilIdle()
        assertEquals(PracticeVerseOrder.RANDOM, restored.uiState.value.verseOrder)
        assertEquals(shuffled.verses.map { it.id }, restored.uiState.value.verses.map { it.id })
        assertEquals(0, restored.uiState.value.currentIndex)
        assertEquals(shuffled.verses.first().id, restored.uiState.value.currentVerse!!.id)
        assertEquals(exposure, restored.uiState.value.immersiveSeenByVerse)
    }

    @Test
    fun everyPracticeModeRestartsAtFirstPositionWhenOrderingChanges() = runTest(testDispatcher) {
        repository.saveAppSettings(repository.getAppSettings().copy(bibleVersion = "BSB"))
        repository.addUserVerse(1, 1, 1)
        repository.addUserVerse(19, 32, 1, 2)
        repository.addUserVerse(43, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        for (mode in PracticeMode.entries) {
            vm.exitImmersed()
            vm.setPracticeMode(mode)
            for (order in listOf(PracticeVerseOrder.BIBLE, PracticeVerseOrder.RANDOM, PracticeVerseOrder.RANDOM)) {
                vm.nextVerse()
                vm.recordAttempt(75, "Previous attempt")
                vm.revealVerse()
                advanceUntilIdle()
                val generation = vm.uiState.value.orderChangeCount
                vm.setVerseOrder(order)
                advanceUntilIdle()
                val state = vm.uiState.value
                assertEquals("$mode / $order", 0, state.currentIndex)
                assertEquals(state.verses.first().id, state.currentVerse!!.id)
                assertFalse(state.isRevealed)
                assertNull(state.modeAccuracy)
                assertNull(state.modeCommitted)
                assertNull(state.hintRevealedRatio)
                assertEquals(generation + 1, state.orderChangeCount)
                assertEquals("0", repository.getSessionState(PracticeViewModel.KEY_SESSION_INDEX))
                assertEquals("false", repository.getSessionState(PracticeViewModel.KEY_SESSION_REVEALED))
                if (mode == PracticeMode.IMMERSED) assertTrue(state.isImmersed)
                else assertEquals(mode, state.activeMode)
            }
        }
        assertTrue(repository.getReviewLog().isEmpty())
    }

    @Test
    fun distinctFirstLetterAndImmerseWordsCombineAfterRestoring() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        val verseId = vm.uiState.value.currentVerse!!.id
        vm.setPracticeMode(PracticeMode.FIRST_LETTER)
        vm.recordFirstLetterSeen("$verseId:ENGLISH", setOf(0, 1), 4)
        vm.setPracticeMode(PracticeMode.IMMERSED)
        vm.recordImmersiveExposure(verseId, DisplayLanguage.ENGLISH, setOf(2, 3), 4)
        vm.exitImmersed()
        vm.setPracticeMode(PracticeMode.TYPING)
        advanceUntilIdle()
        val restored = PracticeViewModel(application, repository)
        advanceUntilIdle()
        assertEquals(1, restored.uiState.value.gradeCeiling)
        restored.recordAttempt(100, "answer")
        restored.gradeCurrent(5)
        advanceUntilIdle()
        assertTrue(repository.getReviewLog().isEmpty())
        restored.completeLearning()
        advanceUntilIdle()
        assertEquals(0, repository.getReviewLog().single().score)
        assertEquals(4, repository.getReviewLog().single().cueLevel)
    }

    @Test
    fun immersiveExposureSurvivesModeChangesAndRestoreAndCapsSavedGrade() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        val verseId = vm.uiState.value.currentVerse!!.id
        vm.setPracticeMode(PracticeMode.IMMERSED)
        vm.recordImmersiveExposure(verseId, DisplayLanguage.ENGLISH, setOf(0, 1), 4)
        vm.exitImmersed()
        vm.setPracticeMode(PracticeMode.TYPING)
        advanceUntilIdle()
        val restored = PracticeViewModel(application, repository)
        advanceUntilIdle()
        assertEquals(1, restored.uiState.value.gradeCeiling)
        restored.recordAttempt(100, "answer")
        restored.gradeCurrent(5)
        advanceUntilIdle()
        assertTrue(repository.getReviewLog().isEmpty())
        restored.completeLearning()
        advanceUntilIdle()
        assertEquals(0, repository.getReviewLog().single().score)
        assertEquals(4, repository.getReviewLog().single().cueLevel)
    }

    @Test
    fun immersiveExposureDoesNotPenalizeViewingAfterAnswerOrAnotherLanguage() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        val verseId = vm.uiState.value.currentVerse!!.id
        vm.revealVerse()
        vm.setPracticeMode(PracticeMode.IMMERSED)
        vm.recordImmersiveExposure(verseId, DisplayLanguage.ENGLISH, setOf(0, 1), 2)
        assertTrue(vm.uiState.value.immersiveSeenByVerse.isEmpty())
        vm.exitImmersed()
        vm.setPracticeMode(PracticeMode.READ)
        vm.setPracticeMode(PracticeMode.IMMERSED)
        vm.recordImmersiveExposure(verseId, DisplayLanguage.ENGLISH, setOf(0, 1), 2)
        vm.exitImmersed()
        assertEquals(1, vm.uiState.value.gradeCeiling)
        val bilingual = io.github.kanakaiah.remora.data.model.UserMemoryVerse(id = 9, bookId = 1, chapter = 1, verse = 1, textEn = "One", textTe = "ఒకటి")
        assertEquals("9:ENGLISH", immersiveExposureKey(bilingual, DisplayLanguage.ENGLISH))
        assertEquals("9:TELUGU", immersiveExposureKey(bilingual, DisplayLanguage.TELUGU))
        assertEquals("9:ENGLISH", immersiveExposureKey(bilingual.copy(textTe = ""), DisplayLanguage.TELUGU))
    }

    @Test
    fun immerseReturnsToTheSamePracticeModeAndAnswerState() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        vm.setPracticeMode(PracticeMode.READ)
        vm.revealVerse()
        val current = vm.uiState.value.currentVerse
        vm.setPracticeMode(PracticeMode.IMMERSED)
        assertTrue(vm.uiState.value.isImmersed)
        vm.exitImmersed()
        assertFalse(vm.uiState.value.isImmersed)
        assertEquals(current, vm.uiState.value.currentVerse)
        assertEquals(PracticeMode.READ, vm.uiState.value.activeMode)
        assertTrue(vm.uiState.value.isRevealed)
        assertTrue(repository.getReviewLog().isEmpty())
    }

    @Test
    fun firstLetterExposureSurvivesModeChangesAndSessionRestoration() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        val key = "${vm.uiState.value.currentVerse!!.id}:${vm.uiState.value.displayLanguage.name}"
        vm.setPracticeMode(PracticeMode.FIRST_LETTER)
        vm.recordFirstLetterSeen(key, setOf(0, 1), 4)
        vm.setPracticeMode(PracticeMode.READ)
        vm.setPracticeMode(PracticeMode.FIRST_LETTER)
        assertEquals(listOf(0, 1), vm.uiState.value.firstLetterSeenByVerse[key]?.seen)
        vm.recordFirstLetterAttempt(0f)
        advanceUntilIdle()
        val restored = PracticeViewModel(application, repository)
        advanceUntilIdle()
        assertTrue(restored.uiState.value.isRevealed)
        assertEquals(listOf(0, 1), restored.uiState.value.firstLetterSeenByVerse[key]?.seen)
        assertEquals(1, restored.uiState.value.gradeCeiling)
        restored.gradeCurrent(5)
        advanceUntilIdle()
        assertTrue(repository.getReviewLog().isEmpty())
        restored.completeLearning()
        advanceUntilIdle()
        assertEquals(0, repository.getReviewLog().single().score)
    }

    @Test
    fun failedReviewWriteLeavesProgressAndSessionUnchanged() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        repository.addUserVerse(1, 1, 2)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        vm.revealVerse()
        advanceUntilIdle()
        userDbHelper.writableDatabase.execSQL("CREATE TRIGGER reject_review BEFORE INSERT ON review_log WHEN NEW.item_kind = 'verse' BEGIN SELECT RAISE(ABORT, 'injected failure'); END")
        vm.gradeCurrent(4)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.gradingError)
        assertEquals(0, vm.uiState.value.currentIndex)
        assertTrue(repository.getReviewLog().isEmpty())
        assertEquals(0, userDbHelper.getUserVerses().first().attempts)
        vm.gradeCurrent(4)
        advanceUntilIdle()
        assertTrue(repository.getReviewLog().isEmpty())
        userDbHelper.writableDatabase.execSQL("DROP TRIGGER reject_review")
        val restored = PracticeViewModel(application, repository)
        advanceUntilIdle()
        assertEquals(0, restored.uiState.value.currentIndex)
        restored.gradeCurrent(4)
        advanceUntilIdle()
        assertEquals(1, restored.uiState.value.currentIndex)
        assertEquals(1, repository.getReviewLog().size)
    }

    @Test
    fun repeatedGradeWhileSavingRecordsOnlyOneReview() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        repository.addUserVerse(1, 1, 2)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        vm.revealVerse()
        vm.gradeCurrent(5)
        vm.gradeCurrent(1)
        assertTrue(vm.uiState.value.isGrading)
        advanceUntilIdle()
        assertEquals(1, repository.getReviewLog().size)
        assertEquals(5, repository.getReviewLog().single().score)
        assertEquals(1, vm.uiState.value.currentIndex)
        assertFalse(vm.uiState.value.isGrading)
        assertEquals(1, vm.uiState.value.dueCount)
        vm.selectPracticeSet(true)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.verses.size)
        assertEquals(2, vm.uiState.value.currentVerse?.verse)
        assertEquals(0, vm.uiState.value.currentIndex)
    }

    @Test
    fun testSessionRestorationAcrossProcessDeath() = runTest(testDispatcher) {
        // Seed 3 memory verses
        repository.addUserVerse(1, 1, 1)
        repository.addUserVerse(1, 1, 2)
        repository.addUserVerse(1, 1, 3)
        advanceUntilIdle()

        // 1st ViewModel instance (Session 1)
        var vm1 = PracticeViewModel(application, repository)
        advanceUntilIdle()

        assertEquals(3, vm1.uiState.value.verses.size)
        assertEquals(0, vm1.uiState.value.currentIndex)
        assertFalse(vm1.uiState.value.isRevealed)

        // User toggles language and reveals card 0
        vm1.setDisplayLanguage(DisplayLanguage.TELUGU)
        vm1.revealVerse()
        advanceUntilIdle()

        assertTrue(vm1.uiState.value.isRevealed)
        assertEquals(DisplayLanguage.TELUGU, vm1.uiState.value.displayLanguage)

        // User grades card 0 (advances to card 1)
        vm1.gradeCurrent(score = 4)
        advanceUntilIdle()

        assertEquals(1, vm1.uiState.value.currentIndex)
        assertFalse(vm1.uiState.value.isRevealed)

        // SIMULATE PROCESS DEATH:
        // vm1 is garbage collected, app restarts, new vm2 is instantiated
        val vm2 = PracticeViewModel(application, repository)
        advanceUntilIdle()

        // Assert session was restored!
        assertEquals("Should restore index 1 after process death", 1, vm2.uiState.value.currentIndex)
        assertEquals(3, vm2.uiState.value.verses.size)
        assertFalse(vm2.uiState.value.isRevealed)
        assertEquals(DisplayLanguage.TELUGU, vm2.uiState.value.displayLanguage)

        // Grade card 1 (advances to 2)
        vm2.gradeCurrent(score = 5)
        advanceUntilIdle()
        assertEquals(2, vm2.uiState.value.currentIndex)

        // Grade card 2 (session finishes)
        vm2.gradeCurrent(score = 4)
        advanceUntilIdle()

        assertTrue(vm2.uiState.value.isFinished)

        // Now if another ViewModel starts, session state is cleared, starts clean
        val vm3 = PracticeViewModel(application, repository)
        advanceUntilIdle()
        assertEquals(0, vm3.uiState.value.currentIndex)
    }

    @Test
    fun testTypingModeAttemptAndObjectiveLogging() = runTest(testDispatcher) {
        // Seed a memory verse
        repository.addUserVerse(1, 1, 1)
        advanceUntilIdle()

        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()

        // Switch to TYPING mode
        vm.setPracticeMode(PracticeMode.TYPING)
        advanceUntilIdle()

        assertEquals(PracticeMode.TYPING, vm.uiState.value.activeMode)
        assertFalse(vm.uiState.value.isRevealed)
        assertNull(vm.uiState.value.modeAccuracy)

        // User completes typing and taps Check
        vm.recordAttempt(accuracy = 92, committed = "In the beginning God created heaven and earth")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isRevealed)
        assertEquals(92, vm.uiState.value.modeAccuracy)
        assertEquals("In the beginning God created heaven and earth", vm.uiState.value.modeCommitted)

        // User submits grade
        vm.gradeCurrent(score = 4)
        advanceUntilIdle()

        // Verify review log accurately captures typing drill mode, cue level 3, and 0.92 accuracy
        val logs = repository.getReviewLog()
        assertEquals(1, logs.size)
        val log = logs[0]
        assertEquals("typing", log.mode)
        assertEquals(0, log.cueLevel)
        assertEquals(0.92, log.measuredAccuracy!!, 0.001)
    }

    @Test
    fun testModeSwitchingResetsAttemptState() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        advanceUntilIdle()

        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()

        vm.setPracticeMode(PracticeMode.TYPING)
        vm.recordAttempt(accuracy = 85, committed = "some text")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isRevealed)
        assertEquals(85, vm.uiState.value.modeAccuracy)

        // Switching to FLASHCARD should reset reveal and accuracy state
        vm.setPracticeMode(PracticeMode.FLASHCARD)
        advanceUntilIdle()

        assertEquals(PracticeMode.FLASHCARD, vm.uiState.value.activeMode)
        assertFalse(vm.uiState.value.isRevealed)
        assertNull(vm.uiState.value.modeAccuracy)
        assertNull(vm.uiState.value.modeCommitted)
        assertNull(vm.uiState.value.hintRevealedRatio)
    }













    @Test
    fun testSpeechModeCeilingEnforcement() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        advanceUntilIdle()

        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()

        vm.setPracticeMode(PracticeMode.SPEECH)
        advanceUntilIdle()

        // 60% recitation accuracy -> requires another review
        vm.recordSpeechAttempt(accuracy = 60, committed = "In the morning God created")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isRevealed)
        assertEquals(1, vm.uiState.value.gradeCeiling)
        assertEquals(60, vm.uiState.value.modeAccuracy)

        // Submitting score 5 should be coerced to Again
        vm.gradeCurrent(score = 5)
        advanceUntilIdle()

        val logs = repository.getReviewLog()
        assertEquals(1, logs.size)
        val log = logs[0]
        assertEquals("speech", log.mode)
        assertEquals(1, log.score)
        assertEquals(0, log.cueLevel)
        assertEquals(0.60, log.measuredAccuracy!!, 0.001)
    }

    @Test
    fun testSpeechModePerfectRecitation() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        advanceUntilIdle()

        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()

        vm.setPracticeMode(PracticeMode.SPEECH)
        advanceUntilIdle()

        // 100% recitation accuracy -> ceiling is Easy (5)
        vm.recordSpeechAttempt(accuracy = 100, committed = "In the beginning God created the heaven and the earth")
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isRevealed)
        assertEquals(5, vm.uiState.value.gradeCeiling)
        assertEquals(100, vm.uiState.value.modeAccuracy)

        vm.gradeCurrent(score = 5)
        advanceUntilIdle()

        val logs = repository.getReviewLog()
        assertEquals(1, logs.size)
        val log = logs[0]
        assertEquals("speech", log.mode)
        assertEquals(5, log.score)
        assertEquals(0, log.cueLevel)
        assertEquals(1.0, log.measuredAccuracy!!, 0.001)
    }

    @Test
    fun guidedAndPassiveModesSaveLearningWithoutChangingRecallSchedule() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        val before = repository.getUserMemoryVerses().single()
        for (mode in listOf(PracticeMode.FIRST_LETTER, PracticeMode.ERASER, PracticeMode.SCRAMBLE, PracticeMode.BUILD, PracticeMode.LISTEN)) {
            vm.restart(); advanceUntilIdle()
            vm.setPracticeMode(mode); vm.revealVerse(); advanceUntilIdle()
            assertTrue(vm.uiState.value.isAssisted)
            vm.gradeCurrent(5); advanceUntilIdle()
            assertTrue(repository.getReviewLog().none { it.itemKind == "verse" })
            vm.completeLearning(); advanceUntilIdle()
            assertTrue(vm.uiState.value.isFinished)
        }
        val after = repository.getUserMemoryVerses().single()
        assertEquals(before.repetition, after.repetition)
        assertEquals(before.nextDueDate, after.nextDueDate)
        assertEquals(before.attempts, after.attempts)
        assertEquals(5, repository.getReviewLog().count { it.itemKind == "practice" && it.score == 0 })
    }

    @Test
    fun referenceHistoryIsSeparateAndDoesNotGradeVerseRecall() = runTest(testDispatcher) {
        repository.addUserVerse(43, 3, 16)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        val before = repository.getUserMemoryVerses().single()
        vm.setPracticeMode(PracticeMode.REFERENCE)
        vm.completeLearning(4); advanceUntilIdle()
        assertEquals("reference", repository.getReviewLog().single().itemKind)
        assertEquals(4, repository.getReviewLog().single().score)
        assertEquals(before.nextDueDate, repository.getUserMemoryVerses().single().nextDueDate)
        assertEquals(before.attempts, repository.getUserMemoryVerses().single().attempts)
    }

    @Test
    fun failedLearningSaveRollsBackActivityAndPosition() = runTest(testDispatcher) {
        repository.addUserVerse(1, 1, 1)
        val vm = PracticeViewModel(application, repository)
        advanceUntilIdle()
        vm.setPracticeMode(PracticeMode.BUILD); advanceUntilIdle()
        userDbHelper.writableDatabase.execSQL("CREATE TRIGGER reject_learning BEFORE INSERT ON review_log BEGIN SELECT RAISE(ABORT, 'failure'); END")
        vm.completeLearning(); advanceUntilIdle()
        assertEquals(0, vm.uiState.value.currentIndex)
        assertNotNull(vm.uiState.value.gradingError)
        assertFalse(vm.uiState.value.isFinished)
        assertTrue(repository.getReviewLog().isEmpty())
        assertEquals("0", repository.getSessionState(PracticeViewModel.KEY_SESSION_INDEX))
    }
}
