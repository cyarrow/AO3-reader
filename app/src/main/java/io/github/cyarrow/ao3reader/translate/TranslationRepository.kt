package io.github.cyarrow.ao3reader.translate

import android.content.Context
import android.util.Log
import io.github.cyarrow.ao3reader.data.writeAtomically
import io.github.cyarrow.ao3reader.ao3.Block
import io.github.cyarrow.ao3reader.ao3.Work
import io.github.cyarrow.ao3reader.reader.parseChapterHeading
import io.github.cyarrow.ao3reader.text.ChineseConverter
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How a work is shown: original text, translation only, or each paragraph followed by its translation. */
@Serializable
enum class TranslationMode { Off, Translated, Bilingual }

/** A translated chapter, aligned 1:1 with the chapter's blocks so positions and pagination stay stable. */
@Serializable
data class ChapterTranslation(
    val engine: String,
    val title: String,
    val summary: List<String>,
    val notes: List<String>,
    val body: List<String>,
    val endNotes: List<String>,
)

/**
 * Translates chapters through the selected engine with glossary protection, converts the result to
 * Traditional Chinese, and caches it on disk per work and chapter.
 */
class TranslationRepository(
    context: Context,
    private val engines: Map<String, TranslationEngine>,
    private val glossary: GlossaryStore,
    private val converter: suspend () -> ChineseConverter,
) {
    private val root = File(context.filesDir, "translations")
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inflight = HashMap<String, Deferred<ChapterTranslation>>()

    fun engine(id: String): TranslationEngine = engines[id] ?: engines.getValue("mlkit")

    private fun file(workId: Long, chapter: Int) = File(File(root, workId.toString()), "$chapter.json")

    suspend fun cached(workId: Long, chapter: Int, engineId: String): ChapterTranslation? = withContext(Dispatchers.IO) {
        val f = file(workId, chapter)
        if (!f.exists()) null
        else runCatching { json.decodeFromString<ChapterTranslation>(f.readText()) }.getOrNull()?.takeIf { it.engine == engineId }
    }

    /** Forgets a work's translations (e.g. after its glossary changed). */
    fun clear(workId: Long) {
        File(root, workId.toString()).deleteRecursively()
    }

    suspend fun translate(work: Work, chapter: Int, engineId: String, taiwan: Boolean): ChapterTranslation {
        cached(work.id, chapter, engineId)?.let { return it }
        val key = "${work.id}/$chapter/$engineId"
        val job = synchronized(inflight) {
            inflight[key] ?: scope.async {
                try {
                    doTranslate(work, chapter, engineId, taiwan).also { result ->
                        try {
                            file(work.id, chapter).writeAtomically(json.encodeToString(ChapterTranslation.serializer(), result))
                        } catch (e: IOException) {
                            // Show the translation anyway: DeepL quota was already spent on it.
                            Log.w("Translation", "Cannot save translation", e)
                        }
                    }
                } finally {
                    synchronized(inflight) { inflight.remove(key) }
                }
            }.also { inflight[key] = it }
        }
        return job.await()
    }

    private suspend fun doTranslate(work: Work, index: Int, engineId: String, taiwan: Boolean): ChapterTranslation {
        val ch = work.chapters[index]
        val entries = glossary.entriesFor(work.fandoms)
        val conv = converter()
        val engine = engine(engineId)
        // ML Kit: ZQX1-style tokens (picked from the on-device test). DeepL: XML tags it keeps verbatim.
        val style = engine.placeholderStyle
        val xml = style == PlaceholderStyle.Xml

        // One flat list so the engine can batch: title, then every block of the chapter.
        // Translate only the title part of "Chapter 3: Title"; the chapter number is rendered by the app.
        val heading = parseChapterHeading(ch.title)
        val sections = listOf(listOf(Block(Block.Kind.Paragraph, heading.title)), ch.summary, ch.notes, ch.body, ch.endNotes)
        val texts = sections.flatten().map { it.text }
        val protectedTexts = texts.map {
            if (it.isBlank()) null else GlossaryEngine.protect(if (xml) GlossaryEngine.escapeXml(it) else it, entries, style)
        }
        val toSend = protectedTexts.mapNotNull { it?.text }
        val translated = if (toSend.isEmpty()) emptyList() else engine.translate(toSend)
        // A short answer would shift every following paragraph, and would be cached that way.
        if (translated.size != toSend.size) throw IOException("Incomplete translation (${translated.size}/${toSend.size})")

        var k = 0
        val results = protectedTexts.map { p ->
            if (p == null) "" else {
                val raw = translated[k++]
                val restored = p.restore(conv.toTraditional(raw, taiwan)).text
                GlossaryEngine.tidySpacing(GlossaryEngine.postFix(if (xml) GlossaryEngine.unescapeXml(restored) else restored, entries))
            }
        }
        var i = 0
        fun take(n: Int) = results.subList(i, i + n).also { i += n }
        val translatedTitle = take(1).first()
        val title = when {
            heading.number == null -> translatedTitle
            translatedTitle.isBlank() -> ch.title
            else -> "Chapter ${heading.number}: $translatedTitle"
        }
        return ChapterTranslation(
            engine = engine.id,
            title = title,
            summary = take(ch.summary.size),
            notes = take(ch.notes.size),
            body = take(ch.body.size),
            endNotes = take(ch.endNotes.size),
        )
    }
}
