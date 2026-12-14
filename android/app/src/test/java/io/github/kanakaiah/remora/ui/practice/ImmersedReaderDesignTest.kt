package io.github.kanakaiah.remora.ui.practice

import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.model.AppSettings
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.theme.RemoraTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class ImmersedReaderDesignTest {
    @get:Rule(order = 0) val registerActivity = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("immerse_appearance", Context.MODE_PRIVATE).edit().clear().commit()
            shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
            base.evaluate()
        }
    } }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun maskedTextIsNotExposedAndControlsCanBeRestored() {
        val item = UserMemoryVerse(id = 1, bookId = 1, bookNameEn = "Genesis", chapter = 1, verse = 1,
            textEn = "In the <b>beginning</b> God created. Then came light.")
        var open by mutableStateOf(true)
        val palette = mutableStateOf("white")
        var stopped = 0
        var exposed: Set<Int> = emptySet()
        var total = 0
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                RemoraTheme(palette.value) {
                    if (open) ImmersedReader(item, 0, 1, {}, {}, { open = false }, false, {}, { stopped++ },
                        onExposure = { indices, wordCount -> exposed = indices; total = wordCount },
                        readingSettings = AppSettings(recallMasking = true))
                }
            }
        }
        for (theme in listOf("white", "black", "dark", "sepia")) {
            compose.runOnIdle { palette.value = theme }
            compose.onNodeWithText("In the beginning God created.").assertDoesNotExist()
            compose.onNodeWithText("Reveal sentence 1").assertIsDisplayed()
        }
        compose.runOnIdle { assertTrue(exposed.isEmpty()) }
        compose.onNodeWithText("Reveal sentence 1").performClick()
        compose.runOnIdle { assertEquals(5, exposed.size); assertEquals(8, total) }
        compose.onNodeWithText("In the beginning God created.").assertIsDisplayed()
        val beforeFocus = compose.onNodeWithTag("immerse-text-viewport").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithContentDescription("Hide controls").performClick()
        assertEquals(beforeFocus, compose.onNodeWithTag("immerse-text-viewport").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("Exit immersive reader").assertDoesNotExist()
        compose.onNodeWithContentDescription("Read aloud").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show controls").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Exit immersive reader").performClick()
        compose.runOnIdle { assertTrue(stopped > 0) }
    }

    @Test fun markupKeepsBoldVerseWordsAndBreaks() {
        val result = immersiveText("In the <b>beginning</b><br/>God &amp; light<S>123</S>")
        assertTrue(result.contains("beginning"))
        assertTrue(result.contains("\n"))
        assertTrue(result.contains("God & light"))
        assertFalse(result.contains("123"))
    }

    @Test fun readingBoundariesPreservePunctuationAndSplitClauses() {
        val samples = listOf(
            "Jesus wept.",
            "And he said, \"Let there be light.\" And there was light.",
            "He spoke; they listened, and followed: all of them.",
            "Mr. Smith read St. John 3:16. Then he paused.",
            "A fragment without a full stop",
            "First sentence.\n\nSecond sentence! Third?",
            "ఆదియందు దేవుడు భూమ్యాకాశములను సృజించెను. దేవుడు వెలుగు కలుగునుగాక అనెను.",
            "ஆதியிலே தேவன் வானத்தையும் பூமியையும் சிருஷ்டித்தார். வெளிச்சம் உண்டாகக்கடவது என்றார்.",
            ""
        )
        samples.forEach { assertEquals(it, readingSentences(it).joinToString("")) }
        assertEquals(listOf("He spoke;", "they listened,", "and followed: all of them."), readingSentences(samples[2]).map { it.trim() })
        assertEquals(listOf("Mr. Smith read St. John 3:16.", "Then he paused."), readingSentences(samples[3]).map { it.trim() })
        assertEquals(listOf("First sentence.", "Second sentence!", "Third?"), readingSentences(samples[5]).map { it.trim() })
        assertEquals(2, readingSentences(samples[6]).size)
        assertEquals(2, readingSentences(samples[7]).size)
    }

    @Test fun phraseBreaksKeepNumbersQuotesAndSourceWhitespace() {
        val samples = mapOf(
            "One,two;three." to listOf("One,", "two;", "three."),
            "There were 1,000 people, and 2,500 more; all heard." to listOf("There were 1,000 people,", "and 2,500 more;", "all heard."),
            "He said \"Come,\" then waited;\n\nall followed." to listOf("He said \"Come,\"", "then waited;", "all followed."),
            "First,; second;  " to listOf("First,;", "second;"),
            "దేవుడు పలికెను, వెలుగు కలిగెను; అది మంచిది." to listOf("దేవుడు పలికెను,", "వెలుగు కలిగెను;", "అది మంచిది."),
            "தேவன் சொன்னார், வெளிச்சம் உண்டாயிற்று; அது நல்லது." to listOf("தேவன் சொன்னார்,", "வெளிச்சம் உண்டாயிற்று;", "அது நல்லது.")
        )
        samples.forEach { (source, expected) ->
            val blocks = readingSentences(source)
            assertEquals(source, blocks.joinToString(""))
            assertEquals(expected, blocks.map { it.trim() })
        }
    }

    @Test fun unmaskedSentenceBlocksAndPlayingStopSurviveFocus() {
        val item = UserMemoryVerse(id = 1, bookId = 1, bookNameEn = "Genesis", chapter = 1, verse = 1,
            textEn = "First sentence. Second sentence.")
        var playing by mutableStateOf(false)
        compose.setContent { RemoraTheme("white") {
            ImmersedReader(item, 0, 2, {}, {}, {}, playing, { playing = !playing }, {})
        } }
        compose.onNodeWithText("First sentence. Second sentence.").assertExists()
        compose.onNodeWithContentDescription("Read aloud").performClick()
        compose.onNodeWithContentDescription("Hide controls").performClick()
        compose.onNodeWithContentDescription("Next verse").assertDoesNotExist()
        compose.onNodeWithContentDescription("Stop reading aloud").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Read aloud").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show controls").performClick()
        compose.onNodeWithContentDescription("Reading appearance").assertIsDisplayed()
    }

    @Test fun wordMappingExcludesHeadingsAndKeepsRepeatedAndInlineWords() {
        val passage = practicePassage("<b>Creation story</b><br/>one one <b>bright</b> light.")
        assertEquals(listOf("one", "one", "bright", "light."), passage.practiceWords)
        assertEquals(listOf(emptySet<Int>(), emptySet(), setOf(0), setOf(1), setOf(2), setOf(3)), passage.displayedWordIndices)
        val adjacent = practicePassage("before<b>bold</b>after")
        assertEquals(listOf("beforeboldafter"), adjacent.practiceWords)
    }

    @Test fun unmaskedAndSpokenContentRegistersExposure() {
        val item = UserMemoryVerse(id = 1, bookId = 1, bookNameEn = "Genesis", chapter = 1, verse = 1, textEn = "One two three four.")
        var masked by mutableStateOf(true)
        var playing by mutableStateOf(false)
        var seen = emptySet<Int>()
        compose.setContent { RemoraTheme("white") {
            ImmersedReader(item, 0, 1, {}, {}, {}, playing, { playing = !playing }, {},
                onExposure = { indices, _ -> seen = indices }, readingSettings = AppSettings(recallMasking = masked))
        } }
        compose.runOnIdle { assertTrue(seen.isEmpty()); playing = true }
        compose.runOnIdle { assertEquals(setOf(0, 1, 2, 3), seen); seen = emptySet(); playing = false; masked = false }
        compose.runOnIdle { assertEquals(setOf(0, 1, 2, 3), seen) }
    }
}
