package io.github.kanakaiah.remora.ui.practice

import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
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
class GuidedLearningDesignTest {
    @get:Rule(order = 0) val registerActivity = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
            base.evaluate()
        }
    } }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun initialsCanBeHiddenWithoutLosingExposureAtDoubleTextSize() {
        var seen = emptySet<Int>()
        var completed = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                RemoraTheme("black") {
                    Column(Modifier.width(320.dp).height(650.dp).verticalScroll(rememberScrollState())) {
                        FirstLetterMode("In the beginning was the Word.", { completed = true }, onSeenChanged = { words, _ -> seen = words })
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Hint").performScrollTo().performClick()
        compose.onNodeWithText("Try without hints").performScrollTo().performClick()
        compose.onNodeWithText("Recall the whole passage without the initials.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Hint").assertDoesNotExist()
        compose.runOnIdle { assertTrue(seen.isNotEmpty()); assertFalse(completed) }
        compose.onNodeWithText("Check passage").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(completed) }
    }

    @Test fun passageBuildingHidesContextAndConnectsThoughtsBeforeCompletion() {
        var completed = false
        compose.setContent { RemoraTheme("sepia") {
            Column(Modifier.width(320.dp).height(650.dp).verticalScroll(rememberScrollState())) {
                BuildPassageMode("In the beginning. And the Word was with God.") { completed = true }
            }
        } }
        compose.onNodeWithText("See the whole passage").performScrollTo().performClick()
        compose.onNodeWithText("Hide and recall").performScrollTo().performClick()
        compose.onNodeWithText("In the beginning. And the Word was with God.").assertDoesNotExist()
        compose.onNodeWithText("Check recall").performScrollTo().performClick()
        compose.onNodeWithText("Add next thought").performScrollTo().performClick()
        compose.onNodeWithText("Hide and recall").performScrollTo().performClick()
        compose.onNodeWithText("Check recall").performScrollTo().performClick()
        compose.runOnIdle { assertFalse(completed) }
        compose.onNodeWithText("Check whole passage").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(completed) }
    }
}
