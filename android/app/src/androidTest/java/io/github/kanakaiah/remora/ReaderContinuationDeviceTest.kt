package io.github.kanakaiah.remora

import android.graphics.Bitmap
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kanakaiah.remora.data.model.*
import io.github.kanakaiah.remora.data.repository.BibleRepository
import io.github.kanakaiah.remora.theme.RemoraTheme
import io.github.kanakaiah.remora.ui.reader.*
import io.github.kanakaiah.remora.util.BackgroundListenService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Fixtures only alter reading preferences/position in the isolated package, restoring both. */
class ReaderContinuationDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var repository: BibleRepository
    private lateinit var originalSettings: AppSettings
    private var originalPosition: String? = null
    private lateinit var vm: ReaderViewModel
    private val store = ViewModelStore()

    @Before fun setup() {
        check(context.packageName.endsWith(".uitest"))
        repository = BibleRepository(context)
        runBlocking {
            originalSettings = repository.getAppSettings()
            originalPosition = repository.getSessionState(ReadingPosition.STORAGE_KEY)
            repository.saveAppSettings(originalSettings.copy(bibleVersion = "BSB", continueChapters = true))
            repository.setSessionState(ReadingPosition.STORAGE_KEY, "19:117")
        }
        compose.runOnUiThread {
            vm = ReaderViewModel(compose.activity.application, repository)
            store.put("reader", vm)
        }
        compose.waitUntil(20_000) { !vm.uiState.value.isLoading && vm.uiState.value.verses.isNotEmpty() }
        compose.setContent { RemoraTheme("white") { ChapterReaderScreen(vm) } }
    }

    @After fun cleanup() {
        compose.runOnUiThread { vm.stopTts(); store.clear() }
        runBlocking {
            repository.saveAppSettings(originalSettings)
            repository.setSessionState(ReadingPosition.STORAGE_KEY, originalPosition)
        }
    }

    private fun immerse() {
        compose.onNodeWithContentDescription("Reader actions").performClick()
        compose.onNodeWithText("Immerse Reading").performClick()
    }

    @Test fun shortChapterContinuesInImmerseAndReversesWithoutClosing() {
        immerse()
        compose.onNodeWithText("Verse 1 of 2 · BSB").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next verse").performClick()
        compose.onNodeWithContentDescription("Next verse").performClick()
        compose.waitUntil(20_000) { vm.uiState.value.currentChapter == 118 && !vm.uiState.value.isLoading }
        compose.onNodeWithText("Verse 1 of 29 · BSB").assertIsDisplayed()
        screenshot("immerse-next-chapter")
        compose.onNodeWithContentDescription("Previous verse").performClick()
        compose.waitUntil(20_000) { vm.uiState.value.currentChapter == 117 && !vm.uiState.value.isLoading }
        compose.onNodeWithText("Verse 2 of 2 · BSB").assertIsDisplayed()
    }

    @Test fun chapterImmerseRemainsAwakeWithoutInteraction() {
        immerse()
        compose.onNodeWithText("Verse 1 of 2 · BSB").assertIsDisplayed()
        assertImmerseAwakePastTimeout()
        compose.onNodeWithContentDescription("Exit immersive reader").performClick()
        compose.onNodeWithTag("continuous-reader").assertIsDisplayed()
    }

    @Test fun scrollingAcrossChapterKeepsCurrentPositionUntilReadingIt() {
        compose.waitUntil(20_000) { vm.uiState.value.chapterWindow.any { it.chapter == 118 } }
        assertEquals(117, vm.uiState.value.currentChapter)
        compose.onNodeWithTag("continuous-reader").performScrollToKey("19:118:p_0")
        compose.onNodeWithTag("continuous-reader").performTouchInput { swipeUp(startY = centerY, endY = centerY - 180f, durationMillis = 1000) }
        compose.waitUntil(10_000) { vm.uiState.value.currentChapter == 118 }
        screenshot("continuous-chapter-boundary")
    }

    @Test fun immerseSpeechAdvancesAndSurvivesManualScreenLock() {
        immerse()
        compose.onNodeWithContentDescription("Next verse").performClick()
        compose.onNodeWithContentDescription("Read aloud").performClick()
        runBlocking { withTimeout(30_000) { BackgroundListenService.state.first { it.playing && it.source == "reader:19:118" } } }
        compose.waitUntil(20_000) { vm.uiState.value.currentChapter == 118 }
        compose.onNodeWithContentDescription("Stop reading aloud").assertIsDisplayed()
        try {
            instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_SLEEP").close()
            runBlocking { withTimeout(30_000) { BackgroundListenService.state.first { it.playing && it.source == "reader:19:118" && it.itemId >= 2 } } }
            assertFalse(context.getSystemService(PowerManager::class.java).isInteractive)
        } finally {
            instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_WAKEUP").close()
            compose.runOnUiThread { vm.stopTts() }
        }
    }

    private fun screenshot(name: String) {
        val directory = File(context.getExternalFilesDir(null), "reader-continuation").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot().let { bitmap ->
            File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
