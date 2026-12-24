package io.github.cyarrow.ao3reader.translate

import android.content.Context
import io.github.cyarrow.ao3reader.data.JsonStore
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Glossaries as editable text ("English = 中文" per line): one general list plus one per fandom.
 * Translating a work applies the general list and the lists of all its fandoms.
 */
class GlossaryStore(context: Context) {
    companion object { const val GENERAL = "" }

    private val json = Json { ignoreUnknownKeys = true }
    private val store = JsonStore<Map<String, String>>(
        File(context.filesDir, "glossaries.json"),
        mapOf(GENERAL to "# 通用詞彙（每行一個：英文 = 中文）\nhyung = 哥\nnoona = 姐姐\n"),
        json::decodeFromString, json::encodeToString,
    )
    /** Fandom name (or [GENERAL]) to glossary text. */
    val lists: StateFlow<Map<String, String>> = store.state

    fun text(fandom: String): String = lists.value[fandom].orEmpty()

    fun save(fandom: String, text: String) = store.update {
        if (text.isBlank() && fandom != GENERAL) it - fandom else it + (fandom to text)
    }

    /** Entries that apply to a work: fandom lists first (more specific), then the general list. */
    fun entriesFor(fandoms: List<String>): List<GlossaryEntry> =
        (fandoms.map { text(it) } + text(GENERAL)).flatMap { GlossaryEngine.parse(it) }.distinctBy { it.source.lowercase() }

    /**
     * Names from the work's character and relationship tags that have no glossary entry yet, as
     * suggestions to fill in ("Sim Jaeyun | Jake" gives "Sim Jaeyun" and "Jake").
     */
    fun missingNames(fandoms: List<String>, characters: List<String>, relationships: List<String>): List<String> {
        val known = entriesFor(fandoms).map { it.source.lowercase() }.toSet()
        val names = (characters + relationships.flatMap { it.split('/', '&') })
            .flatMap { it.split('|') }
            .map { it.replace(Regex("""\(.*?\)"""), "").replace(Regex("""\s*-\s*Relationship$"""), "").trim() }
            .filter { it.isNotEmpty() && it.length <= 40 && it.any { c -> c.isLetter() && c.code < 0x3000 } }
        // Also offer given names alone ("Lee Heeseung" -> "Heeseung"), since stories mostly use those.
        val withGiven = names.flatMap { n -> listOf(n) + n.split(' ').drop(1).filter { it.length > 1 } }
        return withGiven.distinctBy { it.lowercase() }.filter { it.lowercase() !in known }
    }
}
