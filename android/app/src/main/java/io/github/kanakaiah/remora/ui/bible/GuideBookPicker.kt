package io.github.kanakaiah.remora.ui.bible

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.kanakaiah.remora.data.model.Book
import io.github.kanakaiah.remora.ui.common.BookCoverImage
import io.github.kanakaiah.remora.util.BookNameUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GuideBookPicker(
    books: List<Book>, version: String, selectedBookId: Int?, onDismiss: () -> Unit, onSelect: (Int) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 560.dp, modifier = Modifier.fillMaxHeight(0.9f)) {
        GuideBookPickerContent(books, version, selectedBookId, onDismiss, onSelect)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuideBookPickerContent(
    books: List<Book>, version: String, selectedBookId: Int?, onDismiss: () -> Unit, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable(selectedBookId) { mutableStateOf("") }
    var testament by rememberSaveable(selectedBookId) {
        mutableStateOf(books.firstOrNull { it.id == selectedBookId }?.testament ?: "OT")
    }
    val ordered = remember(books) { books.sortedBy { it.id } }
    val filtered = remember(ordered, query, testament) {
        val search = query.trim().replace(Regex("\\s+"), "")
        ordered.filter { book ->
            if (search.isEmpty()) book.testament.equals(testament, true)
            else listOfNotNull(book.nameEn, book.nameTe, book.nameTa, BookNameUtils.getBookShortName(book))
                .any { it.replace(Regex("\\s+"), "").contains(search, ignoreCase = true) }
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(query, testament) {
        list.scrollToItem(if (query.isBlank()) filtered.indexOfFirst { it.id == selectedBookId }.coerceAtLeast(0) else 0)
    }
    Column(modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Choose book", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close book picker") }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("Find a book") }, leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear book search") } },
            shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().testTag("guide-book-search"))
        if (query.isBlank()) {
            FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("OT" to "Old Testament", "NT" to "New Testament").forEach { (key, label) ->
                    FilterChip(selected = testament.equals(key, true), onClick = { testament = key },
                        label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        } else Text("Searching all ${books.size} books", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("guide-book-list"), state = list,
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (filtered.isEmpty()) item {
                Text("No books found. Try another name.", Modifier.padding(vertical = 24.dp), style = MaterialTheme.typography.bodyLarge)
            }
            itemsIndexed(filtered, key = { _, book -> book.id }) { index, book ->
                val group = if (query.isBlank()) book.section else if (book.testament.equals("OT", true)) "Old Testament" else "New Testament"
                val previous = filtered.getOrNull(index - 1)
                if (index == 0 || (if (query.isBlank()) previous?.section != book.section else previous?.testament != book.testament)) {
                    Text(group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp))
                }
                val selected = book.id == selectedBookId
                Surface(selected = selected, onClick = { onSelect(book.id) }, shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    modifier = Modifier.fillMaxWidth().testTag("picker-book-${book.id}").semantics { role = Role.RadioButton }) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BookCoverImage(book.key, null, Modifier.size(52.dp, 40.dp).clip(RoundedCornerShape(8.dp)), maxDecodeDimension = 256)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(BookNameUtils.getBookDisplayName(book, version), style = MaterialTheme.typography.titleMedium)
                                Text("${book.chapters} chapters", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
                            }
                            if (book.themeWord.isNotBlank()) Text(book.themeWord, style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selected) Icon(Icons.Default.Check, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
        }
    }
}
