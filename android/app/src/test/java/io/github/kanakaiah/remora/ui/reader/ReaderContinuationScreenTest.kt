package io.github.kanakaiah.remora.ui.reader

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import io.github.kanakaiah.remora.data.db.*
import io.github.kanakaiah.remora.data.model.*
import io.github.kanakaiah.remora.data.repository.BibleRepository
import io.github.kanakaiah.remora.theme.RemoraTheme
import io.github.kanakaiah.remora.ui.practice.ImmersedReader
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class ReaderContinuationScreenTest {
    @get:Rule(order = 0) val register = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
            base.evaluate()
        }
    } }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var bible: BibleDatabaseHelper
    private lateinit var user: UserDatabaseHelper
    private lateinit var vm: ReaderViewModel
    private val store = ViewModelStore()

    @Before fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.deleteDatabase(UserDatabaseHelper.USER_DB_NAME)
        app.deleteDatabase(BibleDatabaseHelper.STATIC_DB_NAME)
        app.getSharedPreferences("immerse_appearance", Context.MODE_PRIVATE).edit().clear().commit()
        bible = BibleDatabaseHelper(app)
        user = UserDatabaseHelper(app)
        user.saveAppSettings(AppSettings(bibleVersion = "BSB", theme = "white"))
        compose.runOnIdle {
            vm = ReaderViewModel(app, BibleRepository(bible, user, kotlinx.coroutines.Dispatchers.Main.immediate))
            store.put("reader", vm)
        }
        loaded()
    }

    @After fun cleanup() {
        compose.runOnIdle { store.clear() }
        bible.close(); user.close()
    }

    private fun loaded() {
        compose.waitUntil(15_000) { compose.runOnIdle { !vm.uiState.value.isLoading } }
        compose.runOnIdle { assertTrue(vm.uiState.value.chapterError, vm.uiState.value.verses.isNotEmpty()) }
    }
    private fun navigate(book: Int, chapter: Int) {
        compose.runOnIdle { vm.selectBookAndChapterById(book, chapter) }
        compose.waitUntil(15_000) { !vm.uiState.value.isLoading && vm.uiState.value.currentBook?.id == book && vm.uiState.value.currentChapter == chapter }
    }

    @Test fun lastVerseContinuesWithoutClosingImmerseAndBackReturnsToLastVerse() {
        navigate(19, 117)
        compose.setContent { RemoraTheme("white") { ChapterReaderScreen(vm) } }
        compose.onNodeWithContentDescription("Reader actions").performClick()
        compose.onNodeWithText("Immerse Reading").performClick()
        compose.onNodeWithText("Verse 1 of 2 · BSB").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next verse").performClick()
        compose.onNodeWithText("Verse 2 of 2 · BSB").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next verse").performClick()
        compose.waitUntil(15_000) { vm.uiState.value.currentChapter == 118 && !vm.uiState.value.isLoading }
        compose.onNodeWithContentDescription("Exit immersive reader").assertIsDisplayed()
        compose.onNodeWithText("Verse 1 of 29 · BSB").assertIsDisplayed()
        screenshot("immerse-next-chapter")
        compose.onNodeWithContentDescription("Previous verse").performClick()
        compose.waitUntil(15_000) { vm.uiState.value.currentChapter == 117 && !vm.uiState.value.isLoading }
        compose.onNodeWithText("Verse 2 of 2 · BSB").assertIsDisplayed()
        compose.onNodeWithContentDescription("Exit immersive reader").performClick()
        compose.onNodeWithTag("continuous-reader").assertIsDisplayed()
    }

    @Test fun shortChapterPrefetchDoesNotJumpAndScrollingChangesChapter() {
        navigate(19, 117)
        compose.setContent { RemoraTheme("white") { ChapterReaderScreen(vm) } }
        compose.waitUntil(15_000) { vm.uiState.value.chapterWindow.any { it.chapter == 118 } }
        compose.runOnIdle { assertEquals(117, vm.uiState.value.currentChapter) }
        compose.onNodeWithTag("continuous-reader").performScrollToKey("19:118:p_0")
        compose.onNodeWithTag("continuous-reader").performTouchInput { swipeUp(startY = centerY, endY = centerY - 180f, durationMillis = 1000) }
        val viewport = compose.onNodeWithTag("continuous-reader").printToString(maxDepth = 2).take(4000)
        compose.runOnIdle { assertEquals("Visible verse ${vm.uiState.value.visibleVerse}; window ${vm.uiState.value.chapterWindow.map { it.key }}\n$viewport", 118, vm.uiState.value.currentChapter) }
        compose.runOnIdle { assertTrue(vm.uiState.value.chapterWindow.size <= 5) }
        screenshot("continuous-reader")
    }

    @Test fun sharedAwakePreferenceScopesToImmerseAndLargeTextKeepsBoundaryControls() {
        var open by mutableStateOf(true)
        var palette by mutableStateOf("white")
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                RemoraTheme(palette) {
                    if (open) ImmersedReader(UserMemoryVerse(id = 1, bookId = 19, bookNameEn = "Psalms", chapter = 117, verse = 2, textEn = "Praise the LORD."),
                        1, 2, {}, {}, { open = false }, false, {}, {}, backgroundPlayback = true,
                        nextAvailable = true, boundaryLabel = "Next · Psalms 118:1")
                }
            }
        }
        compose.onNodeWithContentDescription("Next verse").assertIsDisplayed().assertIsEnabled()
        val dialogView = ShadowDialog.getLatestDialog().window!!.decorView
        fun hasAwake(view: View): Boolean = view.keepScreenOn || view is ViewGroup && (0 until view.childCount).any { hasAwake(view.getChildAt(it)) }
        compose.runOnIdle { assertTrue(hasAwake(dialogView)) }
        compose.onNodeWithContentDescription("Reading appearance").performClick()
        compose.onNodeWithContentDescription("Keep Immerse awake").performScrollTo().assertIsOn()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithContentDescription("Keep Immerse awake").assertIsOff()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.onNodeWithText("Done").performScrollTo().performClick()
        compose.runOnIdle {
            val prefs = compose.activity.getSharedPreferences("immerse_appearance", Context.MODE_PRIVATE)
            assertFalse("Preference must be disabled", prefs.getBoolean("keep_awake", true))
            assertFalse("Dialog must release awake request", hasAwake(dialogView))
        }
        compose.onNodeWithContentDescription("Exit immersive reader").performClick()
        compose.runOnIdle { palette = "black"; open = true }
        compose.onNodeWithContentDescription("Next verse").assertIsDisplayed()
        compose.runOnIdle { assertFalse(hasAwake(ShadowDialog.getLatestDialog().window!!.decorView)) }
    }

    private fun screenshot(name: String) {
        val directory = java.io.File("build/reader-continuation-preview").apply { mkdirs() }
        compose.runOnIdle {
            val dialog = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
            val view = (dialog?.window ?: compose.activity.window).decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            java.io.File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
