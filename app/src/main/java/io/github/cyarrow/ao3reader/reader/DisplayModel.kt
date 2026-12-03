package io.github.cyarrow.ao3reader.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.cyarrow.ao3reader.ao3.Block
import io.github.cyarrow.ao3reader.ao3.StyleSpan
import io.github.cyarrow.ao3reader.ao3.Work

/** A renderable unit in the reader. Both scroll and page modes render exactly these. */
data class DisplayBlock(val type: Type, val text: AnnotatedString, val center: Boolean = false) {
    enum class Type { ChapterNumber, ChapterTitle, Label, Meta, Body, Quote, Heading, Divider }
}

data class DisplayChapter(val index: Int, val title: String, val blocks: List<DisplayBlock>) {
    val charCount: Int = blocks.sumOf { it.text.length }
}

data class DisplayLabels(
    val summary: String,
    val notes: String,
    val endNotes: String,
    val workNotes: String,
    val workEndNotes: String,
    val chapterNumber: (Int) -> String = { "Chapter $it" },
    val downloading: String = "Downloading…",
)

fun Block.toAnnotated(): AnnotatedString = buildAnnotatedString {
    append(text)
    for (s in spans) {
        val style = when (s.style) {
            StyleSpan.Style.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
            StyleSpan.Style.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
            StyleSpan.Style.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
            StyleSpan.Style.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        }
        addStyle(style, s.start.coerceIn(0, text.length), s.end.coerceIn(0, text.length))
    }
}

private fun Block.toDisplay(meta: Boolean): DisplayBlock = when (kind) {
    Block.Kind.Divider -> DisplayBlock(DisplayBlock.Type.Divider, AnnotatedString(""))
    Block.Kind.Heading -> DisplayBlock(DisplayBlock.Type.Heading, toAnnotated(), center)
    Block.Kind.Quote -> DisplayBlock(if (meta) DisplayBlock.Type.Meta else DisplayBlock.Type.Quote, toAnnotated(), center)
    Block.Kind.Paragraph -> DisplayBlock(if (meta) DisplayBlock.Type.Meta else DisplayBlock.Type.Body, toAnnotated(), center)
}

/** Optional translation layer for [buildDisplay]. */
class DisplayTranslation(
    val mode: io.github.cyarrow.ao3reader.translate.TranslationMode,
    val chapters: Map<Int, io.github.cyarrow.ao3reader.translate.ChapterTranslation>,
    /** Color for translated lines in bilingual mode. */
    val bilingualColor: androidx.compose.ui.graphics.Color,
)

/**
 * Replaces (or, bilingual, follows) each block's text with its translation. The block count never changes,
 * so reading positions and pagination keep working when the mode is switched.
 */
private fun translated(blocks: List<Block>, texts: List<String>?, t: DisplayTranslation?): List<Block> {
    if (t == null || texts == null || t.mode == io.github.cyarrow.ao3reader.translate.TranslationMode.Off) return blocks
    return blocks.mapIndexed { i, b ->
        val tr = texts.getOrNull(i).orEmpty()
        when {
            b.kind == Block.Kind.Divider || tr.isBlank() -> b
            t.mode == io.github.cyarrow.ao3reader.translate.TranslationMode.Translated -> b.copy(text = tr, spans = emptyList())
            else -> b // bilingual handled at display time to color the translation
        }
    }
}

private fun bilingual(block: DisplayBlock, tr: String?, color: androidx.compose.ui.graphics.Color): DisplayBlock {
    if (tr.isNullOrBlank() || block.type == DisplayBlock.Type.Divider) return block
    val text = buildAnnotatedString {
        append(block.text)
        append("\n")
        pushStyle(SpanStyle(color = color))
        append(tr)
        pop()
    }
    return block.copy(text = text)
}

fun buildDisplay(work: Work, showNotes: Boolean, labels: DisplayLabels, translation: DisplayTranslation? = null): List<DisplayChapter> =
    work.chapters.mapIndexed { i, original ->
        val tr = translation?.chapters?.get(i)
        val isBilingual = translation?.mode == io.github.cyarrow.ao3reader.translate.TranslationMode.Bilingual && tr != null
        val ch = if (tr == null) original else original.copy(
            title = if (translation.mode == io.github.cyarrow.ao3reader.translate.TranslationMode.Translated && tr.title.isNotBlank()) tr.title else original.title,
            summary = translated(original.summary, tr.summary, translation),
            notes = translated(original.notes, tr.notes, translation),
            body = translated(original.body, tr.body, translation),
            endNotes = translated(original.endNotes, tr.endNotes, translation),
        )
        fun Block.show(meta: Boolean, trText: String?): DisplayBlock {
            val d = toDisplay(meta)
            return if (isBilingual) bilingual(d, trText, translation!!.bilingualColor) else d
        }
        val blocks = mutableListOf<DisplayBlock>()
        val heading = parseChapterHeading(ch.title)
        val title = chapterListTitle(ch.title, labels.chapterNumber, work.title)
        if (heading.number != null && heading.title.isNotEmpty()) {
            blocks += DisplayBlock(DisplayBlock.Type.ChapterNumber, AnnotatedString(labels.chapterNumber(heading.number)), center = true)
            blocks += DisplayBlock(DisplayBlock.Type.ChapterTitle, AnnotatedString(heading.title), center = true)
        } else {
            blocks += DisplayBlock(DisplayBlock.Type.ChapterTitle, AnnotatedString(title), center = true)
        }
        fun section(label: String, content: List<Block>, trTexts: List<String>? = null) {
            if (!showNotes || content.isEmpty()) return
            blocks += DisplayBlock(DisplayBlock.Type.Label, AnnotatedString(label))
            content.forEachIndexed { k, b -> blocks += b.show(meta = true, trText = trTexts?.getOrNull(k)) }
        }
        if (i == 0) section(labels.workNotes, work.notes)
        section(labels.summary, ch.summary, tr?.summary)
        section(labels.notes, ch.notes, tr?.notes)
        if (blocks.size > 1) blocks += DisplayBlock(DisplayBlock.Type.Divider, AnnotatedString(""))
        if (ch.body.isEmpty() && work.partial) {
            blocks += DisplayBlock(DisplayBlock.Type.Meta, AnnotatedString(labels.downloading), center = true)
        }
        ch.body.forEachIndexed { k, b -> blocks += b.show(meta = false, trText = tr?.body?.getOrNull(k)) }
        section(labels.endNotes, ch.endNotes, tr?.endNotes)
        if (i == work.chapters.lastIndex) section(labels.workEndNotes, work.endNotes)
        DisplayChapter(i, title, blocks)
    }
