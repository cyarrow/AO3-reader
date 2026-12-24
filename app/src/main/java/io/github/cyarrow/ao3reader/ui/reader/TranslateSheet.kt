package io.github.cyarrow.ao3reader.ui.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cyarrow.ao3reader.AppContainer
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.ao3.Work
import io.github.cyarrow.ao3reader.translate.GlossaryStore
import io.github.cyarrow.ao3reader.translate.TranslationMode
import io.github.cyarrow.ao3reader.ui.common.errorMessage
import kotlinx.coroutines.launch

/** Reader panel: translation mode, engine status, and filling in names for this work's fandom glossary. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslateSheet(
    container: AppContainer,
    vm: ReaderViewModel,
    work: Work,
    chapter: Int,
    mode: TranslationMode,
    colors: ReaderColors,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val settings by container.readerPrefs.settings.collectAsState(initial = null)
    val engineId = settings?.translationEngine ?: "mlkit"
    val translating by vm.translating.collectAsState()
    val translations by vm.translations.collectAsState()
    val error by vm.translationError.collectAsState()
    val glossaries by container.glossaries.lists.collectAsState()
    var engineReady by remember { mutableStateOf<Boolean?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(engineId) { engineReady = container.translations.engine(engineId).isReady() }

    val fandom = work.fandoms.firstOrNull() ?: GlossaryStore.GENERAL
    val suggestions = remember(glossaries, work.id) {
        container.glossaries.missingNames(work.fandoms, work.characters, work.relationships).take(12)
    }
    val filled = remember { mutableStateMapOf<String, String>() }
    var fullText by remember(fandom, glossaries) { mutableStateOf(container.glossaries.text(fandom)) }

    fun saveGlossary(text: String) {
        container.glossaries.save(fandom, text)
        vm.glossaryChanged(chapter)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = lerp(colors.background, colors.text, 0.05f),
        contentColor = colors.text,
        scrimColor = Color.Transparent,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).imePadding()) {
            Text(stringResource(R.string.translate), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (work.language.contains("中文")) {
                Text(stringResource(R.string.translate_already_chinese), color = colors.secondary, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp))
            }

            // Mode
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                val modes = listOf(
                    TranslationMode.Off to R.string.translate_mode_off,
                    TranslationMode.Translated to R.string.translate_mode_translated,
                    TranslationMode.Bilingual to R.string.translate_mode_bilingual,
                )
                modes.forEachIndexed { i, (m, label) ->
                    SegmentedButton(selected = mode == m, onClick = { vm.setTranslationMode(m) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(stringResource(label)) }
                }
            }

            // Engine and status
            Text(
                stringResource(R.string.translate_engine_line,
                    stringResource(if (engineId == "deepl") R.string.translate_engine_deepl else R.string.translate_engine_mlkit)),
                color = colors.secondary, fontSize = 13.sp,
            )
            when {
                engineReady == false && engineId == "mlkit" -> {
                    Text(stringResource(R.string.translate_pack_missing), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    Button(onClick = {
                        downloading = true; downloadError = null
                        scope.launch {
                            runCatching { container.mlKit.downloadModel(wifiOnly = false) }
                                .onSuccess { engineReady = true; if (mode != TranslationMode.Off) vm.ensureTranslated(chapter) }
                                .onFailure { downloadError = it.message }
                            downloading = false
                        }
                    }, enabled = !downloading, modifier = Modifier.padding(top = 6.dp)) {
                        if (downloading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(stringResource(R.string.translate_download))
                    }
                    downloadError?.let { Text(it, color = colors.accent, fontSize = 13.sp) }
                }
                engineReady == false && engineId == "deepl" ->
                    Text(stringResource(R.string.translate_deepl_missing), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                chapter in translating -> Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.translate_in_progress), fontSize = 14.sp)
                }
                error != null && chapter !in translations ->
                    Text(stringResource(R.string.translate_failed, errorMessage(error!!)), color = colors.accent, fontSize = 14.sp,
                        modifier = Modifier.padding(top = 6.dp))
                chapter in translations ->
                    Text(stringResource(R.string.translate_done), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            }
            if (mode != TranslationMode.Off && engineReady == true) {
                TextButton(onClick = { vm.ensureTranslated(chapter, force = true) }) { Text(stringResource(R.string.translate_retranslate)) }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.secondary.copy(alpha = 0.2f))

            // Glossary for this fandom
            Text(stringResource(R.string.translate_glossary_title, fandom.ifEmpty { stringResource(R.string.glossary_general) }),
                fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(stringResource(R.string.translate_glossary_hint), color = colors.secondary, fontSize = 13.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            if (suggestions.isNotEmpty() && !editing) {
                suggestions.forEach { name ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        OutlinedTextField(
                            value = filled[name].orEmpty(), onValueChange = { filled[name] = it },
                            placeholder = { Text(stringResource(R.string.translate_name_placeholder)) },
                            singleLine = true, modifier = Modifier.weight(1f),
                        )
                    }
                }
                Button(
                    onClick = {
                        val lines = filled.filter { it.value.isNotBlank() }.map { "${it.key} = ${it.value.trim()}" }
                        if (lines.isNotEmpty()) {
                            val current = container.glossaries.text(fandom).trimEnd()
                            saveGlossary((if (current.isEmpty()) "" else current + "\n") + lines.joinToString("\n") + "\n")
                            filled.clear()
                        }
                    },
                    enabled = filled.values.any { it.isNotBlank() },
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text(stringResource(R.string.translate_save_names)) }
            }
            if (editing) {
                OutlinedTextField(fullText, { fullText = it }, minLines = 6, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { saveGlossary(fullText); editing = false }) { Text(stringResource(R.string.action_save)) }
                    OutlinedButton(onClick = { editing = false }) { Text(stringResource(R.string.cancel)) }
                }
            } else {
                TextButton(onClick = { editing = true }) { Text(stringResource(R.string.translate_edit_glossary)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
