package toledosolution.data

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant

/**
 * What the student opened, kept in the app's own storage so that it also opens without internet or while a site
 * is down. Videos only stay when the student wants that, because they are large.
 */
class Kept(
    private val folder: File, private val spare: Long = SPARE,
    /** Whether videos may be kept too. */
    private val videos: () -> Boolean = { false },
    private val limit: () -> Long = { LIMIT }
) {
    private val texts = File(folder, "texts")
    private val files = File(folder, "files")

    fun text(url: String): String? = File(texts, name(url)).takeIf { it.exists() }?.readText()

    /** When the text of [url] was last read from the site. */
    fun date(url: String): Instant? = File(texts, name(url)).takeIf { it.exists() }?.let { Instant.ofEpochMilli(it.lastModified()) }

    /** Without room on the computer, the app works on without keeping it. */
    fun keep(url: String, text: String) {
        texts.mkdirs()
        // A file that's only half written would replace a good one.
        val part = try {
            File.createTempFile("text", ".part", texts)
        } catch (_: IOException) {
            return
        }
        val written = try {
            part.writeText(text)
            true
        } catch (_: IOException) {
            false
        }
        if (!written || !part.replaces(File(texts, name(url)))) part.delete()
    }

    /** The file that was downloaded from [url]. */
    fun file(url: String): File? = File(files, name(url)).listFiles()?.firstOrNull { !it.name.endsWith(".part") }?.also { it.parentFile?.setLastModified(System.currentTimeMillis()) }

    /** Moves a downloaded [file] here. Videos stay where they are, unless the student wants to keep them, or [always]. */
    fun keep(url: String, file: File, always: Boolean = false): File {
        if (!always && isVideo(file.name) && !videos()) return file
        if (file.length() > largest()) return file
        val place = File(files, name(url))
        place.mkdirs()
        val part = File(place, "${file.name}.part")
        try {
            file.copyTo(part, overwrite = true)
        } catch (_: IOException) {
            part.delete()
            return file
        }
        place.listFiles()?.filter { it != part }?.forEach { it.delete() }
        val target = File(place, file.name)
        if (!part.replaces(target)) return file
        file.delete()
        place.setLastModified(System.currentTimeMillis())
        makeRoom(place)
        return target
    }

    fun remove(url: String) = File(files, name(url)).deleteRecursively()

    /** When the file from [url] was downloaded. */
    fun fileDate(url: String): Instant? = File(files, name(url)).listFiles()?.firstOrNull { !it.name.endsWith(".part") }?.let { Instant.ofEpochMilli(it.lastModified()) }

    /** The size of the largest file that stays. */
    fun largest() = limit() / 4

    /** How many bytes can be added, so that the computer itself doesn't run out of space either. */
    fun room(): Long {
        folder.mkdirs()
        return minOf(limit() - size(), folder.usableSpace - spare)
    }

    /** Keeps to the space that the student chose. The files that weren't opened for the longest time go first. */
    fun makeRoom(newest: File? = null) {
        var room = room()
        for (old in files.listFiles().orEmpty().filter { it != newest }.sortedBy { it.lastModified() }) {
            if (room >= 0) return
            room += old.walk().filter { it.isFile }.sumOf { it.length() }
            old.deleteRecursively()
        }
    }

    /** Another program can have the old file open. */
    private fun File.replaces(target: File) = runCatching { replace(target) }.isSuccess

    fun size(): Long = folder.walk().filter { it.isFile }.sumOf { it.length() }

    fun clear() = folder.deleteRecursively()

    companion object {
        private const val LIMIT = 100_000_000L
        private const val SPARE = 1_000_000_000L
        private val videoTypes = setOf("mp4", "m4v", "mov", "avi", "mkv", "webm", "wmv", "flv", "mpg", "mpeg", "3gp", "ogv")

        /** For pages that anyone can read. Set when the app starts. */
        @Volatile var public: Kept? = null

        fun isVideo(name: String) = name.substringAfterLast('.', "").lowercase() in videoTypes

        private fun name(url: String) = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(40)

        /** The page at [url] as [load] reads it, or as it was the last time when that fails. */
        inline fun page(url: String, load: () -> String): String = try {
            load().also { public?.keep(url, it) }
        } catch (e: IOException) {
            public?.text(url) ?: throw e
        }
    }
}
