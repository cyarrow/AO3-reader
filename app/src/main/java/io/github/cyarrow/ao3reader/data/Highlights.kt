package io.github.cyarrow.ao3reader.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Where a paragraph lives in a chapter: "body", "summary", "notes" or "endNotes", and its index there. */
@Serializable
data class BlockRef(val section: String, val index: Int)

@Serializable
enum class HighlightColor(val argb: Long) {
    Yellow(0xFFFFD84D), Green(0xFF8FD694), Blue(0xFF8CC8FF), Pink(0xFFFF9EC4)
}

/** A highlighted range [start, end) of a paragraph's text, with an optional note. */
@Serializable
data class Highlight(
    val id: String = UUID.randomUUID().toString(),
    val workId: Long,
    val chapter: Int,
    val ref: BlockRef,
    val start: Int,
    val end: Int,
    val color: HighlightColor = HighlightColor.Yellow,
    val note: String = "",
    /** The highlighted text when it was made, for lists and copying. */
    val text: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

class HighlightStore(context: Context) {
    private val file = File(context.filesDir, "highlights.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _all = MutableStateFlow(
        runCatching { json.decodeFromString<List<Highlight>>(file.readText()) }.getOrDefault(emptyList())
    )
    val all: StateFlow<List<Highlight>> = _all.asStateFlow()

    fun forWork(workId: Long): List<Highlight> = _all.value.filter { it.workId == workId }

    fun add(h: Highlight) = change { it + h }
    fun update(h: Highlight) = change { list -> list.map { if (it.id == h.id) h else it } }
    fun remove(id: String) = change { list -> list.filter { it.id != id } }
    fun removeWork(workId: Long) = change { list -> list.filter { it.workId != workId } }

    private fun change(f: (List<Highlight>) -> List<Highlight>) {
        _all.update(f)
        val snapshot = _all.value
        scope.launch {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(snapshot))
            tmp.renameTo(file)
        }
    }
}
