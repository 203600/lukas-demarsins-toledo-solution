package toledosolution.data

import java.net.URI
import java.net.URLDecoder

object FileNames {
    private val extensions = mapOf(
        "application/pdf" to "pdf", "application/zip" to "zip", "application/msword" to "doc", "application/vnd.ms-excel" to "xls",
        "application/vnd.ms-powerpoint" to "ppt", "text/plain" to "txt", "text/html" to "html", "text/csv" to "csv", "image/jpeg" to "jpg",
        "image/png" to "png", "image/gif" to "gif", "video/mp4" to "mp4", "audio/mpeg" to "mp3",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
    )

    /** The name of a download, from what the site says about it or else from its address. */
    fun guess(url: String, disposition: String?, type: String?): String {
        val encoded = disposition?.let { Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(it) }?.groupValues?.get(1)?.let(::decode)
        val plain = disposition?.let { Regex("""filename\s*=\s*("([^"]*)"|[^;]+)""", RegexOption.IGNORE_CASE).find(it) }?.let { it.groupValues[2].ifEmpty { it.groupValues[1].trim('"', ' ') } }
        val address = runCatching { URI(url).path }.getOrNull()?.substringAfterLast('/')
        val name = listOf(encoded, plain, address).firstOrNull { !it.isNullOrBlank() } ?: "file"
        val extension = extensions[type?.trim()?.lowercase()]
        // "bin" says nothing about the file.
        return if (extension == null) name else if (name.endsWith(".bin", true)) name.dropLast(3) + extension else if ('.' in name) name else "$name.$extension"
    }

    private fun decode(text: String) = runCatching { URLDecoder.decode(text.trim().replace("+", "%2B"), "UTF-8") }.getOrNull()
}
