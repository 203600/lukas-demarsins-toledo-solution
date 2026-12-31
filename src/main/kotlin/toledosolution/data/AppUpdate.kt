package toledosolution.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Looks for a newer version of the app among the releases on GitHub. This only works once the repository is public. */
data class AppUpdate(val version: String, val installer: Installer? = null) {
    /** Where the installer is, and the SHA-256 that GitHub worked out when it got the file. */
    data class Installer(val url: String, val sum: String)

    companion object {
        const val REPOSITORY = "https://github.com/203600/lukas-demarsins-toledo-solution"
        const val DOWNLOAD = "$REPOSITORY/releases/latest"
        const val PRIVACY = "$REPOSITORY#is-it-safe"
        private const val LATEST = "https://api.github.com/repos/203600/lukas-demarsins-toledo-solution/releases/latest"

        /** The release in [json], or null when [installed] is that one or newer. */
        fun parse(json: String, installed: String): AppUpdate? {
            val release = JSONObject(json)
            val version = release.getString("tag_name").removePrefix("v")
            val files = release.optJSONArray("assets")?.let { files -> List(files.length()) { files.getJSONObject(it) } }.orEmpty()
            val installer = files.find { it.optString("name") == "Toledo-solution.msi" }?.let { Installer(it.optString("browser_download_url"), it.optString("digest").removePrefix("sha256:")) }
                // Never from anywhere else, and never without a way to check it.
                ?.takeIf { it.url.startsWith("$REPOSITORY/releases/download/") && Regex("[0-9a-f]{64}").matches(it.sum) }
            return AppUpdate(version, installer).takeIf { compare(version, installed) > 0 }
        }

        private fun compare(a: String, b: String): Int {
            fun parts(version: String) = version.split('.').map { it.toIntOrNull() ?: 0 }
            val (x, y) = parts(a) to parts(b)
            return (0 until maxOf(x.size, y.size)).map { x.getOrElse(it) { 0 }.compareTo(y.getOrElse(it) { 0 }) }.firstOrNull { it != 0 } ?: 0
        }

        suspend fun check(installed: String): AppUpdate? = withContext(Dispatchers.IO) {
            val connection = URI(LATEST).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            try {
                if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                parse(connection.inputStream.bufferedReader().use { it.readText() }, installed)
            } finally {
                connection.disconnect()
            }
        }
    }
}
