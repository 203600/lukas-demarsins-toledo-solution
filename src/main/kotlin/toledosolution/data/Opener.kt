package toledosolution.data

import java.awt.Desktop
import java.io.File
import java.net.URI

/** Opens files and addresses in other programs. */
class Opener(private val folder: File) {
    init {
        folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 24 * 3600_000 }?.forEach { it.deleteRecursively() }
    }

    /**
     * Opens a copy of [file] in its own program. A file that could run something on this computer is only shown in its
     * folder. Windows gets to know that it came from the internet, so that Word opens it protected, for example.
     */
    fun file(file: File): Boolean = runCatching {
        val place = File(folder, System.nanoTime().toString()).apply { mkdirs() }
        val copy = file.copyTo(File(place, Toledo.safeName(file.name)))
        if (windows) runCatching { File(copy.path + ":Zone.Identifier").writeText("[ZoneTransfer]\r\nZoneId=3\r\n") }
        // Changes would get lost here, so that programs ask where to save them.
        copy.setReadOnly()
        if (isDocument(copy.name)) Desktop.getDesktop().open(copy) else ProcessBuilder("explorer.exe", "/select,", copy.path).start()
    }.isSuccess

    /** Shows [file] in File Explorer. */
    fun show(file: File): Boolean = runCatching { ProcessBuilder("explorer.exe", "/select,", file.path).start() }.isSuccess

    /** Opens the student's own browser or mail program. */
    fun address(url: String): Boolean = runCatching {
        val uri = URI(url.trim().replace(" ", "%20"))
        when (uri.scheme?.lowercase()) {
            "https", "http" -> Desktop.getDesktop().browse(uri)
            "mailto" -> Desktop.getDesktop().mail(URI("mailto:" + uri.rawSchemeSpecificPart.substringBefore('?')))
            else -> error("Not a web address")
        }
    }.isSuccess

    companion object {
        val windows = System.getProperty("os.name").startsWith("Windows")

        /** Kinds of files that can't start a program by themselves. Office files with macros are not on the list. */
        private val documents = setOf(
            "pdf", "doc", "docx", "ppt", "pptx", "pps", "ppsx", "xls", "xlsx", "odt", "ods", "odp", "rtf", "txt", "csv", "md", "epub", "zip",
            "jpg", "jpeg", "png", "gif", "bmp", "webp", "tif", "tiff", "heic", "mp3", "m4a", "wav", "ogg", "mp4", "m4v", "mov", "avi", "mkv", "webm", "wmv", "mpg", "mpeg",
        )

        fun isDocument(name: String) = name.substringAfterLast('.', "").lowercase() in documents
    }
}
