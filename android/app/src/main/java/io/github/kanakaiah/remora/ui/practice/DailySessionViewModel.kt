package io.github.kanakaiah.remora.ui.practice

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kanakaiah.remora.data.model.DisplayLanguage
import io.github.kanakaiah.remora.data.repository.BibleRepository
import io.github.kanakaiah.remora.util.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

data class SessionOutcome(
    val id: String,
    val kind: String,
    val score: Int
)

data class DailySessionUiState(
    val plan: SessionPlan? = null,
    val currentIndex: Int = 0,
    val isRevealed: Boolean = false,
    val isFinished: Boolean = false,
    val isLoading: Boolean = true,
    val isGrading: Boolean = false,
    val gradingError: String? = null,
    val sessionWarning: String? = null,
    val displayLanguage: DisplayLanguage = DisplayLanguage.ENGLISH,
    val activeVerseMode: PracticeMode = PracticeMode.TYPING,
    val anchorInput: String = "",
    val anchorJudgement: AnchorJudgement? = null,
    val outcomes: List<SessionOutcome> = emptyList(),
    val startedAtMs: Long = 0L,
    val verseAccuracy: Int? = null,
    val verseCommitted: String? = null,
    val hintRevealedRatio: Float? = null,
    val firstLetterSeenByVerse: Map<Long, FirstLetterExposure> = emptyMap(),
    val immersiveSeenByVerse: Map<Long, FirstLetterExposure> = emptyMap(),
    val eraserHiddenRatio: Float? = null,
    val scrambleAccuracy: Float? = null,
    val isTtsSpeaking: Boolean = false,
    val isImmersed: Boolean = false,
    val readingSettings: io.github.kanakaiah.remora.data.model.AppSettings = io.github.kanakaiah.remora.data.model.AppSettings()
) {
    val currentItem: SessionItem?
        get() = plan?.items?.getOrNull(currentIndex)

    val verseAssisted: Boolean get() {
        val id = (currentItem as? SessionItem.Verse)?.verseId ?: return false
        return activeVerseMode.isLearning || firstLetterSeenByVerse[id]?.seen?.isNotEmpty() == true || immersiveSeenByVerse[id]?.seen?.isNotEmpty() == true
    }

    val gradeCeiling: Int get() {
        if (verseAssisted) return 1
        if (activeVerseMode in listOf(PracticeMode.TYPING, PracticeMode.SPEECH) && verseAccuracy != null && verseAccuracy < 100) return 1
        val verseId = (currentItem as? SessionItem.Verse)?.verseId
        return minOf(modeGradeCeiling, combinedExposureCeiling(firstLetterSeenByVerse[verseId], immersiveSeenByVerse[verseId]))
    }

    private val modeGradeCeiling: Int
        get() {
            if (activeVerseMode == PracticeMode.ERASER) {
                val hidden = eraserHiddenRatio ?: return 5
                return when {
                    hidden >= 0.75f -> 5
                    hidden >= 0.50f -> 4
                    hidden >= 0.25f -> 3
                    else -> 1
                }
            }
            if (activeVerseMode == PracticeMode.SCRAMBLE) {
                val acc = scrambleAccuracy ?: return 5
                return when {
                    acc >= 0.90f -> 5
                    acc >= 0.75f -> 4
                    acc >= 0.50f -> 3
                    else -> 1
                }
            }
            if (activeVerseMode == PracticeMode.SPEECH) {
                val acc = verseAccuracy ?: return 5
                return when {
                    acc >= 90 -> 5
                    acc >= 75 -> 4
                    acc >= 50 -> 3
                    else -> 1
                }
            }
            val ratio = hintRevealedRatio ?: return 5
            return when {
                ratio <= 0.05f -> 5
                ratio <= 0.25f -> 4
                ratio <= 0.75f -> 3
                else -> 1
            }
        }
}

class DailySessionViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: BibleRepository = BibleRepository(application)
) : AndroidViewModel(application) {

    companion object {
        const val KEY_DAILY_SESSION_INDEX = "daily_session_current_index"
        const val KEY_DAILY_SESSION_STARTED = "daily_session_started_at"
    }

    private val ttsManager = io.github.kanakaiah.remora.util.TtsManager(application)
    private val _uiState = MutableStateFlow(DailySessionUiState())
    val uiState: StateFlow<DailySessionUiState> = _uiState.asStateFlow()

    private var sessionRecorded = false

    init {
        loadSession()
    }

    fun loadSession(bookId: Int? = null, forceNew: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isFinished = false) }

            val allVerses = repository.getUserMemoryVerses()
            val allChapterProgress = repository.getAllChapterProgress().associateBy { "${it.bookId}:${it.chapter}" }
            val allThemeProgress = repository.getAllThemeProgress()
            val books = repository.getBooks()
            val booksMap = books.associateBy { it.id }

            // Collect anchors for all books touched or in focus
            val anchorsByBook = mutableMapOf<Int, List<io.github.kanakaiah.remora.data.model.ChapterAnchor>>()
            val targetBooks = if (bookId != null) listOf(bookId) else books.map { it.id }
            for (bId in targetBooks) {
                anchorsByBook[bId] = repository.getChapterAnchors(bId)
            }

            val appSettings = repository.getAppSettings()
            val plan = SessionPlanner.buildSession(
                allVerses = allVerses,
                allChapterProgress = allChapterProgress,
                allThemeProgress = allThemeProgress,
                booksMap = booksMap,
                anchorsByBook = anchorsByBook,
                options = SessionOptions(
                    cap = SessionPlanner.DEFAULT_CAP,
                    newChapters = appSettings.dailyChapterTarget,
                    bookId = bookId,
                    now = System.currentTimeMillis()
                )
            )

            val globalLang = if (appSettings.bibleVersion.equals("TELIRV", ignoreCase = true) || appSettings.bibleVersion.equals("IRV-TE", ignoreCase = true)) {
                DisplayLanguage.TELUGU
            } else {
                DisplayLanguage.ENGLISH
            }

            val now = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    plan = plan,
                    currentIndex = 0,
                    isRevealed = false,
                    isFinished = plan.items.isEmpty(),
                    isLoading = false,
                    gradingError = null,
                    sessionWarning = null,
                    displayLanguage = globalLang,
                    readingSettings = appSettings,
                    isImmersed = false,
                    startedAtMs = now,
                    outcomes = emptyList(),
                    anchorInput = "",
                    anchorJudgement = null,
                    verseAccuracy = null,
                    verseCommitted = null,
                    hintRevealedRatio = null,
                    firstLetterSeenByVerse = emptyMap(),
                    immersiveSeenByVerse = emptyMap(),
                    eraserHiddenRatio = null,
                    scrambleAccuracy = null
                )
            }

            sessionRecorded = false
        }
    }

    fun revealAnswer() {
        _uiState.update { it.copy(isRevealed = true) }
    }

    fun setVerseMode(mode: PracticeMode) {
        if (mode == PracticeMode.IMMERSED) {
            _uiState.update { it.copy(isImmersed = true) }
            return
        }
        _uiState.update {
            it.copy(
                activeVerseMode = mode,
                isRevealed = false,
                verseAccuracy = null,
                verseCommitted = null,
                hintRevealedRatio = null,
                eraserHiddenRatio = null,
                scrambleAccuracy = null
            )
        }
    }

    fun exitImmersed() {
        stopTts()
        _uiState.update { it.copy(isImmersed = false) }
    }

    fun recordImmersiveExposure(verseId: Long, indices: Set<Int>, total: Int) {
        if (total <= 0) return
        _uiState.update {
            if (!it.isImmersed || it.isRevealed || (it.currentItem as? SessionItem.Verse)?.verseId != verseId) return@update it
            val old = it.immersiveSeenByVerse[verseId]
            val merged = ((old?.seen ?: emptyList()) + indices.filter { index -> index in 0 until total }).distinct().sorted()
            it.copy(immersiveSeenByVerse = it.immersiveSeenByVerse + (verseId to FirstLetterExposure(merged, total)))
        }
    }

    fun recordTypingAttempt(committedText: String, accuracy: Int) {
        _uiState.update {
            it.copy(
                verseCommitted = committedText,
                verseAccuracy = accuracy,
                isRevealed = true
            )
        }
    }

    fun updateHintRatio(ratio: Float) {
        _uiState.update {
            val id = (it.currentItem as? SessionItem.Verse)?.verseId
            val seen = it.firstLetterSeenByVerse[id]
            val seenRatio = if (seen != null && seen.total > 0) seen.seen.size.toFloat() / seen.total else 0f
            it.copy(hintRevealedRatio = maxOf(ratio, seenRatio))
        }
    }

    fun recordFirstLetterSeen(verseId: Long, indices: Set<Int>, total: Int) {
        _uiState.update {
            val existing = it.firstLetterSeenByVerse[verseId]?.seen.orEmpty()
            it.copy(firstLetterSeenByVerse = it.firstLetterSeenByVerse +
                (verseId to FirstLetterExposure((existing + indices).distinct().sorted(), total)))
        }
    }

    fun updateEraserRatio(ratio: Float) {
        _uiState.update { it.copy(eraserHiddenRatio = ratio) }
    }

    fun recordScrambleAttempt(accuracy: Float) {
        _uiState.update {
            it.copy(
                scrambleAccuracy = accuracy,
                isRevealed = true
            )
        }
    }

    fun recordSpeechAttempt(accuracy: Int, committedText: String) {
        _uiState.update {
            it.copy(
                verseCommitted = committedText,
                verseAccuracy = accuracy,
                isRevealed = true
            )
        }
    }

    fun setAnchorInput(text: String) {
        _uiState.update { it.copy(anchorInput = text) }
    }

    fun checkAnchorAnswer() {
        val current = _uiState.value.currentItem as? SessionItem.Anchor ?: return
        val judgement = AnchorJudge.judgeByDirection(
            typed = _uiState.value.anchorInput,
            direction = current.direction,
            word = current.word,
            chapter = current.chapter,
            siblings = current.siblings
        )
        _uiState.update {
            it.copy(
                isRevealed = true,
                anchorJudgement = judgement
            )
        }
    }

    fun advanceIntroduce() {
        _uiState.update {
            val plan = it.plan ?: return@update it
            if (it.currentItem !is SessionItem.Introduce || it.isGrading || it.isFinished ||
                it.currentIndex + 1 >= plan.items.size) return@update it
            it.copy(
                currentIndex = it.currentIndex + 1,
                isRevealed = false,
                anchorInput = "",
                anchorJudgement = null
            )
        }
    }

    fun gradeCurrent(score: Int) {
        val state = _uiState.value
        if (state.isGrading || state.isFinished || state.gradingError != null || !state.isRevealed) return
        val item = state.currentItem ?: return
        if (item is SessionItem.Introduce) return

        _uiState.update { it.copy(isGrading = true) }
        viewModelScope.launch {
            try {
            when (item) {
                is SessionItem.Verse -> {
                    val effectiveScore = score.coerceAtMost(state.gradeCeiling)
                    val (cueLevel, modeName, accuracy) = when (state.activeVerseMode) {
                        PracticeMode.TYPING -> Triple(
                            0,
                            "typing",
                            state.verseAccuracy?.let { it / 100.0 }
                        )
                        PracticeMode.READ -> Triple(0, "reveal", null)
                        PracticeMode.FIRST_LETTER -> {
                            val ratio = state.hintRevealedRatio ?: 0f
                            val cue = when {
                                ratio > 0.75f -> CueLevel.FULL.levelNumber
                                ratio > 0.25f -> CueLevel.FIRST_LETTERS.levelNumber
                                ratio > 0f -> CueLevel.SPARSE.levelNumber
                                else -> CueLevel.FIRST_LETTERS.levelNumber
                            }
                            Triple(cue, "first_letters", (1.0 - ratio.toDouble()).coerceIn(0.0, 1.0))
                        }
                        PracticeMode.ERASER -> {
                            val hidden = state.eraserHiddenRatio ?: 0.25f
                            val cue = when {
                                hidden >= 0.75f -> CueLevel.NONE.levelNumber
                                hidden >= 0.50f -> CueLevel.SPARSE.levelNumber
                                else -> CueLevel.FIRST_LETTERS.levelNumber
                            }
                            Triple(cue, "eraser", hidden.toDouble())
                        }
                        PracticeMode.SCRAMBLE -> {
                            val acc = state.scrambleAccuracy?.toDouble() ?: 1.0
                            Triple(CueLevel.FIRST_LETTERS.levelNumber, "scramble", acc)
                        }
                        PracticeMode.SPEECH -> {
                            val acc = (state.verseAccuracy ?: 0) / 100.0
                            Triple(0, "speech", acc)
                        }
                        PracticeMode.LISTEN -> {
                            Triple(0, "listen", 1.0)
                        }
                        PracticeMode.IMMERSED -> {
                            Triple(0, "immersed", null)
                        }
                        PracticeMode.BUILD, PracticeMode.REFERENCE -> Triple(4, "learning", null)
                    }
                    if (state.verseAssisted) repository.recordPracticeActivity(item.verseId, "practice", item.id, modeName, 0, emptyMap())
                    else repository.gradeUserVerseAndUpdateSession(
                        id = item.verseId,
                        score = effectiveScore,
                        cueLevel = maxOf(cueLevel, exposureCueLevel(combineExposure(state.firstLetterSeenByVerse[item.verseId], state.immersiveSeenByVerse[item.verseId])),
                            exposureCueLevel(state.firstLetterSeenByVerse[item.verseId]), exposureCueLevel(state.immersiveSeenByVerse[item.verseId])),
                        mode = modeName,
                        measuredAccuracy = accuracy,
                        sessionUpdates = emptyMap()
                    )
                }
                is SessionItem.Anchor -> {
                    repository.gradeChapterAnchor(item.bookId, item.chapter, score, item.direction.name)
                }
                is SessionItem.Theme -> {
                    repository.gradeThemeProgress(item.bookId, score)
                }
                is SessionItem.Introduce -> {
                    // Introduce items are not graded
                }
            }

            val recordedScore = if (item is SessionItem.Verse) score.coerceAtMost(state.gradeCeiling) else score
            val newOutcomes = state.outcomes + SessionOutcome(item.id, if (state.verseAssisted) "practice" else item.kind, if (state.verseAssisted) 0 else recordedScore)
            val nextIndex = state.currentIndex + 1
            val itemsCount = state.plan?.items?.size ?: 0

            if (nextIndex >= itemsCount) {
                // Session finished!
                val duration = System.currentTimeMillis() - state.startedAtMs
                val warning = try {
                    repository.recordSessionAdherence(completed = true, durationMs = duration)
                    sessionRecorded = true
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    "Your reviews are saved, but session statistics could not be recorded."
                }

                _uiState.update {
                    it.copy(
                        currentIndex = nextIndex,
                        isRevealed = false,
                        isFinished = true,
                        sessionWarning = warning,
                        outcomes = newOutcomes,
                        anchorInput = "",
                        anchorJudgement = null,
                        verseAccuracy = null,
                        verseCommitted = null,
                        hintRevealedRatio = null,
                        eraserHiddenRatio = null,
                        scrambleAccuracy = null
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        currentIndex = nextIndex,
                        isRevealed = false,
                        outcomes = newOutcomes,
                        anchorInput = "",
                        anchorJudgement = null,
                        verseAccuracy = null,
                        verseCommitted = null,
                        hintRevealedRatio = null,
                        eraserHiddenRatio = null,
                        scrambleAccuracy = null
                    )
                }
            }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(gradingError = "Could not confirm this review was saved. Leave and reopen practice before trying again.") }
            } finally {
                _uiState.update { it.copy(isGrading = false) }
            }
        }
    }

    fun keepGoing() {
        loadSession(forceNew = true)
    }

    fun nextStep() {
        val state = _uiState.value
        val itemsCount = state.plan?.items?.size ?: 0
        if (state.currentIndex + 1 < itemsCount) {
            _uiState.update {
                it.copy(
                    currentIndex = it.currentIndex + 1,
                    isRevealed = false,
                    anchorInput = "",
                    anchorJudgement = null
                )
            }
            if (_uiState.value.isTtsSpeaking) {
                playCurrentItemTts()
            }
        }
    }

    fun prevStep() {
        val state = _uiState.value
        if (state.currentIndex > 0) {
            _uiState.update {
                it.copy(
                    currentIndex = it.currentIndex - 1,
                    isRevealed = false,
                    anchorInput = "",
                    anchorJudgement = null
                )
            }
            if (_uiState.value.isTtsSpeaking) {
                playCurrentItemTts()
            }
        }
    }

    private var ttsJob: kotlinx.coroutines.Job? = null

    fun toggleTts() {
        val isSpeaking = _uiState.value.isTtsSpeaking
        if (isSpeaking) {
            stopTts()
        } else {
            _uiState.update { it.copy(isTtsSpeaking = true) }
            playCurrentItemTts()
        }
    }

    private fun playCurrentItemTts() {
        ttsJob?.cancel()
        val item = _uiState.value.currentItem as? SessionItem.Verse
        if (item == null || !_uiState.value.isTtsSpeaking) {
            stopTts()
            return
        }

        val rawText = item.textEn.ifBlank { item.textTe }
        val cleanText = immersiveText(rawText)
        val ref = "${item.bookName} ${item.displayRef}"
        val textToSpeak = "$ref. $cleanText"
        val isEn = item.textEn.isNotBlank()

        val started = ttsManager.speak(textToSpeak, langCode = if (isEn) "en" else "te", onFailure = { stopTts() }, onDone = {
            ttsJob = viewModelScope.launch {
                if (!_uiState.value.isTtsSpeaking) return@launch
                _uiState.update { it.copy(isTtsSpeaking = false) }
            }
        })
        if (!started) stopTts()
    }

    fun stopTts() {
        ttsJob?.cancel()
        ttsJob = null
        ttsManager.stop()
        _uiState.update { it.copy(isTtsSpeaking = false) }
    }

    override fun onCleared() {
        super.onCleared()
        ttsManager.shutdown()
    }

    fun abandonSession() {
        val state = _uiState.value
        val itemsCount = state.plan?.items?.size ?: 0
        if (!sessionRecorded && state.currentIndex > 0 && state.currentIndex < itemsCount) {
            val duration = System.currentTimeMillis() - state.startedAtMs
            viewModelScope.launch {
                try {
                    repository.recordSessionAdherence(
                        completed = false,
                        durationMs = duration,
                        abandonedAt = state.currentIndex
                    )
                    sessionRecorded = true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Completed reviews remain saved even if session statistics cannot be recorded.
                }
            }
        }
    }
}
