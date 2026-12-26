package io.github.cyarrow.ao3reader.data

import android.content.Context
import android.util.Log
import io.github.cyarrow.ao3reader.ao3.Work
import io.github.cyarrow.ao3reader.translate.TranslationMode
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Simplified → Traditional conversion preference. */
@Serializable
enum class ConvertMode { Auto, On, Off }

@Serializable
data class LibraryEntry(
    val workId: Long,
    val title: String,
    val authors: List<String>,
    val chapterCount: Int,
    val fandoms: List<String> = emptyList(),
    val relationships: List<String> = emptyList(),
    /** AO3 rating, e.g. "Teen And Up Audiences"; empty for works saved before it was recorded, until opened again. */
    val rating: String = "",
    val chapterIndex: Int = 0,
    /** Index into the chapter's display blocks, and character offset inside that block. */
    val blockIndex: Int = 0,
    val charOffset: Int = 0,
    /** Overall progress 0..1, for display only. */
    val fraction: Float = 0f,
    val lastReadAt: Long = 0,
    val convert: ConvertMode? = null,
    /** Chapters text of the saved copy, e.g. "22/?". */
    val savedChapters: String = "",
    /** Chapters text AO3 reported at the last update check. */
    val remoteChapters: String = "",
    val addedAt: Long = 0,
    /** Marked as finished by the reader ("作品讀完了"); stays until reading again from the start. */
    val finished: Boolean = false,
    val translation: TranslationMode = TranslationMode.Off,
) {
    val isFinished: Boolean get() = finished || fraction >= 0.999f

    /** Published chapter count is the number before the slash. */
    val hasUpdate: Boolean get() = remoteChapters.isNotEmpty() &&
        (remoteChapters.substringBefore('/').toIntOrNull() ?: 0) > (savedChapters.substringBefore('/').toIntOrNull() ?: chapterCount)
}

/** Cached works on disk plus reading progress for every work that was opened. */
class Library(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val worksDir = File(context.filesDir, "works")
    private val translationsDir = File(context.filesDir, "translations")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = JsonStore<Map<Long, LibraryEntry>>(
        File(context.filesDir, "library.json"), emptyMap(),
        decode = { text -> json.decodeFromString<List<LibraryEntry>>(text).associateBy { it.workId } },
        encode = { json.encodeToString(it.values.toList()) },
    )
    val entries: StateFlow<Map<Long, LibraryEntry>> = store.state

    fun entry(id: Long): LibraryEntry? = entries.value[id]

    suspend fun cachedWork(id: Long): Work? = withContext(Dispatchers.IO) {
        val f = File(worksDir, "$id.json")
        if (!f.exists()) null else runCatching { json.decodeFromString<Work>(f.readText()) }.getOrNull()
    }

    suspend fun saveWork(work: Work) = withContext(Dispatchers.IO) {
        try {
            File(worksDir, "${work.id}.json").writeAtomically(json.encodeToString(Work.serializer(), work))
        } catch (e: IOException) {
            // A full disk only costs the offline copy; the work can still be read now.
            Log.w("Library", "Cannot save work ${work.id}", e)
        }
        update(work.id) { e ->
            (e ?: LibraryEntry(work.id, work.title, work.authors, work.chapters.size, work.fandoms, addedAt = System.currentTimeMillis()))
                .copy(
                    authors = work.authors, chapterCount = work.chapters.size, fandoms = work.fandoms,
                    relationships = work.relationships, rating = work.rating,
                    savedChapters = work.chaptersText, remoteChapters = "",
                )
        }
    }

    fun update(id: Long, transform: (LibraryEntry?) -> LibraryEntry?) {
        store.update { map ->
            val next = transform(map[id])
            if (next == null) map - id else map + (id to next)
        }
    }

    fun saveProgress(id: Long, chapterIndex: Int, blockIndex: Int, charOffset: Int, fraction: Float) {
        update(id) { e ->
            e?.copy(
                chapterIndex = chapterIndex,
                blockIndex = blockIndex,
                charOffset = charOffset,
                fraction = if (e.finished) maxOf(fraction, e.fraction) else fraction,
                lastReadAt = System.currentTimeMillis(),
            )
        }
    }

    /** Fandoms ordered by how many works in the library belong to them. */
    fun favoriteFandoms(limit: Int = 8): List<String> =
        entries.value.values.flatMap { it.fandoms }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(limit).map { it.key }

    fun markFinished(id: Long, finished: Boolean) {
        update(id) { it?.copy(finished = finished, fraction = if (finished) 1f else it.fraction, lastReadAt = System.currentTimeMillis()) }
    }

    fun remove(id: Long) = removeAll(listOf(id))

    /** Removes the works with their saved text and translations. Highlights and notes are the user's own writing and stay. */
    fun removeAll(ids: Collection<Long>) {
        store.update { it - ids.toSet() }
        scope.launch {
            ids.forEach {
                File(worksDir, "$it.json").delete()
                File(translationsDir, "$it").deleteRecursively()
            }
        }
    }
}
