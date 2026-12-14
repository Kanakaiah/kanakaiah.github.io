package io.github.kanakaiah.remora.ui.practice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.kanakaiah.remora.data.model.Book
import io.github.kanakaiah.remora.data.model.UserMemoryVerse
import io.github.kanakaiah.remora.util.ScriptureRefParser

@Composable
internal fun BuildPassageMode(text: String, onComplete: () -> Unit) {
    var parts by rememberSaveable(text) { mutableStateOf(ArrayList(studyThoughts(text))) }
    var span by rememberSaveable(text) { mutableIntStateOf(1) }
    var hidden by rememberSaveable(text) { mutableStateOf(false) }
    var checking by rememberSaveable(text) { mutableStateOf(false) }
    var chooseBreak by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("With help · ${if (span == 1) "Part 1" else "Parts 1–$span"} of ${parts.size}", style = MaterialTheme.typography.labelLarge)
        if (hidden) Text("Recall these thoughts together, without looking.", style = MaterialTheme.typography.titleLarge)
        else Text(parts.take(span).joinToString("").trim(), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif))
        Text(if (checking) "Compare your recall, then connect the next thought." else "Read a complete thought, hide it, and say it back.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = {
            when { hidden -> { hidden = false; checking = true }
                checking && span == parts.size -> onComplete()
                checking -> { span++; checking = false }
                else -> hidden = true }
        }, modifier = Modifier.fillMaxWidth()) { Text(when { hidden -> "Check recall"; checking && span == parts.size -> "Check whole passage"; checking -> "Add next thought"; else -> "Hide and recall" }) }
        if (!hidden) TextButton(onClick = { chooseBreak = true }) { Text("Choose a smaller part") }
        if (!hidden && span < parts.size) TextButton(onClick = {
            parts = ArrayList(parts.take(span - 1) + listOf(parts[span - 1] + parts[span]) + parts.drop(span + 1))
            checking = false
        }) { Text("Join the next thought") }
        var context by rememberSaveable(text) { mutableStateOf(false) }
        TextButton(onClick = { context = !context; if (context) hidden = false }) { Text(if (context) "Close whole passage" else "See the whole passage") }
        if (context && !hidden) Text(text, style = MaterialTheme.typography.bodyLarge)
        var reflection by rememberSaveable(text) { mutableStateOf(false) }
        TextButton(onClick = { reflection = !reflection }) { Text("Reflect on the meaning") }
        if (reflection) Text("How would you explain this passage in your own words? Reflect quietly or aloud. This is separate from remembering the exact wording.", style = MaterialTheme.typography.bodyMedium)
        Text("Return in a later session to check what you remember without help.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (chooseBreak) {
        val current = parts[span - 1]
        val words = Regex("\\S+\\s*").findAll(current).toList()
        AlertDialog(onDismissRequest = { chooseBreak = false }, title = { Text("End this thought after…") },
            text = { LazyColumn(Modifier.heightIn(max = 360.dp)) {
                itemsIndexed(words.dropLast(1)) { i, word -> TextButton(onClick = {
                    val end = word.range.last + 1
                    parts = ArrayList(parts.take(span - 1) + listOf(current.substring(0, end), current.substring(end)) + parts.drop(span))
                    checking = false; chooseBreak = false
                }, modifier = Modifier.fillMaxWidth()) { Text(words.take(i + 1).takeLast(5).joinToString("") { it.value }.trim()) } }
            } }, confirmButton = { TextButton(onClick = { chooseBreak = false }) { Text("Keep current part") } })
    }
}

internal fun referenceMatches(input: String, verse: UserMemoryVerse): Boolean {
    val book = Book(verse.bookId, verse.bookKey, verse.bookNameEn, verse.bookNameTe, verse.bookNameTa, "", "", 150)
    val refs = ScriptureRefParser.parseReferences(input, listOf(book))
    val expected = (verse.verse..(verse.endVerse ?: verse.verse)).toSet()
    return refs.isNotEmpty() && refs.all { it.bookId == verse.bookId && it.chapter == verse.chapter } &&
        refs.flatMap { (it.verseStart..it.verseEnd).toList() }.toSet() == expected
}

@Composable
internal fun ReferenceRecallMode(verse: UserMemoryVerse, text: String, isEnglish: Boolean, onSave: (Int) -> Unit, enabled: Boolean) {
    var input by rememberSaveable(verse.id) { mutableStateOf("") }
    var checked by rememberSaveable(verse.id) { mutableStateOf(false) }
    var matched by rememberSaveable(verse.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif))
        if (!checked) {
            OutlinedTextField(value = input, onValueChange = { input = it.take(200) }, label = { Text("Book chapter:verse") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { matched = referenceMatches(input, verse); checked = true }, enabled = input.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Check reference") }
            TextButton(onClick = { matched = false; checked = true }) { Text("Show reference") }
        } else {
            Text(if (matched) "Correct reference" else "Compare the reference", style = MaterialTheme.typography.titleMedium)
            Text(verse.fullRef(isEnglish), style = MaterialTheme.typography.headlineSmall)
            Button(onClick = { onSave(if (matched) 4 else 1) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Save reference practice") }
        }
        Text("Tracked separately from recalling the passage's words.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
