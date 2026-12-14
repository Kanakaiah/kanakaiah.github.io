package io.github.kanakaiah.remora.ui.practice

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kanakaiah.remora.data.model.DisplayLanguage
import io.github.kanakaiah.remora.theme.*

enum class PracticeSubject {
    SESSION,
    VERSES,
    ANCHORS,
    THEMES
}

private fun cleanSpeechText(raw: String): String = raw
    .replace(Regex("<b[^>]*>[\\s\\S]*?</b>", RegexOption.IGNORE_CASE), "")
    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
    .replace(Regex("<S>\\d+</S>", RegexOption.IGNORE_CASE), "")
    .replace(Regex("<[^>]+>"), "")
    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
    .trim()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PracticeScreen(
    viewModel: PracticeViewModel,
    onNavigateToBible: () -> Unit,
    onExitToToday: () -> Unit = {},
    initialSubject: PracticeSubject = PracticeSubject.VERSES,
    initialAnchorBookId: Int? = null,
    modifier: Modifier = Modifier
) {
    var activeSubject by remember(initialSubject, initialAnchorBookId) { mutableStateOf(initialSubject) }

    if (activeSubject == PracticeSubject.SESSION) {
        val sessionViewModel: DailySessionViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
        DailySessionPlayer(
            viewModel = sessionViewModel,
            onExit = { activeSubject = PracticeSubject.VERSES },
            modifier = modifier
        )
        return
    }

    if (activeSubject == PracticeSubject.ANCHORS) {
        val anchorViewModel: AnchorDrillViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
        LaunchedEffect(initialAnchorBookId) {
            if (initialAnchorBookId != null) {
                anchorViewModel.loadData(initialAnchorBookId)
            }
        }
        AnchorDrill(
            viewModel = anchorViewModel,
            onExit = { activeSubject = PracticeSubject.VERSES },
            modifier = modifier
        )
        return
    }

    if (activeSubject == PracticeSubject.THEMES) {
        val themeViewModel: ThemeDrillViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
        ThemeDrill(
            viewModel = themeViewModel,
            onExit = {
                activeSubject = PracticeSubject.VERSES
                onExitToToday()
            },
            modifier = modifier
        )
        return
    }

    val state by viewModel.uiState.collectAsState()
    var chooseActivity by rememberSaveable { mutableStateOf(true) }
    BackHandler { if (!state.isGrading && !state.isReordering) onExitToToday() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(RemoraBackground)
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = RemoraAccent)
                }
            }
            state.isFinished || state.verses.isEmpty() -> {
                FinishedState(
                    isEmpty = state.verses.isEmpty(),
                    onRestart = { viewModel.restart() },
                    onBrowseBible = onNavigateToBible,
                    onPracticeAnchors = { activeSubject = PracticeSubject.ANCHORS },
                    onPracticeThemes = { activeSubject = PracticeSubject.THEMES },
                    savedMessage = state.lastReviewMessage,
                    onExit = onExitToToday
                )
            }
            else -> {
                val verse = state.currentVerse
                if (verse != null) {
                    if (chooseActivity && !state.isImmersed) {
                        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().align(Alignment.TopCenter).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            PracticeHeader("Practice", state.currentCollectionTitle, state.currentIndex, state.verses.size, onExitToToday)
                            Text("Choose your practice", style = MaterialTheme.typography.headlineSmall)
                            Text("Recall from memory, learn with help, or listen at your pace.", style = MaterialTheme.typography.bodyLarge)
                            Button(onClick = { chooseActivity = false; viewModel.setPracticeMode(PracticeMode.READ) }, modifier = Modifier.fillMaxWidth()) { Text("Recall") }
                            FilledTonalButton(onClick = { chooseActivity = false; viewModel.setPracticeMode(PracticeMode.BUILD) }, modifier = Modifier.fillMaxWidth()) { Text("Learn") }
                            OutlinedButton(onClick = { chooseActivity = false; viewModel.setPracticeMode(PracticeMode.LISTEN) }, modifier = Modifier.fillMaxWidth()) { Text("Listen") }
                            Text("Your place is saved. Changing the order starts at passage 1.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { viewModel.selectPracticeSet(true) }, enabled = state.dueCount > 0 && !state.isReordering) { Text("Due for review · ${state.dueCount}") }
                                TextButton(onClick = { viewModel.selectPracticeSet(false) }, enabled = !state.isReordering) { Text("Whole collection · ${state.collectionSize}") }
                            }
                            PracticeOrderMenu(state.verseOrder, viewModel::setVerseOrder, enabled = !state.isReordering && state.verses.size > 1)
                        }
                        return@BoxWithConstraints
                    }
                    LaunchedEffect(verse.id, state.activeMode, state.displayLanguage) {
                        if (state.activeMode.isLearning || state.activeMode == PracticeMode.REFERENCE) viewModel.markAssisted()
                    }
                    val isEnglish = state.displayLanguage == DisplayLanguage.ENGLISH
                    val bookName = if (isEnglish) verse.bookNameEn else verse.bookNameTe
                    val rawText = if (isEnglish) verse.textEn.orEmpty().ifBlank { verse.textTe.orEmpty() }
                        else verse.textTe.orEmpty().ifBlank { verse.textEn.orEmpty() }
                    val activeText = cleanSpeechText(rawText)

                    val verseRef = "$bookName ${verse.chapter}:${verse.verse}" +
                        (verse.endVerse?.takeIf { it > verse.verse }?.let { "–$it" } ?: "")

                    if (state.isImmersed) {
                        key(state.orderChangeCount) {
                        ImmersedReader(
                            verse = verse,
                            index = state.currentIndex,
                            total = state.verses.size,
                            onPrev = { viewModel.prevVerse() },
                            onNext = { viewModel.nextVerse() },
                            onExit = viewModel::exitImmersed,
                            isAutoPlaying = state.isTtsSpeaking,
                            onToggleAutoPlay = { viewModel.toggleTts() },
                            onStopPlayback = viewModel::stopTts,
                            onExposure = { seen, total -> viewModel.recordImmersiveExposure(verse.id, state.displayLanguage, seen, total) },
                            isEnglish = isEnglish,
                            bionicReading = state.bionicReading,
                            recallMasking = state.recallMasking,
                            serifTypography = state.serifTypography,
                            readingSettings = state.readingSettings,
                            verseOrder = state.verseOrder,
                            onChangeVerseOrder = viewModel::setVerseOrder,
                            actionsEnabled = !state.isReordering,
                            orderError = state.orderError
                        )
                        }
                        return@BoxWithConstraints
                    }

                    Column(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxSize()
                            .align(Alignment.TopCenter)
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        PracticeHeader("Verse practice", "${state.currentCollectionTitle} · Passages", state.currentIndex, state.verses.size, { chooseActivity = true; viewModel.stopTts() }, exitLabel = "Practice choices", exitEnabled = !state.isGrading && !state.isReordering)
                        state.lastReviewMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                        if (state.activeMode != PracticeMode.REFERENCE) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(verseRef, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif))
                            Text(state.readingSettings.bibleVersion, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PracticeModePicker(state.activeMode, viewModel::setPracticeMode, enabled = !state.isGrading && !state.isReordering && !state.isRevealed && state.gradingError == null)
                            PracticeOrderMenu(state.verseOrder, viewModel::setVerseOrder,
                                enabled = state.verses.size > 1 && !state.isGrading && !state.isReordering && state.gradingError == null)
                        }
                        state.orderError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        // Drill / Working Area
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            key(if (state.activeMode == PracticeMode.LISTEN) "listening" else verse.id, state.activeMode, state.displayLanguage, state.orderChangeCount) {
                            if (state.isRevealed && state.activeMode != PracticeMode.LISTEN) {
                                ReviewAnswer(activeText, state.modeCommitted, state.modeAccuracy, showWordDiff = state.activeMode in listOf(PracticeMode.TYPING, PracticeMode.SPEECH))
                            } else when (state.activeMode) {
                                PracticeMode.SCRAMBLE -> {
                                    ScrambleMode(
                                        text = activeText,
                                        onComplete = { acc ->
                                            viewModel.recordScrambleAttempt(acc)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                PracticeMode.LISTEN -> {
                                    ListenMode(
                                        verseText = activeText,
                                        isEnglish = isEnglish,
                                        speed = state.audioSpeed,
                                        repeatCount = state.audioRepeatCount,
                                        hideText = state.hideTextInAudio,
                                        autoAdvance = state.autoAdvanceAudio,
                                        onSpeedChange = { viewModel.setAudioSpeed(it) },
                                        onRepeatChange = { viewModel.setAudioRepeatCount(it) },
                                        onHideTextToggle = { viewModel.setHideTextInAudio(it) },
                                        onAutoAdvanceToggle = { viewModel.setAutoAdvanceAudio(it) },
                                        onPrev = { viewModel.prevVerse() },
                                        onNext = { viewModel.nextVerse() },
                                        onComplete = { viewModel.completeLearning() },
                                        ttsManager = viewModel.getTtsManager(),
                                        scrollInternally = false,
                                        modifier = Modifier.fillMaxWidth(),
                                        itemKey = verse.id,
                                        canGoPrevious = state.currentIndex > 0,
                                        canGoNext = state.currentIndex < state.verses.lastIndex,
                                        backgroundQueue = BackgroundListenQueue(
                                            texts = state.verses.map { item ->
                                                cleanSpeechText(if (isEnglish) item.textEn.orEmpty().ifBlank { item.textTe.orEmpty() }
                                                    else item.textTe.orEmpty().ifBlank { item.textEn.orEmpty() })
                                            },
                                            languages = state.verses.map { item ->
                                                if (isEnglish && !item.textEn.isNullOrBlank() || !isEnglish && item.textTe.isNullOrBlank()) "en" else "te"
                                            },
                                            ids = state.verses.map { it.id }.toLongArray(),
                                            index = state.currentIndex,
                                            onPositionChanged = viewModel::seekListeningVerse
                                        )
                                    )
                                }
                                PracticeMode.TYPING -> {
                                    TypingMode(
                                        text = activeText,
                                        onAttempt = { accuracy, committed ->
                                            viewModel.recordAttempt(accuracy, committed)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        scrollInternally = false
                                    )
                                }
                                PracticeMode.FIRST_LETTER -> {
                                    val exposureKey = "${verse.id}:${state.displayLanguage.name}"
                                    FirstLetterMode(
                                        text = remember(rawText) { practicePassage(rawText).practiceWords.joinToString(" ") },
                                        onComplete = { ratio ->
                                            viewModel.recordFirstLetterAttempt(ratio)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        previouslySeen = (combineExposure(firstLetterExposureFor(verse, state.displayLanguage, state.firstLetterSeenByVerse),
                                            state.immersiveSeenByVerse[immersiveExposureKey(verse, state.displayLanguage)])
                                            ?: state.firstLetterSeenByVerse[exposureKey])?.seen ?: emptyList(),
                                        onSeenChanged = { seen, total -> viewModel.recordFirstLetterSeen(exposureKey, seen, total) }
                                    )
                                }
                                PracticeMode.ERASER -> {
                                    EraserMode(
                                        text = activeText,
                                        onComplete = { ratio ->
                                            viewModel.recordEraserAttempt(ratio)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                PracticeMode.SPEECH -> {
                                    SpeechMode(
                                        text = activeText,
                                        languageCode = if (isEnglish) "en-US" else "te-IN",
                                        onAttempt = { acc, committed ->
                                            viewModel.recordSpeechAttempt(acc, committed)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                PracticeMode.BUILD -> BuildPassageMode(activeText, viewModel::revealVerse)
                                PracticeMode.REFERENCE -> ReferenceRecallMode(verse, activeText, isEnglish, { viewModel.completeLearning(it) }, !state.isGrading && !state.isReordering)
                                PracticeMode.READ, PracticeMode.IMMERSED -> {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                        Text("Recall the passage aloud or quietly. Take the time you need.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Button(onClick = viewModel::revealVerse, enabled = !state.isReordering, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Show passage") }
                                        TextButton(onClick = viewModel::showForLearning) { Text("I need to read it first") }
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = { viewModel.setPracticeMode(PracticeMode.TYPING) }) { Text("Type instead") }
                                            TextButton(onClick = { viewModel.setPracticeMode(PracticeMode.SPEECH) }) { Text("Speak instead") }
                                        }
                                    }
                                }
                            }
                            }
                        }
                        if (state.isRevealed && state.activeMode != PracticeMode.LISTEN) {
                            if (state.isAssisted) {
                                Text("Practiced with help", style = MaterialTheme.typography.titleMedium)
                                Text("A later review will check what you remember without help. This practice will not increase your recall grade.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(onClick = { viewModel.completeLearning() }, enabled = !state.isGrading && !state.isReordering, modifier = Modifier.fillMaxWidth()) { Text("Save practice and continue") }
                                TextButton(onClick = { viewModel.setPracticeMode(PracticeMode.READ) }) { Text("Try without hints") }
                            } else ReviewGrades(state.gradeCeiling, viewModel::gradeCurrent, enabled = !state.isGrading && !state.isReordering && state.gradingError == null)
                            if (state.isGrading) Text("Saving review…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        state.gradingError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishedState(
    isEmpty: Boolean,
    onRestart: () -> Unit,
    onBrowseBible: () -> Unit,
    onPracticeAnchors: () -> Unit,
    onPracticeThemes: () -> Unit,
    savedMessage: String?,
    onExit: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PracticeHeader("Practice", "A little practice, every day.", 0, 0, onExit)
        Text(if (isEmpty) "Your practice starts here" else "Practice complete", style = MaterialTheme.typography.headlineMedium)
        Text(if (isEmpty) "Add verses from Today or the Reader to begin." else "You finished this practice queue.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        savedMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
        Button(onClick = onExit, modifier = Modifier.fillMaxWidth()) { Text("Back to Today") }
        if (!isEmpty) FilledTonalButton(onClick = onRestart, modifier = Modifier.fillMaxWidth()) { Text("Practice again") }
        OutlinedButton(onClick = onBrowseBible, modifier = Modifier.fillMaxWidth()) { Text("Browse Bible") }
        TextButton(onClick = onPracticeAnchors) { Text("Practice chapter anchors") }
        TextButton(onClick = onPracticeThemes) { Text("Practice book themes") }
    }
}
