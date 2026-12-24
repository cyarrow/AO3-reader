package io.github.cyarrow.ao3reader.data

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import io.github.cyarrow.ao3reader.ao3.Chapter
import io.github.cyarrow.ao3reader.ao3.Work
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class StorageTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store(file: File) = JsonStore(file, 0, String::toInt, Int::toString)

    private fun eventually(check: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!check()) { assertTrue("timed out", System.currentTimeMillis() < end); Thread.sleep(10) }
    }

    @Test fun damagedFileIsSetAsideInsteadOfOverwritten() {
        val file = tmp.newFile("data.json").apply { writeText("not a number") }
        val store = store(file)
        assertEquals(0, store.state.value)
        store.update { 7 }
        eventually { file.exists() && file.readText() == "7" }
        assertEquals("not a number", File(file.path + ".corrupt").readText())
    }

    @Test fun newestValueWinsAfterManyQuickUpdates() {
        val file = File(tmp.root, "count.json")
        val store = store(file)
        repeat(300) { store.update { it + 1 } }
        eventually { file.exists() && file.readText() == "300" }
        assertEquals(300, store(file).state.value)
    }

    @Test fun unwritableFolderDoesNotCrashOrLoseTheValueInMemory() {
        val blocker = tmp.newFile("blocker")
        val store = store(File(blocker, "data.json"))
        store.update { 5 }
        Thread.sleep(200)
        assertEquals(5, store.state.value)
    }

    @Test fun removingAWorkAlsoRemovesItsTextAndTranslations() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val library = Library(context)
        library.saveWork(Work(1, "A", listOf("b"), chapters = listOf(Chapter(0, "", body = emptyList()))))
        val text = File(context.filesDir, "works/1.json")
        val translation = File(context.filesDir, "translations/1/0.json").apply { parentFile!!.mkdirs(); writeText("{}") }
        assertTrue(text.exists())
        library.removeAll(listOf(1L))
        assertEquals(null, library.entry(1))
        eventually { !text.exists() && !translation.exists() }
    }
}
