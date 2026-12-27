package toledosolution.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toledosolution.t
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Which lesson recordings are on this computer, and which are on their way. All by the address of their player. */
data class RecordingsState(
    val saved: Set<String> = emptySet(),
    /** The first one is downloading now. */
    val queue: List<String> = emptyList(),
    val percent: Int = 0,
)

/**
 * Lesson recordings that the student saves to watch without internet. They only play in the app, and go when the
 * student logs out. They come from the site of the player, so the archive has no work with them.
 */
class Recordings(private val kept: Kept, private val folder: File, private val scope: CoroutineScope, private val site: String = SITE) {
    private val mutable = MutableStateFlow(RecordingsState())
    val state = mutable.asStateFlow()
    private var work: Job? = null

    fun file(url: String): File? = kept.file(url)

    /** Looks which of [items] are on this computer. */
    suspend fun look(items: List<ContentItem>) {
        val urls = items.mapNotNull { it.url }.filter(Archive::isRecording)
        if (urls.isEmpty()) return
        val here = withContext(Dispatchers.IO) { urls.filter { kept.fileDate(it) != null } }
        mutable.update { it.copy(saved = it.saved - urls.toSet() + here) }
    }

    /** Saves the recordings at [urls] one by one. [onStop] gets a message when they are all done, or when it can't go on. */
    fun save(urls: List<String>, onStop: (String) -> Unit) {
        mutable.update { now -> now.copy(queue = now.queue + urls.filter { Archive.isRecording(it) && it !in now.queue && it !in now.saved }) }
        if (work?.isActive == true) return
        work = scope.launch {
            var failed = 0
            try {
                while (true) {
                    val url = state.value.queue.firstOrNull() ?: break
                    val done = try {
                        withContext(Dispatchers.IO) { download(url) }
                        true
                    } catch (_: TooLarge) {
                        onStop(t("There's no more space for course files. You can change that in the settings.", "Er is geen plaats meer voor bestanden van je vakken. Dat kun je aanpassen in de instellingen.", "Il n'y a plus de place pour les fichiers de tes cours. Tu peux changer cela dans les réglages."))
                        return@launch
                    } catch (_: IOException) {
                        failed++
                        false
                    }
                    mutable.update { it.copy(saved = if (done) it.saved + url else it.saved, queue = it.queue - url, percent = 0) }
                }
                onStop(
                    if (failed == 0) t("The recordings are on your computer", "De opnames staan op je computer", "Les enregistrements sont sur ton ordinateur")
                    else t("Couldn't save $failed recordings. Try those again later.", "$failed opnames niet kunnen bewaren. Probeer die later opnieuw.", "$failed enregistrements n'ont pas pu être gardés. Réessaie plus tard."),
                )
            } finally {
                mutable.update { it.copy(queue = emptyList(), percent = 0) }
            }
        }
    }

    suspend fun delete(url: String) {
        withContext(Dispatchers.IO) { kept.remove(url) }
        mutable.update { it.copy(saved = it.saved - url) }
    }

    /** After a logout. */
    fun clear() {
        work?.cancel()
        mutable.value = RecordingsState()
    }

    private suspend fun download(url: String) {
        val number = url.removePrefix(Archive.PLAYER)
        // 720 lines high if there is such a version, and otherwise what the site picks.
        val connection = open("$site/p/$PARTNER/sp/${PARTNER}00/playManifest/entryId/$number/format/url/protocol/https/flavorParamIds/$HIGH/a.mp4")
            ?: open("$site/p/$PARTNER/sp/${PARTNER}00/playManifest/entryId/$number/format/url/protocol/https/a.mp4") ?: throw IOException("No recording")
        folder.mkdirs()
        val file = File(folder, "$number.mp4")
        try {
            val size = connection.contentLengthLong
            // Otherwise it would push out the files that the student saved before.
            if (size > minOf(kept.room(), kept.largest())) throw TooLarge()
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        currentJob().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        total += count
                        val percent = if (size > 0) (total * 100 / size).toInt() else 0
                        if (percent != state.value.percent) mutable.update { it.copy(percent = percent) }
                    }
                    // A connection that ends too early must not leave half a video.
                    if (size > 0 && total != size) throw IOException("Only $total of $size bytes")
                }
            }
            currentJob().ensureActive()
            if (kept.keep(url, file, always = true) == file) throw TooLarge()
        } finally {
            connection.disconnect()
            file.delete()
        }
    }

    private suspend fun currentJob() = kotlin.coroutines.coroutineContext

    /** Null when the site doesn't have this version. It never gets a login. */
    private fun open(address: String): HttpURLConnection? {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        if (connection.responseCode == 200 && connection.contentType.orEmpty().startsWith("video/")) return connection
        connection.disconnect()
        return null
    }

    private companion object {
        const val SITE = "https://cdnapisec.kaltura.com"
        const val PARTNER = "2375821"
        const val HIGH = "487081"
    }
}
