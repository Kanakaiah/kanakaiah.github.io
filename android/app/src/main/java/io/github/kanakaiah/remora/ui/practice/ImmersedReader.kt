package io.github.kanakaiah.remora.ui.practice

import android.text.Html
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.kanakaiah.remora.data.model.AppSettings
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.theme.RemoraBackground
import io.github.kanakaiah.remora.theme.RemoraTextPrimary
import io.github.kanakaiah.remora.theme.LocalRemoraColors
import io.github.kanakaiah.remora.theme.RemoraColors
import io.github.kanakaiah.remora.theme.remoraColorScheme
import io.github.kanakaiah.remora.ui.reader.ReaderFontFamily
import io.github.kanakaiah.remora.ui.reader.rememberImmerseAwake
import io.github.kanakaiah.remora.ui.reader.KeepImmerseAwakeSetting
import io.github.kanakaiah.remora.util.BionicUtils

internal fun immersiveText(source: String): String {
    val withoutNotes = source
        .replace(Regex("<S>\\d+</S>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("<sup\\b[^>]*>.*?</sup>", RegexOption.IGNORE_CASE), "")
    val formatted = if ('<' !in withoutNotes) withoutNotes.replace("\n", "<br/>") else withoutNotes
    return Html.fromHtml(formatted, Html.FROM_HTML_MODE_LEGACY).toString()
        .replace('\u00a0', ' ').trim()
}

internal data class PracticePassage(
    val text: String,
    val practiceWords: List<String>,
    val displayedWordIndices: List<Set<Int>>
)

// Leading bold spans and those following a line break are section headings.
// Inline bold words remain part of the verse and its recall score.
internal fun practicePassage(source: String): PracticePassage {
    val start = '\uE000'
    val end = '\uE001'
    val heading = Regex("<b\\b[^>]*>[\\s\\S]*?</b\\s*>", RegexOption.IGNORE_CASE)
    val marked = heading.replace(source) { match ->
        val prefix = source.substring(0, match.range.first).trimEnd()
        if (prefix.isBlank() || Regex("<br\\s*/?>$", RegexOption.IGNORE_CASE).containsMatchIn(prefix))
            "$start${match.value}$end" else match.value
    }
    val decoded = immersiveText(marked)
    val display = StringBuilder()
    val recall = StringBuilder()
    var headingDepth = 0
    for (character in decoded) {
        when (character) {
            start -> headingDepth++
            end -> headingDepth = (headingDepth - 1).coerceAtLeast(0)
            else -> {
                display.append(character)
                recall.append(if (headingDepth > 0 && !character.isWhitespace()) ' ' else character)
            }
        }
    }
    val words = Regex("\\S+").findAll(recall).toList()
    val visible = Regex("\\S+").findAll(display).toList()
    return PracticePassage(display.toString(), words.map { it.value }, visible.map { token ->
        words.withIndex().filter { (_, word) -> word.range.first <= token.range.last && token.range.first <= word.range.last }
            .map { it.index }.toSet()
    })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImmersedReader(
    verse: UserMemoryVerse,
    index: Int,
    total: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onExit: () -> Unit,
    isAutoPlaying: Boolean,
    onToggleAutoPlay: () -> Unit,
    onStopPlayback: () -> Unit,
    onExposure: (Set<Int>, Int) -> Unit = { _, _ -> },
    isEnglish: Boolean = true,
    bionicReading: Boolean = false,
    recallMasking: Boolean = false,
    serifTypography: Boolean = true,
    modifier: Modifier = Modifier,
    readingSettings: AppSettings = AppSettings(),
    verseOrder: PracticeVerseOrder? = null,
    onChangeVerseOrder: ((PracticeVerseOrder) -> Unit)? = null,
    actionsEnabled: Boolean = true,
    orderError: String? = null,
    previousAvailable: Boolean = index > 0,
    nextAvailable: Boolean = index < total - 1,
    boundaryLabel: String? = null,
    isLoadingChapter: Boolean = false,
    chapterError: String? = null,
    onRetryChapter: (() -> Unit)? = null,
    backgroundPlayback: Boolean = false,
    continueChapters: Boolean? = null,
    onContinueChaptersChange: ((Boolean) -> Unit)? = null
) {
    val playing by rememberUpdatedState(isAutoPlaying)
    val stopPlayback by rememberUpdatedState(onStopPlayback)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, backgroundPlayback) {
        val observer = LifecycleEventObserver { _, event ->
            if (!backgroundPlayback && event == Lifecycle.Event.ON_STOP && playing) stopPlayback()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (!backgroundPlayback) stopPlayback()
        }
    }
    BackHandler(onBack = onExit)
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var appearanceVisible by remember { mutableStateOf(false) }
    val preferences = LocalContext.current.getSharedPreferences("immerse_appearance", Context.MODE_PRIVATE)
    val (keepAwake, setKeepAwake) = rememberImmerseAwake()
    var readingSize by remember { mutableFloatStateOf(preferences.getFloat("size", 26f).coerceIn(22f, 40f)) }
    var spacing by remember { mutableFloatStateOf(preferences.getFloat("spacing", 1.6f).coerceIn(1.5f, 2f)) }
    var sentenceLayout by remember { mutableStateOf(preferences.getBoolean("thought_focus", false)) }
    var fontKey by remember { mutableStateOf(preferences.getString("font", "merriweather") ?: "merriweather") }
    var palette by remember { mutableStateOf(preferences.getString("palette", "app") ?: "app") }
    val source = if (isEnglish) verse.textEn.orEmpty().ifBlank { verse.textTe.orEmpty() }
        else verse.textTe.orEmpty().ifBlank { verse.textEn.orEmpty() }
    val passage = remember(source) { practicePassage(source) }
    val text = passage.text
    val sentences = remember(text) { studyThoughts(text) }
    var thoughtIndex by rememberSaveable(verse.id, text) { mutableIntStateOf(0) }
    var thoughtHidden by rememberSaveable(verse.id, text) { mutableStateOf(false) }
    var showContext by rememberSaveable(verse.id, text) { mutableStateOf(false) }
    var revealed by remember(verse.id, text) { mutableStateOf(emptySet<Int>()) }
    val size = readingSize
    val lineHeight = size * spacing
    val family = ReaderFontFamily.fromKey(fontKey).fontFamily
    val readingBlocks = remember(text) { text.split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() } }
    var masking by rememberSaveable(verse.id, text) { mutableStateOf(recallMasking || readingSettings.recallMasking) }
    LaunchedEffect(recallMasking, readingSettings.recallMasking) { masking = recallMasking || readingSettings.recallMasking }
    var readingWidth by remember { mutableIntStateOf(preferences.getInt("reading_width", 620).coerceIn(420, 840)) }
    val bionic = false
    val ranges = remember(sentences) {
        var start = 0
        sentences.map { sentence ->
            val count = sentence.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            val range = (start until start + count).flatMap { passage.displayedWordIndices.getOrElse(it) { emptySet() } }.toSet()
            start += count
            range
        }
    }
    val totalWords = passage.practiceWords.size
    val latestExposure by rememberUpdatedState(onExposure)
    LaunchedEffect(verse.id, text, masking, isAutoPlaying) {
        if ((!masking || isAutoPlaying) && totalWords > 0) latestExposure((0 until totalWords).toSet(), totalWords)
    }

    Dialog(onDismissRequest = onExit, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val content: @Composable () -> Unit = {
        val view = LocalView.current
        val dark = LocalRemoraColors.current.isDark
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        fun hiddenControl(visible: Boolean): Modifier = if (visible) Modifier else Modifier.alpha(0f).clearAndSetSemantics { }
        Surface(modifier.fillMaxSize().then(if (keepAwake) Modifier.keepScreenOn() else Modifier), color = RemoraBackground, contentColor = RemoraTextPrimary) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onExit, enabled = controlsVisible, modifier = hiddenControl(controlsVisible).size(48.dp)) { Icon(Icons.Default.Close, "Exit immersive reader") }
                    Column(Modifier.weight(1f).padding(vertical = 4.dp).semantics {
                        if (!isAutoPlaying) liveRegion = LiveRegionMode.Polite
                    }) {
                        Text(verse.fullRef(isEnglish), style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${if (onChangeVerseOrder != null) "Passage" else "Verse"} ${index + 1} of $total · ${readingSettings.bibleVersion}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { appearanceVisible = true }, enabled = controlsVisible, modifier = hiddenControl(controlsVisible).size(48.dp)) {
                        Icon(Icons.Default.TextFields, "Reading appearance")
                    }
                    IconButton(onClick = { controlsVisible = !controlsVisible }, modifier = Modifier.size(48.dp)) {
                        Icon(if (controlsVisible) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
                            if (controlsVisible) "Hide controls" else "Show controls")
                    }
                }
            orderError?.let { Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) }
            key(verse.id, text) {
                Column(Modifier.weight(1f).fillMaxWidth().testTag("immerse-text-viewport").verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = readingWidth.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (sentenceLayout) {
                            Text("Thought ${thoughtIndex + 1} of ${sentences.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (thoughtHidden) Text("Recall this thought.", style = MaterialTheme.typography.titleLarge)
                            else Text(sentences[thoughtIndex].trim(), fontSize = size.sp, lineHeight = lineHeight.sp, fontFamily = family, color = RemoraTextPrimary)
                            if (!thoughtHidden && !showContext && sentences.size > 1) {
                                Text(sentences.getOrNull(thoughtIndex + 1)?.trim() ?: sentences.getOrNull(thoughtIndex - 1).orEmpty().trim(),
                                    fontSize = (size * .85f).sp, lineHeight = (lineHeight * .85f).sp, fontFamily = family, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { thoughtIndex--; thoughtHidden = false; showContext = false }, enabled = thoughtIndex > 0) { Text("Previous thought") }
                                FilledTonalButton(onClick = { thoughtHidden = !thoughtHidden; showContext = false }) { Text(if (thoughtHidden) "Show thought" else "Hide to recall") }
                                TextButton(onClick = { thoughtIndex++; thoughtHidden = false; showContext = false }, enabled = thoughtIndex < sentences.lastIndex) { Text("Next thought") }
                            }
                            if (!thoughtHidden) TextButton(onClick = { showContext = !showContext }) { Text(if (showContext) "Close whole passage" else "Read in context") }
                            if (showContext && !thoughtHidden) Text(text, fontSize = size.sp, lineHeight = lineHeight.sp, fontFamily = family)
                        } else if (!masking) {
                            readingBlocks.forEach { block ->
                                Text(BionicUtils.formatBionic(block.trim(), bionic), fontSize = size.sp, lineHeight = lineHeight.sp,
                                    letterSpacing = 0.sp, fontFamily = family, color = RemoraTextPrimary)
                            }
                        } else {
                            sentences.forEachIndexed { i, sentence ->
                                if (i in revealed) {
                                    Text(BionicUtils.formatBionic(sentence, bionic), fontSize = size.sp, lineHeight = lineHeight.sp,
                                        fontFamily = family, color = RemoraTextPrimary)
                                } else {
                                    OutlinedButton(onClick = {
                                        latestExposure(ranges[i], totalWords)
                                        revealed = revealed + i
                                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                        Text("Reveal sentence ${i + 1}", textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                }
            }
                if (isLoadingChapter || chapterError != null || boundaryLabel != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isLoadingChapter) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(if (isLoadingChapter) "Loading chapter…" else chapterError ?: boundaryLabel.orEmpty(),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f))
                        if (chapterError != null && onRetryChapter != null) TextButton(onClick = onRetryChapter) { Text("Retry") }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrev, enabled = actionsEnabled && controlsVisible && previousAvailable && !isLoadingChapter,
                        modifier = hiddenControl(controlsVisible && (total > 1 || previousAvailable || nextAvailable)).size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Previous verse")
                    }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    FilledTonalButton(onClick = onToggleAutoPlay, enabled = isAutoPlaying || (actionsEnabled && !isLoadingChapter && controlsVisible),
                        modifier = hiddenControl(controlsVisible || isAutoPlaying).semantics {
                            contentDescription = if (isAutoPlaying) "Stop reading aloud" else "Read aloud"
                        }) {
                        Icon(if (isAutoPlaying) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(20.dp))
                        if (onChangeVerseOrder == null) {
                            Spacer(Modifier.width(8.dp))
                            Text(if (isAutoPlaying) "Stop" else if (backgroundPlayback) "Listen from here" else "Listen")
                        }
                    }
                    if (onChangeVerseOrder != null) Box(hiddenControl(controlsVisible)) {
                        PracticeOrderMenu(verseOrder, onChangeVerseOrder,
                            enabled = actionsEnabled && controlsVisible && total > 1, compact = true)
                    }
                    }
                    IconButton(onClick = onNext, enabled = actionsEnabled && controlsVisible && nextAvailable && !isLoadingChapter,
                        modifier = hiddenControl(controlsVisible && (total > 1 || previousAvailable || nextAvailable)).size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Next verse")
                    }
                }
        }
        }
        if (appearanceVisible) ModalBottomSheet(onDismissRequest = { appearanceVisible = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Reading appearance", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { appearanceVisible = false }) { Text("Done") }
                }
                KeepImmerseAwakeSetting(keepAwake, setKeepAwake)
                if (continueChapters != null && onContinueChaptersChange != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Continue chapters", modifier = Modifier.weight(1f))
                        Switch(continueChapters, onContinueChaptersChange,
                            modifier = Modifier.semantics { contentDescription = "Continue chapters" })
                    }
                }
                Text("Text size · ${readingSize.toInt()}")
                Slider(value = readingSize, onValueChange = { readingSize = it }, valueRange = 22f..40f, steps = 8,
                    onValueChangeFinished = { preferences.edit().putFloat("size", readingSize).apply() }, modifier = Modifier.semantics { contentDescription = "Text size" })
                Text("Line spacing")
                Slider(value = spacing, onValueChange = { spacing = it }, valueRange = 1.5f..2f, steps = 4,
                    onValueChangeFinished = { preferences.edit().putFloat("spacing", spacing).apply() }, modifier = Modifier.semantics { contentDescription = "Line spacing" })
                Text("Layout")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "Whole passage", true to "Thought focus").forEach { (value, label) ->
                        FilterChip(selected = sentenceLayout == value, onClick = { sentenceLayout = value; thoughtHidden = false; masking = false; preferences.edit().putBoolean("thought_focus", value).apply() }, label = { Text(label) })
                    }
                }
                Text("Complete sentences are kept together when reviewed thought boundaries are unavailable.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!sentenceLayout) TextButton(onClick = { masking = !masking; revealed = emptySet(); appearanceVisible = false }) { Text(if (masking) "Show whole passage" else "Hide to recall") }
                Text("Reading width")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(420 to "Narrow", 620 to "Comfort", 840 to "Wide").forEach { (value, label) ->
                        FilterChip(selected = readingWidth == value, onClick = { readingWidth = value; preferences.edit().putInt("reading_width", value).apply() }, label = { Text(label) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Typeface", style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth())
                    listOf("merriweather" to "Serif", "inter" to "Sans", "system" to "System").forEach { (value, label) ->
                        FilterChip(selected = fontKey == value, onClick = { fontKey = value; preferences.edit().putString("font", value).apply() }, label = { Text(label) })
                    }
                }
                Text("Theme")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("app" to "App theme", "white" to "Paper", "black" to "Night").forEach { (value, label) ->
                        FilterChip(selected = palette == value, onClick = { palette = value; preferences.edit().putString("palette", value).apply() }, label = { Text(label) })
                    }
                }
            }
        }
        }
        val colors = if (palette == "app") LocalRemoraColors.current else RemoraColors.forTheme(palette)
        val scheme = if (palette == "app") MaterialTheme.colorScheme else remoraColorScheme(palette)
        CompositionLocalProvider(LocalRemoraColors provides colors) {
            MaterialTheme(colorScheme = scheme, content = content)
        }
    }
}
