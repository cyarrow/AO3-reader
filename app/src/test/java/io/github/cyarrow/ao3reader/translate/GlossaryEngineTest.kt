package io.github.cyarrow.ao3reader.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlossaryEngineTest {
    private val glossary = GlossaryEngine.parse(
        """
        # members
        Lee Heeseung = 李羲承
        Heeseung = 李羲承
        Jake => 沈載倫
        Jay = 朴綜星
        hyung → 哥
        熙勝 = 羲承
        """.trimIndent()
    )

    @Test fun parsesLines() {
        assertEquals(6, glossary.size)
        assertEquals(GlossaryEntry("Jake", "沈載倫"), glossary[2])
        assertTrue(glossary.last().isPostFix)
    }

    @Test fun protectsWholeWordsLongestFirst() {
        val p = GlossaryEngine.protect("Lee Heeseung met Jake. Heeseung's hyung, not Jayden, called Jay.", glossary, PlaceholderStyle.DoubleBracket)
        // Numbers follow processing order (longest terms first); the same target reuses its number.
        assertEquals("⟦1⟧ met ⟦3⟧. ⟦1⟧'s ⟦2⟧, not Jayden, called ⟦4⟧.", p.text)
        assertEquals(listOf("李羲承", "哥", "沈載倫", "朴綜星"), p.targets)
    }

    @Test fun caseInsensitiveByDefault() {
        val p = GlossaryEngine.protect("JAKE and jake", glossary, PlaceholderStyle.Square)
        assertEquals("[1] and [1]", p.text)
    }

    @Test fun restoresTolerantlyAndCountsSurvivors() {
        val p = GlossaryEngine.protect("Heeseung smiled at Jake.", glossary, PlaceholderStyle.DoubleBracket)
        // Machine translation added spaces and full-width brackets around one token, and lost the other.
        val r = p.restore("【 1 】微笑了。")
        assertEquals("李羲承微笑了。", r.text)
        assertEquals(1, r.survived)
        assertFalse(r.allSurvived)
    }

    @Test fun lettersStyleDoesNotTouchLongerNumbers() {
        val p = Protected("", List(12) { "T$it" }, PlaceholderStyle.Letters)
        assertEquals("T0 T11", p.restore("ZQX1 ZQX12").text)
    }

    @Test fun tidiesSpacesBetweenChinese() {
        assertEquals("李羲承對着沈載倫微笑了。", GlossaryEngine.tidySpacing("李羲承 對着 沈載倫微笑了。"))
        assertEquals("他說：「Jake 來了」", GlossaryEngine.tidySpacing("他說 ：「Jake 來了」"))
    }

    @Test fun postFixesChineseSide() {
        assertEquals("李羲承說", GlossaryEngine.postFix("李熙勝說", glossary))
    }
}
