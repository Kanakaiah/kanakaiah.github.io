package io.github.kanakaiah.remora

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kanakaiah.remora.data.repository.BibleRepository
import io.github.kanakaiah.remora.data.model.AppSettings
import io.github.kanakaiah.remora.data.model.DisplayLanguage
import io.github.kanakaiah.remora.theme.RemoraTheme
import io.github.kanakaiah.remora.ui.practice.*
import io.github.kanakaiah.remora.util.BackgroundListenService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.*
import org.junit.Assert.*
import java.io.File

class PracticeMemoryRedesignTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var repository: BibleRepository
    private lateinit var vm: PracticeViewModel
    private lateinit var original: AppSettings
    private val ids = mutableListOf<Long>()
    private var topic: String? = null
    private val theme = mutableStateOf("white")
    private val scale = mutableFloatStateOf(1f)

    @Before fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".uitest"))
        repository = BibleRepository(context)
        runBlocking {
            original = repository.getAppSettings()
            repository.saveAppSettings(original.copy(bibleVersion = "BSB"))
            val existing = repository.getUserMemoryVerses()
            val numbers = (1..31).filter { n -> existing.none { it.bookId == 1 && it.chapter == 1 && it.verse == n } }.take(2)
            check(numbers.size == 2)
            topic = repository.createTopic("Memory redesign fixture").id
            for (number in numbers) {
                repository.addUserVerse(1, 1, number)
                val id = repository.getUserMemoryVerses().single { it.bookId == 1 && it.chapter == 1 && it.verse == number }.id
                ids += id; repository.addTopicToVerse(id, topic!!)
            }
        }
        context.getSharedPreferences("immerse_appearance", 0).edit().putBoolean("thought_focus", false).apply()
        compose.runOnUiThread {
            vm = ViewModelProvider(compose.activity, object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    @Suppress("UNCHECKED_CAST") return PracticeViewModel(compose.activity.application, repository) as T
                }
            })[PracticeViewModel::class.java]
        }
        compose.waitUntil(20000) { !vm.uiState.value.isLoading }
        compose.runOnUiThread { vm.startCollectionReview(topic, io.github.kanakaiah.remora.ui.today.ReviewOrder.CANONICAL) }
        compose.waitUntil(20000) { !vm.uiState.value.isLoading && vm.uiState.value.verses.size == 2 }
        compose.runOnUiThread { vm.setDisplayLanguage(DisplayLanguage.ENGLISH); vm.setPracticeMode(PracticeMode.READ) }
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.floatValue)) {
                RemoraTheme(theme.value) { Surface(Modifier.widthIn(max = 360.dp)) { PracticeScreen(vm, {}, {}) } }
            }
        }
        compose.onNodeWithText("Choose your practice").assertIsDisplayed()
        screenshot("memory-start")
        compose.onNodeWithText("Recall", substring = false).performClick()
    }

    @After fun cleanup() {
        runBlocking {
            ids.forEach { repository.removeUserVerse(it) }
            topic?.let { repository.deleteTopic(it) }
            repository.saveAppSettings(original)
        }
    }

    @Test fun recallAndReferenceHaveSeparateRecords() {
        compose.onNodeWithText("Show passage").performScrollTo().performClick()
        compose.onNodeWithText("Good").performScrollTo().performClick()
        compose.waitUntil(15000) { !vm.uiState.value.isGrading && vm.uiState.value.currentIndex == 1 }
        compose.onNodeWithText("Review saved", substring = true).assertExists()
        compose.runOnUiThread { vm.setPracticeMode(PracticeMode.REFERENCE) }
        val verse = vm.uiState.value.currentVerse!!
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput(verse.fullRef(true))
        compose.onNodeWithText("Check reference").performScrollTo().performClick()
        compose.onNodeWithText("Correct reference").performScrollTo().assertIsDisplayed()
        screenshot("memory-reference")
        compose.onNodeWithText("Save reference practice").performScrollTo().performClick()
        compose.waitUntil(15000) { vm.uiState.value.isFinished && !vm.uiState.value.isGrading }
        runBlocking {
            val logs = repository.getReviewLog()
            assertTrue(logs.any { it.itemKind == "verse" && it.itemId == ids.first().toString() && it.cueLevel == 0 })
            assertEquals(0, repository.getUserMemoryVerses().single { it.id == ids.last() }.attempts)
            assertTrue(logs.any { it.itemKind == "reference" && it.score == 4 })
        }
    }

    @Test fun everyLearningModeFitsAndCannotAwardRecallGrades() {
        compose.runOnIdle { scale.floatValue = 1.5f }
        for ((index, mode) in listOf(PracticeMode.BUILD, PracticeMode.FIRST_LETTER, PracticeMode.ERASER, PracticeMode.SCRAMBLE, PracticeMode.LISTEN).withIndex()) {
            compose.runOnUiThread { theme.value = listOf("white", "black", "sepia")[index % 3]; vm.setPracticeMode(mode) }
            compose.waitForIdle()
            screenshot("memory-${mode.name.lowercase()}")
            compose.runOnUiThread { vm.gradeCurrent(5) }
            compose.runOnIdle { assertEquals(0, vm.uiState.value.currentIndex) }
            if (mode != PracticeMode.LISTEN) {
                compose.runOnUiThread { vm.revealVerse() }
                compose.onNodeWithText("Save practice and continue").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText("Good", substring = false).assertDoesNotExist()
            }
        }
        runBlocking { assertTrue(repository.getReviewLog().none { it.itemKind == "verse" && it.itemId in ids.map(Long::toString) }) }
    }

    @Test fun typingHasNoCueAndShowsAlignedFeedback() {
        compose.runOnUiThread { vm.setPracticeMode(PracticeMode.TYPING) }
        compose.onNodeWithText("First-letter cue").assertDoesNotExist()
        val words = vm.uiState.value.currentVerse!!.textEn!!.trim().split(Regex("\\s+"))
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput(words.filterIndexed { index, _ -> index != 2 }.joinToString(" "))
        compose.onNodeWithText("Check answer").performScrollTo().performClick()
        compose.onNodeWithText("Missing:", substring = true).performScrollTo().assertIsDisplayed()
        screenshot("memory-feedback")
        compose.onNodeWithText("Again").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Good").assertIsNotEnabled()
    }

    @Test fun immersePreservesPassageCountAndSupportsThoughtFocus() {
        compose.runOnUiThread { vm.setPracticeMode(PracticeMode.IMMERSED) }
        compose.onNodeWithText("Passage 1 of 2", substring = true).assertIsDisplayed()
        screenshot("memory-immerse")
        compose.onNodeWithContentDescription("Reading appearance").performClick()
        compose.onNodeWithText("Thought focus").performScrollTo().performClick()
        compose.onNodeWithText("Done", substring = false).performClick()
        compose.onNodeWithText("Thought 1 of", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Hide to recall").performScrollTo().performClick()
        compose.onNodeWithText("Recall this thought.").assertIsDisplayed()
        compose.onNodeWithText("Show thought").performClick()
        compose.onNodeWithContentDescription("Next verse").performClick()
        compose.onNodeWithText("Passage 2 of 2", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Verse order: Bible order").performClick()
        compose.onNodeWithText("Random order", substring = false).performClick()
        compose.waitUntil(15000) { !vm.uiState.value.isReordering && vm.uiState.value.currentIndex == 0 }
        compose.onNodeWithText("Passage 1 of 2", substring = true).assertIsDisplayed()
    }

    @Test fun memoryImmerseRemainsAwakeWithoutInteraction() {
        compose.runOnUiThread { vm.setPracticeMode(PracticeMode.IMMERSED) }
        compose.onNodeWithText("Passage 1 of 2", substring = true).assertIsDisplayed()
        assertImmerseAwakePastTimeout()
        compose.onNodeWithContentDescription("Exit immersive reader").performClick()
        compose.onNodeWithText("Passage 1 of 2", substring = true).assertDoesNotExist()
    }

    @Test fun realSpeechPausesForRecallWithoutGradingOrAdvancing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.runOnUiThread { vm.setPracticeMode(PracticeMode.LISTEN) }
        compose.onNodeWithText("Pause for recall").performScrollTo().performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Play verse").fetchSemanticsNodes().any { !it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled) } }
        compose.onNodeWithContentDescription("Play verse").performScrollTo().performClick()
        try {
            runBlocking { withTimeout(15000) { BackgroundListenService.state.first { it.playing && it.source == "practice" } } }
            compose.waitUntil(30000) { compose.onAllNodesWithText("Paused for recall").fetchSemanticsNodes().isNotEmpty() }
            compose.runOnIdle { assertEquals(0, vm.uiState.value.currentIndex) }
            compose.onNodeWithText("Now say it back. Recall the passage before checking.").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Check passage").performScrollTo().performClick()
            compose.onNodeWithText("Save listening practice and continue").performScrollTo().performClick()
            compose.waitUntil(15000) { vm.uiState.value.currentIndex == 1 && !vm.uiState.value.isGrading }
            runBlocking { assertEquals(0, repository.getUserMemoryVerses().single { it.id == ids.first() }.attempts) }
        } finally { compose.runOnUiThread { BackgroundListenService.stop(context) } }
    }

    @Test fun continuousListeningReturnsToItsCurrentPassage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.runOnUiThread { vm.setPracticeMode(PracticeMode.LISTEN); vm.setAudioRepeatCount(1); vm.setAutoAdvanceAudio(true) }
        compose.onNodeWithText("Continuous listening").performScrollTo().performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("Play verse").fetchSemanticsNodes().any { !it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled) } }
        compose.onNodeWithContentDescription("Play verse").performScrollTo().performClick()
        try {
            runBlocking { withTimeout(15000) { BackgroundListenService.state.first { it.playing && it.source == "practice" && it.index == 0 } } }
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            runBlocking { withTimeout(30000) { BackgroundListenService.state.first { it.playing && it.index == 1 } } }
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitUntil(15000) { vm.uiState.value.currentIndex == 1 }
            compose.onNodeWithText("2 of 2").performScrollTo().assertIsDisplayed()
        } finally { compose.runOnUiThread { BackgroundListenService.stop(context) } }
    }

    private fun screenshot(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "memory-redesign").apply { mkdirs() }
        compose.waitForIdle()
        File(directory, "$name.png").outputStream().use {
            // Capture the composited display; Compose-root ordering is not stable for dialogs.
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
