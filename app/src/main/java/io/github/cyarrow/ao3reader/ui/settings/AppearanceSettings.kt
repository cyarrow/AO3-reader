package io.github.cyarrow.ao3reader.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.data.AppAccent
import io.github.cyarrow.ao3reader.data.AppThemeMode
import io.github.cyarrow.ao3reader.data.ReaderPreferences
import io.github.cyarrow.ao3reader.data.ReaderSettings
import io.github.cyarrow.ao3reader.ui.theme.swatch
import kotlinx.coroutines.launch

/** Light/dark mode, accent color and (Android 12+) wallpaper colors for the app outside the reader. */
@Composable
fun AppearanceSettings(prefs: ReaderPreferences) {
    val scope = rememberCoroutineScope()
    val s by prefs.settings.collectAsState(initial = ReaderSettings())
    fun update(f: (ReaderSettings) -> ReaderSettings) { scope.launch { prefs.update(f) } }

    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(stringResource(R.string.appearance_mode), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            val modes = listOf(
                AppThemeMode.System to R.string.appearance_system,
                AppThemeMode.Light to R.string.appearance_light,
                AppThemeMode.Dark to R.string.appearance_dark,
            )
            modes.forEachIndexed { i, (m, label) ->
                SegmentedButton(selected = s.appThemeMode == m, onClick = { update { it.copy(appThemeMode = m) } },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(stringResource(label)) }
            }
        }
        Text(stringResource(R.string.appearance_accent), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 10.dp)) {
            AppAccent.entries.forEach { a ->
                val selected = s.appAccent == a && !s.dynamicColor
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(a.swatch())
                        .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .clickable { update { it.copy(appAccent = a, dynamicColor = false) } },
                    contentAlignment = Alignment.Center,
                ) { if (selected) Icon(Icons.Filled.Check, stringResource(accentName(a)), tint = Color.White, modifier = Modifier.size(20.dp)) }
            }
        }
        Text(stringResource(accentName(s.appAccent)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.appearance_dynamic)) },
            supportingContent = { Text(stringResource(R.string.appearance_dynamic_desc)) },
            trailingContent = { Switch(s.dynamicColor, { v -> update { it.copy(dynamicColor = v) } }) },
            modifier = Modifier.clickable { update { it.copy(dynamicColor = !s.dynamicColor) } },
        )
    }
}

private fun accentName(a: AppAccent) = when (a) {
    AppAccent.Ao3Red -> R.string.accent_ao3red
    AppAccent.Forest -> R.string.accent_forest
    AppAccent.Indigo -> R.string.accent_indigo
    AppAccent.Wisteria -> R.string.accent_wisteria
    AppAccent.Amber -> R.string.accent_amber
    AppAccent.Rose -> R.string.accent_rose
}
