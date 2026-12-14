package io.github.kanakaiah.remora.ui.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kanakaiah.remora.data.db.ChapterProgressEntity
import io.github.kanakaiah.remora.data.model.Book
import io.github.kanakaiah.remora.data.model.BibleTranslation
import io.github.kanakaiah.remora.data.model.ChapterAnchor
import io.github.kanakaiah.remora.data.model.CrossReference
import io.github.kanakaiah.remora.data.model.OriginalWord
import io.github.kanakaiah.remora.data.model.StepBibleWordOccurrence
import io.github.kanakaiah.remora.data.model.StrongsOccurrence
import io.github.kanakaiah.remora.data.model.StrongsEntry
import io.github.kanakaiah.remora.data.model.Topic
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.data.model.Verse
import io.github.kanakaiah.remora.data.model.VerseConnectionsData
import io.github.kanakaiah.remora.data.repository.BibleRepository
import io.github.kanakaiah.remora.data.service.KjvService
import io.github.kanakaiah.remora.util.KjvVersification
import io.github.kanakaiah.remora.util.StrongsParser
import io.github.kanakaiah.remora.util.BackgroundListenService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import io.github.kanakaiah.remora.data.model.ReadingPosition

enum class FontSizeScale(
    val label: String,
    val multiplier: Float,
    val spSize: Float,
    val lineHeightSp: Float
) {
    XS("XS", 0.82f, 15f, 23f),
    S("S", 1.00f, 18f, 28f),
    M("M", 1.28f, 23f, 36f),
    L("L", 1.60f, 29f, 45f),
    XL("XL", 2.00f, 36f, 56f);

    companion object {
        fun fromMultiplier(multiplier: Float): FontSizeScale = when {
            multiplier <= 0.90f -> XS
            multiplier <= 1.12f -> S
            multiplier <= 1.42f -> M
            multiplier <= 1.78f -> L
            else -> XL
        }
    }
}

enum class BibleLanguage(val code: String, val displayName: String) {
    TELUGU("TE", "తెలుగు"),
    TAMIL("TA", "தமிழ்"),
    ENGLISH("EN", "English")
}

data class ReaderUiState(
    val books: List<Book> = emptyList(),
    val currentBook: Book? = null,
    val currentChapter: Int = 1,
    val hasSavedReadingPosition: Boolean = false,
    val verses: List<Verse> = emptyList(),
    val paragraphBreaks: Set<Int> = emptySet(),
    val crossRefCounts: Map<Int, Int> = emptyMap(),
    val otQuotes: Set<Int> = emptySet(),
    val selectedVerses: Set<Int> = emptySet(),
    val crossRefSheetVerses: List<Int>? = null,
    val crossRefsForSheet: List<CrossReference> = emptyList(),
    val connectionsData: VerseConnectionsData? = null,
    val connectionsMinVotes: Int = 4,
    val connectionsInitialSection: String? = null,
    val connectionsQuoteTextEn: String? = null,
    val connectionsQuoteTextTe: String? = null,
    val connectionsQuoteTextTa: String? = null,
    val stepBibleWordOccurrences: Map<Int, List<StepBibleWordOccurrence>> = emptyMap(),
    val isTtsSpeaking: Boolean = false,
    val activeTtsVerse: Int? = null,
    val fontSizeScale: FontSizeScale = FontSizeScale.S,
    val activeVersion: String = "LSB",
    val language: BibleLanguage = BibleLanguage.ENGLISH,
    val showBookSelector: Boolean = false,
    val showSettings: Boolean = false,
    val selectedStrongs: StrongsEntry? = null,
    val isImmersive: Boolean = false,
    val isLoading: Boolean = true,
    val toastMessage: String? = null,
    val alphaMode: Boolean = false,
    val originalWordsVerse: Int? = null,
    val originalWordsList: List<OriginalWord> = emptyList(),
    val isOriginalWordsLoading: Boolean = false,
    val occurrencesStrongs: StrongsEntry? = null,
    val occurrencesList: List<StrongsOccurrence> = emptyList(),
    val isOccurrencesLoading: Boolean = false,
    val occurrencesError: String? = null,
    val kjvChapterVerses: Map<Int, String> = emptyMap(),
    val settingsRevision: Int = 0,
    val readerTheme: ReaderTheme = ReaderTheme.OBSIDIAN,
    val readerFontFamily: ReaderFontFamily = ReaderFontFamily.INTER,
    val currentAnchor: ChapterAnchor? = null,
    val chapterProgress: ChapterProgressEntity? = null,
    val isChapterRecallSaving: Boolean = false,
    val chapterRecallError: String? = null,
    val isAnchorDismissed: Boolean = false,
    val anchorWordRevealed: Boolean = false,
    val showAnchorScene: Boolean = false,
    val flashVerse: Int? = null,
    val memorizedVerses: Set<Int> = emptySet(),
    val bionicReading: Boolean = false,
    val lineSpacing: LineSpacing = LineSpacing.NORMAL,
    val bionicIntensity: BionicIntensity = BionicIntensity.MEDIUM,
    val topics: List<Topic> = emptyList(),
    val anchorReveal: String = "tap",
    val showSectionHeadings: Boolean = true,
    val showVerseNumbers: Boolean = true,
    val showParagraphMarks: Boolean = true,
    val showCrossRefMarkers: Boolean = true,
    val showReadingOptions: Boolean = false,
    val continueChapters: Boolean = true,
    val chapterWindow: List<ReaderChapter> = emptyList(),
    val navigationId: Int = 0,
    val navigationVerse: Int? = null,
    val visibleVerse: Int? = null,
    val chapterError: String? = null,
    val loadingEdges: Set<Int> = emptySet(),
    val edgeErrors: Map<Int, String> = emptyMap(),
    val audioPosition: ReadingPosition? = null,
    val followAudio: Boolean = true,
    val audioBuffering: Boolean = false,
    val audioContinuationError: String? = null
)

class ReaderViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: BibleRepository = BibleRepository(application),
    private val kjvService: KjvService = KjvService(),
    private val playback: StateFlow<io.github.kanakaiah.remora.util.BackgroundListenState> = BackgroundListenService.state
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var chapterLoadJob: Job? = null
    private val positionCommitMutex = Mutex()
    private val edgeJobs = mutableMapOf<Int, Job>()
    private var navigationGeneration = 0
    private var positionJob: Job? = null
    private var retryNavigation: (() -> Unit)? = null
    private var loadingForAudio = false
    private var audioRetryJob: Job? = null
    private var versionSaveJob: Job? = null
    private var requestedVersion: String? = null
    private val versionCommitMutex = Mutex()

    init {
        loadInitialData()
        observeTts()
    }

    private fun observeTts() {
        viewModelScope.launch {
            var requestedSource: String? = null
            playback.collect { tts ->
                val parts = tts.source.split(':')
                val bookId = parts.getOrNull(1)?.toIntOrNull()
                val chapter = parts.getOrNull(2)?.toIntOrNull()
                val owns = parts.firstOrNull() == "reader" && bookId != null && chapter != null
                val position = if (owns) ReadingPosition(bookId, chapter, tts.itemId.toInt().takeIf { it > 0 }) else null
                _uiState.update {
                    it.copy(isTtsSpeaking = owns && tts.playing,
                        audioPosition = position,
                        audioBuffering = owns && tts.buffering,
                        audioContinuationError = if (owns && it.audioBuffering && tts.error != null) tts.error
                            else if (tts.playing) null else it.audioContinuationError,
                        visibleVerse = if (owns && tts.playing && it.followAudio && bookId == it.currentBook?.id && chapter == it.currentChapter) position?.verse else it.visibleVerse,
                        activeTtsVerse = if (owns && tts.playing && bookId == it.currentBook?.id && chapter == it.currentChapter) position?.verse else null,
                        toastMessage = if (owns && tts.error != null) tts.error else it.toastMessage)
                }
                if (!tts.playing && loadingForAudio) {
                    chapterLoadJob?.cancel()
                    loadingForAudio = false
                    _uiState.update { it.copy(isLoading = false) }
                }
                if (owns && tts.playing && position != null && _uiState.value.followAudio)
                    persistVisiblePosition(position)
                val current = _uiState.value
                if (owns && tts.playing && current.followAudio && current.currentBook != null && tts.source != requestedSource) {
                    requestedSource = tts.source
                    if (current.currentBook.id != bookId || current.currentChapter != chapter) {
                        loadChapter(bookId, chapter, continuous = true, audio = true, targetVerse = position?.verse)
                    }
                }
                if (!tts.playing) requestedSource = null
            }
        }
    }

    private fun extractMemorizedVerseNumbers(userVerses: List<UserMemoryVerse>, bookId: Int, chapter: Int): Set<Int> {
        return userVerses
            .filter { it.bookId == bookId && it.chapter == chapter }
            .flatMap { uv ->
                val end = uv.endVerse
                if (end != null && end >= uv.verse) (uv.verse..end).toList()
                else listOf(uv.verse)
            }
            .toSet()
    }

    private fun loadInitialData() {
        chapterLoadJob = viewModelScope.launch {
            val books = repository.getBooks()
            val topics = repository.getTopics()
            val saved = ReadingPosition.decode(repository.getSessionState(ReadingPosition.STORAGE_KEY))
            val savedBook = books.firstOrNull { it.id == saved?.bookId }
            val firstBook = savedBook ?: books.firstOrNull { it.id == 1 } ?: books.firstOrNull()
            val chapter = if (savedBook != null) saved!!.chapter.coerceIn(1, savedBook.chapters) else 1
            val settings = repository.getAppSettings()
            val activeVer = BibleTranslation.normalizeCode(settings.bibleVersion.ifBlank { "LSB" })
            val lang = when (activeVer) {
                "TELIRV" -> BibleLanguage.TELUGU
                "TBSI" -> BibleLanguage.TAMIL
                else -> BibleLanguage.ENGLISH
            }

            if (firstBook != null) {
                retryNavigation = { loadChapter(firstBook.id, chapter, targetVerse = saved?.verse, version = activeVer) }
                _uiState.update { it.copy(books = books, topics = topics, currentBook = firstBook,
                    currentChapter = chapter, activeVersion = activeVer, language = lang, continueChapters = settings.continueChapters) }
                try {
                    val rawVerses = repository.getReaderChapter(firstBook.id, chapter, activeVer)
                    val verses = rawVerses
                    val breaks = repository.getParagraphBreaks(firstBook.id, chapter)
                    val crossRefCounts = repository.getCrossReferenceCountsForChapter(firstBook.id, chapter)
                    val otQuotes = repository.getOtQuotesForChapter(firstBook.id, chapter)
                    val anchors = repository.getChapterAnchors(firstBook.id)
                    val currentAnchor = anchors.find { it.chapter == chapter }
                    val chapterProgress = repository.getChapterProgress(firstBook.id)[chapter]
                    // Read highlighting metadata without fetching the whole practice library.
                    val memorized = repository.getMemorizedVerseNumbers(firstBook.id, chapter)
                    val fontScale = FontSizeScale.fromMultiplier(settings.fontSize)
                    val fontFam = ReaderFontFamily.fromKey(settings.fontFamily)
                    val theme = ReaderTheme.fromKey(settings.theme)
                    val spacing = LineSpacing.fromKey(settings.lineSpacing)
                    val bionicInt = BionicIntensity.fromKey(settings.bionicIntensity)

                    _uiState.update {
                        it.copy(
                            books = books,
                            topics = topics,
                            currentBook = firstBook,
                            currentChapter = chapter,
                            hasSavedReadingPosition = savedBook != null,
                            navigationVerse = saved?.verse,
                            visibleVerse = saved?.verse,
                            chapterWindow = listOf(ReaderChapter(firstBook, chapter, activeVer, verses, breaks,
                                crossRefCounts, otQuotes, currentAnchor, chapterProgress, memorized)),
                            activeVersion = activeVer,
                            language = lang,
                            verses = verses,
                            paragraphBreaks = breaks,
                            crossRefCounts = crossRefCounts,
                            otQuotes = otQuotes,
                            currentAnchor = currentAnchor,
                            chapterProgress = chapterProgress,
                            memorizedVerses = memorized,
                            fontSizeScale = fontScale,
                            readerFontFamily = fontFam,
                            readerTheme = theme,
                            lineSpacing = spacing,
                            bionicIntensity = bionicInt,
                            bionicReading = settings.bionicReading,
                            continueChapters = settings.continueChapters,
                            anchorReveal = settings.anchorReveal,
                            showSectionHeadings = settings.showSectionHeadings,
                            showVerseNumbers = settings.showVerseNumbers,
                            showParagraphMarks = settings.showParagraphMarks,
                            showCrossRefMarkers = settings.showCrossRefMarkers,
                            anchorWordRevealed = settings.anchorReveal == "always",
                            showAnchorScene = false,
                            isLoading = false
                        )
                    }
                    if (_uiState.value.isTtsSpeaking) returnToAudio()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (_: Exception) {
                    _uiState.update { it.copy(isLoading = false, chapterError = "Couldn't load this chapter. Check your connection and retry.") }
                }
            }
        }
    }

    fun selectBookAndChapterById(bookId: Int, chapter: Int = 1) = loadChapter(bookId, chapter)

    suspend fun restoreReadingContext(bookId: Int, chapter: Int, selection: Set<Int>) {
        loadChapter(bookId, chapter)
        val requestedJob = chapterLoadJob
        requestedJob?.join()
        if (requestedJob == chapterLoadJob) {
            _uiState.update { current ->
                if (current.currentBook?.id == bookId && current.currentChapter == chapter && !current.isLoading) {
                    val available = current.verses.map { it.verse }.toSet()
                    current.copy(selectedVerses = selection.intersect(available))
                } else current
            }
        }
    }

    fun selectBookAndChapter(book: Book, chapter: Int) = loadChapter(book.id, chapter)

    suspend fun getPassageVerseNumbers(book: Book, chapter: Int, version: String): List<Int> =
        repository.getReaderChapter(book.id, chapter, version).map { it.verse }

    private fun loadChapter(bookId: Int, requestedChapter: Int, continuous: Boolean = false,
                            audio: Boolean = false, targetVerse: Int? = null, version: String? = null) {
        if (!audio) stopTts()
        loadingForAudio = audio
        navigationGeneration++
        positionJob?.cancel()
        edgeJobs.values.forEach { it.cancel() }
        edgeJobs.clear()
        retryNavigation = { loadChapter(bookId, requestedChapter, continuous, false, targetVerse, version) }
        originalWordsGeneration++
        originalWordsJob?.cancel()
        val previous = chapterLoadJob
        previous?.cancel()
        chapterLoadJob = viewModelScope.launch {
            try {
                // Let the previous request finish cancellation before loading the next chapter.
                previous?.join()
                val books = _uiState.value.books.ifEmpty { repository.getBooks() }
                val book = books.firstOrNull { it.id == bookId } ?: return@launch
                val chapter = requestedChapter.coerceIn(1, book.chapters)
                val topics = if (_uiState.value.books.isEmpty()) repository.getTopics() else _uiState.value.topics

                _uiState.update {
                    it.copy(
                        isLoading = true,
                        chapterError = null,
                        audioContinuationError = null,
                        loadingEdges = emptySet(),
                        edgeErrors = emptyMap(),
                        followAudio = if (audio) it.followAudio else true,
                        isChapterRecallSaving = false,
                        chapterRecallError = null,
                        showBookSelector = false,
                        selectedVerses = emptySet(),
                        crossRefSheetVerses = null,
                        connectionsData = null,
                        connectionsInitialSection = null,
                        originalWordsVerse = null,
                        originalWordsList = emptyList()
                    )
                }
                val settings = repository.getAppSettings()
                val activeVer = version ?: requestedVersion ?: BibleTranslation.normalizeCode(settings.bibleVersion.ifBlank { _uiState.value.activeVersion })
                val lang = when (activeVer) {
                    "TELIRV" -> BibleLanguage.TELUGU
                    "TBSI" -> BibleLanguage.TAMIL
                    else -> BibleLanguage.ENGLISH
                }
                val rawVerses = repository.getReaderChapter(book.id, chapter, activeVer)
                require(rawVerses.isNotEmpty()) { "Chapter unavailable" }
                val verses = rawVerses
                val breaks = repository.getParagraphBreaks(book.id, chapter)
                val crossRefCounts = repository.getCrossReferenceCountsForChapter(book.id, chapter)
                val otQuotes = repository.getOtQuotesForChapter(book.id, chapter)
                val anchors = repository.getChapterAnchors(book.id)
                val currentAnchor = anchors.find { it.chapter == chapter }
                val chapterProgress = repository.getChapterProgress(book.id)[chapter]
                // Read highlighting metadata without fetching the whole practice library.
                val memorized = repository.getMemorizedVerseNumbers(book.id, chapter)
                val fontScale = FontSizeScale.fromMultiplier(settings.fontSize)
                val fontFam = ReaderFontFamily.fromKey(settings.fontFamily)
                val theme = ReaderTheme.fromKey(settings.theme)
                val spacing = LineSpacing.fromKey(settings.lineSpacing)
                val bionicInt = BionicIntensity.fromKey(settings.bionicIntensity)
                val kjvMap = if (_uiState.value.alphaMode) {
                    kjvService.getChapterKjv(book.id, chapter) ?: emptyMap()
                } else {
                    emptyMap()
                }
                val loaded = ReaderChapter(book, chapter, activeVer, verses, breaks, crossRefCounts, otQuotes,
                    currentAnchor, chapterProgress, memorized)
                val focusVerse = if (targetVerse == -1) verses.last().verse else targetVerse?.let { target ->
                    verses.firstOrNull { it.verse >= target }?.verse ?: verses.last().verse
                }
                // A canceled SQLite call can finish its write before cancellation is observed.
                // Serialize commits even when several intermediate requests are canceled.
                positionCommitMutex.withLock {
                    ensureActive()
                    repository.setSessionState(ReadingPosition.STORAGE_KEY, ReadingPosition(book.id, chapter, focusVerse).encode())
                    _uiState.update {
                        val speech = playback.value
                        val ownsSpeech = speech.playing && speech.source == "reader:${book.id}:$chapter"
                        it.copy(
                            books = books,
                            topics = topics,
                            hasSavedReadingPosition = true,
                            chapterWindow = if (continuous && it.activeVersion == activeVer && settings.continueChapters)
                                mergeReadingWindow(it.chapterWindow, loaded, books) else listOf(loaded),
                            navigationId = it.navigationId + 1,
                            navigationVerse = focusVerse,
                            visibleVerse = focusVerse,
                            chapterError = null,
                            currentBook = book,
                            currentChapter = chapter,
                            isTtsSpeaking = playback.value.playing && playback.value.source.startsWith("reader:"),
                            activeTtsVerse = if (ownsSpeech) speech.itemId.toInt() else null,
                            activeVersion = activeVer,
                            language = lang,
                            verses = verses,
                            paragraphBreaks = breaks,
                            crossRefCounts = crossRefCounts,
                            otQuotes = otQuotes,
                            currentAnchor = currentAnchor,
                            chapterProgress = chapterProgress,
                            memorizedVerses = memorized,
                            fontSizeScale = fontScale,
                            readerFontFamily = fontFam,
                            readerTheme = theme,
                            lineSpacing = spacing,
                            bionicIntensity = bionicInt,
                            bionicReading = settings.bionicReading,
                            continueChapters = settings.continueChapters,
                            anchorReveal = settings.anchorReveal,
                            showSectionHeadings = settings.showSectionHeadings,
                            showVerseNumbers = settings.showVerseNumbers,
                            showParagraphMarks = settings.showParagraphMarks,
                            showCrossRefMarkers = settings.showCrossRefMarkers,
                            anchorWordRevealed = settings.anchorReveal == "always",
                            showAnchorScene = false,
                            isAnchorDismissed = false,
                            kjvChapterVerses = kjvMap,
                            isLoading = false
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, chapterError = "Couldn't load this chapter. Check your connection and retry.") }
            }
            loadingForAudio = false
        }
    }

    private var chapterRecallJob: kotlinx.coroutines.Job? = null

    fun gradeChapterRecall(score: Int) {
        if (chapterRecallJob?.isActive == true || _uiState.value.chapterRecallError != null) return
        val b = _uiState.value.currentBook ?: return
        val ch = _uiState.value.currentChapter
        _uiState.update { it.copy(isChapterRecallSaving = true, chapterRecallError = null) }
        chapterRecallJob = viewModelScope.launch {
            try {
                val updated = repository.gradeChapterAnchor(b.id, ch, score)
                _uiState.update { current ->
                    if (current.currentBook?.id == b.id && current.currentChapter == ch) current.copy(chapterProgress = updated, isAnchorDismissed = true, isChapterRecallSaving = false) else current
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { current ->
                    if (current.currentBook?.id == b.id && current.currentChapter == ch) current.copy(isChapterRecallSaving = false, chapterRecallError = "Could not confirm the save. Check chapter progress before trying again.") else current
                }
            }
        }
    }

    fun dismissChapterRecall() {
        _uiState.update { it.copy(isAnchorDismissed = true) }
    }

    fun revealAnchorWord() {
        _uiState.update { it.copy(anchorWordRevealed = true, showAnchorScene = true) }
    }

    fun toggleAnchorScene() {
        _uiState.update { it.copy(showAnchorScene = !it.showAnchorScene) }
    }

    fun setFlashVerse(verse: Int?) {
        _uiState.update { it.copy(flashVerse = verse) }
    }

    fun toggleReadingOptions(show: Boolean? = null) {
        _uiState.update { it.copy(showReadingOptions = show ?: !it.showReadingOptions) }
    }

    fun toggleReadingOption(key: String) {
        viewModelScope.launch {
            val current = repository.getAppSettings()
            val updated = when (key) {
                "bionicReading" -> current.copy(bionicReading = !current.bionicReading)
                "showSectionHeadings" -> current.copy(showSectionHeadings = !current.showSectionHeadings)
                "showVerseNumbers" -> current.copy(showVerseNumbers = !current.showVerseNumbers)
                "showParagraphMarks" -> current.copy(showParagraphMarks = !current.showParagraphMarks)
                "showCrossRefMarkers" -> current.copy(showCrossRefMarkers = !current.showCrossRefMarkers)
                else -> current
            }
            saveReaderSettings(updated)
            _uiState.update {
                it.copy(
                    bionicReading = updated.bionicReading,
                    showSectionHeadings = updated.showSectionHeadings,
                    showVerseNumbers = updated.showVerseNumbers,
                    showParagraphMarks = updated.showParagraphMarks,
                    showCrossRefMarkers = updated.showCrossRefMarkers
                )
            }
        }
    }

    fun setBibleVersion(version: String) {
        val v = BibleTranslation.normalizeCode(version)
        val current = _uiState.value
        val book = current.currentBook ?: return
        requestedVersion = v
        versionSaveJob?.cancel()
        stopTts()
        loadChapter(book.id, current.currentChapter, targetVerse = current.visibleVerse, version = v)
        versionSaveJob = viewModelScope.launch {
            versionCommitMutex.withLock {
                ensureActive()
                saveReaderSettings(repository.getAppSettings().copy(bibleVersion = v))
                ensureActive()
                if (requestedVersion == v) requestedVersion = null
            }
        }
    }

    fun nextChapter() = moveChapter(1)
    fun previousChapter() = moveChapter(-1)

    private fun moveChapter(direction: Int) {
        val state = _uiState.value
        val next = adjacentReadingChapter(state.books, state.currentBook?.id ?: return, state.currentChapter, direction) ?: return
        loadChapter(next.bookId, next.chapter)
    }

    fun continueImmerse(direction: Int) {
        val state = _uiState.value
        if (state.isLoading || !state.continueChapters) return
        val next = adjacentReadingChapter(state.books, state.currentBook?.id ?: return, state.currentChapter, direction) ?: return
        loadChapter(next.bookId, next.chapter, continuous = true, targetVerse = if (direction > 0) 1 else -1)
    }

    fun retryChapter() { retryNavigation?.invoke() }

    fun retryAudioContinuation() {
        val current = _uiState.value
        val from = current.audioPosition ?: return
        val next = adjacentReadingChapter(current.books, from.bookId, from.chapter, 1) ?: return
        loadChapter(next.bookId, next.chapter, continuous = true, targetVerse = 1)
        val requested = chapterLoadJob
        audioRetryJob = viewModelScope.launch {
            requested?.join()
            ensureActive()
            val loaded = _uiState.value
            if (requested == chapterLoadJob && loaded.chapterError == null && loaded.currentBook?.id == next.bookId && loaded.currentChapter == next.chapter)
                startTts(fromVerse = loaded.verses.firstOrNull()?.verse)
        }
    }

    fun setContinueChapters(enabled: Boolean) {
        if (_uiState.value.isLoading) return
        BackgroundListenService.setReaderContinuation(getApplication(), enabled)
        navigationGeneration++
        edgeJobs.values.forEach { it.cancel() }
        edgeJobs.clear()
        _uiState.update { current -> current.copy(continueChapters = enabled, loadingEdges = emptySet(), edgeErrors = emptyMap(),
            chapterWindow = if (enabled) current.chapterWindow else current.chapterWindow.filter {
                it.book.id == current.currentBook?.id && it.chapter == current.currentChapter
            }) }
        viewModelScope.launch { saveReaderSettings(repository.getAppSettings().copy(continueChapters = enabled)) }
    }

    private suspend fun readStreamChapter(position: ReadingPosition, version: String): ReaderChapter {
        val book = _uiState.value.books.first { it.id == position.bookId }
        val raw = repository.getReaderChapter(book.id, position.chapter, version)
        require(raw.isNotEmpty()) { "Chapter unavailable" }
        return ReaderChapter(book, position.chapter, version,
            raw,
            repository.getParagraphBreaks(book.id, position.chapter),
            repository.getCrossReferenceCountsForChapter(book.id, position.chapter),
            repository.getOtQuotesForChapter(book.id, position.chapter),
            repository.getChapterAnchors(book.id).find { it.chapter == position.chapter },
            repository.getChapterProgress(book.id)[position.chapter],
            repository.getMemorizedVerseNumbers(book.id, position.chapter))
    }

    fun prefetchChapter(direction: Int, retry: Boolean = false) {
        val state = _uiState.value
        if (!state.continueChapters || state.isLoading || edgeJobs[direction]?.isActive == true ||
            (!retry && direction in state.edgeErrors)) return
        val edge = (if (direction > 0) state.chapterWindow.lastOrNull() else state.chapterWindow.firstOrNull()) ?: return
        // Keep at most two neighbours on either side. Do not crawl ahead without reader intent.
        val currentIndex = state.chapterWindow.indexOfFirst { it.book.id == state.currentBook?.id && it.chapter == state.currentChapter }
        if (direction > 0 && state.chapterWindow.lastIndex - currentIndex >= 2 || direction < 0 && currentIndex >= 2) return
        val next = adjacentReadingChapter(state.books, edge.book.id, edge.chapter, direction) ?: return
        val generation = navigationGeneration
        _uiState.update { it.copy(loadingEdges = it.loadingEdges + direction, edgeErrors = it.edgeErrors - direction) }
        edgeJobs[direction] = viewModelScope.launch {
            try {
                val loaded = readStreamChapter(next, state.activeVersion)
                ensureActive()
                if (generation != navigationGeneration) return@launch
                _uiState.update { current -> current.copy(chapterWindow = boundedChapterWindow(current.chapterWindow + loaded,
                    ReadingPosition(current.currentBook!!.id, current.currentChapter)), loadingEdges = current.loadingEdges - direction) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (_: Exception) {
                if (generation == navigationGeneration) _uiState.update {
                    it.copy(loadingEdges = it.loadingEdges - direction,
                        edgeErrors = it.edgeErrors + (direction to "Couldn't load the ${if (direction > 0) "next" else "previous"} chapter."))
                }
            }
        }
    }

    /** A viewport change is not a navigation request: no reset, reload, or speech stop. */
    fun updateReadingPosition(bookId: Int, chapter: Int, verse: Int) {
        val current = _uiState.value
        if (current.isLoading || current.selectedVerses.isNotEmpty()) return
        val loaded = current.chapterWindow.find { it.book.id == bookId && it.chapter == chapter } ?: return
        if (verse !in loaded.verses.map { it.verse }) return
        if (current.currentBook?.id == bookId && current.currentChapter == chapter && current.visibleVerse == verse) return
        activateStreamChapter(loaded, verse)
        persistVisiblePosition(ReadingPosition(bookId, chapter, verse))
    }

    private fun activateStreamChapter(loaded: ReaderChapter, verse: Int) {
        _uiState.update { current ->
            val changed = current.currentBook?.id != loaded.book.id || current.currentChapter != loaded.chapter
            val speech = current.audioPosition
            current.copy(currentBook = loaded.book, currentChapter = loaded.chapter, verses = loaded.verses,
                visibleVerse = verse, hasSavedReadingPosition = true,
                paragraphBreaks = loaded.paragraphBreaks, crossRefCounts = loaded.crossRefCounts,
                otQuotes = loaded.otQuotes, currentAnchor = loaded.anchor, chapterProgress = loaded.progress,
                memorizedVerses = loaded.memorized, selectedVerses = if (changed) emptySet() else current.selectedVerses,
                activeTtsVerse = if (current.isTtsSpeaking && speech?.bookId == loaded.book.id && speech.chapter == loaded.chapter) speech.verse else null,
                isAnchorDismissed = if (changed) false else current.isAnchorDismissed,
                anchorWordRevealed = if (changed) current.anchorReveal == "always" else current.anchorWordRevealed,
                showAnchorScene = if (changed) false else current.showAnchorScene,
                kjvChapterVerses = if (changed) emptyMap() else current.kjvChapterVerses,
                flashVerse = if (changed) null else current.flashVerse)
        }
    }

    private fun persistVisiblePosition(position: ReadingPosition) {
        positionJob?.cancel()
        positionJob = viewModelScope.launch {
            positionCommitMutex.withLock {
                ensureActive()
                repository.setSessionState(ReadingPosition.STORAGE_KEY, position.encode())
            }
        }
    }

    fun selectStreamVerse(bookId: Int, chapter: Int, verse: Int, references: Boolean = false) {
        val loaded = _uiState.value.chapterWindow.find { it.book.id == bookId && it.chapter == chapter } ?: return
        activateStreamChapter(loaded, verse)
        persistVisiblePosition(ReadingPosition(bookId, chapter, verse))
        if (references) openCrossReferences(listOf(verse)) else toggleVerseSelection(verse)
    }

    fun pauseAudioFollow() { _uiState.update { it.copy(followAudio = false) } }
    fun returnToAudio() {
        val current = _uiState.value
        val position = current.audioPosition ?: return
        if (!current.isTtsSpeaking) return
        _uiState.update { it.copy(followAudio = true) }
        if (current.currentBook?.id != position.bookId || current.currentChapter != position.chapter) {
            loadChapter(position.bookId, position.chapter, continuous = true, audio = true, targetVerse = position.verse)
        }
    }

    // Verse Multi-Selection
    fun toggleVerseSelection(verseNumber: Int) {
        _uiState.update { current ->
            val set = current.selectedVerses.toMutableSet()
            if (set.contains(verseNumber)) {
                set.remove(verseNumber)
            } else {
                set.add(verseNumber)
            }
            current.copy(selectedVerses = set)
        }
    }

    fun clearVerseSelection() {
        _uiState.update { it.copy(selectedVerses = emptySet()) }
    }

    fun selectAllVerses() {
        _uiState.update { current ->
            current.copy(selectedVerses = current.verses.map { it.verse }.toSet())
        }
    }

    fun formatSelectedVersesForClipboard(): String {
        val book = _uiState.value.currentBook ?: return ""
        val ch = _uiState.value.currentChapter
        val lang = _uiState.value.language
        val selected = _uiState.value.selectedVerses.sorted()
        if (selected.isEmpty()) return ""

        val bookTitle = when (lang) {
            BibleLanguage.TAMIL -> book.nameTa ?: book.nameEn
            BibleLanguage.TELUGU -> book.nameTe
            else -> book.nameEn
        }
        val header = formatSelectedReference(bookTitle, ch, selected).replace('–', '-')

        val versesMap = _uiState.value.verses.associateBy { it.verse }
        val lines = selected.mapNotNull { vNum ->
            val v = versesMap[vNum] ?: return@mapNotNull null
            val text = when (lang) {
                BibleLanguage.TAMIL -> v.textTa ?: v.textEn ?: ""
                BibleLanguage.TELUGU -> v.textTe ?: v.textEn ?: ""
                else -> v.textEn ?: v.textTe ?: ""
            }
            "$vNum $text"
        }
        return "$header\n${lines.joinToString("\n")}"
    }

    fun loadTopics() {
        viewModelScope.launch {
            val t = repository.getTopics()
            _uiState.update { it.copy(topics = t) }
        }
    }

    fun createTopic(name: String, onCreated: ((io.github.kanakaiah.remora.data.model.Topic?) -> Unit)? = null) {
        viewModelScope.launch {
            try {
                val topic = repository.createTopic(name)
                loadTopics()
                onCreated?.invoke(topic)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                onCreated?.invoke(null)
            }
        }
    }

    fun addSelectedVersesToMemory(
        combineConsecutive: Boolean = false,
        topicIds: List<String> = emptyList(),
        startLearningNow: Boolean = true,
        keyword: String = "",
        onSuccess: (count: Int) -> Unit = {}
    ) {
        val book = _uiState.value.currentBook ?: return
        val ch = _uiState.value.currentChapter
        val selected = _uiState.value.selectedVerses.sorted()
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val dueDate = if (startLearningNow) now else now + 86400000L
            val trimmedKeyword = keyword.trim().takeIf { it.isNotEmpty() }

            var addedCount = 0
            if (combineConsecutive && selected.size > 1) {
                val groups = mutableListOf<MutableList<Int>>()
                var currentGroup = mutableListOf(selected[0])
                for (i in 1 until selected.size) {
                    if (selected[i] == selected[i - 1] + 1) {
                        currentGroup.add(selected[i])
                    } else {
                        groups.add(currentGroup)
                        currentGroup = mutableListOf(selected[i])
                    }
                }
                groups.add(currentGroup)

                for (grp in groups) {
                    val start = grp.first()
                    val end = if (grp.size > 1) grp.last() else null
                    val success = repository.addUserVerse(
                        bookId = book.id,
                        chapter = ch,
                        verse = start,
                        endVerse = end,
                        nextDueDate = dueDate,
                        keyword = trimmedKeyword
                    )
                    if (success) {
                        addedCount++
                        if (topicIds.isNotEmpty()) {
                            val allVerses = repository.getUserMemoryVerses()
                            val target = allVerses.find { it.bookId == book.id && it.chapter == ch && it.verse == start && it.endVerse == end }
                            if (target != null) {
                                topicIds.forEach { tid -> repository.addTopicToVerse(target.id, tid) }
                            }
                        }
                    }
                }
            } else {
                for (v in selected) {
                    val success = repository.addUserVerse(
                        bookId = book.id,
                        chapter = ch,
                        verse = v,
                        endVerse = null,
                        nextDueDate = dueDate,
                        keyword = trimmedKeyword
                    )
                    if (success) {
                        addedCount++
                        if (topicIds.isNotEmpty()) {
                            val allVerses = repository.getUserMemoryVerses()
                            val target = allVerses.find { it.bookId == book.id && it.chapter == ch && it.verse == v && it.endVerse == null }
                            if (target != null) {
                                topicIds.forEach { tid -> repository.addTopicToVerse(target.id, tid) }
                            }
                        }
                    }
                }
            }

            val updatedUserVerses = repository.getUserMemoryVerses()
            val updatedMemorized = extractMemorizedVerseNumbers(updatedUserVerses, book.id, ch)

            _uiState.update {
                it.copy(
                    selectedVerses = if (it.currentBook?.id == book.id && it.currentChapter == ch && it.selectedVerses == selected.toSet()) emptySet() else it.selectedVerses,
                    memorizedVerses = if (it.currentBook?.id == book.id && it.currentChapter == ch) updatedMemorized else it.memorizedVerses,
                    chapterWindow = it.chapterWindow.map { item -> if (item.book.id == book.id && item.chapter == ch) item.copy(memorized = updatedMemorized) else item },
                    toastMessage = "Added $addedCount passage${if (addedCount == 1) "" else "s"} to memory"
                )
            }
            onSuccess(addedCount)
        }
    }

    // Cross-References & Verse Connections
    private var connectionsJob: kotlinx.coroutines.Job? = null
    private var connectionsGeneration = 0
    fun openCrossReferences(verseNumbers: List<Int>, initialSection: String? = null) {
        val generation = ++connectionsGeneration
        connectionsJob?.cancel()
        connectionsJob = viewModelScope.launch {
            val currentBook = _uiState.value.currentBook ?: return@launch
            val ch = _uiState.value.currentChapter
            val minVotes = _uiState.value.connectionsMinVotes
            val firstVerse = verseNumbers.firstOrNull() ?: 1
            val list = mutableListOf<CrossReference>()
            for (v in verseNumbers) {
                list.addAll(repository.getCrossReferences(currentBook.id, ch, v, minVotes))
            }
            val connData = repository.getVerseConnections(currentBook.id, ch, firstVerse, minVotes)
            val verseObj = _uiState.value.verses.firstOrNull { it.verse == firstVerse }
                ?: repository.getVerse(currentBook.id, ch, firstVerse)
            if (generation != connectionsGeneration) return@launch
            _uiState.update {
                it.copy(
                    crossRefSheetVerses = verseNumbers,
                    crossRefsForSheet = list,
                    connectionsData = connData,
                    connectionsInitialSection = initialSection,
                    connectionsQuoteTextEn = verseObj?.textEn,
                    connectionsQuoteTextTe = verseObj?.textTe,
                    connectionsQuoteTextTa = verseObj?.textTa
                )
            }
        }
    }

    fun openConnectionsForVid(vid: Int, initialSection: String? = null) {
        if (vid !in 0 until KjvVersification.TOTAL_VERSES) return
        val generation = ++connectionsGeneration
        connectionsJob?.cancel()
        connectionsJob = viewModelScope.launch {
            val coord = KjvVersification.fromVerseIndex(vid)
            val minVotes = _uiState.value.connectionsMinVotes
            val connData = repository.getVerseConnections(coord.bookId, coord.chapter, coord.verse, minVotes)
            val verseObj = repository.getVerse(coord.bookId, coord.chapter, coord.verse)
            if (generation != connectionsGeneration) return@launch
            _uiState.update {
                it.copy(
                    crossRefSheetVerses = listOf(coord.verse),
                    crossRefsForSheet = connData.outgoing,
                    connectionsData = connData,
                    connectionsInitialSection = initialSection,
                    connectionsQuoteTextEn = verseObj?.textEn,
                    connectionsQuoteTextTe = verseObj?.textTe,
                    connectionsQuoteTextTa = verseObj?.textTa
                )
            }
        }
    }

    fun setConnectionsMinVotes(minVotes: Int) {
        _uiState.update { it.copy(connectionsMinVotes = minVotes) }
        val conn = _uiState.value.connectionsData ?: return
        val generation = ++connectionsGeneration
        connectionsJob?.cancel()
        connectionsJob = viewModelScope.launch {
            val updated = repository.getVerseConnections(conn.bookId, conn.chapter, conn.verse, minVotes)
            if (generation != connectionsGeneration) return@launch
            _uiState.update {
                it.copy(
                    connectionsData = updated,
                    crossRefsForSheet = updated.outgoing
                )
            }
        }
    }

    fun loadStepBibleWordOccurrences(wordId: Int) {
        if (_uiState.value.stepBibleWordOccurrences.containsKey(wordId)) return
        viewModelScope.launch {
            val list = repository.getOccurrencesForStepBibleWord(wordId)
            _uiState.update {
                it.copy(stepBibleWordOccurrences = it.stepBibleWordOccurrences + (wordId to list))
            }
        }
    }

    fun dismissCrossReferences() {
        connectionsGeneration++
        connectionsJob?.cancel()
        _uiState.update {
            it.copy(
                crossRefSheetVerses = null,
                crossRefsForSheet = emptyList(),
                connectionsData = null,
                connectionsInitialSection = null
            )
        }
    }

    // TTS
    fun toggleTts() {
        if (_uiState.value.isTtsSpeaking) {
            stopTts()
        } else {
            startTts()
        }
    }

    fun startTts(onlyVerse: Int? = null, fromVerse: Int? = null) {
        val verses = _uiState.value.verses
        val lang = _uiState.value.language
        val selected = _uiState.value.selectedVerses
        val targetVerses = if (fromVerse != null) {
            verses.filter { it.verse >= fromVerse }
        } else if (onlyVerse != null) {
            verses.filter { it.verse == onlyVerse }
        } else if (selected.isNotEmpty()) {
            verses.filter { it.verse in selected }
        } else {
            verses
        }
        val pairs = targetVerses.map { v ->
            val text = when (lang) {
                BibleLanguage.TAMIL -> v.textTa ?: v.textEn ?: ""
                BibleLanguage.TELUGU -> v.textTe ?: v.textEn ?: ""
                else -> v.textEn ?: v.textTe ?: ""
            }
            Pair(v.verse, text)
        }
        val langCode = when (lang) {
            BibleLanguage.TAMIL -> "ta"
            BibleLanguage.TELUGU -> "te"
            else -> "en"
        }
        val book = _uiState.value.currentBook ?: return
        _uiState.update { it.copy(followAudio = true) }
        val started = BackgroundListenService.start(getApplication(), pairs.map { it.second },
            pairs.map { langCode }, pairs.map { it.first.toLong() }.toLongArray(), 0, 1, true, 1f,
            "reader:${book.id}:${_uiState.value.currentChapter}",
            readerVersion = if (fromVerse != null || onlyVerse == null && selected.isEmpty()) _uiState.value.activeVersion else null,
            continueChapters = _uiState.value.continueChapters)
        if (!started) _uiState.update { it.copy(toastMessage = "Couldn't start listening.") }
    }

    fun stopTts() {
        audioRetryJob?.cancel()
        audioRetryJob = null
        if (loadingForAudio) {
            chapterLoadJob?.cancel()
            loadingForAudio = false
            _uiState.update { it.copy(isLoading = false) }
        }
        if (playback.value.source.startsWith("reader:")) BackgroundListenService.stop(getApplication())
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun increaseFontSize() {
        val values = FontSizeScale.entries
        val currentIndex = values.indexOf(_uiState.value.fontSizeScale)
        if (currentIndex < values.size - 1) {
            val nextScale = values[currentIndex + 1]
            _uiState.update { it.copy(fontSizeScale = nextScale) }
            persistFontSize(nextScale)
        }
    }

    fun decreaseFontSize() {
        val values = FontSizeScale.entries
        val currentIndex = values.indexOf(_uiState.value.fontSizeScale)
        if (currentIndex > 0) {
            val prevScale = values[currentIndex - 1]
            _uiState.update { it.copy(fontSizeScale = prevScale) }
            persistFontSize(prevScale)
        }
    }

    fun resetFontSize() {
        _uiState.update { it.copy(fontSizeScale = FontSizeScale.S) }
        persistFontSize(FontSizeScale.S)
    }

    fun setFontSizeScale(scale: FontSizeScale) {
        _uiState.update { it.copy(fontSizeScale = scale) }
        persistFontSize(scale)
    }

    private fun persistFontSize(scale: FontSizeScale) {
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(settings.copy(fontSize = scale.multiplier))
        }
    }

    fun setLanguage(lang: BibleLanguage) {
        _uiState.update { it.copy(language = lang) }
    }

    fun toggleBookSelector(show: Boolean) {
        _uiState.update { it.copy(showBookSelector = show) }
    }

    fun toggleSettings(show: Boolean) {
        _uiState.update { it.copy(showSettings = show) }
    }

    fun toggleImmersive() {
        _uiState.update { it.copy(isImmersive = !it.isImmersive) }
    }

    fun lookupStrongs(id: String) {
        viewModelScope.launch {
            val entry = repository.getStrongs(id)
            _uiState.update { it.copy(selectedStrongs = entry) }
        }
    }

    fun dismissStrongs() {
        _uiState.update { it.copy(selectedStrongs = null) }
    }

    // Publish only after persistence so the app shell cannot reload the previous value.
    private suspend fun saveReaderSettings(settings: io.github.kanakaiah.remora.data.model.AppSettings) {
        try {
            repository.saveAppSettings(settings)
            _uiState.update { it.copy(settingsRevision = it.settingsRevision + 1) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(toastMessage = "Couldn't save reading settings. Please try again.") }
            syncSettings()
        }
    }

    // Theme & Typography
    fun setReaderTheme(theme: ReaderTheme) {
        _uiState.update { it.copy(readerTheme = theme) }
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(settings.copy(theme = theme.toSettingKey()))
        }
    }

    fun setLineSpacing(spacing: LineSpacing) {
        _uiState.update { it.copy(lineSpacing = spacing) }
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(settings.copy(lineSpacing = spacing.key))
        }
    }

    fun setBionicReading(enabled: Boolean) {
        _uiState.update { it.copy(bionicReading = enabled) }
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(settings.copy(bionicReading = enabled))
        }
    }

    fun setBionicIntensity(intensity: BionicIntensity) {
        _uiState.update { it.copy(bionicIntensity = intensity) }
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(settings.copy(bionicIntensity = intensity.key))
        }
    }

    fun setShowVerseNumbers(show: Boolean) {
        _uiState.update { it.copy(showVerseNumbers = show) }
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(settings.copy(showVerseNumbers = show))
        }
    }

    fun resetReadingSettings() {
        val defTheme = ReaderTheme.DARK
        val defFont = ReaderFontFamily.INTER
        val defScale = FontSizeScale.M
        val defSpacing = LineSpacing.NORMAL
        val defBionic = false
        val defBionicInt = BionicIntensity.MEDIUM
        val defVerseNums = true

        _uiState.update {
            it.copy(
                readerTheme = defTheme,
                readerFontFamily = defFont,
                fontSizeScale = defScale,
                lineSpacing = defSpacing,
                bionicReading = defBionic,
                bionicIntensity = defBionicInt,
                showVerseNumbers = defVerseNums
            )
        }
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(
                settings.copy(
                    theme = defTheme.toSettingKey(),
                    fontFamily = defFont.key,
                    fontSize = defScale.multiplier,
                    lineSpacing = defSpacing.key,
                    bionicReading = defBionic,
                    bionicIntensity = defBionicInt.key,
                    showVerseNumbers = defVerseNums
                )
            )
        }
    }

    fun syncSettings() {
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            val fontScale = FontSizeScale.fromMultiplier(settings.fontSize)
            val fontFam = ReaderFontFamily.fromKey(settings.fontFamily)
            val theme = ReaderTheme.fromKey(settings.theme)
            val spacing = LineSpacing.fromKey(settings.lineSpacing)
            val bionicInt = BionicIntensity.fromKey(settings.bionicIntensity)
            _uiState.update {
                it.copy(
                    fontSizeScale = fontScale,
                    readerFontFamily = fontFam,
                    readerTheme = theme,
                    lineSpacing = spacing,
                    bionicIntensity = bionicInt,
                    bionicReading = settings.bionicReading,
                    continueChapters = settings.continueChapters,
                    anchorReveal = settings.anchorReveal,
                    showSectionHeadings = settings.showSectionHeadings,
                    showVerseNumbers = settings.showVerseNumbers,
                    showParagraphMarks = settings.showParagraphMarks,
                    showCrossRefMarkers = settings.showCrossRefMarkers
                )
            }
        }
    }

    fun setReaderFontFamily(fontFamily: ReaderFontFamily) {
        _uiState.update { it.copy(readerFontFamily = fontFamily) }
        viewModelScope.launch {
            val settings = repository.getAppSettings()
            saveReaderSettings(settings.copy(fontFamily = fontFamily.key))
        }
    }

    // Alpha / Study Mode
    fun toggleAlphaMode() {
        val newMode = !_uiState.value.alphaMode
        _uiState.update { it.copy(alphaMode = newMode) }
        if (newMode && _uiState.value.kjvChapterVerses.isEmpty()) {
            val book = _uiState.value.currentBook ?: return
            val chapter = _uiState.value.currentChapter
            viewModelScope.launch {
                val map = kjvService.getChapterKjv(book.id, chapter)
                if (map != null) {
                    _uiState.update { it.copy(kjvChapterVerses = map) }
                }
            }
        }
    }

    // Original Words Sheet
    private var originalWordsJob: kotlinx.coroutines.Job? = null
    private var originalWordsGeneration = 0

    fun openOriginalWords(verseNumber: Int) {
        val book = _uiState.value.currentBook ?: return
        val chapter = _uiState.value.currentChapter
        val isOT = book.id <= 39
        val generation = ++originalWordsGeneration
        originalWordsJob?.cancel()

        _uiState.update {
            it.copy(
                originalWordsVerse = verseNumber,
                isOriginalWordsLoading = true,
                originalWordsList = emptyList()
            )
        }

        originalWordsJob = viewModelScope.launch {
            var taggedText = _uiState.value.kjvChapterVerses[verseNumber]
            if (taggedText == null) {
                val kjvMap = kjvService.getChapterKjv(book.id, chapter)
                if (kjvMap != null) {
                    if (generation != originalWordsGeneration) return@launch
                    _uiState.update { it.copy(kjvChapterVerses = kjvMap) }
                    taggedText = kjvMap[verseNumber]
                }
            }

            val wordsList = if (!taggedText.isNullOrBlank()) {
                val parsed = StrongsParser.parseTaggedText(taggedText, isOT)
                parsed.map { (english, strongsId) ->
                    val entry = strongsId?.let { repository.getStrongs(it) }
                    OriginalWord(english = english, strongsId = strongsId, entry = entry)
                }
            } else emptyList()

            if (generation != originalWordsGeneration) return@launch
            _uiState.update {
                it.copy(
                    originalWordsList = wordsList,
                    isOriginalWordsLoading = false
                )
            }
        }
    }

    fun dismissOriginalWords() {
        originalWordsGeneration++
        originalWordsJob?.cancel()
        _uiState.update {
            it.copy(
                originalWordsVerse = null,
                originalWordsList = emptyList(),
                isOriginalWordsLoading = false
            )
        }
    }

    // Strong's Occurrences Sheet
    private var occurrenceJob: kotlinx.coroutines.Job? = null
    private var occurrenceGeneration = 0

    fun openOccurrences(strongsId: String) {
        val generation = ++occurrenceGeneration
        occurrenceJob?.cancel()
        val normalized = StrongsParser.normalizeStrongsRef(strongsId)
        val placeholder = StrongsEntry(normalized, if (StrongsParser.isHebrewStrongs(normalized)) "H" else "G", null, null, null, null, null, null, null)
        _uiState.update { it.copy(occurrencesStrongs = placeholder, isOccurrencesLoading = true, occurrencesError = null, occurrencesList = emptyList()) }
        occurrenceJob = viewModelScope.launch {
            try {
                val entry = repository.getStrongs(normalized) ?: placeholder
                val list = repository.getStrongsOccurrences(entry.id)
                if (generation == occurrenceGeneration) _uiState.update { it.copy(occurrencesStrongs = entry, occurrencesList = list, isOccurrencesLoading = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == occurrenceGeneration) _uiState.update { it.copy(isOccurrencesLoading = false, occurrencesError = e.message ?: "Failed to search occurrences") }
            }
        }
    }

    fun openOccurrencesForEntry(entry: StrongsEntry) = openOccurrences(entry.id)

    fun dismissOccurrences() {
        occurrenceGeneration++
        occurrenceJob?.cancel()
        _uiState.update { it.copy(occurrencesStrongs = null, occurrencesList = emptyList(), isOccurrencesLoading = false, occurrencesError = null) }
    }

    fun restoreWordStudy(snapshot: ReaderUiState) {
        if (_uiState.value.currentBook?.id != snapshot.currentBook?.id || _uiState.value.currentChapter != snapshot.currentChapter) return
        occurrenceGeneration++
        occurrenceJob?.cancel()
        _uiState.update { it.copy(
            originalWordsVerse = snapshot.originalWordsVerse,
            originalWordsList = snapshot.originalWordsList,
            isOriginalWordsLoading = false,
            selectedStrongs = snapshot.selectedStrongs,
            occurrencesStrongs = snapshot.occurrencesStrongs,
            occurrencesList = snapshot.occurrencesList,
            occurrencesError = snapshot.occurrencesError,
            isOccurrencesLoading = false
        ) }
    }
    suspend fun getOfflineVerse(bookId: Int, chapter: Int, verse: Int): Verse? {
        return repository.getVerse(bookId, chapter, verse)
    }

}
