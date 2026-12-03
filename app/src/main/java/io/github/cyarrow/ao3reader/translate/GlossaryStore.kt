package io.github.cyarrow.ao3reader.translate

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Glossaries as editable text ("English = 中文" per line): one general list plus one per fandom.
 * Translating a work applies the general list and the lists of all its fandoms.
 */
class GlossaryStore(context: Context) {
    companion object { const val GENERAL = "" }

    private val file = File(context.filesDir, "glossaries.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val _lists = MutableStateFlow(load())
    /** Fandom name (or [GENERAL]) to glossary text. */
    val lists: StateFlow<Map<String, String>> = _lists.asStateFlow()

    private fun load(): Map<String, String> =
        runCatching { json.decodeFromString<Map<String, String>>(file.readText()) }.getOrDefault(
            mapOf(GENERAL to "# 通用詞彙（每行一個：英文 = 中文）\nhyung = 哥\nnoona = 姐姐\n")
        )

    fun text(fandom: String): String = _lists.value[fandom].orEmpty()

    fun save(fandom: String, text: String) {
        _lists.value = if (text.isBlank() && fandom != GENERAL) _lists.value - fandom else _lists.value + (fandom to text)
        file.writeText(json.encodeToString(_lists.value))
    }

    /** Entries that apply to a work: fandom lists first (more specific), then the general list. */
    fun entriesFor(fandoms: List<String>): List<GlossaryEntry> =
        (fandoms.map { text(it) } + text(GENERAL)).flatMap { GlossaryEngine.parse(it) }.distinctBy { it.source.lowercase() }

    /** A short fingerprint so cached translations can tell when the glossary changed. */
    fun fingerprint(fandoms: List<String>): String = entriesFor(fandoms).joinToString("|") { "${it.source}=${it.target}" }.hashCode().toString(16)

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
