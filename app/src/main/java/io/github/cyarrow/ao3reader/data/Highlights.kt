package io.github.cyarrow.ao3reader.data

import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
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
    private val json = Json { ignoreUnknownKeys = true }
    private val store = JsonStore<List<Highlight>>(
        File(context.filesDir, "highlights.json"), emptyList(), json::decodeFromString, json::encodeToString,
    )
    val all: StateFlow<List<Highlight>> = store.state

    fun add(h: Highlight) = store.update { it + h }
    fun remove(id: String) = store.update { list -> list.filter { it.id != id } }
}
