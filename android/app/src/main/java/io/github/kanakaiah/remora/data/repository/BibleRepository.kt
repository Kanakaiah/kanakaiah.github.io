package io.github.kanakaiah.remora.data.repository

import android.content.Context
import io.github.kanakaiah.remora.data.db.BibleDatabaseHelper
import io.github.kanakaiah.remora.data.db.BlockProgressEntity
import io.github.kanakaiah.remora.data.db.ChapterProgressEntity
import io.github.kanakaiah.remora.data.db.ThemeProgressEntity
import io.github.kanakaiah.remora.data.db.UserDatabaseHelper
import io.github.kanakaiah.remora.data.model.AdherenceStats
import io.github.kanakaiah.remora.data.model.AppSettings
import io.github.kanakaiah.remora.data.model.BibleTranslation
import io.github.kanakaiah.remora.data.model.Book
import io.github.kanakaiah.remora.data.model.BookGuide
import io.github.kanakaiah.remora.data.model.ChapterAnchor
import io.github.kanakaiah.remora.data.model.ColdCheckResult
import io.github.kanakaiah.remora.data.model.CrossReference
import io.github.kanakaiah.remora.data.model.PresetCollection
import io.github.kanakaiah.remora.data.model.ReviewLogEntry
import io.github.kanakaiah.remora.data.model.StepBibleWord
import io.github.kanakaiah.remora.data.model.StepBibleWordOccurrence
import io.github.kanakaiah.remora.data.model.StrongsEntry
import io.github.kanakaiah.remora.data.model.StrongsOccurrence
import io.github.kanakaiah.remora.data.service.BollsBibleService
import io.github.kanakaiah.remora.data.service.KjvService
import io.github.kanakaiah.remora.data.model.Topic
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.data.model.Verse
import io.github.kanakaiah.remora.data.model.VerseConnectionsData
import io.github.kanakaiah.remora.data.model.VerseSearchResult
import io.github.kanakaiah.remora.util.BookMasteryCounts
import io.github.kanakaiah.remora.util.MasteryUtils
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import io.github.kanakaiah.remora.util.memoryVerseText

class BibleRepository(
    private val bibleDbHelper: BibleDatabaseHelper,
    private val userDbHelper: UserDatabaseHelper,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val kjvService: KjvService = KjvService(ioDispatcher),
    private val bollsBibleService: BollsBibleService = BollsBibleService(ioDispatcher)
) {

    constructor(context: Context) : this(
        BibleDatabaseHelper.getInstance(context),
        UserDatabaseHelper.getInstance(context),
        Dispatchers.IO
    )

    constructor(bibleDbHelper: BibleDatabaseHelper) : this(
        bibleDbHelper,
        UserDatabaseHelper.getInstance(bibleDbHelper.context),
        Dispatchers.IO
    )

    suspend fun getChapterVerses(bookId: Int, chapter: Int, version: String): List<Verse> = withContext(ioDispatcher) {
        val v = BibleTranslation.normalizeCode(version)
        when (v) {
            "BSB" -> bibleDbHelper.getVerses(bookId, chapter)
            "TELIRV" -> bibleDbHelper.getVerses(bookId, chapter)
            "TBSI" -> bibleDbHelper.getVerses(bookId, chapter)
            else -> {
                // Check persistent cache
                val cached = userDbHelper.getCachedVerses(v, bookId, chapter)
                val cachedHasHeadings = cached.any {
                    Regex("<b\\b[^>]*>", RegexOption.IGNORE_CASE).containsMatchIn(it.textEn ?: "")
                }
                if (cached.isNotEmpty() && (v != "LSB" || cachedHasHeadings)) {
                    return@withContext cached
                }
                // Try remote Bolls Life API
                val remote = bollsBibleService.fetchChapter(v, bookId, chapter)
                if (!remote.isNullOrEmpty()) {
                    userDbHelper.saveCachedVerses(v, bookId, chapter, remote)
                    return@withContext remote
                }
                if (cached.isNotEmpty()) {
                    return@withContext cached
                }
                // Fallback to local BSB
                bibleDbHelper.getVerses(bookId, chapter)
            }
        }
    }

    // Lookup must never label the reader's BSB fallback as another translation.
    suspend fun getLookupChapter(bookId: Int, chapter: Int, version: String): List<Verse>? = withContext(ioDispatcher) {
        val code = BibleTranslation.normalizeCode(version)
        if (code == "BSB") return@withContext bibleDbHelper.getVerses(bookId, chapter).map { verse ->
            verse.copy(textEn = bibleDbHelper.bsbTextForLookup(bookId, chapter, verse.verse, verse.textEn))
        }
        if (code in setOf("TELIRV", "TBSI")) return@withContext bibleDbHelper.getVerses(bookId, chapter)
        val cached = userDbHelper.getCachedVerses(code, bookId, chapter)
        if (cached.isNotEmpty()) return@withContext cached
        val remote = bollsBibleService.fetchChapter(code, bookId, chapter) ?: return@withContext null
        if (remote.isNotEmpty()) userDbHelper.saveCachedVerses(code, bookId, chapter, remote)
        remote
    }

    suspend fun searchLookupVersion(query: String, version: String, limit: Int = 50): List<VerseSearchResult>? = withContext(ioDispatcher) {
        val code = BibleTranslation.normalizeCode(version)
        if (code in setOf("BSB", "TELIRV", "TBSI")) return@withContext bibleDbHelper.searchVersesInVersion(query, code, limit)
        val verses = bollsBibleService.search(code, query, limit) ?: return@withContext null
        val books = bibleDbHelper.getAllBooks().associateBy { it.id }
        verses.mapNotNull { v -> books[v.bookId]?.let { b -> VerseSearchResult(id = v.id, bookId = v.bookId, bookKey = b.key, bookNameEn = b.nameEn, bookNameTe = b.nameTe, chapter = v.chapter, verse = v.verse, textTe = null, textEn = v.textEn) } }
    }

    suspend fun getBooks(): List<Book> = withContext(ioDispatcher) {
        bibleDbHelper.getAllBooks()
    }

    /** Reader continuation must not silently substitute the bundled translation offline. */
    suspend fun getReaderChapter(bookId: Int, chapter: Int, version: String): List<Verse> {
        val code = BibleTranslation.normalizeCode(version)
        return getLookupChapter(bookId, chapter, code)?.filter {
            when (code) { "TELIRV" -> it.textTe; "TBSI" -> it.textTa; else -> it.textEn }.isNullOrBlank().not()
        }?.takeIf { it.isNotEmpty() } ?: throw java.io.IOException("Chapter unavailable in $code")
    }

    suspend fun getMemorizedVerseNumbers(bookId: Int, chapter: Int): Set<Int> = withContext(ioDispatcher) {
        userDbHelper.getUserVerses().filter { it.bookId == bookId && it.chapter == chapter }
            .flatMap { (it.verse..(it.endVerse?.coerceAtLeast(it.verse) ?: it.verse)).toList() }.toSet()
    }

    suspend fun getBook(bookId: Int): Book? = withContext(ioDispatcher) {
        bibleDbHelper.getBook(bookId)
    }

    suspend fun getVerses(bookId: Int, chapter: Int): List<Verse> = withContext(ioDispatcher) {
        bibleDbHelper.getVerses(bookId, chapter)
    }

    suspend fun getVerse(bookId: Int, chapter: Int, verse: Int): Verse? = withContext(ioDispatcher) {
        bibleDbHelper.getVerse(bookId, chapter, verse)
    }

    suspend fun getStrongsOccurrences(strongsId: String): List<StrongsOccurrence> {
        val booksMap = bibleDbHelper.getBooksMap()
        return kjvService.searchOccurrences(strongsId, booksMap)
    }

    suspend fun getParagraphBreaks(bookId: Int, chapter: Int): Set<Int> = withContext(ioDispatcher) {
        bibleDbHelper.getParagraphBreaks(bookId, chapter)
    }

    suspend fun getStrongs(id: String): StrongsEntry? = withContext(ioDispatcher) {
        bibleDbHelper.getStrongs(id)
    }

    suspend fun searchVerses(query: String, limit: Int = 40): List<VerseSearchResult> = withContext(ioDispatcher) {
        bibleDbHelper.searchVerses(query, limit)
    }

    suspend fun searchStrongs(query: String, limit: Int = 30): List<StrongsEntry> = withContext(ioDispatcher) {
        bibleDbHelper.searchStrongs(query, limit)
    }

    suspend fun getUserMemoryVerses(onTextProgress: ((Int, Int) -> Unit)? = null): List<UserMemoryVerse> = withContext(ioDispatcher) {
        val userVerses = userDbHelper.getUserVerses()
        if (userVerses.isEmpty()) return@withContext emptyList()

        val booksMap = bibleDbHelper.getBooksMap()
        val allKeys = userVerses.flatMap { uv ->
            val end = uv.endVerse?.takeIf { it > uv.verse } ?: uv.verse
            (uv.verse..end).map { v -> Triple(uv.bookId, uv.chapter, v) }
        }.distinct()
        val verseTexts = bibleDbHelper.getVerseTexts(allKeys)
        val topicMappings = userDbHelper.getAllVerseTopicMappings()

        val settings = userDbHelper.getAppSettings()
        val activeVersion = BibleTranslation.normalizeCode(settings.bibleVersion.ifBlank { "LSB" })
        var cachedActive = if (activeVersion != "BSB" && activeVersion != "TELIRV" && activeVersion != "TBSI") {
            userDbHelper.getCachedVerseTexts(activeVersion, allKeys)
        } else emptyMap()

        if (activeVersion != "BSB" && activeVersion != "TELIRV" && activeVersion != "TBSI") {
            val missingKeys = allKeys.filter { !cachedActive.containsKey(it) }
            if (missingKeys.isNotEmpty()) {
                val missingChapters = missingKeys.map { Pair(it.first, it.second) }.distinct()
                onTextProgress?.invoke(0, missingChapters.size)
                val semaphore = Semaphore(3)
                val progressLock = Mutex()
                var completed = 0
                coroutineScope {
                    missingChapters.map { (bId, ch) -> async {
                        semaphore.withPermit {
                            val fetched = bollsBibleService.fetchChapter(activeVersion, bId, ch)
                            if (!fetched.isNullOrEmpty()) userDbHelper.saveCachedVerses(activeVersion, bId, ch, fetched)
                            progressLock.withLock { completed++; onTextProgress?.invoke(completed, missingChapters.size) }
                        }
                    } }.awaitAll()
                }
                cachedActive = userDbHelper.getCachedVerseTexts(activeVersion, allKeys)
            }
        }

        userVerses.map { uv ->
            val book = booksMap[uv.bookId]
            val end = uv.endVerse?.takeIf { it > uv.verse } ?: uv.verse
            val range = (uv.verse..end)

            val textTe = range.mapNotNull { v ->
                verseTexts[Triple(uv.bookId, uv.chapter, v)]?.first
            }.joinToString("\n\n").ifBlank { null }

            val textTa = range.mapNotNull { v ->
                verseTexts[Triple(uv.bookId, uv.chapter, v)]?.third
            }.joinToString("\n\n").ifBlank { null }

            val textEn = if (activeVersion == "TBSI") {
                textTa ?: range.mapNotNull { v -> verseTexts[Triple(uv.bookId, uv.chapter, v)]?.second }.joinToString("\n\n").ifBlank { null }
            } else {
                range.mapNotNull { v ->
                    val cached = cachedActive[Triple(uv.bookId, uv.chapter, v)]
                    val raw = cached ?: bibleDbHelper.bsbTextForLookup(uv.bookId, uv.chapter, v, verseTexts[Triple(uv.bookId, uv.chapter, v)]?.second)
                    raw?.let { memoryVerseText(it, uv.bookId, v, if (cached != null) activeVersion else "BSB") }
                }.joinToString("\n\n").ifBlank { null }
            }

            UserMemoryVerse(
                id = uv.id,
                bookId = uv.bookId,
                bookKey = book?.key ?: "",
                bookNameEn = book?.nameEn ?: "",
                bookNameTe = book?.nameTe ?: "",
                bookNameTa = book?.nameTa,
                chapter = uv.chapter,
                verse = uv.verse,
                endVerse = uv.endVerse,
                textTe = textTe,
                textEn = textEn,
                textTa = textTa,
                status = uv.status,
                repetition = uv.repetition,
                interval = uv.interval,
                efactor = uv.efactor,
                nextDueDate = uv.nextDueDate,
                createdAt = uv.createdAt,
                lapses = uv.lapses,
                attempts = uv.attempts,
                topicIds = topicMappings[uv.id] ?: emptyList()
            )
        }
    }

    suspend fun addUserVerse(
        bookId: Int,
        chapter: Int,
        verse: Int,
        endVerse: Int? = null,
        nextDueDate: Long? = null,
        keyword: String? = null
    ): Boolean = withContext(ioDispatcher) {
        val inserted = userDbHelper.addUserVerse(bookId, chapter, verse, endVerse, nextDueDate, keyword)
        if (inserted) {
            val settings = userDbHelper.getAppSettings()
            val activeVersion = BibleTranslation.normalizeCode(settings.bibleVersion.ifBlank { "LSB" })
            if (activeVersion != "BSB" && activeVersion != "TELIRV" && activeVersion != "TBSI") {
                val cached = userDbHelper.getCachedVerses(activeVersion, bookId, chapter)
                if (cached.isEmpty()) {
                    try {
                        val fetched = bollsBibleService.fetchChapter(activeVersion, bookId, chapter)
                        if (!fetched.isNullOrEmpty()) {
                            userDbHelper.saveCachedVerses(activeVersion, bookId, chapter, fetched)
                        }
                    } catch (_: Exception) {}
                }
            }
        }
        inserted
    }

    suspend fun fetchVerseRange(
        version: String,
        bookId: Int,
        chapter: Int,
        startVerse: Int,
        endVerse: Int
    ): List<Pair<Int, String>> = withContext(ioDispatcher) {
        val ver = BibleTranslation.normalizeCode(version)
        val targetRange = (startVerse..endVerse)
        val keys = targetRange.map { Triple(bookId, chapter, it) }

        if (ver == "BSB" || ver == "TELIRV" || ver == "TBSI") {
            val localTexts = bibleDbHelper.getVerseTexts(keys)
            return@withContext targetRange.mapNotNull { v ->
                val trip = localTexts[Triple(bookId, chapter, v)]
                val txt = when (ver) {
                    "TBSI" -> trip?.third
                    "TELIRV" -> trip?.first
                    else -> bibleDbHelper.bsbTextForLookup(bookId, chapter, v, trip?.second)
                }
                if (txt != null) Pair(v, memoryVerseText(txt, bookId, v, ver)) else null
            }
        }

        var cached = userDbHelper.getCachedVerseTexts(ver, keys)
        if (cached.size < targetRange.count()) {
            try {
                val fetched = bollsBibleService.fetchChapter(ver, bookId, chapter)
                if (!fetched.isNullOrEmpty()) {
                    userDbHelper.saveCachedVerses(ver, bookId, chapter, fetched)
                    cached = userDbHelper.getCachedVerseTexts(ver, keys)
                }
            } catch (_: Exception) {}
        }

        targetRange.mapNotNull { v ->
            val txt = cached[Triple(bookId, chapter, v)]
            if (txt != null) Pair(v, memoryVerseText(txt, bookId, v, ver)) else null
        }
    }

    suspend fun removeUserVerse(id: Long) = withContext(ioDispatcher) {
        userDbHelper.removeUserVerse(id)
    }

    suspend fun gradeUserVerse(
        id: Long,
        score: Int,
        cueLevel: Int = 0,
        mode: String = "reveal",
        measuredAccuracy: Double? = null
    ) = withContext(ioDispatcher) {
        userDbHelper.gradeUserVerse(id, score, cueLevel, mode, measuredAccuracy)
    }

    suspend fun gradeUserVerseAndUpdateSession(
        id: Long,
        score: Int,
        cueLevel: Int,
        mode: String,
        measuredAccuracy: Double?,
        sessionUpdates: Map<String, String?>
    ) = withContext(ioDispatcher) {
        userDbHelper.gradeUserVerseAndUpdateSession(id, score, cueLevel, mode, measuredAccuracy, sessionUpdates)
    }

    suspend fun getStreak(): Int = withContext(ioDispatcher) {
        userDbHelper.getStreak()
    }

    suspend fun setStreak(streak: Int) = withContext(ioDispatcher) {
        userDbHelper.setStreak(streak)
    }

    suspend fun recordPracticeActivity(id: Long, kind: String, itemKey: String, mode: String, score: Int,
        sessionUpdates: Map<String, String?>) = withContext(ioDispatcher) {
        userDbHelper.recordPracticeActivity(id, kind, itemKey, mode, score, sessionUpdates)
    }

    suspend fun getSessionState(key: String): String? = withContext(ioDispatcher) {
        userDbHelper.getSessionState(key)
    }

    suspend fun setSessionState(key: String, value: String?) = withContext(ioDispatcher) {
        userDbHelper.setSessionState(key, value)
    }

    suspend fun setSessionStates(values: Map<String, String?>) = withContext(ioDispatcher) {
        userDbHelper.setSessionStates(values)
    }

    // ==========================================
    // TOPICS & GROUPS
    // ==========================================

    suspend fun getTopics(): List<Topic> = withContext(ioDispatcher) {
        userDbHelper.getAllTopics()
    }

    suspend fun createTopic(name: String): Topic = withContext(ioDispatcher) {
        userDbHelper.getOrCreateTopic(name)
    }

    suspend fun renameTopic(id: String, newName: String): Boolean = withContext(ioDispatcher) {
        userDbHelper.renameTopic(id, newName)
    }

    suspend fun deleteTopic(id: String): Boolean = withContext(ioDispatcher) {
        userDbHelper.deleteTopic(id)
    }

    suspend fun toggleVerseTopic(verseId: Long, topicId: String): Boolean = withContext(ioDispatcher) {
        userDbHelper.toggleVerseTopic(verseId, topicId)
    }

    suspend fun addTopicToVerse(verseId: Long, topicId: String) = withContext(ioDispatcher) {
        userDbHelper.tagVerse(verseId, topicId)
    }

    suspend fun getPresetCollections(): List<PresetCollection> = withContext(ioDispatcher) {
        bibleDbHelper.getPresetCollections()
    }

    suspend fun addPresetCollection(
        collectionId: String,
        extraTopicIds: List<String> = emptyList(),
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): Int = withContext(ioDispatcher) {
        val presetEntries = bibleDbHelper.getPresetVerseEntries(collectionId)
            .distinctBy { Triple(it.bookId, it.chapter, it.startVerse) }
        val topicName = when (collectionId) {
            "top_100" -> "Top 100"
            "well_known" -> "Well-Known"
            "key_verses_66", "key_verses", "all_key_verses" -> "Key Verses (66 Books)"
            else -> collectionId.replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
        val topic = userDbHelper.getOrCreateTopic(topicName)
        val total = presetEntries.size
        var insertedCount = 0

        val legacyVerses = mutableListOf<Triple<Int, Int, Int>>()
        for ((idx, entry) in presetEntries.withIndex()) {
            val inserted = userDbHelper.addUserVerse(entry.bookId, entry.chapter, entry.startVerse, entry.endVerse)
            if (inserted) insertedCount++
            legacyVerses.add(Triple(entry.bookId, entry.chapter, entry.startVerse))
            onProgress?.invoke(idx + 1, total)
        }
        userDbHelper.tagVersesWithTopic(legacyVerses, topic.id)
        extraTopicIds.distinct().filter { it != topic.id }.forEach { targetId ->
            userDbHelper.tagVersesWithTopic(legacyVerses, targetId)
        }
        insertedCount
    }

    suspend fun getBookGuide(bookId: Int): BookGuide? = withContext(ioDispatcher) {
        bibleDbHelper.getBookGuide(bookId)
    }

    suspend fun getChapterAnchors(bookId: Int): List<ChapterAnchor> = withContext(ioDispatcher) {
        bibleDbHelper.getChapterAnchors(bookId)
    }

    suspend fun getChapterProgress(bookId: Int): Map<Int, ChapterProgressEntity> = withContext(ioDispatcher) {
        userDbHelper.getChapterProgress(bookId)
    }

    suspend fun getAllChapterProgress(): List<ChapterProgressEntity> = withContext(ioDispatcher) {
        userDbHelper.getAllChapterProgress()
    }

    suspend fun gradeChapterAnchor(bookId: Int, chapter: Int, score: Int, direction: String = "reveal"): ChapterProgressEntity = withContext(ioDispatcher) {
        userDbHelper.gradeChapterAnchor(bookId, chapter, score, direction)
    }

    suspend fun getReviewLog(): List<ReviewLogEntry> = withContext(ioDispatcher) {
        userDbHelper.getReviewLog()
    }

    suspend fun recordColdCheck(correct: Int, total: Int, medianColdFor: Int): Long = withContext(ioDispatcher) {
        userDbHelper.recordColdCheck(correct, total, medianColdFor)
    }

    suspend fun getLastColdCheck(): ColdCheckResult? = withContext(ioDispatcher) {
        userDbHelper.getLastColdCheck()
    }

    suspend fun recordSessionAdherence(completed: Boolean, durationMs: Long, abandonedAt: Int? = null) = withContext(ioDispatcher) {
        userDbHelper.recordSessionAdherence(completed, durationMs, abandonedAt)
    }

    suspend fun getAdherenceStats(): AdherenceStats = withContext(ioDispatcher) {
        userDbHelper.getAdherenceStats()
    }

    suspend fun updateIntervalScale(scale: Double) = withContext(ioDispatcher) {
        userDbHelper.updateIntervalScale(scale)
    }

    suspend fun getAppSettings(): AppSettings = withContext(ioDispatcher) {
        userDbHelper.getAppSettings()
    }

    suspend fun saveAppSettings(settings: AppSettings) = withContext(ioDispatcher) {
        userDbHelper.saveAppSettings(settings)
    }

    suspend fun exportUserDataJson(): String = withContext(ioDispatcher) {
        userDbHelper.exportUserDataJson()
    }

    suspend fun restoreUserDataJson(jsonString: String): Boolean = withContext(ioDispatcher) {
        userDbHelper.restoreUserDataJson(jsonString)
    }

    suspend fun clearAllUserData() = withContext(ioDispatcher) {
        userDbHelper.clearAllUserData()
    }

    suspend fun getThemeProgress(bookId: Int): ThemeProgressEntity? = withContext(ioDispatcher) {
        userDbHelper.getThemeProgress(bookId)
    }

    suspend fun getAllThemeProgress(): Map<Int, ThemeProgressEntity> = withContext(ioDispatcher) {
        userDbHelper.getAllThemeProgress()
    }

    suspend fun gradeThemeProgress(bookId: Int, score: Int): ThemeProgressEntity = withContext(ioDispatcher) {
        userDbHelper.gradeThemeProgress(bookId, score)
    }

    suspend fun getBlockProgress(bookId: Int): Map<Int, BlockProgressEntity> = withContext(ioDispatcher) {
        userDbHelper.getBlockProgress(bookId)
    }

    suspend fun getAllBlockProgress(): List<BlockProgressEntity> = withContext(ioDispatcher) {
        userDbHelper.getAllBlockProgress()
    }

    suspend fun gradeBlockChain(bookId: Int, blockIndex: Int, label: String, results: List<Pair<Int, Boolean>>): BlockProgressEntity = withContext(ioDispatcher) {
        userDbHelper.gradeBlockChain(bookId, blockIndex, label, results)
    }

    suspend fun recordChainPass(bookId: Int, results: List<Pair<Int, Boolean>>) = withContext(ioDispatcher) {
        userDbHelper.recordChainPass(bookId, results)
    }

    suspend fun getCrossReferences(bookId: Int, chapter: Int, verse: Int, minVotes: Int = 4): List<CrossReference> = withContext(ioDispatcher) {
        bibleDbHelper.getCrossReferences(bookId, chapter, verse, minVotes)
    }

    suspend fun getIncomingCrossReferences(bookId: Int, chapter: Int, verse: Int, minVotes: Int = 4): List<CrossReference> = withContext(ioDispatcher) {
        bibleDbHelper.getIncomingCrossReferences(bookId, chapter, verse, minVotes)
    }

    suspend fun getVerseConnections(bookId: Int, chapter: Int, verse: Int, minVotes: Int = 4): VerseConnectionsData = withContext(ioDispatcher) {
        bibleDbHelper.getVerseConnections(bookId, chapter, verse, minVotes)
    }

    suspend fun getOriginalWordsForVerse(bookId: Int, chapter: Int, verse: Int): List<StepBibleWord> = withContext(ioDispatcher) {
        bibleDbHelper.getOriginalWordsForVerse(bookId, chapter, verse)
    }

    suspend fun getOccurrencesForStepBibleWord(wordId: Int): List<StepBibleWordOccurrence> = withContext(ioDispatcher) {
        bibleDbHelper.getOccurrencesForStepBibleWord(wordId)
    }

    suspend fun getCrossReferenceCount(bookId: Int, chapter: Int, verse: Int, minVotes: Int = 4): Int = withContext(ioDispatcher) {
        bibleDbHelper.getCrossReferenceCount(bookId, chapter, verse, minVotes)
    }

    suspend fun getCrossReferenceCountsForChapter(bookId: Int, chapter: Int, minVotes: Int = 4): Map<Int, Int> = withContext(ioDispatcher) {
        bibleDbHelper.getCrossReferenceCountsForChapter(bookId, chapter, minVotes)
    }

    suspend fun isOtQuote(bookId: Int, chapter: Int, verse: Int): Boolean = withContext(ioDispatcher) {
        bibleDbHelper.isOtQuote(bookId, chapter, verse)
    }

    suspend fun getOtQuotesForChapter(bookId: Int, chapter: Int): Set<Int> = withContext(ioDispatcher) {
        bibleDbHelper.getOtQuotesForChapter(bookId, chapter)
    }

    suspend fun getBookMastery(bookId: Int): BookMasteryCounts = withContext(ioDispatcher) {
        val book = bibleDbHelper.getBook(bookId)
        val chapterCount = book?.chapters ?: 0
        val progress = userDbHelper.getChapterProgress(bookId).values.toList()
        MasteryUtils.calculateBookMastery(bookId, chapterCount, progress)
    }

    suspend fun getAllBookMastery(): Map<Int, BookMasteryCounts> = withContext(ioDispatcher) {
        val books = bibleDbHelper.getAllBooks()
        val allProgress = userDbHelper.getAllChapterProgress().groupBy { it.bookId }
        val now = System.currentTimeMillis()
        books.associate { book ->
            val progress = allProgress[book.id] ?: emptyList()
            book.id to MasteryUtils.calculateBookMastery(book.id, book.chapters, progress, now)
        }
    }
}



