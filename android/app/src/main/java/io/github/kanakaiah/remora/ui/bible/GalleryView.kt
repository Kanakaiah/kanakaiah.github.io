package io.github.kanakaiah.remora.ui.bible

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun rememberGalleryColumns(): Pair<Int, (Int) -> Unit> {
    val prefs = LocalContext.current.getSharedPreferences("gallery_view", Context.MODE_PRIVATE)
    var columns by remember { mutableIntStateOf(prefs.getInt("columns", 1).coerceIn(1, 2)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "columns") columns = prefs.getInt("columns", 1).coerceIn(1, 2)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return columns to { value -> columns = value; prefs.edit().putInt("columns", value).apply() }
}

internal fun galleryColumns(preferred: Int, width: Dp, fontScale: Float): Int =
    if (preferred == 2 && (width - 48.dp) / 2 >= (136 * fontScale).dp) 2 else 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GalleryLayoutToggle(
    columns: Int,
    onChange: (Int) -> Unit,
    allowTwoColumns: Boolean = true,
    enabled: Boolean = true
) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            (1..2).forEach { count ->
                val selected = columns == count
                val available = enabled && (count == 1 || allowTwoColumns)
                val label = if (count == 1) "One image per row" else "Two images per row"
                val tooltip = if (count == 2 && !allowTwoColumns) "Two columns need more space or smaller text" else label
                TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(tooltip) } }, state = rememberTooltipState()) {
                    Surface(selected = selected, onClick = { onChange(count) }, enabled = available,
                        modifier = Modifier.size(48.dp).semantics { role = Role.RadioButton },
                        shape = if (count == 1) RoundedCornerShape(24.dp, 8.dp, 8.dp, 24.dp)
                            else RoundedCornerShape(8.dp, 24.dp, 24.dp, 8.dp),
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = (if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                            .copy(alpha = if (available) 1f else 0.38f),
                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(if (count == 1) Icons.Default.ViewAgenda else Icons.Default.GridView, label, Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}
