package io.github.cyarrow.ao3reader.ui.translate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cyarrow.ao3reader.AppContainer
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.translate.GlossaryEngine
import io.github.cyarrow.ao3reader.translate.MlKitTranslator
import io.github.cyarrow.ao3reader.translate.PlaceholderStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val SAMPLE_TEXT = """Heeseung smiled at Jake across the practice room. "You're late again," he said.
Jake rolled his eyes. "Hyung, it was Jay's fault, not mine."
Later that night, Heeseung's phone buzzed: Jake had sent him a photo of the stars."""

private const val SAMPLE_GLOSSARY = """# 英文 = 中文（一行一個；中文 = 中文 代表翻譯後再修正）
Heeseung = 李羲承
Jake = 沈載倫
Jay = 朴綜星
Hyung = 哥"""

/** One row of the comparison: a placeholder style (or none) and what came out. */
private data class LabResult(
    val label: String,
    val text: String,
    val survived: Int = 0,
    val total: Int = 0,
    val millis: Long = 0,
    val baseline: Boolean = false,
    val error: String? = null,
)

/**
 * Experiment screen: translates the same English text with ML Kit using different placeholder shapes for
 * glossary terms, so we can see on a real device which shape survives machine translation best.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslateLabScreen(container: AppContainer, onBack: () -> Unit) {
    val translator = remember { MlKitTranslator() }
    DisposableEffect(Unit) { onDispose { translator.close() } }
    val scope = rememberCoroutineScope()

    var source by rememberSaveable { mutableStateOf(SAMPLE_TEXT) }
    var glossaryText by rememberSaveable { mutableStateOf(SAMPLE_GLOSSARY) }
    var modelReady by remember { mutableStateOf<Boolean?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(listOf<LabResult>()) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { modelReady = runCatching { translator.isModelDownloaded() }.getOrDefault(false) }

    val downloadFailed = stringResource(R.string.lab_download_failed)
    val baselineLabel = stringResource(R.string.lab_baseline)

    fun download() {
        downloading = true
        message = null
        scope.launch {
            runCatching { translator.downloadModel(wifiOnly) }
                .onSuccess { modelReady = true }
                .onFailure { message = downloadFailed.format(it.message.orEmpty()) }
            downloading = false
        }
    }

    fun run() {
        running = true
        results = emptyList()
        scope.launch {
            val settings = container.readerPrefs.settings.first()
            val converter = container.converter()
            fun traditional(s: String) = converter.toTraditional(s, settings.taiwanPhrases)
            val glossary = GlossaryEngine.parse(glossaryText)
            val rows = mutableListOf<LabResult>()

            // Baseline: plain machine translation, no glossary.
            runCatching {
                val t0 = System.currentTimeMillis()
                val out = translator.translate(source)
                LabResult(baselineLabel, traditional(out), millis = System.currentTimeMillis() - t0, baseline = true)
            }.getOrElse { LabResult(baselineLabel, "", error = it.message, baseline = true) }.let { rows += it; results = rows.toList() }

            for (style in PlaceholderStyle.entries.filter { it != PlaceholderStyle.Xml }) {
                val row = runCatching {
                    val t0 = System.currentTimeMillis()
                    val protected = GlossaryEngine.protect(source, glossary, style)
                    val translated = translator.translate(protected.text)
                    // Restore before converting, so targets stay exactly as typed.
                    val restored = protected.restore(traditional(translated))
                    val fixed = GlossaryEngine.tidySpacing(GlossaryEngine.postFix(restored.text, glossary))
                    LabResult(style.label, fixed, restored.survived, restored.total, System.currentTimeMillis() - t0)
                }.getOrElse { LabResult(style.label, "", error = it.message) }
                rows += row
                results = rows.toList()
            }
            running = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.lab_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(stringResource(R.string.lab_intro), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Language pack
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.lab_model), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(4.dp))
                        when {
                            modelReady == null -> Text(stringResource(R.string.lab_model_checking))
                            modelReady == true -> Text(stringResource(R.string.lab_model_ready), color = MaterialTheme.colorScheme.primary)
                            else -> {
                                Text(stringResource(R.string.lab_model_missing))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(wifiOnly, { wifiOnly = it })
                                    Text(stringResource(R.string.lab_wifi_only))
                                }
                                Button(onClick = ::download, enabled = !downloading) {
                                    if (downloading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    else Text(stringResource(R.string.lab_download))
                                }
                            }
                        }
                        message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
                    }
                }
            }
            item {
                OutlinedTextField(source, { source = it }, label = { Text(stringResource(R.string.lab_source)) },
                    minLines = 4, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(glossaryText, { glossaryText = it }, label = { Text(stringResource(R.string.lab_glossary)) },
                    minLines = 4, modifier = Modifier.fillMaxWidth())
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = ::run, enabled = modelReady == true && !running, modifier = Modifier.weight(1f).height(48.dp)) {
                        if (running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(stringResource(R.string.lab_run))
                    }
                    OutlinedButton(onClick = { source = SAMPLE_TEXT; glossaryText = SAMPLE_GLOSSARY }, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.lab_reset))
                    }
                }
            }
            items(results) { r -> ResultCard(r) }
        }
    }
}

@Composable
private fun ResultCard(r: LabResult) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (!r.baseline && r.error == null && r.total > 0) {
                    val ok = r.survived == r.total
                    Surface(
                        color = if (ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            stringResource(R.string.lab_survived, r.survived, r.total), color = Color.White,
                            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text("  ${r.millis} ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
            Spacer(Modifier.height(8.dp))
            if (r.error != null) Text(r.error, color = MaterialTheme.colorScheme.error)
            else SelectionContainer { Text(r.text, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}
