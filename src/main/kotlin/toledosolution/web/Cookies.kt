package toledosolution.web

import com.sun.jna.platform.win32.Crypt32Util
import org.json.JSONArray
import org.json.JSONObject
import toledosolution.data.replace
import java.io.File
import java.net.URI
import java.time.Instant

/** A login cookie. [expires] is in seconds since 1970, or null for one that ends with the browser. */
data class Cookie(
    val name: String, val value: String, val domain: String, val path: String,
    val secure: Boolean, val httpOnly: Boolean, val sameSite: Int, val expires: Double?,
) {
    /** The same rules as a browser. A [domain] without a dot in front is only for that host itself. */
    fun belongsTo(url: URI, now: Instant = Instant.now()): Boolean {
        val host = url.host?.lowercase() ?: return false
        val own = domain.lowercase()
        val path = url.path.orEmpty().ifEmpty { "/" }
        return (if (own.startsWith(".")) host == own.drop(1) || host.endsWith(own) else host == own) &&
            (path == this.path || path.startsWith(this.path) && (this.path.endsWith("/") || path[this.path.length] == '/')) &&
            (!secure || url.scheme == "https") && (expires == null || expires > now.epochSecond)
    }
}

/** Encrypts what is stored on the computer. */
interface Vault {
    fun lock(data: ByteArray): ByteArray
    fun unlock(data: ByteArray): ByteArray
}

/** Only the student's own Windows account, on this computer, can read it again. */
object WindowsVault : Vault {
    override fun lock(data: ByteArray): ByteArray = Crypt32Util.cryptProtectData(data)
    override fun unlock(data: ByteArray): ByteArray = Crypt32Util.cryptUnprotectData(data)
}

/**
 * The KU Leuven logins that the student did on the web pages in the app. They go into [file] encrypted, so that
 * the student stays logged in. Other sites, such as Outlook, stay in the browser part only.
 */
class CookieJar(private val file: File, private val vault: Vault, private val stay: () -> Boolean) {
    private var cookies: List<Cookie> = runCatching { read(String(vault.unlock(file.readBytes()))) }.getOrDefault(emptyList())

    @get:Synchronized
    val all get() = cookies

    /** The Cookie header for [url], longest path first. */
    @Synchronized
    fun header(url: String): String? {
        val address = runCatching { URI(url.replace(" ", "%20")) }.getOrNull() ?: return null
        return cookies.filter { it.belongsTo(address) }.sortedByDescending { it.path.length }
            .joinToString("; ") { "${it.name}=${it.value}" }.ifEmpty { null }
    }

    /** Takes over what the browser part has now. */
    @Synchronized
    fun replaceAll(now: List<Cookie>) {
        val next = now.filter { cookie -> SITES.any { cookie.domain.removePrefix(".").let { host -> host == it || host.endsWith(".$it") } } }
        if (next == cookies && file.exists() == stay()) return
        cookies = next
        if (stay()) store() else file.delete()
    }

    @Synchronized
    fun clear() {
        cookies = emptyList()
        file.delete()
    }

    /** Without encryption nothing is stored, and the student logs in again the next time. */
    private fun store() {
        runCatching {
            val next = File(file.path + ".new")
            next.writeBytes(vault.lock(write(cookies).toByteArray()))
            next.replace(file)
        }
    }

    companion object {
        private val SITES = listOf("kuleuven.be", "kuleuven.cloud")

        fun write(cookies: List<Cookie>) = JSONArray(cookies.map {
            JSONObject().put("name", it.name).put("value", it.value).put("domain", it.domain).put("path", it.path)
                .put("secure", it.secure).put("httpOnly", it.httpOnly).put("sameSite", it.sameSite).putOpt("expires", it.expires)
        }).toString()

        fun read(json: String) = JSONArray(json).let { a ->
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                Cookie(
                    o.getString("name"), o.getString("value"), o.getString("domain"), o.getString("path"), o.getBoolean("secure"),
                    o.getBoolean("httpOnly"), o.getInt("sameSite"), if (o.has("expires")) o.getDouble("expires") else null,
                )
            }
        }
    }
}
