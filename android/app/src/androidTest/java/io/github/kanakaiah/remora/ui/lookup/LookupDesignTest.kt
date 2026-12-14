package io.github.kanakaiah.remora.ui.lookup

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import io.github.kanakaiah.remora.data.model.VerseSearchResult
import io.github.kanakaiah.remora.theme.RemoraTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LookupDesignTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun resultShowsOnlyTheSelectedVersion() {
        val result = VerseSearchResult(id = 1, bookId = 43, bookKey = "john", bookNameEn = "John", bookNameTe = "యోహాను", chapter = 3, verse = 1, textTe = "తెలుగు వచనం", textEn = "English verse", textTa = "தமிழ் வசனம்")
        val state = mutableStateOf(LookupUiState(query = "Jn 3:1", hasSearched = true, version = "BSB", verseResults = listOf(result)))
        compose.setContent {
            RemoraTheme("white") {
                LookupContent(state = state.value, onQueryChange = {}, onModeChange = {}, onSearch = {}, onRead = {}, onAdd = {}, message = null, onDismissMessage = {})
            }
        }
        for ((version, visible, hidden) in listOf(
            Triple("BSB", "English verse", listOf("తెలుగు వచనం", "தமிழ் வசனம்")),
            Triple("TELIRV", "తెలుగు వచనం", listOf("English verse", "தமிழ் வசனம்")),
            Triple("TBSI", "தமிழ் வசனம்", listOf("English verse", "తెలుగు వచనం"))
        )) {
            compose.runOnIdle { state.value = state.value.copy(version = version) }
            compose.onNodeWithText(visible).assertIsDisplayed()
            hidden.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        }
    }
    @Test fun resultsAndActionsWorkAcrossThemesAtLargeText() {
        val palette = mutableStateOf("white")
        val result = VerseSearchResult(id = 1, bookId = 1, bookKey = "genesis", bookNameEn = "Genesis", bookNameTe = "ఆదికాండము", chapter = 1, verse = 1, textTe = "ఆదియందు", textEn = "In the beginning")
        val state = mutableStateOf(LookupUiState(query = "beginning", hasSearched = true, verseResults = listOf(result)))
        var read = false
        var added = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                RemoraTheme(palette.value) {
                    LookupContent(
                        state = state.value,
                        onQueryChange = { state.value = state.value.copy(query = it) },
                        onModeChange = { state.value = state.value.copy(mode = it) },
                        onSearch = {}, onRead = { read = true }, onAdd = { added = true },
                        message = null, onDismissMessage = {}
                    )
                }
            }
        }
        for (theme in listOf("white", "black", "dark", "sepia")) {
            compose.runOnIdle { palette.value = theme; state.value = state.value.copy(mode = LookupMode.VERSES) }
            compose.onNodeWithText("Genesis 1:1").assertIsDisplayed()
            compose.onNodeWithText("Read").performClick()
            compose.onNodeWithText("Add to memory").performClick()
            compose.onNodeWithText("Strong's").performClick().assertIsSelected()
            compose.onNodeWithText("No Strong's entries found", substring = true).assertIsDisplayed()
        }
        compose.runOnIdle { assertTrue(read); assertTrue(added) }
    }
}
