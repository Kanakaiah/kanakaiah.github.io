package io.github.kanakaiah.remora.ui.reader

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Shared by both Immerse entry points and the reader settings sheet. */
@Composable
internal fun rememberImmerseAwake(): Pair<Boolean, (Boolean) -> Unit> {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("immerse_appearance", Context.MODE_PRIVATE) }
    var awake by remember(preferences) { mutableStateOf(preferences.getBoolean("keep_awake", true)) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "keep_awake") awake = prefs.getBoolean(key, true)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return awake to { value ->
        awake = value
        preferences.edit().putBoolean("keep_awake", value).apply()
    }
}

@Composable
internal fun KeepImmerseAwakeSetting() {
    val (awake, setAwake) = rememberImmerseAwake()
    KeepImmerseAwakeSetting(awake, setAwake)
}

@Composable
internal fun KeepImmerseAwakeSetting(awake: Boolean, setAwake: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .toggleable(awake, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = setAwake)
        .semantics { contentDescription = "Keep Immerse awake" }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Keep Immerse awake", style = MaterialTheme.typography.bodyLarge)
            Text("While Immerse is on screen", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(awake, onCheckedChange = null)
    }
}
