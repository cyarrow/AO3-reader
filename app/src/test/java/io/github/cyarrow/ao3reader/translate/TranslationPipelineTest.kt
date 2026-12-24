package io.github.cyarrow.ao3reader.translate

import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import io.github.cyarrow.ao3reader.ao3.Block
import io.github.cyarrow.ao3reader.ao3.Chapter
import io.github.cyarrow.ao3reader.ao3.Work
import io.github.cyarrow.ao3reader.reader.DisplayLabels
import io.github.cyarrow.ao3reader.reader.DisplayTranslation
import io.github.cyarrow.ao3reader.reader.buildDisplay
import io.github.cyarrow.ao3reader.text.ChineseConverter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TranslationPipelineTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val converter by lazy { ChineseConverter.fromStreams { File("src/main/assets/opencc/$it").inputStream() } }

    /** Pretends to translate: keeps placeholders, maps a few phrases, outputs Simplified like ML Kit. */
    private class FakeEngine : TranslationEngine {
        var calls = 0
        override val id = "mlkit"
        override suspend fun isReady() = true
        override suspend fun translate(paragraphs: List<String>): List<String> {
            calls++
            return paragraphs.map {
                it.replace("smiled at", "对着").replace("Practice", "练习").replace("The end.", "完。").replace(".", "微笑了。")
            }
        }
    }

    private val work = Work(
        id = 42, title = "T", authors = listOf("a"), fandoms = listOf("ENHYPEN (Band)"),
        characters = listOf("Lee Heeseung", "Sim Jaeyun | Jake"),
        chapters = listOf(
            Chapter(0, "Chapter 1: Practice", body = listOf(
                Block(Block.Kind.Paragraph, "Heeseung smiled at Jake."),
                Block(Block.Kind.Divider),
                Block(Block.Kind.Paragraph, "The end."),
            )),
        ),
    )

    @Test fun shortAnswerIsAnErrorAndNeverCached() = runBlocking {
        val short = object : TranslationEngine {
            override val id = "mlkit"
            override suspend fun isReady() = true
            override suspend fun translate(paragraphs: List<String>) = paragraphs.drop(1)
        }
        val repo = TranslationRepository(context, mapOf("mlkit" to short), GlossaryStore(context)) { converter }
        repo.clear(42)
        assertTrue(runCatching { repo.translate(work, 0, "mlkit", taiwan = false) }.exceptionOrNull() is java.io.IOException)
        assertEquals(null, repo.cached(42, 0, "mlkit"))
    }

    @Test fun translatesWithGlossaryAndCaches() = runBlocking {
        val glossary = GlossaryStore(context)
        glossary.save("ENHYPEN (Band)", "Heeseung = 李羲承\nJake = 沈載倫\n")
        val engine = FakeEngine()
        val repo = TranslationRepository(context, mapOf("mlkit" to engine), glossary) { converter }
        repo.clear(42)

        val t = repo.translate(work, 0, "mlkit", taiwan = false)
        assertEquals("Chapter 1: 練習", t.title)
        assertEquals(listOf("李羲承對着沈載倫微笑了。", "", "完。"), t.body)
        assertEquals(1, engine.calls)

        // Second call is served from the on-disk cache.
        repo.translate(work, 0, "mlkit", taiwan = false)
        assertEquals(1, engine.calls)

        // Display keeps one block per original block in every mode.
        val labels = DisplayLabels("s", "n", "e", "wn", "we")
        val plain = buildDisplay(work, true, labels)
        val translated = buildDisplay(work, true, labels, DisplayTranslation(TranslationMode.Translated, mapOf(0 to t), Color.Red))
        val bilingual = buildDisplay(work, true, labels, DisplayTranslation(TranslationMode.Bilingual, mapOf(0 to t), Color.Red))
        assertEquals(plain[0].blocks.size, translated[0].blocks.size)
        assertEquals(plain[0].blocks.size, bilingual[0].blocks.size)
        assertTrue(translated[0].blocks.any { it.text.text == "李羲承對着沈載倫微笑了。" })
        assertTrue(bilingual[0].blocks.any { it.text.text == "Heeseung smiled at Jake.\n李羲承對着沈載倫微笑了。" })
    }

    @Test fun suggestsMissingNamesFromTags() {
        val glossary = GlossaryStore(context)
        glossary.save("ENHYPEN (Band)", "Heeseung = 李羲承\n")
        val names = glossary.missingNames(listOf("ENHYPEN (Band)"), listOf("Lee Heeseung", "Sim Jaeyun | Jake"), listOf("Lee Heeseung/Sim Jaeyun | Jake"))
        assertEquals(listOf("Lee Heeseung", "Sim Jaeyun", "Jaeyun", "Jake"), names)
    }
}
