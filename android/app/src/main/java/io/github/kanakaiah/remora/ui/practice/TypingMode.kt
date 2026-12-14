package io.github.kanakaiah.remora.ui.practice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import io.github.kanakaiah.remora.util.CueLevel
import io.github.kanakaiah.remora.util.CueUtils

@Composable
fun TypingMode(text: String, onAttempt: (accuracy: Int, committed: String) -> Unit, modifier: Modifier = Modifier, scrollInternally: Boolean = true) {
    var input by rememberSaveable(text) { mutableStateOf("") }
    var isChecked by rememberSaveable(text) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Column(modifier.fillMaxWidth().then(if (scrollInternally) Modifier.verticalScroll(rememberScrollState()) else Modifier), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!isChecked) {
            Text("Type from memory. Check when you finish.", style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = input, onValueChange = { input = it.take(20000) }, label = { Text("Your answer") },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                placeholder = { Text("Type the verse from memory") }, minLines = 4, maxLines = 8,
                modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp)
            )
            Button(onClick = {
                val computed = CueUtils.scoreAttempt(text, input)
                isChecked = true
                focus.clearFocus()
                onAttempt(computed.accuracy, input)
            }, enabled = input.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Check answer") }
            Text("Capitalization and punctuation do not count against you.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val score = remember(text, input) { CueUtils.scoreAttempt(text, input) }
            ReviewAnswer(text, input, score.accuracy, showWordDiff = true)
        }
    }
}
