package io.github.kanakaiah.remora.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.kanakaiah.remora.data.model.BibleTranslation
import io.github.kanakaiah.remora.data.model.ChapterAnchor
import io.github.kanakaiah.remora.data.model.AppSettings
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.ui.practice.ImmersedReader
import io.github.kanakaiah.remora.theme.*
import io.github.kanakaiah.remora.ui.bible.CommentarySheet
import io.github.kanakaiah.remora.util.BookNameUtils
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private data class VerseJump(val bookId: Int, val chapter: Int, val verse: Int)
private data class ReferenceReturnPoint(val bookId: Int, val chapter: Int, val selected: Set<Int>, val key: String?, val offset: Int, val wordStudy: ReaderUiState? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterReaderScreen(
    viewModel: ReaderViewModel,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    initialVerseTarget: Triple<Int, Int, Int>? = null
) {
    val state by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()
    val occurrenceListState = rememberLazyListState()
    var lastOccurrenceId by remember { mutableStateOf<String?>(null) }
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showCommentarySheet by remember { mutableStateOf(false) }
    var totalDragX by remember { mutableFloatStateOf(0f) }
    var recallRevealed by remember { mutableStateOf(false) }
    var recallStarted by remember { mutableStateOf(false) }
    var immersiveVerseIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val isImmersed = immersiveVerseIndex != null
    var pendingVerseJump by remember { mutableStateOf(initialVerseTarget?.let { VerseJump(it.first, it.second, it.third) }) }
    var referenceReturnPoint by remember { mutableStateOf<ReferenceReturnPoint?>(null) }
    var pendingReturnAnchor by remember { mutableStateOf<ReferenceReturnPoint?>(null) }
    var flashVerseTop by remember { mutableStateOf<Float?>(null) }
    var listTop by remember { mutableFloatStateOf(0f) }
    var showMemorizeSheet by remember { mutableStateOf(false) }
    var selectionBarHeightPx by remember { mutableIntStateOf(0) }

    val chromeVisible = true
    LaunchedEffect(state.occurrencesStrongs?.id) {
        val id = state.occurrencesStrongs?.id
        if (id != null && id != lastOccurrenceId) {
            occurrenceListState.scrollToItem(0)
            lastOccurrenceId = id
        }
    }
    val returnFromReference: () -> Unit = {
        val origin = referenceReturnPoint
        referenceReturnPoint = null
        if (origin != null) {
            pendingVerseJump = null
            pendingReturnAnchor = origin
            scope.launch {
                viewModel.restoreReadingContext(origin.bookId, origin.chapter, origin.selected)
                origin.wordStudy?.let { viewModel.restoreWordStudy(it) }
            }
        } else onBack?.invoke()
    }
    BackHandler(enabled = referenceReturnPoint != null && !isImmersed && state.crossRefSheetVerses == null) {
        returnFromReference()
    }

    // Scrolling across a boundary only changes the reading context, never the viewport.
    LaunchedEffect(state.currentBook?.id, state.currentChapter) {
        recallRevealed = false
        recallStarted = false
    }

    // Show toast message if present
    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    var headerHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    var bottomHeightPx by remember { mutableIntStateOf(0) }
    val bottomHeightDp = with(density) { bottomHeightPx.toDp() }
    val headerHeightDp = with(density) { headerHeightPx.toDp() }
    val topContentPadding = remember(headerHeightDp) {
        if (headerHeightDp > 0.dp) headerHeightDp + 16.dp else 165.dp
    }

    // Progress belongs to the chapter at the reading position, not the prefetched window.
    val progressVerse = if (state.isTtsSpeaking && state.followAudio) state.activeTtsVerse else state.visibleVerse
    val scrollProgress = state.verses.indexOfFirst { it.verse == progressVerse }.coerceAtLeast(0).toFloat() /
        (state.verses.size - 1).coerceAtLeast(1)
    val animatedProgress by animateFloatAsState(
        targetValue = scrollProgress,
        animationSpec = tween(durationMillis = 100, easing = LinearOutSlowInEasing),
        label = "readingProgress"
    )

    var displayedChapters by remember { mutableStateOf(state.chapterWindow) }
    var updatingWindow by remember { mutableStateOf(false) }
    var readingParagraphKey by remember { mutableStateOf<String?>(null) }
    var trackingViewport by remember { mutableStateOf(false) }
    val scrollIntent = remember(viewModel, listState) { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput) {
                trackingViewport = true
                if (viewModel.uiState.value.isTtsSpeaking) viewModel.pauseAudioFollow()
                if (available.y > 0 && listState.firstVisibleItemIndex <= 2) viewModel.prefetchChapter(-1)
            }
            return Offset.Zero
        }
    } }
    val stream = remember(displayedChapters) { readerStream(displayedChapters) }
    var appliedNavigation by remember { mutableIntStateOf(-1) }
    // Capture the existing key before publishing a prepend/eviction to LazyColumn.
    // An outstanding scrollToItem(0) otherwise wins over key anchoring on short chapters.
    LaunchedEffect(state.chapterWindow) {
        if (displayedChapters == state.chapterWindow) return@LaunchedEffect
        updatingWindow = true
        val anchor = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }
        val offset = listState.firstVisibleItemScrollOffset
        val newStream = readerStream(state.chapterWindow)
        val index = newStream.indexOfFirst { it.key == anchor?.key }
        displayedChapters = state.chapterWindow
        if (appliedNavigation == state.navigationId && index >= 0) listState.requestScrollToItem(index, offset)
        withFrameNanos { }
        withFrameNanos { }
        updatingWindow = false
    }
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) {
        if (dragged) trackingViewport = true
        if (dragged && state.isTtsSpeaking) viewModel.pauseAudioFollow()
    }
    LaunchedEffect(state.navigationId, state.isLoading, displayedChapters) {
        if (state.isLoading || displayedChapters != state.chapterWindow || stream.isEmpty() || appliedNavigation == state.navigationId) return@LaunchedEffect
        trackingViewport = false
        val restoring = pendingReturnAnchor?.takeIf { it.bookId == state.currentBook?.id && it.chapter == state.currentChapter }
        val restoredIndex = stream.indexOfFirst { it.key == restoring?.key }
        val target = if (restoredIndex >= 0) restoredIndex else stream.indexOfFirst { item ->
            item.chapter.book.id == state.currentBook?.id && item.chapter.chapter == state.currentChapter &&
                (state.navigationVerse == null && item.paragraph == null && !item.footer ||
                    item.paragraph?.verses?.any { it.verse == state.navigationVerse } == true)
        }.coerceAtLeast(0)
        listState.scrollToItem(target, if (restoredIndex >= 0) restoring?.offset ?: 0 else 0)
        withFrameNanos { }
        if (isImmersed) immersiveVerseIndex = state.verses.indexOfFirst { it.verse == state.navigationVerse }.coerceAtLeast(0)
        if (!isImmersed && state.navigationVerse != null && pendingVerseJump == null) {
            pendingVerseJump = VerseJump(state.currentBook!!.id, state.currentChapter, state.navigationVerse!!)
        }
        appliedNavigation = state.navigationId
        pendingReturnAnchor = null
    }
    LaunchedEffect(state.audioPosition, state.isTtsSpeaking, state.followAudio, state.isLoading, isImmersed) {
        val position = state.audioPosition ?: return@LaunchedEffect
        if (!state.isTtsSpeaking || !state.followAudio || state.isLoading ||
            position.bookId != state.currentBook?.id || position.chapter != state.currentChapter) return@LaunchedEffect
        if (isImmersed) {
            immersiveVerseIndex = state.verses.indexOfFirst { it.verse == position.verse }.coerceAtLeast(0)
        } else if (position.verse != null) {
            pendingVerseJump = VerseJump(position.bookId, position.chapter, position.verse)
        }
    }
    LaunchedEffect(stream, state.continueChapters, state.isLoading, isImmersed, appliedNavigation, updatingWindow) {
        if (!state.continueChapters || state.isLoading || isImmersed || updatingWindow || appliedNavigation != state.navigationId || displayedChapters != state.chapterWindow) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.key.toString() } }.collect { keys ->
            if (keys.any { key -> stream.indexOfFirst { it.key == key } >= stream.lastIndex - 3 }) viewModel.prefetchChapter(1)
            if (trackingViewport && listState.lastScrolledBackward && keys.any { key -> stream.indexOfFirst { it.key == key } in 0..2 }) viewModel.prefetchChapter(-1)
        }
    }
    LaunchedEffect(updatingWindow, state.isLoading, appliedNavigation, pendingVerseJump, state.isTtsSpeaking) {
        if (updatingWindow || state.isLoading || appliedNavigation != state.navigationId || pendingVerseJump != null || state.isTtsSpeaking) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }.collect { if (it) trackingViewport = true }
    }
    LaunchedEffect(stream, updatingWindow, isImmersed, state.isLoading, appliedNavigation, state.isTtsSpeaking, state.followAudio, trackingViewport) {
        if (!trackingViewport || updatingWindow || isImmersed || state.isLoading || appliedNavigation != state.navigationId || displayedChapters != state.chapterWindow ||
            state.isTtsSpeaking && state.followAudio) return@LaunchedEffect
        val byKey = stream.associateBy { it.key }
        snapshotFlow {
            // Item offsets exclude content padding: zero is the reading line below the header.
            listState.layoutInfo.visibleItemsInfo.lastOrNull { it.offset <= 0 && it.offset + it.size > 0 && byKey[it.key]?.paragraph != null }?.key
        }.collect { key ->
            readingParagraphKey = key?.toString()
            val item = byKey[key] ?: return@collect
            val verse = item.paragraph?.verses?.firstOrNull() ?: return@collect
            viewModel.updateReadingPosition(verse.bookId, verse.chapter, verse.verse)
        }
    }
    LaunchedEffect(pendingVerseJump, state.isLoading, state.currentBook?.id, state.currentChapter, stream) {
        val jump = pendingVerseJump ?: return@LaunchedEffect
        if (state.isLoading || state.currentBook?.id != jump.bookId || state.currentChapter != jump.chapter) return@LaunchedEffect
        val index = stream.indexOfFirst { item -> item.chapter.book.id == jump.bookId && item.chapter.chapter == jump.chapter && item.paragraph?.verses?.any { it.verse == jump.verse } == true }
        if (index < 0) { pendingVerseJump = null; return@LaunchedEffect }
        flashVerseTop = null
        viewModel.setFlashVerse(jump.verse)
        listState.scrollToItem(index)
        withFrameNanos { }
        val verseTop = withTimeoutOrNull(3000) { snapshotFlow { flashVerseTop }.filterNotNull().first() }
        if (verseTop != null) {
            val desiredTop = listTop + if (chromeVisible) headerHeightPx + with(density) { 16.dp.toPx() } else with(density) { 16.dp.toPx() }
            listState.scrollBy(verseTop - desiredTop)
        }
        pendingVerseJump = null
    }

    // Book display names & navigation labels
    val currentBook = state.currentBook
    val currentChapter = state.currentChapter
    val books = state.books
    val bookIndex = if (currentBook != null) books.indexOfFirst { it.id == currentBook.id } else -1
    val bookDisplayName = currentBook?.let { BookNameUtils.getBookDisplayName(it, state.activeVersion) } ?: ""
    val shortName = currentBook?.let { BookNameUtils.getBookShortName(it, state.activeVersion) } ?: ""

    val prevLabel = when {
        currentChapter > 1 -> "$shortName ${currentChapter - 1}"
        bookIndex > 0 -> {
            val prevBook = books[bookIndex - 1]
            "${BookNameUtils.getBookShortName(prevBook, state.activeVersion)} ${prevBook.chapters}"
        }
        else -> null
    }

    val nextLabel = when {
        currentBook != null && currentChapter < currentBook.chapters -> "$shortName ${currentChapter + 1}"
        bookIndex >= 0 && bookIndex < books.size - 1 -> {
            val nextBook = books[bookIndex + 1]
            "${BookNameUtils.getBookShortName(nextBook, state.activeVersion)} 1"
        }
        else -> null
    }

    LaunchedEffect(immersiveVerseIndex, state.currentBook?.id, state.currentChapter, state.isLoading) {
        val index = immersiveVerseIndex ?: return@LaunchedEffect
        if (!state.isLoading && appliedNavigation == state.navigationId) state.verses.getOrNull(index)?.let {
            viewModel.updateReadingPosition(it.bookId, it.chapter, it.verse)
        }
    }
    immersiveVerseIndex?.let { savedIndex ->
        val index = if (appliedNavigation != state.navigationId)
            state.verses.indexOfFirst { it.verse == state.navigationVerse }.coerceAtLeast(0)
        else savedIndex.coerceIn(0, state.verses.lastIndex.coerceAtLeast(0))
        val verse = state.verses.getOrNull(index)
        if (verse != null && currentBook != null) {
            ImmersedReader(
                verse = UserMemoryVerse(id = verse.id, bookId = currentBook.id, bookKey = currentBook.key,
                    bookNameEn = bookDisplayName, bookNameTe = bookDisplayName,
                    chapter = currentChapter, verse = verse.verse,
                    textEn = verse.getTextForVersion(state.activeVersion)),
                index = index, total = state.verses.size,
                onPrev = { viewModel.stopTts(); if (index > 0) immersiveVerseIndex = index - 1 else viewModel.continueImmerse(-1) },
                onNext = { viewModel.stopTts(); if (index < state.verses.lastIndex) immersiveVerseIndex = index + 1 else viewModel.continueImmerse(1) },
                onExit = { viewModel.stopTts(); immersiveVerseIndex = null },
                isAutoPlaying = state.isTtsSpeaking,
                onToggleAutoPlay = { if (state.isTtsSpeaking) viewModel.stopTts() else viewModel.startTts(fromVerse = verse.verse) },
                onStopPlayback = viewModel::stopTts,
                readingSettings = AppSettings(fontSize = state.fontSizeScale.multiplier,
                    fontFamily = state.readerFontFamily.key, lineSpacing = state.lineSpacing.key,
                    bionicReading = state.bionicReading, bibleVersion = state.activeVersion),
                previousAvailable = index > 0 || state.continueChapters && prevLabel != null,
                nextAvailable = index < state.verses.lastIndex || state.continueChapters && nextLabel != null,
                boundaryLabel = if (index == state.verses.lastIndex) {
                    if (nextLabel == null) "End of Bible" else if (state.continueChapters) "Next · $nextLabel:1" else "End of chapter"
                } else null,
                isLoadingChapter = state.isLoading || state.audioBuffering,
                chapterError = state.chapterError ?: state.audioContinuationError,
                onRetryChapter = if (state.audioContinuationError != null) viewModel::retryAudioContinuation else viewModel::retryChapter,
                backgroundPlayback = true,
                continueChapters = state.continueChapters,
                onContinueChaptersChange = viewModel::setContinueChapters
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(state.readerTheme.backgroundColor)
    ) {
        // --- 1. Main Scripture Text Body ---
        if (state.isLoading && state.verses.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = state.readerTheme.accentColor)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("continuous-reader")
                    .nestedScroll(scrollIntent)
                    .onGloballyPositioned { listTop = it.positionInRoot().y }
                    .pointerInput(state.currentBook?.id, state.currentChapter) {
                        detectHorizontalDragGestures(
                            onDragStart = { totalDragX = 0f },
                            onDragEnd = {
                                if (totalDragX < -140f) {
                                    viewModel.nextChapter()
                                } else if (totalDragX > 140f) {
                                    viewModel.previousChapter()
                                }
                                totalDragX = 0f
                            },
                            onDragCancel = { totalDragX = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                totalDragX += dragAmount
                            }
                        )
                    },
                contentPadding = PaddingValues(
                    top = if (chromeVisible) topContentPadding else 16.dp,
                    bottom = if (state.selectedVerses.isNotEmpty()) with(density) { selectionBarHeightPx.toDp() } + 16.dp else if (chromeVisible) bottomHeightDp + 8.dp else 24.dp
                )
            ) {
                items(stream, key = { it.key }, contentType = { if (it.paragraph != null) "paragraph" else if (it.footer) "footer" else "heading" }) { item ->
                    val chapter = item.chapter
                    val isCurrent = chapter.book.id == state.currentBook?.id && chapter.chapter == state.currentChapter
                    val paragraph = item.paragraph
                    if (paragraph != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(modifier = Modifier.widthIn(max = 620.dp)) {
                            ParagraphView(
                                paragraph = paragraph,
                                selectedVerses = if (isCurrent) state.selectedVerses else emptySet(),
                                flashVerse = if (isCurrent) state.flashVerse else null,
                                memorizedVerses = chapter.memorized,
                                activeTtsVerse = if (state.isTtsSpeaking && state.audioPosition?.bookId == chapter.book.id && state.audioPosition?.chapter == chapter.chapter) state.audioPosition?.verse else null,
                                otQuotes = chapter.otQuotes,
                                showSectionHeadings = state.showSectionHeadings,
                                showVerseNumbers = state.showVerseNumbers,
                                showParagraphMarks = state.showParagraphMarks,
                                showCrossRefMarkers = state.showCrossRefMarkers,
                                crossRefCounts = chapter.crossRefCounts,
                                bionicReading = state.bionicReading,
                                bionicIntensity = state.bionicIntensity,
                                lineSpacing = state.lineSpacing,
                                fontSizeScale = state.fontSizeScale,
                                readerFontFamily = state.readerFontFamily,
                                readerTheme = state.readerTheme,
                                language = state.language,
                                onVerseClick = { vNum ->
                                    viewModel.selectStreamVerse(chapter.book.id, chapter.chapter, vNum)
                                },
                                onCrossRefClick = { vNum ->
                                    viewModel.selectStreamVerse(chapter.book.id, chapter.chapter, vNum, references = true)
                                },
                                onEmptySpaceClick = {},
                                onFlashVersePosition = { if (isCurrent) flashVerseTop = it },
                                readingLine = listTop + headerHeightPx + with(density) { 18.dp.toPx() },
                                onReadingVerse = { verse ->
                                    if (trackingViewport && readingParagraphKey == item.key && !isImmersed && !updatingWindow && displayedChapters == state.chapterWindow && pendingVerseJump == null && !state.isLoading && appliedNavigation == state.navigationId &&
                                        (!state.isTtsSpeaking || !state.followAudio))
                                        viewModel.updateReadingPosition(chapter.book.id, chapter.chapter, verse)
                                }
                            )
                        }
                    }
                    } else if (!item.footer) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
                                Text("${BookNameUtils.getBookDisplayName(chapter.book, state.activeVersion)} ${chapter.chapter}",
                                    style = MaterialTheme.typography.titleLarge, color = state.readerTheme.textColor,
                                    modifier = Modifier.testTag("chapter-heading-${chapter.key}").semantics { heading() })
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
                                if (isCurrent && state.currentAnchor != null && !state.isAnchorDismissed) {
                                    if (recallStarted) EndOfChapterRecallCard(chapter.book.key, chapter.chapter, state.currentAnchor!!,
                                        recallRevealed, state.isChapterRecallSaving, state.chapterRecallError,
                                        { recallRevealed = true }, viewModel::gradeChapterRecall,
                                        { viewModel.dismissChapterRecall(); recallRevealed = false })
                                    else TextButton(onClick = { recallStarted = true }) { Text("Recall chapter theme") }
                                }
                                if (chapter.key == state.chapterWindow.lastOrNull()?.key) {
                                    val next = adjacentReadingChapter(state.books, chapter.book.id, chapter.chapter, 1)
                                    if (next == null) Text("End of Bible", style = MaterialTheme.typography.labelLarge, color = state.readerTheme.secondaryTextColor)
                                    else if (state.continueChapters) {
                                        if (1 in state.loadingEdges) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Text("Loading next chapter…", style = MaterialTheme.typography.labelMedium)
                                        }
                                        state.edgeErrors[1]?.let { error ->
                                            Text(error, style = MaterialTheme.typography.bodyMedium)
                                            TextButton(onClick = { viewModel.prefetchChapter(1, retry = true) }) { Text("Retry next chapter") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

            }
        }

        if (chromeVisible) ReaderHeader(
            reference = "$bookDisplayName $currentChapter",
            version = BibleTranslation.getLabel(state.activeVersion),
            isSpeaking = state.isTtsSpeaking,
            onBack = returnFromReference,
            onNavigator = { viewModel.toggleBookSelector(true) },
            onSettings = { viewModel.toggleSettings(true) },
            onListen = { viewModel.toggleTts() },
            onImmerse = {
                if (state.verses.isNotEmpty()) {
                    viewModel.stopTts()
                    val verseNumber = state.selectedVerses.minOrNull()
                        ?: state.visibleVerse
                    immersiveVerseIndex = state.verses.indexOfFirst { it.verse == verseNumber }.coerceAtLeast(0)
                }
            },
            onCommentary = { showCommentarySheet = true },
            modifier = Modifier.align(Alignment.TopCenter).onGloballyPositioned {
                headerHeightPx = it.size.height
            }
        )
        if (chromeVisible && state.selectedVerses.isEmpty()) {
            ReaderChapterNavigation(
                chapter = currentChapter,
                previousEnabled = prevLabel != null && !state.isLoading,
                nextEnabled = nextLabel != null && !state.isLoading,
                onPrevious = viewModel::previousChapter,
                onNext = viewModel::nextChapter,
                onNavigator = { viewModel.toggleBookSelector(true) },
                progress = animatedProgress,
                modifier = Modifier.align(Alignment.BottomCenter).onGloballyPositioned {
                    bottomHeightPx = it.size.height
                }
            )
        }

        if (state.isTtsSpeaking && !state.followAudio) {
            FilledTonalButton(onClick = viewModel::returnToAudio,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomHeightDp + 8.dp)) { Text("Return to audio") }
        }
        if ((state.isLoading && state.verses.isNotEmpty()) || state.chapterError != null || state.audioContinuationError != null || -1 in state.edgeErrors) {
            Surface(Modifier.align(Alignment.TopCenter).padding(top = headerHeightDp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.isLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(if (state.isLoading) "Loading chapter…" else state.chapterError ?: state.audioContinuationError ?: state.edgeErrors[-1].orEmpty(),
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(8.dp))
                    if (state.chapterError != null) TextButton(onClick = viewModel::retryChapter) { Text("Retry") }
                    else if (state.audioContinuationError != null) TextButton(onClick = viewModel::retryAudioContinuation) { Text("Retry") }
                    else if (-1 in state.edgeErrors) TextButton(onClick = { viewModel.prefetchChapter(-1, retry = true) }) { Text("Retry") }
                }
            }
        }

        // --- 5. Floating Multi-Verse Selection Action Bar ---
        AnimatedVisibility(
            visible = state.selectedVerses.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            SelectedVerseActions(
                count = state.selectedVerses.size,
                onClear = viewModel::clearVerseSelection,
                onCopy = {
                    val selectedCount = state.selectedVerses.size
                    clipboardManager.setText(AnnotatedString(viewModel.formatSelectedVersesForClipboard()))
                    scope.launch { snackbarHostState.showSnackbar("Copied $selectedCount verse(s) to clipboard") }
                    viewModel.clearVerseSelection()
                },
                onReferences = { viewModel.openCrossReferences(state.selectedVerses.sorted()) },
                onMemorize = { showMemorizeSheet = true },
                modifier = Modifier.onGloballyPositioned { selectionBarHeightPx = it.size.height }
            )
        }
        // Snackbar host
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp)
        )

        if (showMemorizeSheet && state.selectedVerses.isNotEmpty()) {
            val bookTitle = state.currentBook?.let { BookNameUtils.getBookDisplayName(it, state.activeVersion) } ?: ""
            MemorizeVersesSheet(
                book = bookTitle,
                chapter = state.currentChapter,
                selected = state.selectedVerses.sorted(),
                topics = state.topics,
                onCreateTopic = { name, result -> viewModel.createTopic(name, result) },
                onAdd = { combine, topics, startNow, keyword ->
                    viewModel.addSelectedVersesToMemory(combine, topics, startNow, keyword)
                    showMemorizeSheet = false
                },
                onDismiss = { showMemorizeSheet = false }
            )
        }
        // --- 6. Modal Sheets & Dialogs ---
        // Unified Verse Connections Sheet (→ References, ← Referenced by, Same Hebrew/Greek word)
        if (state.crossRefSheetVerses != null) {
            val bookName = state.currentBook?.nameEn ?: ""
            val ch = state.currentChapter
            val versesStr = state.crossRefSheetVerses!!.joinToString(", ")
            val label = "$bookName $ch:$versesStr"
            val booksMap = remember(state.books) { state.books.associateBy { it.id } }

            CrossReferenceSheet(
                fromRefLabel = label,
                crossReferences = state.crossRefsForSheet,
                language = state.language,
                onDismiss = { viewModel.dismissCrossReferences() },
                onNavigateToTarget = { bId, targetCh, targetVerse ->
                    if (referenceReturnPoint == null) {
                        state.currentBook?.let { book ->
                            referenceReturnPoint = ReferenceReturnPoint(book.id, state.currentChapter, state.selectedVerses,
                                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }?.key?.toString(), listState.firstVisibleItemScrollOffset)
                        }
                    }
                    viewModel.dismissCrossReferences()
                    pendingVerseJump = VerseJump(bId, targetCh, targetVerse)
                    viewModel.selectBookAndChapterById(bId, targetCh)
                },
                connectionsData = state.connectionsData,
                minVotes = state.connectionsMinVotes,
                initialSection = state.connectionsInitialSection,
                quoteTextEn = state.connectionsQuoteTextEn,
                quoteTextTe = state.connectionsQuoteTextTe,
                quoteTextTa = state.connectionsQuoteTextTa,
                activeVersion = state.activeVersion,
                booksMap = booksMap,
                wordOccurrencesMap = state.stepBibleWordOccurrences,
                onMinVotesChange = { newMin -> viewModel.setConnectionsMinVotes(newMin) },
                onSelectVid = { vid -> viewModel.openConnectionsForVid(vid) },
                onExpandWord = { wordId -> viewModel.loadStepBibleWordOccurrences(wordId) }
            )
        }

        // Dual-Column Book/Chapter Navigator
        if (state.showBookSelector) {
            PassageNavigator(
                books = state.books,
                currentBook = state.currentBook,
                currentChapter = state.currentChapter,
                activeVersion = state.activeVersion,
                onVersionChange = { v -> viewModel.setBibleVersion(v) },
                onSelect = { book, chapter ->
                    viewModel.selectBookAndChapter(book, chapter)
                },
                currentVerseNumbers = state.verses.map { it.verse },
                loadVerseNumbers = viewModel::getPassageVerseNumbers,
                onSelectVerse = { book, chapter, verse ->
                    viewModel.stopTts()
                    pendingVerseJump = VerseJump(book.id, chapter, verse)
                    if (book.id != state.currentBook?.id || chapter != state.currentChapter) {
                        viewModel.selectBookAndChapter(book, chapter)
                    }
                },
                onDismiss = { viewModel.toggleBookSelector(false) }
            )
        }

        // Original Words Sheet
        if (state.originalWordsVerse != null) {
            val bookName = state.currentBook?.nameEn ?: ""
            val ch = state.currentChapter
            val v = state.originalWordsVerse!!
            OriginalWordsSheet(
                verseRefLabel = "$bookName $ch:$v",
                isOldTestament = (state.currentBook?.id ?: 1) <= 39,
                words = state.originalWordsList,
                isLoading = state.isOriginalWordsLoading,
                onSelectStrongs = { entry ->
                    viewModel.lookupStrongs(entry.id)
                },
                onViewOccurrences = { strongsId ->
                    viewModel.openOccurrences(strongsId)
                },
                onRefClick = { refId ->
                    viewModel.lookupStrongs(refId)
                },
                onDismiss = { viewModel.dismissOriginalWords() }
            )
        }

        // Settings Sheet
        if (state.showSettings) {
            SettingsSheet(
                fontSizeScale = state.fontSizeScale,
                readerFontFamily = state.readerFontFamily,
                lineSpacing = state.lineSpacing,
                readerTheme = state.readerTheme,
                bionicReading = state.bionicReading,
                bionicIntensity = state.bionicIntensity,
                showVerseNumbers = state.showVerseNumbers,
                onFontSizeChange = { viewModel.setFontSizeScale(it) },
                onFontFamilyChange = { viewModel.setReaderFontFamily(it) },
                onLineSpacingChange = { viewModel.setLineSpacing(it) },
                onThemeChange = { viewModel.setReaderTheme(it) },
                onBionicReadingChange = { viewModel.setBionicReading(it) },
                onBionicIntensityChange = { viewModel.setBionicIntensity(it) },
                onShowVerseNumbersChange = { viewModel.setShowVerseNumbers(it) },
                onReset = { viewModel.resetReadingSettings() },
                onDismiss = { viewModel.toggleSettings(false) },
                continueChapters = state.continueChapters,
                onContinueChaptersChange = viewModel::setContinueChapters
            )
        }

        // Strong's Concordance Dialog
        state.selectedStrongs?.let { entry ->
            StrongsDialog(
                entry = entry,
                onViewOccurrences = { strongsId ->
                    viewModel.openOccurrences(strongsId)
                },
                onRefClick = { refId ->
                    viewModel.lookupStrongs(refId)
                },
                onDismiss = { viewModel.dismissStrongs() }
            )
        }

        // Strong's Occurrences Sheet
        state.occurrencesStrongs?.let { entry ->
            StrongsOccurrencesSheet(
                strongsEntry = entry,
                occurrences = state.occurrencesList,
                isLoading = state.isOccurrencesLoading,
                errorMessage = state.occurrencesError,
                onNavigateToVerse = { bId, chapter, verse ->
                    if (referenceReturnPoint == null) {
                        state.currentBook?.let { book ->
                            referenceReturnPoint = ReferenceReturnPoint(book.id, state.currentChapter, state.selectedVerses,
                                listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }?.key?.toString(), listState.firstVisibleItemScrollOffset, state)
                        }
                    }
                    viewModel.dismissOccurrences()
                    viewModel.dismissOriginalWords()
                    viewModel.dismissStrongs()
                    pendingVerseJump = VerseJump(bId, chapter, verse)
                    viewModel.selectBookAndChapterById(bId, chapter)
                },
                onLookupOfflineVerse = { bId, chapter, verse ->
                    viewModel.getOfflineVerse(bId, chapter, verse)
                },
                onDismiss = { viewModel.dismissOccurrences() },
                listState = occurrenceListState
            )
        }

        // Commentary Sheet
        if (showCommentarySheet && state.currentBook != null) {
            CommentarySheet(
                bookId = state.currentBook!!.id,
                bookNameEn = state.currentBook!!.nameEn,
                onDismiss = { showCommentarySheet = false }
            )
        }
    }
}

@Composable
fun AsyncNativeImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: androidx.compose.ui.Alignment = androidx.compose.ui.Alignment.TopCenter
) {
    var imageBitmap by remember(url) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

    LaunchedEffect(url) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.instanceFollowRedirects = true
                conn.connect()
                if (conn.responseCode == 200) {
                    val stream = conn.inputStream
                    val dec = android.graphics.BitmapFactory.decodeStream(stream)
                    if (dec != null) {
                        imageBitmap = dec.asImageBitmap()
                    }
                }
            } catch (_: Exception) {
                // Silently fallback to placeholder box
            }
        }
    }

    if (imageBitmap != null) {
        androidx.compose.foundation.Image(
            bitmap = imageBitmap!!,
            contentDescription = contentDescription,
            contentScale = contentScale,
            alignment = alignment,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "✝",
                fontSize = 28.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
internal fun EndOfChapterRecallCard(
    bookKey: String,
    chapter: Int,
    anchor: ChapterAnchor,
    revealed: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    onReveal: () -> Unit,
    onGrade: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recall this chapter", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, enabled = !isSaving) { Icon(Icons.Default.Close, contentDescription = "Dismiss chapter recall") }
            }
            if (!revealed) {
                Text("What is the theme of chapter $chapter?", style = MaterialTheme.typography.bodyLarge)
                FilledTonalButton(onClick = onReveal, modifier = Modifier.fillMaxWidth()) { Text("Show answer") }
            } else {
                Text(anchor.word, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                if (anchor.scene.isNotBlank()) Text(anchor.scene, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AsyncNativeImage(
                    url = "https://kanakaiah.github.io/chapters/$bookKey/ch$chapter.jpg",
                    contentDescription = "Chapter illustration",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).aspectRatio(2f).clip(MaterialTheme.shapes.medium).testTag("chapter-recall-illustration")
                )
                Text("Marking this recalled records a successful recall in your chapter progress.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (errorMessage != null) Text(errorMessage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                Button(onClick = { onGrade(4) }, enabled = !isSaving && errorMessage == null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (isSaving) "Saving…" else "Mark recalled")
                }
                TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Not now") }
            }
        }
    }
}
