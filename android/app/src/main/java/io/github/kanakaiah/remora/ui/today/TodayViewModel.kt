package io.github.kanakaiah.remora.ui.today

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.model.Book
import io.github.kanakaiah.remora.data.model.PresetCollection
import io.github.kanakaiah.remora.data.model.Topic
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.data.model.VerseSearchResult
import io.github.kanakaiah.remora.data.repository.BibleRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import io.github.kanakaiah.remora.data.model.DisplayLanguage
import io.github.kanakaiah.remora.util.BookMasteryCounts
import io.github.kanakaiah.remora.util.MasteryUtils
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException

enum class VerseFilter {
    ALL, DUE, LEARNING, MEMORIZED
}

enum class VerseSortOrder(val label: String, val shortLabel: String) {
    SMART("Default (Smart)", "Smart Sort"),
    BIBLE_ASC("Bible (Gen → Rev)", "A → Z"),
    BIBLE_DESC("Bible (Rev → Gen)", "Z → A"),
    RANDOM("Shuffle", "Shuffle")
}

enum class ReviewOrder(val label: String, val subtitleHint: String) {
    WEAKEST("Weakest", "Weakest verses come first."),
    DUE_DATE("Due date", "Oldest due verses come first."),
    CANONICAL("Canonical", "Ordered from Genesis to Revelation."),
    RANDOM("Random", "Shuffled in random order.")
}

const val DEFAULT_GENERAL_COLLECTION_ID = "__general__"

data class AddingProgress(
    val collectionName: String,
    val current: Int,
    val total: Int,
    val stage: String = "Saving passages"
)

data class CollectionCardItem(
    val id: String,
    val name: String,
    val totalCount: Int,
    val dueCount: Int,
    val learnedCount: Int,
    val isPreset: Boolean = false
)

data class TodayUiState(
    val verses: List<UserMemoryVerse> = emptyList(),
    val filteredVerses: List<UserMemoryVerse> = emptyList(),
    val books: List<Book> = emptyList(),
    val presetCollections: List<PresetCollection> = emptyList(),
    val collections: List<CollectionCardItem> = emptyList(),
    val selectedCollectionId: String? = null,
    val reviewOrder: ReviewOrder = ReviewOrder.WEAKEST,
    val inspectingCollectionId: String? = null,
    val showChapterThemeBookPicker: Boolean = false,
    val heroVerse: UserMemoryVerse? = null,
    val searchQuery: String = "",
    val filter: VerseFilter = VerseFilter.ALL,
    val sortOrder: VerseSortOrder = VerseSortOrder.SMART,
    val displayLanguage: DisplayLanguage = DisplayLanguage.ENGLISH,
    val streak: Int = 0,
    val memorizedCount: Int = 0,
    val learningCount: Int = 0,
    val dueCount: Int = 0,
    val isLoading: Boolean = true,
    val addingProgress: AddingProgress? = null,
    val showAddDialog: Boolean = false,
    val selectedVerseForDetail: UserMemoryVerse? = null,
    val searchResults: List<VerseSearchResult> = emptyList(),
    val isSearchingInDialog: Boolean = false,
    val searchError: String? = null,
    val addError: String? = null,
    val messageBanner: String? = null,
    val masteryByBook: Map<Int, BookMasteryCounts> = emptyMap(),
    val totalSecureChapters: Int = 0,
    val totalBibleChapters: Int = 1189,
    val dueChaptersByBook: Map<Int, Int> = emptyMap(),
    val dueThemesCount: Int = 0,
    val secureThemesCount: Int = 0,
    val topics: List<Topic> = emptyList(),
    val selectedTopicId: String? = null,
    val showManageTopicsSheet: Boolean = false,
    val bionicReading: Boolean = false,
    val recallMasking: Boolean = false,
    val fontSizeMultiplier: Float = 1.0f,
    val activeVersion: String = "LSB",
    val isTtsSpeaking: Boolean = false
)

class TodayViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: BibleRepository = BibleRepository(application)
) : AndroidViewModel(application) {

    private val ttsManager = io.github.kanakaiah.remora.util.TtsManager(application)
    private val _uiState = MutableStateFlow(TodayUiState())
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()
    private var dialogSearchJob: Job? = null
    private var dialogSearchGeneration = 0L

    init {
        loadData()
    }

    fun loadData(onTextProgress: ((Int, Int) -> Unit)? = null): Job {
        return viewModelScope.launch { reloadData(onTextProgress) }
    }

    private suspend fun reloadData(onTextProgress: ((Int, Int) -> Unit)? = null) {
            _uiState.update { it.copy(isLoading = true) }
            val books = repository.getBooks()
            val verses = repository.getUserMemoryVerses(onTextProgress)
            val streak = repository.getStreak()
            val collections = repository.getPresetCollections()
            val topics = repository.getTopics()
            val chapterProgress = repository.getAllChapterProgress()
            val themeProgress = repository.getAllThemeProgress()
            val settings = repository.getAppSettings()

            val now = System.currentTimeMillis()
            val memorized = verses.count { it.status == "memorized" }
            val learning = verses.count { it.status == "learning" }
            val dueList = verses.filter { it.nextDueDate <= now }
            val due = dueList.size
            val hero = dueList.firstOrNull() ?: verses.firstOrNull()

            val filtered = filterAndSearchList(
                list = verses,
                filter = _uiState.value.filter,
                query = _uiState.value.searchQuery,
                selectedTopicId = _uiState.value.selectedTopicId,
                sortOrder = _uiState.value.sortOrder,
                now = now
            )

            // Calculate Book Mastery for all 66 books
            val masteryMap = books.associate { book ->
                val pList = chapterProgress.filter { it.bookId == book.id }
                book.id to MasteryUtils.calculateBookMastery(book.id, book.chapters, pList, now)
            }
            val totalSecure = masteryMap.values.sumOf { it.secure }
            val totalChapters = books.sumOf { it.chapters }.coerceAtLeast(1189)

            // Overdue chapter anchors grouped by book
            val dueChaptersMap = chapterProgress
                .filter { it.attempts > 0 && it.nextDueDate <= now }
                .groupBy { it.bookId }
                .mapValues { it.value.size }

            // Theme progress rollups
            val secureThemes = themeProgress.values.count { it.repetition >= 6 }
            val dueThemes = themeProgress.values.count { it.attempts > 0 && it.nextDueDate <= now }

            // Build collection items dynamically from user groups & ungrouped verses (NO pre-populated Top 100)
            val collectionList = mutableListOf<CollectionCardItem>()
            val generalTopic = topics.find { it.name.equals("General", ignoreCase = true) }
            val ungroupedVerses = verses.filter { it.topicIds.isEmpty() }

            for (topic in topics) {
                val isGeneralTopic = generalTopic != null && topic.id == generalTopic.id
                val versesInTopic = if (isGeneralTopic) {
                    (verses.filter { it.topicIds.contains(topic.id) } + ungroupedVerses).distinctBy { it.id }
                } else {
                    verses.filter { it.topicIds.contains(topic.id) }
                }
                val isTop100 = topic.name.equals("Top 100", ignoreCase = true)
                val isWellKnown = topic.name.equals("Well-Known", ignoreCase = true) ||
                    topic.name.equals("75 Well-Known", ignoreCase = true) ||
                    topic.name.equals("75 Well-Known Verses", ignoreCase = true)
                val isKeyVerses = topic.name.equals("66 Key Verses", ignoreCase = true) ||
                    topic.name.equals("Key Verses", ignoreCase = true) ||
                    topic.name.contains("Key Verses", ignoreCase = true)

                // Preset collections only exist when added with verses
                if ((isTop100 || isWellKnown || isKeyVerses) && versesInTopic.isEmpty()) continue

                // Avoid duplicate card if Well-Known or Key Verses is already present
                if (isWellKnown && collectionList.any { it.name.equals("Well-Known", ignoreCase = true) }) continue
                if (isKeyVerses && collectionList.any { it.name.contains("Key Verses", ignoreCase = true) }) continue

                val displayName = when {
                    isWellKnown -> "Well-Known"
                    isKeyVerses -> "Key Verses (66 Books)"
                    else -> topic.name
                }
                val total = versesInTopic.size
                val dueInTopic = versesInTopic.count { it.nextDueDate <= now }
                val learnedInTopic = versesInTopic.count { it.status == "memorized" || it.repetition >= 6 }

                collectionList.add(
                    CollectionCardItem(
                        id = topic.id,
                        name = displayName,
                        totalCount = total,
                        dueCount = dueInTopic,
                        learnedCount = learnedInTopic,
                        isPreset = isTop100 || isWellKnown || isKeyVerses
                    )
                )
            }

            // Default category ("General") for verses added without a group
            if (generalTopic == null && ungroupedVerses.isNotEmpty()) {
                val dueInGeneral = ungroupedVerses.count { it.nextDueDate <= now }
                val learnedInGeneral = ungroupedVerses.count { it.status == "memorized" || it.repetition >= 6 }
                collectionList.add(
                    0,
                    CollectionCardItem(
                        id = DEFAULT_GENERAL_COLLECTION_ID,
                        name = "General",
                        totalCount = ungroupedVerses.size,
                        dueCount = dueInGeneral,
                        learnedCount = learnedInGeneral,
                        isPreset = false
                    )
                )
            }

            val activeVer = settings.bibleVersion.ifBlank { "LSB" }
            val globalLang = if (activeVer.equals("TELIRV", ignoreCase = true) || activeVer.equals("IRV-TE", ignoreCase = true)) {
                DisplayLanguage.TELUGU
            } else {
                DisplayLanguage.ENGLISH
            }

            _uiState.update {
                it.copy(
                    verses = verses,
                    filteredVerses = filtered,
                    books = books,
                    presetCollections = collections,
                    collections = collectionList,
                    topics = topics,
                    heroVerse = hero,
                    streak = streak,
                    memorizedCount = memorized,
                    learningCount = learning,
                    dueCount = due,
                    masteryByBook = masteryMap,
                    totalSecureChapters = totalSecure,
                    totalBibleChapters = totalChapters,
                    dueChaptersByBook = dueChaptersMap,
                    displayLanguage = globalLang,
                    activeVersion = activeVer,
                    secureThemesCount = secureThemes,
                    dueThemesCount = dueThemes,
                    bionicReading = settings.bionicReading,
                    recallMasking = settings.recallMasking,
                    fontSizeMultiplier = settings.fontSize,
                    isLoading = false
                )
            }
    }

    fun setFilter(filter: VerseFilter) {
        val now = System.currentTimeMillis()
        val filtered = filterAndSearchList(_uiState.value.verses, filter, _uiState.value.searchQuery, _uiState.value.selectedTopicId, _uiState.value.sortOrder, now)
        _uiState.update { it.copy(filter = filter, filteredVerses = filtered) }
    }

    fun setSortOrder(order: VerseSortOrder) {
        val now = System.currentTimeMillis()
        if (order == VerseSortOrder.RANDOM) {
            randomSortKeys = _uiState.value.verses.associate { it.id to kotlin.random.Random.nextFloat() }
        }
        val filtered = filterAndSearchList(
            list = _uiState.value.verses,
            filter = _uiState.value.filter,
            query = _uiState.value.searchQuery,
            selectedTopicId = _uiState.value.selectedTopicId,
            sortOrder = order,
            now = now
        )
        _uiState.update { it.copy(sortOrder = order, filteredVerses = filtered) }
    }

    fun setSearchQuery(query: String) {
        val now = System.currentTimeMillis()
        val filtered = filterAndSearchList(_uiState.value.verses, _uiState.value.filter, query, _uiState.value.selectedTopicId, _uiState.value.sortOrder, now)
        _uiState.update { it.copy(searchQuery = query, filteredVerses = filtered) }
    }

    fun setDisplayLanguage(lang: DisplayLanguage) {
        _uiState.update { it.copy(displayLanguage = lang) }
    }

    fun toggleDisplayLanguage() {
        val newLang = if (_uiState.value.displayLanguage == DisplayLanguage.ENGLISH) {
            DisplayLanguage.TELUGU
        } else {
            DisplayLanguage.ENGLISH
        }
        setDisplayLanguage(newLang)
    }

    fun selectCollection(collectionId: String?) {
        _uiState.update { it.copy(selectedCollectionId = collectionId) }
    }

    fun setReviewOrder(order: ReviewOrder) {
        _uiState.update { it.copy(reviewOrder = order) }
    }

    fun setInspectingCollection(collectionId: String?) {
        _uiState.update { it.copy(inspectingCollectionId = collectionId) }
    }

    fun setShowChapterThemeBookPicker(show: Boolean) {
        _uiState.update { it.copy(showChapterThemeBookPicker = show) }
    }

    fun selectTopic(topicId: String?) {
        val now = System.currentTimeMillis()
        val filtered = filterAndSearchList(
            list = _uiState.value.verses,
            filter = _uiState.value.filter,
            query = _uiState.value.searchQuery,
            selectedTopicId = topicId,
            sortOrder = _uiState.value.sortOrder,
            now = now
        )
        _uiState.update { it.copy(selectedTopicId = topicId, filteredVerses = filtered) }
    }

    fun toggleManageTopicsSheet(show: Boolean) {
        _uiState.update { it.copy(showManageTopicsSheet = show) }
    }

    fun createTopic(name: String, onCreated: ((io.github.kanakaiah.remora.data.model.Topic) -> Unit)? = null) {
        viewModelScope.launch {
            val topic = repository.createTopic(name)
            loadData()
            onCreated?.invoke(topic)
        }
    }

    fun renameTopic(id: String, newName: String) {
        viewModelScope.launch {
            repository.renameTopic(id, newName)
            loadData()
        }
    }

    fun deleteTopic(id: String) {
        viewModelScope.launch {
            repository.deleteTopic(id)
            if (_uiState.value.selectedTopicId == id) {
                _uiState.update { it.copy(selectedTopicId = null) }
            }
            loadData()
        }
    }

    fun toggleVerseTopic(verseId: Long, topicId: String) {
        viewModelScope.launch {
            repository.toggleVerseTopic(verseId, topicId)
            val verses = repository.getUserMemoryVerses()
            val topics = repository.getTopics()
            val now = System.currentTimeMillis()
            val filtered = filterAndSearchList(
                list = verses,
                filter = _uiState.value.filter,
                query = _uiState.value.searchQuery,
                selectedTopicId = _uiState.value.selectedTopicId,
                sortOrder = _uiState.value.sortOrder,
                now = now
            )
            val updatedSelected = verses.firstOrNull { it.id == _uiState.value.selectedVerseForDetail?.id }
            _uiState.update {
                it.copy(
                    verses = verses,
                    topics = topics,
                    filteredVerses = filtered,
                    selectedVerseForDetail = updatedSelected ?: it.selectedVerseForDetail
                )
            }
        }
    }

    fun createTopicForVerse(verseId: Long, name: String) {
        viewModelScope.launch {
            val topic = repository.createTopic(name)
            repository.toggleVerseTopic(verseId, topic.id)
            loadData()
            val verses = repository.getUserMemoryVerses()
            val updatedSelected = verses.firstOrNull { it.id == verseId }
            _uiState.update { it.copy(selectedVerseForDetail = updatedSelected ?: it.selectedVerseForDetail) }
        }
    }

    private var randomSortKeys: Map<Long, Float> = emptyMap()

    private fun filterAndSearchList(
        list: List<UserMemoryVerse>,
        filter: VerseFilter,
        query: String,
        selectedTopicId: String?,
        sortOrder: VerseSortOrder,
        now: Long
    ): List<UserMemoryVerse> {
        val topicFiltered = if (selectedTopicId != null) {
            list.filter { selectedTopicId in it.topicIds }
        } else {
            list
        }
        val q = query.trim().lowercase()
        val filteredByStatus = when (filter) {
            VerseFilter.ALL -> topicFiltered
            VerseFilter.DUE -> topicFiltered.filter { it.nextDueDate <= now }
            VerseFilter.LEARNING -> topicFiltered.filter { it.status == "learning" }
            VerseFilter.MEMORIZED -> topicFiltered.filter { it.status == "memorized" }
        }

        val searched = if (q.isEmpty()) {
            filteredByStatus
        } else {
            filteredByStatus.filter { v ->
                v.bookNameEn.lowercase().contains(q) ||
                v.bookNameTe.lowercase().contains(q) ||
                (v.textEn?.lowercase()?.contains(q) == true) ||
                (v.textTe?.lowercase()?.contains(q) == true) ||
                "${v.chapter}:${v.verse}".contains(q)
            }
        }

        val result = searched.toMutableList()
        when (sortOrder) {
            VerseSortOrder.SMART -> {
                result.sortWith { a, b ->
                    val isADue = a.nextDueDate <= now
                    val isBDue = b.nextDueDate <= now
                    if (isADue && !isBDue) return@sortWith -1
                    if (!isADue && isBDue) return@sortWith 1
                    a.repetition.compareTo(b.repetition)
                }
            }
            VerseSortOrder.BIBLE_ASC -> {
                result.sortWith { a, b ->
                    val bDiff = a.bookId.compareTo(b.bookId)
                    if (bDiff != 0) return@sortWith bDiff
                    val chDiff = a.chapter.compareTo(b.chapter)
                    if (chDiff != 0) return@sortWith chDiff
                    a.verse.compareTo(b.verse)
                }
            }
            VerseSortOrder.BIBLE_DESC -> {
                result.sortWith { a, b ->
                    val bDiff = b.bookId.compareTo(a.bookId)
                    if (bDiff != 0) return@sortWith bDiff
                    val chDiff = b.chapter.compareTo(a.chapter)
                    if (chDiff != 0) return@sortWith chDiff
                    b.verse.compareTo(a.verse)
                }
            }
            VerseSortOrder.RANDOM -> {
                result.sortWith { a, b ->
                    val keyA = randomSortKeys[a.id] ?: 0f
                    val keyB = randomSortKeys[b.id] ?: 0f
                    keyA.compareTo(keyB)
                }
            }
        }
        return result
    }

    fun selectVerseForDetail(verse: UserMemoryVerse?) {
        _uiState.update { it.copy(selectedVerseForDetail = verse) }
    }

    fun selectNextVerse() {
        val current = _uiState.value.selectedVerseForDetail ?: return
        val list = _uiState.value.filteredVerses
        val currentIndex = list.indexOfFirst { it.id == current.id }
        if (currentIndex != -1 && currentIndex + 1 < list.size) {
            _uiState.update { it.copy(selectedVerseForDetail = list[currentIndex + 1]) }
        }
    }

    fun selectPreviousVerse() {
        val current = _uiState.value.selectedVerseForDetail ?: return
        val list = _uiState.value.filteredVerses
        val currentIndex = list.indexOfFirst { it.id == current.id }
        if (currentIndex > 0) {
            _uiState.update { it.copy(selectedVerseForDetail = list[currentIndex - 1]) }
        }
    }

    fun removeVerse(id: Long) {
        viewModelScope.launch {
            if (_uiState.value.selectedVerseForDetail?.id == id) {
                _uiState.update { it.copy(selectedVerseForDetail = null) }
            }
            repository.removeUserVerse(id)
            loadData()
        }
    }

    fun addVerse(bookId: Int, chapter: Int, verse: Int, endVerse: Int? = null, topicIds: List<String> = emptyList()) {
        viewModelScope.launch {
            if (verse < 1 || (endVerse != null && endVerse < verse) ||
                repository.getVerse(bookId, chapter, verse) == null ||
                (endVerse != null && repository.getVerse(bookId, chapter, endVerse) == null)) {
                _uiState.update { it.copy(addError = "Check the book, chapter, and verse range.") }
                return@launch
            }
            val added = repository.addUserVerse(bookId, chapter, verse, endVerse)
            val effectiveTopicIds = if (topicIds.isNotEmpty()) {
                topicIds
            } else {
                val general = repository.getTopics().find { it.name.equals("General", ignoreCase = true) }
                    ?: repository.createTopic("General")
                listOf(general.id)
            }
            val allVerses = repository.getUserMemoryVerses()
            val target = allVerses.find { it.bookId == bookId && it.chapter == chapter && it.verse == verse && it.endVerse == endVerse }
            if (target != null) {
                effectiveTopicIds.forEach { tid ->
                    repository.addTopicToVerse(target.id, tid)
                }
            }
            _uiState.update { it.copy(showAddDialog = false, messageBanner = if (added) "Verse added to library!" else "Verse updated in library!") }
            loadData()
        }
    }

    fun addVersesIndividually(verses: List<Triple<Int, Int, Int>>, topicIds: List<String> = emptyList()) {
        viewModelScope.launch {
            var count = 0
            for ((bId, ch, vs) in verses) {
                val added = repository.addUserVerse(bId, ch, vs, null)
                if (added) count++
            }
            val effectiveTopicIds = if (topicIds.isNotEmpty()) {
                topicIds
            } else {
                val general = repository.getTopics().find { it.name.equals("General", ignoreCase = true) }
                    ?: repository.createTopic("General")
                listOf(general.id)
            }
            val allVerses = repository.getUserMemoryVerses()
            for ((bId, ch, vs) in verses) {
                val target = allVerses.find { it.bookId == bId && it.chapter == ch && it.verse == vs }
                if (target != null) {
                    effectiveTopicIds.forEach { tid ->
                        repository.addTopicToVerse(target.id, tid)
                    }
                }
            }
            _uiState.update { it.copy(showAddDialog = false, messageBanner = "Added $count verses to library!") }
            loadData()
        }
    }

    fun addManualVerse(refStr: String, topicIds: List<String> = emptyList()) {
        viewModelScope.launch {
            val parsedRefs = io.github.kanakaiah.remora.util.ScriptureRefParser.parseReferences(refStr, _uiState.value.books)
            if (parsedRefs.size == 1 && refStr.split(';').count { it.isNotBlank() } == 1) {
                val parsed = parsedRefs.first()
                val endVerse = if (parsed.verseEnd > parsed.verseStart) parsed.verseEnd else null
                addVerse(parsed.bookId, parsed.chapter, parsed.verseStart, endVerse, topicIds)
            } else {
                _uiState.update { it.copy(addError = "Enter one valid passage at a time.") }
            }
        }
    }

    fun addCollection(collectionId: String, extraTopicIds: List<String> = emptyList()) {
        if (_uiState.value.addingProgress != null) return
        val name = when (collectionId) {
            "key_verses_66", "key_verses", "all_key_verses" -> "Key Verses (66 Books)"
            "well_known" -> "Well-Known"
            else -> "Top 100 Verses"
        }
        // Set synchronously so repeated taps cannot start overlapping imports.
        _uiState.update {
            it.copy(showAddDialog = false, addingProgress = AddingProgress(name, 0, 0, "Preparing collection"))
        }
        viewModelScope.launch {
            try {
            var collectionTotal = 0
            val count = repository.addPresetCollection(collectionId, extraTopicIds) { current, total ->
                collectionTotal = total
                _uiState.update {
                    it.copy(addingProgress = AddingProgress(name, current, total))
                }
            }

            _uiState.update { it.copy(addingProgress = AddingProgress(name, 0, 0, "Refreshing your library")) }
            reloadData { current, total ->
                _uiState.update { it.copy(addingProgress = AddingProgress(name, current, total, "Downloading ${it.activeVersion} chapters")) }
            }
            _uiState.update {
                it.copy(
                    addingProgress = null,
                    showAddDialog = false,
                    messageBanner = "$name: $collectionTotal passages · $count new · ${collectionTotal - count} already saved."
                )
            }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: IllegalArgumentException) {
                _uiState.update { it.copy(messageBanner = error.message ?: "Could not read the collection. No passages were imported.") }
            }
            catch (_: Exception) {
                _uiState.update { it.copy(messageBanner = "Could not finish preparing the collection. Please try again.") }
            } finally {
                _uiState.update { it.copy(addingProgress = null, isLoading = false) }
            }
        }
    }

    fun toggleAddDialog(show: Boolean) {
        dialogSearchGeneration++
        dialogSearchJob?.cancel()
        _uiState.update { it.copy(showAddDialog = show, searchResults = emptyList(), isSearchingInDialog = false, searchError = null, addError = null) }
    }

    fun searchVersesForDialog(query: String, translation: String = "LSB") {
        val generation = ++dialogSearchGeneration
        dialogSearchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearchingInDialog = false, searchError = null) }
            return
        }
        _uiState.update { it.copy(isSearchingInDialog = true, searchResults = emptyList(), searchError = null) }
        dialogSearchJob = viewModelScope.launch {
            try {
            val parsedRefs = io.github.kanakaiah.remora.util.ScriptureRefParser.parseReferences(query, _uiState.value.books)
            if (parsedRefs.isNotEmpty()) {
                val results = mutableListOf<io.github.kanakaiah.remora.data.model.VerseSearchResult>()
                var unavailable = false
                for (ref in parsedRefs) {
                    val book = _uiState.value.books.find { it.id == ref.bookId } ?: continue
                    if (ref.verseStart < 1 || ref.verseEnd < ref.verseStart ||
                        repository.getVerse(ref.bookId, ref.chapter, ref.verseStart) == null ||
                        repository.getVerse(ref.bookId, ref.chapter, ref.verseEnd) == null) {
                        unavailable = true
                        continue
                    }
                    val rangeVerses = repository.fetchVerseRange(translation, ref.bookId, ref.chapter, ref.verseStart, ref.verseEnd)
                    if (rangeVerses.size != ref.verseEnd - ref.verseStart + 1) {
                        unavailable = true
                        continue
                    }
                    val combinedText = rangeVerses.joinToString(" ") { it.second }
                    val result = io.github.kanakaiah.remora.data.model.VerseSearchResult(
                        id = (ref.bookId * 1_000_000L) + (ref.chapter * 1_000L) + ref.verseStart,
                        bookId = ref.bookId,
                        bookKey = book.key,
                        bookNameEn = book.nameEn,
                        bookNameTe = book.nameTe,
                        bookNameTa = book.nameTa,
                        chapter = ref.chapter,
                        verse = ref.verseStart,
                        endVerse = if (ref.verseEnd > ref.verseStart) ref.verseEnd else null,
                        textTe = null,
                        textEn = combinedText,
                        individualVerses = rangeVerses
                    )
                    results.add(result)
                }
                if (generation == dialogSearchGeneration) _uiState.update {
                    it.copy(searchResults = results, isSearchingInDialog = false,
                        searchError = if (unavailable) "Some passages are invalid or unavailable in the selected translation." else null)
                }
            } else {
                val version = io.github.kanakaiah.remora.data.model.BibleTranslation.normalizeCode(translation)
                val results = repository.searchLookupVersion(query, version, limit = 25)
                    ?.map { result ->
                        val raw = when (version) { "TELIRV" -> result.textTe; "TBSI" -> result.textTa; else -> result.textEn }
                        result.copy(textEn = raw?.let { io.github.kanakaiah.remora.util.memoryVerseText(it, result.bookId, result.verse, version) }, textTe = null, textTa = null)
                    } ?: throw IllegalStateException("Translation unavailable")
                if (generation == dialogSearchGeneration) _uiState.update { it.copy(searchResults = results, isSearchingInDialog = false) }
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == dialogSearchGeneration) _uiState.update {
                    it.copy(searchResults = emptyList(), isSearchingInDialog = false, searchError = "Search is unavailable. Try again.")
                }
            }
        }
    }

    fun toggleTts(verse: UserMemoryVerse?) {
        if (_uiState.value.isTtsSpeaking) {
            ttsManager.stop()
            _uiState.update { it.copy(isTtsSpeaking = false) }
        } else if (verse != null) {
            val isEn = _uiState.value.displayLanguage == DisplayLanguage.ENGLISH
            val text = (if (isEn) verse.textEn else verse.textTe)
                ?: (if (isEn) verse.textTe else verse.textEn) ?: ""
            val started = ttsManager.speak(text, langCode = if (isEn) "en" else "te", onFailure = {
                _uiState.update { it.copy(isTtsSpeaking = false) }
            }, onDone = {
                _uiState.update { it.copy(isTtsSpeaking = false) }
            })
            _uiState.update { it.copy(isTtsSpeaking = started) }
        }
    }

    fun stopTts() {
        ttsManager.stop()
        _uiState.update { it.copy(isTtsSpeaking = false) }
    }

    override fun onCleared() {
        super.onCleared()
        ttsManager.shutdown()
    }

    fun dismissMessage() {
        _uiState.update { it.copy(messageBanner = null) }
    }
}
