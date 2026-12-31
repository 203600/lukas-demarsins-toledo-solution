package toledosolution

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import toledosolution.data.Attachment
import toledosolution.data.ContentItem
import toledosolution.data.ContentKind
import toledosolution.data.CourseFolder
import toledosolution.data.Kept
import toledosolution.data.Prefs
import java.io.File
import java.io.IOException
import java.nio.file.Files

class CourseFolderTest {
    @get:Rule val temp = TemporaryFolder()
    private val kept by lazy { Kept(temp.root.resolve("kept"), spare = 0) }
    private val root by lazy { temp.root.resolve("Videos/App/Dynamics") }

    private fun keep(url: String, name: String, text: String) = kept.keep(url, temp.newFolder().resolve(name).apply { writeText(text) })
    private fun courses(prefs: String = "places.json") = CourseFolder(
        kept, Prefs(temp.root.resolve(prefs)),
        contents = { _, folder ->
            when (folder) {
                null -> listOf(ContentItem("f", "Week 1: start", "", ContentKind.FOLDER, null), ContentItem("g", "Not saved", "", ContentKind.FOLDER, null), ContentItem("a", "Notes", "", ContentKind.FILE, null))
                "f" -> listOf(ContentItem("b", "Slides", "", ContentKind.DOCUMENT, null))
                else -> throw IOException("Not kept")
            }
        },
        attachments = { _, item -> if (item == "a") listOf(Attachment("1", "notes.pdf", null), Attachment("2", "notes.pdf", null)) else listOf(Attachment("3", "slides.pdf", null), Attachment("4", "not saved.pdf", null)) },
        address = { _, _, id -> id },
    )
    private fun files() = root.walk().filter { it.isFile }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }

    @Test fun `shows the saved files with their own names and folders`() = runBlocking {
        keep("1", "notes.pdf", "one")
        keep("2", "notes.pdf", "two")
        val slides = keep("3", "slides.pdf", "slides")
        assertEquals(3, courses().fill("c", root))
        val all = mapOf("notes.pdf" to "one", "notes (2).pdf" to "two", "Week 1_ start/slides.pdf" to "slides")
        assertEquals(all, files())
        // No second copy on the disk.
        assertTrue(Files.isSameFile(slides.toPath(), root.resolve("Week 1_ start/slides.pdf").toPath()))
        courses().fill("c", root)
        assertEquals(all, files())
        // Also when the app forgot where it put them, such as after a logout.
        courses("other.json").fill("c", root)
        assertEquals(all, files())
    }

    @Test fun `never loses what the student changed`() = runBlocking {
        keep("1", "notes.pdf", "one")
        keep("3", "slides.pdf", "slides")
        courses().fill("c", root)
        // Many programs save a changed file as a new one.
        val notes = root.resolve("notes.pdf")
        notes.delete()
        notes.writeText("one with my own notes")
        File(root, "mine.txt").writeText("mine")
        keep("1", "notes.pdf", "one, newer")
        keep("3", "slides.pdf", "slides, newer")
        courses().fill("c", root)
        assertEquals(mapOf("notes.pdf" to "one with my own notes", "notes (2).pdf" to "one, newer", "mine.txt" to "mine", "Week 1_ start/slides.pdf" to "slides, newer"), files())
        // What the student saved stays when the app erases its own files.
        kept.clear()
        assertEquals(4, files().size)
    }
}
