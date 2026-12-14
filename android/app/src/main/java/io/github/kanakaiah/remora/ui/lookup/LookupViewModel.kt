package io.github.kanakaiah.remora.ui.lookup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.model.StrongsEntry
import io.github.kanakaiah.remora.data.model.BibleTranslation
import io.github.kanakaiah.remora.data.model.VerseSearchResult
import io.github.kanakaiah.remora.data.repository.BibleRepository
import io.github.kanakaiah.remora.util.ScriptureRefParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException

enum class LookupMode {
    VERSES, STRONGS
}

data class LookupUiState(
    val query: String = "",
    val mode: LookupMode = LookupMode.VERSES,
    val verseResults: List<VerseSearchResult> = emptyList(),
    val strongsResults: List<StrongsEntry> = emptyList(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val searchError: String? = null,
    val version: String = "LSB",
    val chapterReference: Boolean = false
)

class LookupViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = BibleRepository(BibleDatabaseHelper(application))

    private val _uiState = MutableStateFlow(LookupUiState())
    val uiState: StateFlow<LookupUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null
    private var searchGeneration = 0

    fun refreshVersion() {
        viewModelScope.launch {
            val version = BibleTranslation.normalizeCode(repository.getAppSettings().bibleVersion.ifBlank { "LSB" })
            if (version != _uiState.value.version) {
                searchGeneration++
                searchJob?.cancel()
                _uiState.update { it.copy(version = version, verseResults = emptyList(), hasSearched = false, isSearching = false, searchError = null) }
            }
        }
    }

    fun setQuery(q: String) {
        searchGeneration++
        searchJob?.cancel()
        _uiState.update { it.copy(query = q, verseResults = emptyList(), strongsResults = emptyList(), isSearching = false, hasSearched = false, searchError = null) }
    }

    fun setMode(mode: LookupMode) {
        searchGeneration++
        searchJob?.cancel()
        _uiState.update { it.copy(mode = mode, verseResults = emptyList(), strongsResults = emptyList(), isSearching = false, hasSearched = false, searchError = null) }
        val q = _uiState.value.query
        if (q.isNotBlank()) {
            performSearch(q, mode)
        }
    }

    fun performSearch(queryToUse: String = _uiState.value.query, modeToUse: LookupMode = _uiState.value.mode) {
        val q = queryToUse.trim()
        if (q.isBlank()) return

        val generation = ++searchGeneration
        searchJob?.cancel()
        _uiState.update { it.copy(isSearching = true, hasSearched = true, searchError = null) }
        searchJob = viewModelScope.launch {
          try {
            if (modeToUse == LookupMode.VERSES) {
                val version = BibleTranslation.normalizeCode(repository.getAppSettings().bibleVersion.ifBlank { "LSB" })
                if (generation == searchGeneration) _uiState.update { it.copy(version = version) }
                val books = repository.getBooks()
                val chapterRef = ScriptureRefParser.parseChapterReference(q, books)
                if (generation == searchGeneration) _uiState.update { it.copy(chapterReference = chapterRef != null) }
                val parsedRefs = chapterRef?.let(::listOf)
                    ?: ScriptureRefParser.parseReferences(q, books)
                if (parsedRefs.isNotEmpty()) {
                    val booksMap = books.associateBy { it.id }
                    val matchedVerses = mutableListOf<VerseSearchResult>()
                    for (ref in parsedRefs) {
                        if (ref.chapter !in 1..(booksMap[ref.bookId]?.chapters ?: 0)) continue
                        val chapter = repository.getLookupChapter(ref.bookId, ref.chapter, version)
                            ?: throw IllegalStateException("Translation unavailable")
                        for (verse in chapter.filter { it.verse in ref.verseStart..ref.verseEnd }) {
                            val b = booksMap[ref.bookId]
                            if (b != null) {
                                matchedVerses.add(
                                    VerseSearchResult(
                                        id = verse.id,
                                        bookId = verse.bookId,
                                        bookKey = b.key,
                                        bookNameEn = b.nameEn,
                                        bookNameTe = b.nameTe,
                                        chapter = verse.chapter,
                                        verse = verse.verse,
                                        textTe = verse.textTe,
                                        textEn = verse.textEn,
                                        textTa = verse.textTa
                                    )
                                )
                            }
                        }
                    }
                    if (generation == searchGeneration) _uiState.update { it.copy(verseResults = matchedVerses.distinctBy { verse -> Triple(verse.bookId, verse.chapter, verse.verse) }, isSearching = false) }
                    return@launch
                }
                val results = repository.searchLookupVersion(q, version, limit = 50)
                    ?: throw IllegalStateException("Translation unavailable")
                if (generation == searchGeneration) _uiState.update { it.copy(verseResults = results, isSearching = false) }
            } else {
                val results = repository.searchStrongs(q, limit = 30)
                if (generation == searchGeneration) _uiState.update { it.copy(strongsResults = results, isSearching = false) }
            }
          } catch (e: CancellationException) {
              throw e
          } catch (e: IllegalStateException) {
              if (generation == searchGeneration) _uiState.update {
                  it.copy(isSearching = false, searchError = "${BibleTranslation.getLabel(it.version)} is unavailable. Check your connection and try again.")
              }
          } catch (e: Exception) {
              if (generation == searchGeneration) _uiState.update { it.copy(isSearching = false, searchError = "Search is unavailable. Please try again.") }
          }
        }
    }

    fun addVerseToMemory(bookId: Int, chapter: Int, verse: Int, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.addUserVerse(bookId, chapter, verse)
            onDone()
        }
    }
}
