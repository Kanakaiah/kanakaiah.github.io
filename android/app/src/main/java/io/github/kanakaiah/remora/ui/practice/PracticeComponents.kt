package io.github.kanakaiah.remora.ui.practice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.kanakaiah.remora.util.CueUtils

@Composable
internal fun PracticeHeader(title: String, subtitle: String, index: Int, total: Int, onExit: () -> Unit, exitLabel: String = "Exit to Today", exitEnabled: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onExit, enabled = exitEnabled) { Icon(Icons.Default.Close, exitLabel) }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (total > 0) Text("${(index + 1).coerceAtMost(total)} of $total", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
        }
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun PracticeOrderMenu(
    order: PracticeVerseOrder?, onSelect: (PracticeVerseOrder) -> Unit,
    enabled: Boolean = true, compact: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        if (compact) {
            IconButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.Sort, "Verse order: ${order?.label ?: "Current order"}")
            }
        } else {
            TextButton(onClick = { expanded = true }, enabled = enabled) {
                Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(order?.label ?: "Verse order")
            }
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Bible order · Genesis to Revelation") },
                onClick = { expanded = false; onSelect(PracticeVerseOrder.BIBLE) })
            DropdownMenuItem(text = { Text(if (order == PracticeVerseOrder.RANDOM) "Shuffle again" else "Random order") },
                onClick = { expanded = false; onSelect(PracticeVerseOrder.RANDOM) })
        }
    }
}

@Composable
internal fun PracticeModePicker(mode: PracticeMode, onSelect: (PracticeMode) -> Unit, enabled: Boolean = true, available: List<PracticeMode> = PracticeMode.MENU_MODES) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(onClick = { expanded = true }, enabled = enabled) { Text(when (mode) {
            PracticeMode.READ -> "Recall · Self-check"
            PracticeMode.LISTEN -> "Listen"
            else -> "${if (mode.isLearning) "Learn" else "Recall"}: ${mode.label}"
        }) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf("Recall" to listOf(PracticeMode.READ, PracticeMode.TYPING, PracticeMode.SPEECH, PracticeMode.REFERENCE),
                "Learn" to listOf(PracticeMode.BUILD, PracticeMode.FIRST_LETTER, PracticeMode.ERASER, PracticeMode.SCRAMBLE),
                "Read and listen" to listOf(PracticeMode.LISTEN, PracticeMode.IMMERSED)).forEach { (label, modes) ->
                if (modes.any { it in available }) Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                modes.filter { it in available }.forEach { option -> DropdownMenuItem(text = { Text(option.label) }, onClick = { expanded = false; onSelect(option) }) }
            }
        }
    }
}

@Composable
internal fun ReviewAnswer(text: String, submitted: String?, accuracy: Int?, modifier: Modifier = Modifier, showWordDiff: Boolean = false) {
    val score = remember(text, submitted, showWordDiff) {
        if (showWordDiff && !submitted.isNullOrBlank()) CueUtils.scoreAttempt(text, submitted) else null
    }
    val mismatchColor = MaterialTheme.colorScheme.error
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            val answer = remember(score, text, mismatchColor) {
                if (score == null) androidx.compose.ui.text.AnnotatedString(text) else buildAnnotatedString {
                    score.words.forEachIndexed { index, word ->
                        if (index > 0) append(" ")
                        if (word.ok) append(word.word) else withStyle(SpanStyle(color = mismatchColor, textDecoration = TextDecoration.Underline)) { append(word.word) }
                    }
                }
            }
            Text(answer, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Serif), modifier = Modifier.padding(24.dp))
        }
        if (score != null) {
            Text("${score.matched} of ${score.total} words matched. Underlined words need attention.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val missing = score.words.filter { it.missing }.joinToString(" ") { it.word }
            val changed = score.words.filter { !it.ok && !it.missing }.joinToString(" ") { it.word }
            if (missing.isNotBlank()) Text("Missing: $missing", style = MaterialTheme.typography.bodyMedium)
            if (changed.isNotBlank()) Text("Different: $changed", style = MaterialTheme.typography.bodyMedium)
            if (score.addedWords.isNotEmpty()) Text("Added: ${score.addedWords.joinToString(" ")}", style = MaterialTheme.typography.bodyMedium)
        }
        if (!submitted.isNullOrBlank()) {
            Text("Your answer", style = MaterialTheme.typography.titleSmall)
            Text(submitted, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (accuracy != null) Text("$accuracy% word match · this attempt", style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun ReviewGrades(ceiling: Int, onGrade: (Int) -> Unit, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("How well did you remember?", style = MaterialTheme.typography.titleMedium)
        if (ceiling < 5) Text("Revisit the words that differed before your next review.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        listOf(listOf("Again" to 1, "Hard" to 3), listOf("Good" to 4, "Easy" to 5)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, score) ->
                    FilledTonalButton(onClick = { onGrade(score) }, enabled = enabled && score <= ceiling,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Column {
                        Text(label)
                        Text(when (score) { 1 -> "Could not recall"; 3 -> "With effort"; 4 -> "Correct recall"; else -> "Effortless recall" }, style = MaterialTheme.typography.labelSmall)
                    } }
                }
            }
        }
    }
}
