package toledosolution.data

import com.sun.jna.platform.win32.KnownFolders
import com.sun.jna.platform.win32.Shell32Util
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The app's own folder. Windows only lets the student's own account read it. */
class Disk(val folder: File) {
    val files = File(folder, "data")
    val cache = File(folder, "cache")
    /** For the browser part of Windows. */
    val web = File(folder, "web")

    init {
        files.mkdirs()
        cache.mkdirs()
    }

    private val prefs = mutableMapOf<String, Prefs>()

    @Synchronized
    fun prefs(name: String) = prefs.getOrPut(name) { Prefs(File(files, "$name.json")) }

    companion object {
        /** The student's own Videos folder, also when they moved it. */
        val videos: File by lazy {
            runCatching { File(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Videos)) }.getOrElse { File(System.getProperty("user.home"), "Videos") }
        }

        /** The name that Windows gives the app when it comes from the Microsoft Store, and null otherwise. */
        val storeName: String? by lazy { storeName(ProcessHandle.current().info().command().orElse("")) }

        fun storeName(program: String) = Regex("""\\WindowsApps\\([^_\\]+)_[^\\]*_([a-z0-9]{13})\\""").find(program)?.let { "${it.groupValues[1]}_${it.groupValues[2]}" }

        val appFolder get() = folder(System.getenv("LOCALAPPDATA")?.let(::File) ?: File(System.getProperty("user.home"), ".local/share"), storeName)

        /** Windows hides what an app from the Store writes elsewhere, and then Word couldn't open a file from here. */
        fun folder(local: File, storeName: String?) = File(if (storeName == null) local else File(local, "Packages/$storeName/LocalState"), "ToledoSolution")
    }
}

/** Moves this file over [target]. On Windows, File.renameTo refuses to replace a file. */
fun File.replace(target: File) {
    Files.move(toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/** Small settings in one JSON file. */
class Prefs(private val file: File) {
    private var values = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())

    @Synchronized fun getString(key: String): String? = if (values.isNull(key)) null else values.getString(key)
    @Synchronized fun getBoolean(key: String, default: Boolean) = values.optBoolean(key, default)
    @Synchronized fun getLong(key: String, default: Long = 0) = values.optLong(key, default)
    @Synchronized fun getStringSet(key: String): Set<String>? = values.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) }.toSet() }

    /** Null removes [key]. */
    @Synchronized
    fun put(key: String, value: Any?) {
        values.put(key, if (value is Set<*>) JSONArray(value) else value)
        write()
    }

    @Synchronized
    fun clear() {
        values = JSONObject()
        write()
    }

    private fun write() {
        file.parentFile.mkdirs()
        val next = File(file.path + ".new")
        next.writeText(values.toString())
        next.replace(file)
    }
}
