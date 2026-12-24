package io.github.cyarrow.ao3reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.data.BlockRef
import io.github.cyarrow.ao3reader.data.Highlight
import io.github.cyarrow.ao3reader.data.HighlightColor
import io.github.cyarrow.ao3reader.data.HighlightStore

/**
 * Long-press panel for one paragraph: drag to choose the words (the whole paragraph by default), pick a
 * color, add a note, or copy. Existing highlights on the paragraph are listed for editing or removal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HighlightSheet(
    store: HighlightStore,
    workId: Long,
    chapter: Int,
    ref: BlockRef,
    paragraph: String,
    existing: List<Highlight>,
    colors: ReaderColors,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var field by remember { mutableStateOf(TextFieldValue(paragraph, TextRange(0, paragraph.length))) }
    var color by remember { mutableStateOf(existing.lastOrNull()?.color ?: HighlightColor.Yellow) }
    var note by remember { mutableStateOf("") }

    val range = field.selection.let { if (it.collapsed) TextRange(0, paragraph.length) else TextRange(it.min, it.max) }
    val selectedText = paragraph.substring(range.start.coerceIn(0, paragraph.length), range.end.coerceIn(0, paragraph.length))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = lerp(colors.background, colors.text, 0.05f),
        contentColor = colors.text,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).imePadding()) {
            Text(stringResource(R.string.highlight_title), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.highlight_hint), color = colors.secondary, fontSize = 13.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
            // Read-only field: the system selection handles let you pick exactly which words to mark.
            OutlinedTextField(
                value = field, onValueChange = { field = it.copy(text = paragraph) }, readOnly = true,
                modifier = Modifier.fillMaxWidth(), textStyle = TextStyle(fontSize = 16.sp, lineHeight = 26.sp, color = colors.text),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                HighlightColor.entries.forEach { c ->
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(Color(c.argb))
                            .border(if (c == color) 3.dp else 0.dp, colors.text, CircleShape)
                            .clickable { color = c },
                        contentAlignment = Alignment.Center,
                    ) { if (c == color) Icon(Icons.Filled.Check, null, tint = Color(0xFF1B1916), modifier = Modifier.size(18.dp)) }
                }
            }
            OutlinedTextField(
                value = note, onValueChange = { note = it }, label = { Text(stringResource(R.string.highlight_note)) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp), minLines = 2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
                Button(onClick = {
                    store.add(Highlight(workId = workId, chapter = chapter, ref = ref, start = range.start, end = range.end,
                        color = color, note = note.trim(), text = selectedText))
                    onDismiss()
                }, modifier = Modifier.weight(1f).height(48.dp)) { Text(stringResource(R.string.highlight_save)) }
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(selectedText)); onDismiss() }, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.highlight_copy))
                }
            }

            if (existing.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 16.dp), color = colors.secondary.copy(alpha = 0.2f))
                Text(stringResource(R.string.highlight_existing), color = colors.secondary, fontSize = 13.sp)
                existing.forEach { h ->
                    HighlightRow(h, colors, onDelete = { store.remove(h.id) })
                }
            }
        }
    }
}

@Composable
fun HighlightRow(h: Highlight, colors: ReaderColors, onDelete: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(40.dp).background(Color(h.color.argb)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(h.text, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, color = colors.text)
            if (h.note.isNotBlank()) Text(h.note, fontSize = 13.sp, color = colors.secondary, modifier = Modifier.padding(top = 2.dp))
        }
        if (onDelete != null) IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, stringResource(R.string.remove), tint = colors.secondary)
        }
    }
}
