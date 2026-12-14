package io.github.kanakaiah.remora

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.theme.RemoraTheme
import io.github.kanakaiah.remora.ui.practice.ImmersedReader
import io.github.kanakaiah.remora.ui.practice.PracticeVerseOrder
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

class ImmersedReadingDesignTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before fun isolatedPreferences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".uitest"))
        context.getSharedPreferences("immerse_appearance", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun coherentPassageFocusAndAppearanceOnDevice() {
        var open by mutableStateOf(true)
        var playing by mutableStateOf(false)
        var position by mutableIntStateOf(0)
        var order by mutableStateOf<PracticeVerseOrder?>(null)
        val item = UserMemoryVerse(id = 1, bookId = 43, bookNameEn = "John", chapter = 14, verse = 27,
            textEn = "Peace I leave with you, my peace I give unto you: not as the world giveth, give I unto you. Let not your heart be troubled, neither let it be afraid.")
        compose.setContent { RemoraTheme("white") {
            if (open) ImmersedReader(item, position, 2, { position-- }, { position++ }, { open = false }, playing, { playing = !playing }, {},
                verseOrder = order, onChangeVerseOrder = { order = it })
        } }
        compose.onNodeWithText("Passage 1 of 2", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Previous verse").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Next verse").performClick()
        compose.onNodeWithText("Passage 2 of 2", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Next verse").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Previous verse").performClick()
        compose.onNodeWithContentDescription("Verse order: Current order").performClick()
        compose.onNodeWithText("Bible order · Genesis to Revelation").performClick()
        compose.onNodeWithContentDescription("Verse order: Bible order").performClick()
        compose.onNodeWithText("Random order").performClick()
        compose.onNodeWithContentDescription("Verse order: Random order").assertIsDisplayed()
        compose.onNodeWithText(item.textEn.orEmpty()).assertIsDisplayed()
        val before = compose.onNodeWithTag("immerse-text-viewport").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithContentDescription("Hide controls").performClick()
        compose.onNodeWithText("Passage 1 of 2", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Verse order: Random order").assertDoesNotExist()
        assertEquals(before, compose.onNodeWithTag("immerse-text-viewport").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithContentDescription("Reading appearance").assertDoesNotExist()
        compose.onNodeWithContentDescription("Read aloud").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show controls").performClick()
        saveScreenshot("immerse-coherent-device.png")
        compose.onNodeWithContentDescription("Reading appearance").performClick()
        compose.onNodeWithContentDescription("Text size").performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        compose.onNodeWithContentDescription("Line spacing").performSemanticsAction(SemanticsActions.SetProgress) { it(1.8f) }
        compose.onNodeWithText("Whole passage").performScrollTo().performClick()
        compose.onNodeWithText("Sans").performScrollTo().performClick()
        compose.onNodeWithText("Night").performScrollTo().performClick()
        compose.onNodeWithText("Done").performScrollTo().performClick()
        compose.onNodeWithText(item.textEn.orEmpty()).assertIsDisplayed()
        compose.onNodeWithContentDescription("Exit immersive reader").performClick()
        compose.runOnIdle { open = true }
        compose.onNodeWithText(item.textEn.orEmpty()).assertIsDisplayed()
        compose.onNodeWithContentDescription("Reading appearance").performClick()
        compose.onNodeWithText("Text size · 30").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Whole passage").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Sans").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Night").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Done").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Read aloud").performClick()
        compose.onNodeWithContentDescription("Hide controls").performClick()
        compose.onNodeWithContentDescription("Stop reading aloud").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Read aloud").assertDoesNotExist()
    }

    @Test fun longPassagesScrollAtDoubleTextSizeInThreeScripts() {
        val passages = listOf(
            "Peace I leave with you, my peace I give unto you. " to "Let not your heart be troubled.",
            "ఆదియందు దేవుడు భూమ్యాకాశములను సృజించెను. " to "దేవుడు వెలుగు కలుగునుగాక అనెను.",
            "ஆதியிலே தேவன் வானத்தையும் பூமியையும் சிருஷ்டித்தார். " to "வெளிச்சம் உண்டாகக்கடவது என்றார்."
        )
        var sample by mutableIntStateOf(0)
        var palette by mutableStateOf("white")
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                RemoraTheme(palette) {
                    ImmersedReader(UserMemoryVerse(id = sample.toLong(), bookId = 1, bookNameEn = "Genesis", chapter = 1, verse = 1,
                        textEn = passages[sample].first.repeat(5) + "\n\n" + passages[sample].second),
                        0, 2, {}, {}, {}, false, {}, {}, modifier = Modifier.width(320.dp),
                        verseOrder = PracticeVerseOrder.BIBLE, onChangeVerseOrder = {})
                }
            }
        }
        for (theme in listOf("white", "black")) for (script in passages.indices) {
            compose.runOnIdle { palette = theme; sample = script }
            compose.onNodeWithText(passages[script].second).performScrollTo().assertIsDisplayed()
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(passages[script].second).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse(layouts.single().didOverflowWidth)
            compose.onNodeWithContentDescription("Next verse").assertIsDisplayed()
            compose.onNodeWithContentDescription("Reading appearance").assertIsDisplayed()
            compose.onNodeWithContentDescription("Verse order: Bible order").assertIsDisplayed()
            compose.onNodeWithText("Passage 1 of 2", substring = true).assertIsDisplayed()
            val counterLayouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText("Passage 1 of 2", substring = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(counterLayouts) }
            val counter = counterLayouts.single()
            android.util.Log.i("ImmerseCounterCheck", "size=${counter.size}; paragraph=${counter.multiParagraph.width} x ${counter.multiParagraph.height}")
            // Check visible line edges: a paragraph's available width can exceed
            // the measured box of a short label. Allow one pixel of raster rounding.
            val clipped = counter.multiParagraph.height > counter.size.height + 1f ||
                (0 until counter.lineCount).any { line ->
                    counter.isLineEllipsized(line) || counter.getLineLeft(line) < -1f || counter.getLineRight(line) > counter.size.width + 1f
                }
            assertFalse("Counter clipped: size=${counter.size}; paragraph=${counter.multiParagraph.width} x ${counter.multiParagraph.height}", clipped)
        }
        saveScreenshot("immerse-tamil-large-device.png")
    }

    private fun saveScreenshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        File(instrumentation.targetContext.getExternalFilesDir(null), name).outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
