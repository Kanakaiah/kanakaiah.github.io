package io.github.kanakaiah.remora

import android.content.Context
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
import io.github.kanakaiah.remora.data.model.Book
import io.github.kanakaiah.remora.theme.RemoraTheme
import io.github.kanakaiah.remora.ui.bible.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GalleryPickerDesignTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val books = listOf(
        Book(1,"genesis","Genesis","ఆదికాండము",null,"OT","Pentateuch",50,"CREATION & FALL"),
        Book(2,"exodus","Exodus","నిర్గమకాండము",null,"OT","Pentateuch",40,"PARTED SEA"),
        Book(5,"deuteronomy","Deuteronomy","ద్వితీయోపదేశకాండము",null,"OT","Pentateuch",34,"MOUNT NEBO"),
        Book(43,"john","John","యోహాను",null,"NT","Gospels",21,"WORD"),
        Book(62,"1john","1 John","1 యోహాను",null,"NT","Letters",5,"FELLOWSHIP")
    )

    @Test fun headerPickerSearchesAcrossTestamentsAndOpensSelectionImmediately() {
        val state = mutableStateOf(BookGuideUiState(bookId=2,book=books[1],books=books,isLoading=false))
        compose.setContent { RemoraTheme("white") {
            BookGuideContent(state.value, {}, {_,_->}, { id -> state.value=state.value.copy(bookId=id,book=books.first { it.id==id }) },
                {}, {}, {}, {_,_,_->}, {}, {}, {}, {})
        } }
        compose.onNodeWithText("All books").assertDoesNotExist()
        compose.onNodeWithContentDescription("Change book, Exodus").performClick()
        compose.onNodeWithTag("picker-book-2").assertIsSelected()
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.onNodeWithTag("guide-book-search").performTextInput("John")
        compose.onNodeWithText("Searching all 5 books").assertIsDisplayed()
        compose.onNodeWithTag("picker-book-43").assertIsDisplayed().performClick()
        compose.onNodeWithText("Choose book").assertDoesNotExist()
        compose.onNodeWithContentDescription("Change book, John").assertIsDisplayed()
        compose.onNodeWithContentDescription("Change book, John").performClick()
        compose.onNodeWithText("New Testament").assertIsSelected()
        compose.onNodeWithTag("picker-book-43").assertIsSelected()
        compose.onNodeWithContentDescription("Close book picker").performClick()
        compose.onNodeWithText("Choose book").assertDoesNotExist()
    }

    @Test fun narrowLayoutShowsActualSelectionWithoutLosingSavedPreference() {
        val prefs=compose.activity.getSharedPreferences("gallery_view",Context.MODE_PRIVATE)
        val original=prefs.getInt("columns",1)
        prefs.edit().putInt("columns",2).commit()
        val width=mutableStateOf(320.dp)
        try {
            compose.setContent {
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,1.5f)) {
                    RemoraTheme("white") {
                        BibleLibraryContent(BibleBrowserUiState(allBooks=books,filteredBooks=books,isLoading=false),
                            {},{},{},{},null,Modifier.width(width.value))
                    }
                }
            }
            compose.onNodeWithContentDescription("One image per row").assertIsSelected()
            compose.onNodeWithContentDescription("Two images per row").assertIsNotEnabled().assertIsNotSelected()
            compose.runOnIdle { assertEquals(2,prefs.getInt("columns",1));width.value=500.dp }
            compose.onNodeWithContentDescription("Two images per row").assertIsEnabled().assertIsSelected()
            compose.onNodeWithContentDescription("One image per row").performClick().assertIsSelected()
            compose.runOnIdle { assertEquals(1,prefs.getInt("columns",2)) }
        } finally { prefs.edit().putInt("columns",original).commit() }
    }

    @Test fun pickerFitsLargeTypeAndUsesSelectedEditionNamesAcrossThemes() {
        val palette=mutableStateOf("white")
        val version=mutableStateOf("LSB")
        compose.setContent {
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,1.5f)) {
                RemoraTheme(palette.value) {
                    key(version.value,palette.value) {
                        GuideBookPickerContent(books,version.value,5,{}, {},Modifier.width(320.dp))
                    }
                }
            }
        }
        for(theme in listOf("white","black","dark","sepia")) for(language in listOf("LSB","TELIRV")) {
            compose.runOnIdle { palette.value=theme;version.value=language }
            compose.onNodeWithTag("guide-book-search").performTextInput("Deuteronomy")
            compose.onNodeWithTag("picker-book-5").assertIsSelected()
            compose.onNode(hasText(if(language=="LSB") "Deuteronomy" else "ద్వితీయోపదేశకాండము") and
                hasAnyAncestor(hasTestTag("picker-book-5")),useUnmergedTree=true).assertIsDisplayed()
            compose.onNode(hasText(if(language=="LSB") "ద్వితీయోపదేశకాండము" else "Deuteronomy") and
                hasAnyAncestor(hasTestTag("picker-book-5")),useUnmergedTree=true).assertDoesNotExist()
            assertTextFits()
            compose.onNodeWithContentDescription("Clear book search").performClick()
            compose.onNodeWithTag("guide-book-search").performTextInput("no such book")
            compose.onNodeWithText("No books found. Try another name.").assertIsDisplayed()
        }
    }

    private fun assertTextFits() {
        compose.onAllNodes(hasText("",substring=true),useUnmergedTree=true).fetchSemanticsNodes().forEach { node ->
            val results=mutableListOf<TextLayoutResult>()
            if(node.config.contains(SemanticsActions.GetTextLayoutResult)) node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            results.forEach { result ->
                assertFalse("Clipped text: ${result.layoutInput.text}",result.multiParagraph.height>result.size.height+1f ||
                    (0 until result.lineCount).any { result.isLineEllipsized(it)||result.getLineLeft(it)< -1f||result.getLineRight(it)>result.size.width+1f })
            }
        }
    }
}
