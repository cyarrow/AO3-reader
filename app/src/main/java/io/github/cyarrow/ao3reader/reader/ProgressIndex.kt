package io.github.cyarrow.ao3reader.reader

/**
 * Prefix sums of character counts, built once per layout of the work, so the reading percentage and
 * time left are O(1) lookups instead of re-adding every paragraph on each scroll frame.
 */
class ProgressIndex(chapters: List<DisplayChapter>) {
    /** blockStarts[c][b] = characters before block b of chapter c (from the start of the work). */
    private val blockStarts: List<IntArray>
    private val chapterEnds: IntArray
    val total: Int

    init {
        var acc = 0
        blockStarts = chapters.map { ch ->
            IntArray(ch.blocks.size + 1).also { arr ->
                ch.blocks.forEachIndexed { i, b -> arr[i] = acc; acc += b.text.length }
                arr[ch.blocks.size] = acc
            }
        }
        chapterEnds = IntArray(chapters.size) { blockStarts[it].last() }
        total = acc.coerceAtLeast(1)
    }

    private fun offset(chapter: Int, block: Int, char: Int): Int {
        val starts = blockStarts.getOrNull(chapter) ?: return 0
        return starts[block.coerceIn(0, starts.size - 1)] + char.coerceAtLeast(0)
    }

    fun fraction(chapter: Int, block: Int, char: Int, atEnd: Boolean): Float =
        if (atEnd) 1f else (offset(chapter, block, char).toFloat() / total).coerceIn(0f, 1f)

    /** Remaining reading time in the chapter (about 400 CJK characters a minute). */
    fun minutesLeft(chapter: Int, block: Int, char: Int): Int {
        val end = chapterEnds.getOrNull(chapter) ?: return 0
        val remaining = (end - offset(chapter, block, char)).coerceAtLeast(0)
        return (remaining + 399) / 400
    }
}
