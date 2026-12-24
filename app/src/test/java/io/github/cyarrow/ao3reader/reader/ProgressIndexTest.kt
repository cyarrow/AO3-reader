package io.github.cyarrow.ao3reader.reader

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressIndexTest {
    private fun chapter(i: Int, vararg lengths: Int) =
        DisplayChapter(i, "c$i", lengths.map { DisplayBlock(DisplayBlock.Type.Body, AnnotatedString("x".repeat(it))) })

    private val chapters = listOf(chapter(0, 10, 30), chapter(1, 20, 40))

    /** The previous O(n) formula, kept here as the reference. */
    private fun slowFraction(c: Int, b: Int, ch: Int): Float {
        val total = chapters.sumOf { it.charCount }
        val before = chapters.take(c).sumOf { it.charCount } + chapters[c].blocks.take(b).sumOf { it.text.length }
        return ((before + ch).toFloat() / total).coerceIn(0f, 1f)
    }

    @Test fun matchesReferenceFormula() {
        val index = ProgressIndex(chapters)
        for (c in chapters.indices) for (b in 0..chapters[c].blocks.size) for (ch in listOf(0, 5)) {
            assertEquals(slowFraction(c, b, ch), index.fraction(c, b, ch, atEnd = false), 1e-6f)
        }
        assertEquals(1f, index.fraction(0, 0, 0, atEnd = true))
    }

    @Test fun minutesLeftInChapter() {
        val index = ProgressIndex(listOf(chapter(0, 400, 401)))
        assertEquals(3, index.minutesLeft(0, 0, 0)) // 801 chars -> 3 minutes (rounded up)
        assertEquals(2, index.minutesLeft(0, 1, 0))
        assertEquals(0, index.minutesLeft(0, 2, 0))
    }
}
