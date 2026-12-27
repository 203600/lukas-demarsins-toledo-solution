package toledosolution.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Reads the calendar behind the student's personal link. */
object CalendarFeed {
    private const val MAX_BYTES = 8 * 1024 * 1024

    suspend fun load(link: String): String = withContext(Dispatchers.IO) {
        val connection = URI(link).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            val bytes = connection.inputStream.use { it.readNBytes(MAX_BYTES + 1) }
            if (bytes.size > MAX_BYTES) throw IOException("Calendar feed is too large")
            bytes.toString(Charsets.UTF_8).also { if ("BEGIN:VCALENDAR" !in it) throw IOException("Not a calendar feed") }
        } finally {
            connection.disconnect()
        }
    }

    /** Cleans up a pasted calendar link. Null when it is not a secure web address. */
    fun normaliseLink(input: String): String? {
        val link = input.trim().replaceFirst(Regex("^webcals?://", RegexOption.IGNORE_CASE), "https://")
        val url = runCatching { URI(link) }.getOrNull() ?: return null
        return link.takeIf { url.scheme.equals("https", ignoreCase = true) && !url.host.isNullOrEmpty() }
    }
}
