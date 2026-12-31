package toledosolution.data

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import toledosolution.ui.isToledoFile
import toledosolution.ui.readableHtml
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Puts the files of a course that the app saved in a folder with the names and folders that they have in Toledo, for
 * File Explorer. They are the same files under a second name, so they take no extra space. What the student changed
 * or added there always stays.
 */
class CourseFolder(
    private val kept: Kept,
    /** Remembers what was put where. */
    private val places: Prefs,
    private val contents: suspend (course: String, folder: String?) -> List<ContentItem>,
    private val attachments: suspend (course: String, item: String) -> List<Attachment>,
    /** The address of an attachment. */
    private val address: (course: String, item: String, attachment: String) -> String,
) {
    /** Where a file went, and what it was like then. */
    private data class Place(val path: String, val size: Long, val time: Long) {
        fun unchanged() = File(path).let { it.length() == size && it.lastModified() == time }
    }

    /** Fills [root], and gives how many files of the course are there. */
    suspend fun fill(course: String, root: File): Int {
        val before = places.getString(course)?.let { text ->
            val all = JSONObject(text)
            all.keys().asSequence().map { it as String }.associateWith { url -> all.getJSONArray(url).let { Place(it.getString(0), it.getLong(1), it.getLong(2)) } }
        }.orEmpty()
        val now = LinkedHashMap(before)
        val seen = mutableSetOf<String>()

        fun put(url: String, name: String?, folder: File) {
            if (!seen.add(url)) return
            val file = kept.file(url) ?: return Unit.also { seen.remove(url) }
            now[url] = put(file, Toledo.safeName(name ?: file.name), folder, before[url])
        }

        suspend fun walk(id: String?, folder: File, depth: Int) {
            if (depth > MAX_DEPTH) return
            // What wasn't saved isn't there yet.
            val items = saved { contents(course, id) }
            for (item in items) {
                for (link in Jsoup.parse(readableHtml(item.html)).select("a[href]")) if (isToledoFile(link.attr("href"))) put(link.attr("href"), null, folder)
                when (item.kind) {
                    ContentKind.FOLDER -> if (item.id != id) walk(item.id, File(folder, Toledo.safeName(item.title.trim().take(MAX_NAME))), depth + 1)
                    ContentKind.DOCUMENT, ContentKind.FILE -> for (it in saved { attachments(course, item.id) }) put(address(course, item.id, it.id), it.name, folder)
                    else -> Unit
                }
            }
        }
        try {
            walk(null, root, 0)
        } finally {
            if (now != before) places.put(course, JSONObject().apply { now.forEach { (url, it) -> put(url, JSONArray().put(it.path).put(it.size).put(it.time)) } }.toString())
        }
        return seen.size
    }

    private suspend fun <T> saved(read: suspend () -> List<T>): List<T> = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        emptyList()
    }

    private fun put(file: File, name: String, folder: File, before: Place?): Place {
        val old = before?.let { File(it.path) }?.takeIf { it.isFile }
        if (old != null && same(file, old)) return before
        // An older version that the student didn't change makes room for the new one.
        if (old != null && before.unchanged()) old.delete()
        folder.mkdirs()
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val target = generateSequence(1) { it + 1 }.map { File(folder, if (it == 1) name else "${name.take(dot)} ($it)${name.drop(dot)}") }.first { !it.exists() || same(file, it) }
        if (!target.exists()) {
            mark(file)
            try {
                Files.createLink(target.toPath(), file.toPath())
            } catch (_: Exception) {
                // The folder is on another disk.
                if (folder.usableSpace - file.length() < SPARE) throw IOException("Not enough space")
                Files.copy(file.toPath(), target.toPath(), StandardCopyOption.COPY_ATTRIBUTES)
                mark(target)
            }
        }
        return Place(target.path, target.length(), target.lastModified())
    }

    private fun same(a: File, b: File) = a.length() == b.length() && (Files.isSameFile(a.toPath(), b.toPath()) || Files.mismatch(a.toPath(), b.toPath()) == -1L)

    /** Windows gets to know that it came from the internet, so that Word opens it protected, for example. */
    private fun mark(file: File) {
        if (!Opener.windows) return
        val time = file.lastModified()
        runCatching { File(file.path + ":Zone.Identifier").writeText("[ZoneTransfer]\r\nZoneId=3\r\n") }
        file.setLastModified(time)
    }

    private companion object {
        const val MAX_DEPTH = 10
        /** File Explorer has trouble with very long paths. */
        const val MAX_NAME = 50
        const val SPARE = 1_000_000_000L
    }
}
