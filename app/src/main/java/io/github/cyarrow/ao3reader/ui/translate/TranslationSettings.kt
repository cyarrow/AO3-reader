package io.github.cyarrow.ao3reader.ui.translate

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.cyarrow.ao3reader.AppContainer
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.translate.DeepLEngine
import io.github.cyarrow.ao3reader.translate.GlossaryEngine
import io.github.cyarrow.ao3reader.translate.GlossaryStore
import io.github.cyarrow.ao3reader.ui.common.errorMessage
import kotlinx.coroutines.launch

/** Settings rows: engine choice, DeepL key, glossaries. */
@Composable
fun TranslationSettings(container: AppContainer, onGlossaries: () -> Unit, onLab: () -> Unit) {
    val scope = rememberCoroutineScope()
    val settings by container.readerPrefs.settings.collectAsState(initial = null)
    val engine = settings?.translationEngine ?: "mlkit"
    var key by remember { mutableStateOf(runCatching { container.deeplKey.read() }.getOrNull().orEmpty()) }
    var saved by remember { mutableStateOf(false) }

    Text(stringResource(R.string.settings_translation_engine), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    listOf("mlkit" to R.string.translate_engine_mlkit, "deepl" to R.string.translate_engine_deepl).forEach { (id, label) ->
        Row(
            Modifier.fillMaxWidth().clickable { scope.launch { container.readerPrefs.update { it.copy(translationEngine = id) } } }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(engine == id, { scope.launch { container.readerPrefs.update { it.copy(translationEngine = id) } } })
            Text(stringResource(label))
        }
    }
    if (engine == "deepl") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            OutlinedTextField(
                value = key, onValueChange = { key = it; saved = false },
                label = { Text(stringResource(R.string.settings_deepl_key)) },
                supportingText = { Text(stringResource(R.string.settings_deepl_key_desc)) },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            var checking by remember { mutableStateOf(false) }
            var result by remember { mutableStateOf<String?>(null) }
            var failure by remember { mutableStateOf<Throwable?>(null) }
            val usageFormat = stringResource(R.string.deepl_usage)
            fun save(): Boolean {
                // The device's keystore can refuse; say so instead of crashing.
                failure = runCatching { container.deeplKey.write(key.trim().ifEmpty { null }) }.exceptionOrNull()
                saved = failure == null
                return saved
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { save() }) {
                    Text(stringResource(if (saved) R.string.saved else R.string.action_save))
                }
                TextButton(enabled = !checking, onClick = {
                    result = null
                    if (save()) scope.launch {
                        checking = true
                        val engine = container.translations.engine("deepl") as DeepLEngine
                        runCatching { engine.usage() }
                            .onSuccess { (used, limit) -> result = usageFormat.format("%,d".format(used), "%,d".format(limit)) }
                            .onFailure { failure = it }
                        checking = false
                    }
                }) { Text(stringResource(if (checking) R.string.deepl_checking else R.string.deepl_test)) }
            }
            result?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
            failure?.let { Text(errorMessage(it), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium) }
        }
    }
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_glossaries)) },
        supportingContent = { Text(stringResource(R.string.settings_glossaries_desc)) },
        modifier = Modifier.clickable(onClick = onGlossaries),
    )
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_translate_lab)) },
        supportingContent = { Text(stringResource(R.string.settings_translate_lab_desc)) },
        modifier = Modifier.clickable(onClick = onLab),
    )
}

/** All glossaries (general + one per fandom) as editable text. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlossariesScreen(container: AppContainer, onBack: () -> Unit) {
    val lists by container.glossaries.lists.collectAsState()
    var editing by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    val general = stringResource(R.string.glossary_general)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(editing?.let { it.ifEmpty { general } } ?: stringResource(R.string.settings_glossaries)) },
                navigationIcon = {
                    IconButton(onClick = { if (editing != null) editing = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        val current = editing
        if (current == null) {
            val keys = listOf(GlossaryStore.GENERAL) + lists.keys.filter { it != GlossaryStore.GENERAL }.sorted()
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item {
                    Text(stringResource(R.string.glossaries_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(16.dp))
                }
                items(keys) { k ->
                    val count = GlossaryEngine.parse(lists[k].orEmpty()).size
                    ListItem(
                        headlineContent = { Text(k.ifEmpty { general }) },
                        supportingContent = { Text(stringResource(R.string.glossary_count, count)) },
                        modifier = Modifier.clickable { editing = k; text = lists[k].orEmpty() },
                    )
                    HorizontalDivider()
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp).imePadding()) {
                OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    Button(onClick = {
                        container.glossaries.save(current, text)
                        editing = null
                    }) { Text(stringResource(R.string.action_save)) }
                }
            }
        }
    }
}
