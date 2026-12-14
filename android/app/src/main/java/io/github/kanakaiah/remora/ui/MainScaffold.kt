package io.github.kanakaiah.remora.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kanakaiah.remora.theme.*
import io.github.kanakaiah.remora.ui.bible.BibleBrowserScreen
import io.github.kanakaiah.remora.ui.bible.BibleBrowserViewModel
import io.github.kanakaiah.remora.ui.bible.BookGuideScreen
import io.github.kanakaiah.remora.ui.bible.BookGuideViewModel
import io.github.kanakaiah.remora.ui.lookup.LookupScreen
import io.github.kanakaiah.remora.ui.lookup.LookupViewModel
import io.github.kanakaiah.remora.ui.practice.PracticeScreen
import io.github.kanakaiah.remora.ui.practice.PracticeSubject
import io.github.kanakaiah.remora.ui.practice.PracticeViewModel
import io.github.kanakaiah.remora.ui.reader.ChapterReaderScreen
import io.github.kanakaiah.remora.ui.reader.ReaderViewModel
import io.github.kanakaiah.remora.ui.retention.RetentionScreen
import io.github.kanakaiah.remora.ui.retention.RetentionViewModel
import io.github.kanakaiah.remora.ui.settings.SettingsScreen
import io.github.kanakaiah.remora.ui.settings.SettingsViewModel
import io.github.kanakaiah.remora.ui.today.TodayScreen
import io.github.kanakaiah.remora.ui.today.TodayViewModel

enum class RemoraTab(val title: String, val icon: ImageVector) {
    TODAY("Today", Icons.Default.Home),
    LOOKUP("Lookup", Icons.Default.Search),
    PRACTICE("Practice", Icons.Default.TrackChanges),
    BIBLE("Bible", Icons.AutoMirrored.Filled.MenuBook)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(
    todayViewModel: TodayViewModel = viewModel(),
    bibleBrowserViewModel: BibleBrowserViewModel = viewModel(),
    bookGuideViewModel: BookGuideViewModel = viewModel(),
    settingsViewModel: SettingsViewModel = viewModel(),
    retentionViewModel: RetentionViewModel = viewModel(),
    practiceViewModel: PracticeViewModel = viewModel(),
    lookupViewModel: LookupViewModel = viewModel(),
    readerViewModel: ReaderViewModel = viewModel()
) {
    var selectedTab by rememberSaveable { mutableStateOf(RemoraTab.TODAY) }
    var practiceSubject by rememberSaveable { mutableStateOf(PracticeSubject.VERSES) }
    var selectedAnchorBookId by rememberSaveable { mutableStateOf<Int?>(null) }
    var activeGuideBookId by rememberSaveable { mutableStateOf<Int?>(null) }
    var isInReaderMode by rememberSaveable { mutableStateOf(false) }
    var isInSettingsMode by rememberSaveable { mutableStateOf(false) }
    var isInRetentionMode by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }
    var isBibleChromeVisible by remember { mutableStateOf(true) }
    var lookupVerseTarget by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    val screenStateHolder = rememberSaveableStateHolder()

    LaunchedEffect(selectedTab) {
        isBibleChromeVisible = true
    }

    val todayState by todayViewModel.uiState.collectAsState()

    // Helper to open reader
    val openReader: (Int, Int) -> Unit = { bookId, chapter ->
        lookupVerseTarget = null
        readerViewModel.selectBookAndChapterById(bookId, chapter)
        isInReaderMode = true
    }

    val settingsState by settingsViewModel.uiState.collectAsState()
    val readerState by readerViewModel.uiState.collectAsState()
    LaunchedEffect(settingsState.settingsRevision) {
        readerViewModel.syncSettings()
    }
    LaunchedEffect(readerState.settingsRevision) {
        settingsViewModel.loadSettings()
    }

    val backTarget = backTarget(
        isInReaderMode, activeGuideBookId != null, isInSettingsMode,
        isInRetentionMode, selectedTab == RemoraTab.TODAY
    )
    BackHandler(enabled = backTarget != BackTarget.EXIT) {
        when (backTarget) {
            BackTarget.READER -> isInReaderMode = false
            BackTarget.GUIDE -> activeGuideBookId = null
            BackTarget.SETTINGS -> {
                isInSettingsMode = false
                todayViewModel.loadData()
                retentionViewModel.loadAnalytics()
                readerViewModel.syncSettings()
            }
            BackTarget.RETENTION -> isInRetentionMode = false
            BackTarget.TODAY -> selectedTab = RemoraTab.TODAY
            BackTarget.EXIT -> Unit
        }
    }

    val currentDensity = LocalDensity.current
    RemoraTheme(themeName = settingsState.settings.theme) {
        CompositionLocalProvider(LocalDensity provides currentDensity) {
    if (isInReaderMode) {
        // Reader manages its own typography scaling directly via FontSizeScale (XS-XL)
        CompositionLocalProvider(LocalDensity provides currentDensity) {
            ChapterReaderScreen(
                viewModel = readerViewModel,
                initialVerseTarget = lookupVerseTarget,
                onBack = { isInReaderMode = false }
            )
        }
    } else if (activeGuideBookId != null) {
        screenStateHolder.SaveableStateProvider("guide-$activeGuideBookId") {
        BookGuideScreen(
            viewModel = bookGuideViewModel,
            bookId = activeGuideBookId!!,
            onBack = { activeGuideBookId = null },
            onSelectBook = { activeGuideBookId = it },
            onOpenReader = openReader
        )
        }
    } else if (isInSettingsMode) {
        SettingsScreen(
            viewModel = settingsViewModel,
            onBack = {
                isInSettingsMode = false
                todayViewModel.loadData()
                retentionViewModel.loadAnalytics()
                readerViewModel.syncSettings()
            },
            onDataCleared = {
                todayViewModel.loadData()
                retentionViewModel.loadAnalytics()
                readerViewModel.syncSettings()
            }
        )
    } else if (isInRetentionMode) {
        RetentionScreen(
            viewModel = retentionViewModel,
            onBack = { isInRetentionMode = false }
        )
    } else {
        Scaffold(
            topBar = {
                AnimatedVisibility(
                    visible = selectedTab != RemoraTab.TODAY && selectedTab != RemoraTab.PRACTICE && selectedTab != RemoraTab.BIBLE && selectedTab != RemoraTab.LOOKUP,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = RemoraAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (selectedTab == RemoraTab.BIBLE) "Bible" else "Remora",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = RemoraTextPrimary,
                                    letterSpacing = (-0.5).sp
                                )
                            }
                        },
                        actions = {
                            // Streak Pill (Click to open Retention)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = RemoraCardBgElevated,
                                border = androidx.compose.foundation.BorderStroke(1.dp, RemoraCardBorder),
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .clickable { isInRetentionMode = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        Icons.Default.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = RemoraGold,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "${todayState.streak}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = RemoraTextPrimary
                                    )
                                }
                            }

                            // Retention / Insights button
                            IconButton(onClick = { isInRetentionMode = true }) {
                                Icon(
                                    Icons.Default.Insights,
                                    contentDescription = "Retention Analytics",
                                    tint = RemoraTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Settings button
                            IconButton(onClick = { isInSettingsMode = true }) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = "Settings",
                                    tint = RemoraTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Info / About button
                            IconButton(onClick = { showAboutDialog = true }) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = "About",
                                    tint = RemoraTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = RemoraBackground
                        )
                    )
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = selectedTab != RemoraTab.PRACTICE && (selectedTab != RemoraTab.BIBLE || isBibleChromeVisible),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Surface(
                        color = RemoraCardBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                        ) {
                            RemoraTab.entries.forEach { tab ->
                                val isSelected = selectedTab == tab
                                NavigationBarItem(
                                    selected = isSelected,
                                    onClick = {
                                        selectedTab = tab
                                        if (tab == RemoraTab.TODAY) todayViewModel.loadData()
                                        if (tab == RemoraTab.PRACTICE) {
                                            practiceSubject = PracticeSubject.VERSES
                                            practiceViewModel.loadPracticeVerses()
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            tab.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.title,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors()
                                )
                            }
                        }
                    }
                }
            },
            containerColor = RemoraBackground
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                Crossfade(targetState = selectedTab, label = "TabCrossfade") { tab ->
                    when (tab) {
                        RemoraTab.TODAY -> TodayScreen(
                            viewModel = todayViewModel,
                            readingBook = readerState.currentBook,
                            readingChapter = readerState.currentChapter,
                            hasOpenedReader = readerState.hasSavedReadingPosition,
                            onStartSession = { collectionId ->
                                practiceViewModel.startCollectionReview(collectionId, todayState.reviewOrder)
                                practiceSubject = PracticeSubject.VERSES
                                selectedTab = RemoraTab.PRACTICE
                            },
                            onNavigateToSettings = { isInSettingsMode = true },
                            onNavigateToPractice = { verseId ->
                                practiceSubject = PracticeSubject.VERSES
                                selectedTab = RemoraTab.PRACTICE
                                if (verseId != null) {
                                    practiceViewModel.focusVerse(verseId)
                                } else {
                                    practiceViewModel.loadPracticeVerses()
                                }
                            },
                            onNavigateToReader = openReader,
                            onNavigateToRetention = { isInRetentionMode = true },
                            onNavigateToGuide = { bookId -> activeGuideBookId = bookId },
                            onNavigateToThemes = {
                                practiceSubject = PracticeSubject.THEMES
                                selectedTab = RemoraTab.PRACTICE
                            },
                            onFocusBookPractice = { bookId ->
                                selectedAnchorBookId = bookId
                                practiceSubject = PracticeSubject.ANCHORS
                                selectedTab = RemoraTab.PRACTICE
                            }
                        )
                        RemoraTab.LOOKUP -> LookupScreen(
                            viewModel = lookupViewModel,
                            onSettings = { isInSettingsMode = true },
                            onNavigateToReader = { book, chapter, verse ->
                                readerViewModel.selectBookAndChapterById(book, chapter)
                                lookupVerseTarget = verse?.let { Triple(book, chapter, it) }
                                isInReaderMode = true
                            }
                        )
                        RemoraTab.PRACTICE -> PracticeScreen(
                            viewModel = practiceViewModel,
                            onNavigateToBible = { selectedTab = RemoraTab.BIBLE },
                            onExitToToday = { selectedTab = RemoraTab.TODAY },
                            initialSubject = practiceSubject,
                            initialAnchorBookId = selectedAnchorBookId
                        )
                        RemoraTab.BIBLE -> screenStateHolder.SaveableStateProvider("bible-library") {
                            BibleBrowserScreen(
                                viewModel = bibleBrowserViewModel,
                                onOpenBook = { bookId -> activeGuideBookId = bookId },
                                onCloseToToday = { selectedTab = RemoraTab.TODAY },
                                onChromeVisibilityChange = { visible -> isBibleChromeVisible = visible },
                                modifier = Modifier.consumeWindowInsets(paddingValues),
                                onReadBook = { bookId -> openReader(bookId, 1) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = RemoraAccent)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Remora Bible", color = RemoraTextPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Remora is a full native Telugu & English Bible study and memory verse platform.",
                        color = RemoraTextSecondary,
                        fontSize = 14.sp
                    )
                    Text(
                        "• Complete offline SQLite database with all 66 books, 31,104 verses.",
                        color = RemoraTextSecondary,
                        fontSize = 13.sp
                    )
                    Text(
                        "• 14,197 Greek & Hebrew Strong's Concordance entries.",
                        color = RemoraTextSecondary,
                        fontSize = 13.sp
                    )
                    Text(
                        "• SuperMemo-2 (SM-2) spaced repetition memory drill.",
                        color = RemoraTextSecondary,
                        fontSize = 13.sp
                    )
                    Text(
                        "• 100% Native Jetpack Compose architecture.",
                        color = RemoraTextSecondary,
                        fontSize = 13.sp
                    )
                }
            },
            containerColor = RemoraCardBg,
            confirmButton = {
                Button(
                    onClick = { showAboutDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = RemoraAccent)
                ) {
                    Text("Close")
                }
            }
        )
    }
        }
    }
}
