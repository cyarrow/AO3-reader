package io.github.cyarrow.ao3reader.translate

/**
 * A user glossary entry: [source] (e.g. "Heeseung") is always rendered as [target] (e.g. "李羲承").
 * Entries whose source contains CJK are treated as post-translation fixes (e.g. "熙勝" -> "羲承").
 */
data class GlossaryEntry(val source: String, val target: String, val caseSensitive: Boolean = false) {
    val isPostFix: Boolean get() = source.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
}

/** How placeholder tokens look; machine translation keeps some shapes intact better than others. */
enum class PlaceholderStyle(val label: String) {
    DoubleBracket("⟦1⟧"),
    Square("[1]"),
    Curly("{1}"),
    Hash("#1#"),
    Letters("ZQX1"),
    Underscore("__1__"),

    /** XML tag for engines with tag handling (DeepL): kept verbatim and placed naturally in the sentence. */
    Xml("<x i=\"1\"/>");

    fun token(n: Int): String = when (this) {
        DoubleBracket -> "⟦$n⟧"
        Square -> "[$n]"
        Curly -> "{$n}"
        Hash -> "#$n#"
        Letters -> "ZQX$n"
        Underscore -> "__${n}__"
        Xml -> "<x i=\"$n\"/>"
    }

    /** Tolerant pattern for finding the token after translation (spaces or full-width variants may appear). */
    fun pattern(n: Int): Regex = when (this) {
        DoubleBracket -> Regex("""[⟦\[【［]\s*$n\s*[⟧\]】］]""")
        Square -> Regex("""[\[【［]\s*$n\s*[\]】］]""")
        Curly -> Regex("""[{｛]\s*$n\s*[}｝]""")
        Hash -> Regex("""[#＃]\s*$n\s*[#＃]""")
        Letters -> Regex("""(?i)Z\s*Q\s*X\s*$n(?!\d)""")
        Underscore -> Regex("""_{1,2}\s*$n\s*_{1,2}""")
        Xml -> Regex("""<x\s+i\s*=\s*"$n"\s*/?>(\s*</x>)?""")
    }
}

/** Source text with glossary terms swapped for placeholders, and how to put the targets back. */
data class Protected(val text: String, val targets: List<String>, val style: PlaceholderStyle) {
    /** Restores targets; returns the result and how many distinct placeholders survived translation. */
    fun restore(translated: String): Restored {
        var out = translated
        var survived = 0
        targets.forEachIndexed { i, target ->
            val pattern = style.pattern(i + 1)
            if (pattern.containsMatchIn(out)) survived++
            out = pattern.replace(out) { target }
        }
        return Restored(out, survived, targets.size)
    }
}

data class Restored(val text: String, val survived: Int, val total: Int) {
    val allSurvived: Boolean get() = survived == total
}

object GlossaryEngine {
    /** Parses lines like "Heeseung = 李羲承" (also "=>", "→", tab). Blank lines and "#" comments are ignored. */
    fun parse(text: String): List<GlossaryEntry> = text.lines().mapNotNull { line ->
        val l = line.trim()
        if (l.isEmpty() || l.startsWith("#")) return@mapNotNull null
        val parts = l.split(Regex("""\s*(=>|→|=|\t)\s*"""), limit = 2)
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) null
        else GlossaryEntry(parts[0].trim(), parts[1].trim())
    }

    /**
     * Replaces glossary sources in [text] with numbered placeholders. Longest terms first so
     * "Lee Heeseung" wins over "Heeseung"; whole words only so "Jay" never matches "Jayden";
     * possessives ("Heeseung's") keep the name and become "的" after translation naturally.
     */
    fun protect(text: String, entries: List<GlossaryEntry>, style: PlaceholderStyle): Protected {
        val pre = entries.filter { !it.isPostFix }.sortedByDescending { it.source.length }
        var out = text
        val targets = mutableListOf<String>()
        for (e in pre) {
            val options = if (e.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            val regex = Regex("""(?<![\p{L}\p{N}])${Regex.escape(e.source)}(?![\p{L}\p{N}])""", options)
            if (!regex.containsMatchIn(out)) continue
            val existing = targets.indexOf(e.target)
            val n = if (existing >= 0) existing + 1 else { targets += e.target; targets.size }
            out = regex.replace(out) { style.token(n) }
        }
        return Protected(out, targets, style)
    }

    private val cjkGap = Regex("(?<=[\\p{IsHan}\\u3000-\\u303F\\uFF00-\\uFFEF])[ \\t]+(?=[\\p{IsHan}\\u3000-\\u303F\\uFF00-\\uFFEF])")

    /** Removes spaces left between Chinese characters (names restored where English had spaces around them). */
    fun tidySpacing(text: String): String = cjkGap.replace(text, "")

    /** Escapes text for engines that parse XML (so story text with < or & is never taken for markup). */
    fun escapeXml(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun unescapeXml(text: String): String =
        text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    /** Applies CJK-side fixes such as "熙勝" -> "羲承" after translation. */
    fun postFix(text: String, entries: List<GlossaryEntry>): String =
        entries.filter { it.isPostFix }.sortedByDescending { it.source.length }
            .fold(text) { acc, e -> acc.replace(e.source, e.target) }
}
