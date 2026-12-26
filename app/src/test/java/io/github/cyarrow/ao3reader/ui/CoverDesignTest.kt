package io.github.cyarrow.ao3reader.ui

import io.github.cyarrow.ao3reader.data.LibraryEntry
import io.github.cyarrow.ao3reader.ui.common.Cloth
import io.github.cyarrow.ao3reader.ui.common.Motif
import io.github.cyarrow.ao3reader.ui.common.assignCloths
import io.github.cyarrow.ao3reader.ui.common.coverDesign
import io.github.cyarrow.ao3reader.ui.common.coverTitleScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverDesignTest {
    @Test fun sameFandomSharesClothAndSameShipSharesMotif() {
        val a = coverDesign(listOf("Sherlock Holmes"), listOf("A/B"), listOf("x"))
        val b = coverDesign(listOf("sherlock holmes ", "Other"), listOf("C/D"), listOf("y"))
        val c = coverDesign(listOf("西遊記"), listOf("A/B"), listOf("z"))
        assertEquals(a.cloth, b.cloth)
        assertEquals(a.motif, c.motif)
    }

    @Test fun missingTagsStillGiveACover() {
        assertEquals(coverDesign(emptyList(), emptyList(), emptyList()), coverDesign(emptyList(), emptyList(), emptyList()))
    }

    @Test fun choicesSpreadOverEveryClothAndMotif() {
        val designs = (1..400).map { coverDesign(listOf("Fandom $it"), listOf("Ship $it"), emptyList()) }
        assertEquals(Cloth.entries.toSet(), designs.map { it.cloth }.toSet())
        assertEquals(Motif.entries.toSet(), designs.map { it.motif }.toSet())
        assertTrue(designs.groupingBy { it.cloth }.eachCount().values.max() < 80)
    }

    private fun entry(id: Int, fandom: String) =
        LibraryEntry(id.toLong(), "t", emptyList(), 1, fandoms = listOf(fandom), addedAt = id.toLong())

    @Test fun fandomsInTheLibraryDoNotShareACloth() {
        val library = (1..Cloth.entries.size).map { entry(it, "Fandom $it") }
        assertEquals(Cloth.entries.toSet(), assignCloths(library).values.toSet())
        // One fandom too many still gets a cloth, and adding works never recolors earlier fandoms.
        val more = assignCloths(library + entry(99, "One More"))
        assertEquals(Cloth.entries.size + 1, more.size)
        assignCloths(library.take(5)).forEach { (fandom, cloth) -> assertEquals(cloth, more[fandom]) }
    }

    @Test fun longerTitlesGetSmallerType() {
        assertTrue(coverTitleScale("紅樓夜話") > coverTitleScale("一切都是從那個下著大雨的夜晚開始"))
        assertTrue(coverTitleScale("Summer Rain") >= coverTitleScale("夏日的雨下了整整一個月"))
    }
}
