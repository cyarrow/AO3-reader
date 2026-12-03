package io.github.cyarrow.ao3reader.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.cyarrow.ao3reader.AO3ReaderApp
import io.github.cyarrow.ao3reader.ao3.Ao3Parser
import io.github.cyarrow.ao3reader.ao3.Work
import io.github.cyarrow.ao3reader.ao3.WorkSummary
import io.github.cyarrow.ao3reader.data.ReaderSettings
import io.github.cyarrow.ao3reader.data.ReaderTheme
import io.github.cyarrow.ao3reader.data.ReadingMode
import io.github.cyarrow.ao3reader.ui.common.WorkCard
import io.github.cyarrow.ao3reader.ui.home.HomeScreen
import io.github.cyarrow.ao3reader.ui.reader.ReaderScreen
import io.github.cyarrow.ao3reader.ui.theme.AO3ReaderTheme
import io.github.cyarrow.ao3reader.ui.work.WorkScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders key screens to PNG for visual review. Run with:
 *   ./gradlew testDebugUnitTest --tests '*ScreenshotTest*' -Pscreenshots [-PlocalFixtures=dir]
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "zh-rTW-w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<AO3ReaderApp>()
    private val out = File("build/outputs/screenshots").apply { mkdirs() }
    private lateinit var work: Work

    @Before fun setUp() {
        assumeTrue(System.getProperty("screenshots") == "true")
        val local = System.getProperty("localFixtures")?.let { File(it) }?.listFiles { f -> f.extension == "html" }?.minByOrNull { it.name }
        val html = local?.readText() ?: javaClass.classLoader!!.getResource("fixtures/download_multi.html")!!.readText()
        work = Ao3Parser.parseDownload(html, 1L)
        runBlocking { app.container.library.saveWork(work) }
    }

    private fun settings(f: (ReaderSettings) -> ReaderSettings) = runBlocking { app.container.readerPrefs.update { f(ReaderSettings()) } }

    private fun reader(name: String) {
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().captureRoboImage(File(out, "$name.png").path)
    }

    /** Lets background work (dictionary loading, pagination) finish and recompose. */
    private fun settle() = repeat(25) { Thread.sleep(200); compose.waitForIdle() }

    @Test fun readerPagedPaper() { settings { it.copy(mode = ReadingMode.Paged, theme = ReaderTheme.Paper, tapHintShown = true) }; reader("reader_paged_paper") }
    @Test fun readerScrollLight() { settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Light) }; reader("reader_scroll_light") }
    @Test fun readerScrollDark() { settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Dark) }; reader("reader_scroll_dark") }

    @Test fun readerTapHint() { settings { it.copy(mode = ReadingMode.Paged, theme = ReaderTheme.Paper) }; reader("reader_tap_hint") }

    @Test fun readerSettingsSheet() {
        settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Paper) }
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().performTouchInput { click(center) }
        settle()
        compose.onNodeWithText("顯示").performClick()
        settle()
        captureScreenRoboImage(File(out, "reader_settings.png").path)
    }

    /** Phone in dark mode, reader on the paper theme: controls must follow the reader theme. */
    @Test @Config(qualifiers = "+night") fun readerSettingsDarkSystem() {
        settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Paper) }
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().performTouchInput { click(center) }
        settle()
        compose.onNodeWithText("顯示").performClick()
        settle()
        compose.onNode(androidx.compose.ui.test.hasScrollAction() and androidx.compose.ui.test.hasAnyChild(androidx.compose.ui.test.hasText("亮度")))
            .performTouchInput { swipeUp() }
        settle()
        captureScreenRoboImage(File(out, "reader_settings_dark_system.png").path)
    }

    @Test fun readerScrollChapterEnd() {
        settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Paper) }
        app.container.library.saveProgress(1L, 0, 6, 0, 0.3f)
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        captureScreenRoboImage(File(out, "reader_chapter_end.png").path)
    }

    @Test fun readerPagedWorkEnd() {
        settings { it.copy(mode = ReadingMode.Paged, theme = ReaderTheme.Paper, tapHintShown = true) }
        app.container.library.saveProgress(1L, work.chapters.lastIndex, 9999, 0, 0.9f)
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.9f, height * 0.5f)) }
        compose.mainClock.advanceTimeBy(3000)
        settle()
        println("WORK_END_BUTTON=" + compose.onAllNodesWithText("作品讀完了").fetchSemanticsNodes().size)
        captureScreenRoboImage(File(out, "reader_work_end.png").path)
        compose.onNodeWithText("作品讀完了").performClick()
        settle()
        val entry = app.container.library.entry(1L)!!
        org.junit.Assert.assertTrue(entry.finished)
        org.junit.Assert.assertEquals(1f, entry.fraction, 0.0001f)
        compose.onNodeWithText("✓ 已讀完這部作品").assertExists()
    }

    /** Paged mode: chapter end page -> next chapter must switch cleanly (no crash, no spinner). */
    @Test fun readerPagedNextChapter() {
        settings { it.copy(mode = ReadingMode.Paged, theme = ReaderTheme.Paper, tapHintShown = true) }
        app.container.library.saveProgress(1L, 0, 9999, 0, 0.3f)
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.9f, height * 0.5f)) }
        compose.mainClock.advanceTimeBy(1000)
        settle()
        compose.onNodeWithText("本章讀完 → 下一章").performClick()
        compose.mainClock.advanceTimeBy(1000)
        settle()
        compose.onAllNodesWithText("番外: 結局", substring = true).fetchSemanticsNodes().let { org.junit.Assert.assertTrue(it.isNotEmpty()) }
        captureScreenRoboImage(File(out, "reader_paged_next_chapter.png").path)
    }

    /** An English work shown side by side with a cached translation (no engine call needed). */
    private fun englishWorkWithTranslation(mode: io.github.cyarrow.ao3reader.translate.TranslationMode) {
        val en = io.github.cyarrow.ao3reader.ao3.Work(
            id = 7, title = "Practice Room", authors = listOf("writer"), fandoms = listOf("ENHYPEN (Band)"),
            characters = listOf("Lee Heeseung", "Sim Jaeyun | Jake"), language = "English",
            chapters = listOf(io.github.cyarrow.ao3reader.ao3.Chapter(0, "Chapter 1: Late Again", body = listOf(
                io.github.cyarrow.ao3reader.ao3.Block(io.github.cyarrow.ao3reader.ao3.Block.Kind.Paragraph, "Heeseung smiled at Jake across the practice room. \"You're late again,\" he said."),
                io.github.cyarrow.ao3reader.ao3.Block(io.github.cyarrow.ao3reader.ao3.Block.Kind.Paragraph, "Jake rolled his eyes. \"Hyung, it was Jay's fault, not mine.\""),
                io.github.cyarrow.ao3reader.ao3.Block(io.github.cyarrow.ao3reader.ao3.Block.Kind.Paragraph, "Later that night, Heeseung's phone buzzed: Jake had sent him a photo of the stars."),
            ))),
        )
        runBlocking { app.container.library.saveWork(en) }
        val t = io.github.cyarrow.ao3reader.translate.ChapterTranslation(
            engine = "mlkit", title = "Chapter 1: 又遲到了", summary = emptyList(), notes = emptyList(), endNotes = emptyList(),
            body = listOf("李羲承隔著練習室對沈載倫微笑。「你又遲到了，」他說。", "沈載倫翻了個白眼。「哥，那是朴綜星的錯，不是我的。」", "那天深夜，李羲承的手機響了：沈載倫傳給他一張星星的照片。"),
        )
        File(app.filesDir, "translations/7").apply { mkdirs() }.resolve("0.json")
            .writeText(kotlinx.serialization.json.Json.encodeToString(io.github.cyarrow.ao3reader.translate.ChapterTranslation.serializer(), t))
        app.container.library.update(7L) { it?.copy(translation = mode) }
    }

    @Test fun readerBilingual() {
        settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Paper) }
        englishWorkWithTranslation(io.github.cyarrow.ao3reader.translate.TranslationMode.Bilingual)
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 7L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().captureRoboImage(File(out, "reader_bilingual.png").path)
    }

    @Test fun readerTranslateSheet() {
        settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Paper) }
        englishWorkWithTranslation(io.github.cyarrow.ao3reader.translate.TranslationMode.Translated)
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 7L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().captureRoboImage(File(out, "reader_translated.png").path)
        compose.onRoot().performTouchInput { click(center) }
        settle()
        compose.onNodeWithText("翻譯中").performClick()
        settle()
        captureScreenRoboImage(File(out, "reader_translate_sheet.png").path)
    }

    private fun longPressAndHighlight(fileName: String) {
        compose.onNodeWithText("第二段有", substring = true).performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("拖曳選取要畫線的文字；沒有選取就畫整段。").assertExists()
        captureScreenRoboImage(File(out, "${fileName}_sheet.png").path)
        compose.onAllNodesWithText("畫線").fetchSemanticsNodes().size.let { org.junit.Assert.assertTrue(it >= 2) }
        compose.onAllNodesWithText("畫線")[1].performClick()
        settle()
        val saved = app.container.highlights.forWork(1L)
        org.junit.Assert.assertEquals(1, saved.size)
        org.junit.Assert.assertEquals("body", saved[0].ref.section)
        captureScreenRoboImage(File(out, "$fileName.png").path)
    }

    @Test fun highlightScroll() {
        settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Paper) }
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        longPressAndHighlight("reader_highlight_scroll")
        // The highlights tab lists it.
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.5f, height * 0.3f)) }
        settle()
        compose.onNodeWithText("目錄").performClick()
        settle()
        compose.onNodeWithText("畫線（1）").performClick()
        settle()
        captureScreenRoboImage(File(out, "reader_highlights_tab.png").path)
    }

    @Test fun highlightPaged() {
        settings { it.copy(mode = ReadingMode.Paged, theme = ReaderTheme.Paper, tapHintShown = true) }
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        longPressAndHighlight("reader_highlight_paged")
    }

    @Test fun appearanceSettings() {
        compose.setContent {
            AO3ReaderTheme(accent = io.github.cyarrow.ao3reader.data.AppAccent.Forest) {
                io.github.cyarrow.ao3reader.ui.settings.SettingsScreen(
                    settings = app.container.settings, updateManager = app.container.updateManager,
                    onUpdateFound = {}, onBack = {}, account = app.container.account,
                    appearanceSection = { io.github.cyarrow.ao3reader.ui.settings.AppearanceSettings(app.container.readerPrefs) },
                )
            }
        }
        settle()
        compose.onRoot().captureRoboImage(File(out, "settings_appearance.png").path)
    }

    @Test fun homeAccents() {
        app.container.library.saveProgress(1L, 1, 3, 0, 0.42f)
        compose.setContent {
            androidx.compose.foundation.layout.Row {
                listOf(
                    io.github.cyarrow.ao3reader.data.AppAccent.Indigo to false,
                    io.github.cyarrow.ao3reader.data.AppAccent.Wisteria to true,
                ).forEach { (accent, dark) ->
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                        AO3ReaderTheme(darkTheme = dark, accent = accent) {
                            androidx.compose.material3.Surface { HomeScreen(app.container.library, {}, {}, {}, {}) }
                        }
                    }
                }
            }
        }
        settle()
        compose.onRoot().captureRoboImage(File(out, "home_accents.png").path)
    }

    @Test fun readerChrome() {
        settings { it.copy(mode = ReadingMode.Scroll, theme = ReaderTheme.Paper) }
        compose.setContent { AO3ReaderTheme { ReaderScreen(app.container, 1L, onBack = {}, onOpenFonts = {}) } }
        settle()
        compose.onRoot().performTouchInput { click(center) }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(out, "reader_chrome.png").path)
    }

    @Test fun workCards() {
        val summary = WorkSummary(
            id = 1, title = work.title, authors = work.authors, fandoms = work.fandoms, rating = work.rating,
            relationships = work.relationships, freeforms = work.freeforms,
            summary = work.summary.joinToString("\n") { it.text }, words = work.words, chapters = work.chaptersText,
            kudos = 1234, updated = work.updated,
        )
        compose.setContent {
            AO3ReaderTheme(dynamicColor = false) {
                Column { repeat(3) { WorkCard(summary) {}; HorizontalDivider() } }
            }
        }
        compose.onRoot().captureRoboImage(File(out, "work_cards.png").path)
    }

    @Test fun home() {
        app.container.library.saveProgress(1L, 3, 10, 0, 0.18f)
        compose.setContent {
            AO3ReaderTheme(dynamicColor = false) { HomeScreen(app.container.library, {}, {}, {}, {}) }
        }
        compose.onRoot().captureRoboImage(File(out, "home.png").path)
    }

    @Test fun searchStart() {
        compose.setContent { AO3ReaderTheme { io.github.cyarrow.ao3reader.ui.search.SearchScreen(app.container, null) {} } }
        settle()
        compose.onRoot().captureRoboImage(File(out, "search_start.png").path)
    }

    @Test fun searchSuggestions() {
        compose.setContent {
            AO3ReaderTheme {
                androidx.compose.foundation.layout.Column {
                    io.github.cyarrow.ao3reader.ui.search.ActiveFilters(
                        io.github.cyarrow.ao3reader.ao3.SearchQuery(query = "結構", relationships = "Lee Heeseung/Sim Jaeyun | Jake"),
                        "1 - 20 of 312 Works", {}, {},
                    )
                    io.github.cyarrow.ao3reader.ui.search.SuggestionList(
                        "heejake",
                        io.github.cyarrow.ao3reader.ui.search.Suggestions(
                            "heejake",
                            fandoms = listOf("ENHYPEN (Band)"),
                            relationships = listOf("Lee Heeseung/Sim Jaeyun | Jake", "Heejake - Relationship"),
                            characters = listOf("Sim Jaeyun | Jake"),
                        ),
                        {}, { _, _ -> },
                    )
                }
            }
        }
        compose.onRoot().captureRoboImage(File(out, "search_suggestions.png").path)
    }

    @Test fun login() {
        compose.setContent { AO3ReaderTheme { io.github.cyarrow.ao3reader.ui.account.LoginScreen(app.container, {}, {}) } }
        compose.onRoot().captureRoboImage(File(out, "login.png").path)
    }

    @Test @Config(qualifiers = "+night") fun homeDark() {
        app.container.library.saveProgress(1L, 3, 10, 0, 0.18f)
        compose.setContent { AO3ReaderTheme { HomeScreen(app.container.library, {}, {}, {}, {}) } }
        compose.onRoot().captureRoboImage(File(out, "home_dark.png").path)
    }

    @Test @Config(fontScale = 1.3f) fun workDetailLargeFont() {
        compose.setContent { AO3ReaderTheme { WorkScreen(app.container, 1L, onBack = {}, onRead = {}) } }
        settle()
        compose.onRoot().captureRoboImage(File(out, "work_detail_font130.png").path)
    }

    @Test fun workDetail() {
        compose.setContent { AO3ReaderTheme(dynamicColor = false) { WorkScreen(app.container, 1L, onBack = {}, onRead = {}) } }
        settle()
        compose.onRoot().captureRoboImage(File(out, "work_detail.png").path)
    }
}
