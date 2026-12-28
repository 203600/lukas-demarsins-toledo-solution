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
import java.nio.file.Files

/** Which lesson recordings are on this computer, and which are on their way. All by the address of their player. */
data class RecordingsState(
    val saved: Set<String> = emptySet(),
    /** The first one is downloading now. */
    val queue: List<String> = emptyList(),
    val percent: Int = 0,
    /** Whether the student can find them in File Explorer. */
    val visible: Boolean = false,
)

/**
 * Lesson recordings that the student saves to watch without internet. They come from the site of the player, so the
 * archive has no work with them. They go in [videos] with a folder for each course, where the student finds them in
 * File Explorer. On a computer that others use, that is null, and they stay in the app's own storage, which it erases.
 */
class Recordings(
    private val kept: Kept, private val folder: File, private val scope: CoroutineScope,
    /** Remembers where each recording is. */
    private val places: Prefs, private val videos: () -> File?, private val site: String = SITE,
) {
    private val mutable = MutableStateFlow(RecordingsState())
    val state = mutable.asStateFlow()
    private var work: Job? = null
    private val waiting = mutableMapOf<String, File?>()

    fun file(url: String): File? = visible(url) ?: kept.file(url)

    /** The file that the student can find, unless they moved or deleted it. */
    fun visible(url: String): File? = places.getString(url)?.let(::File)?.takeIf { it.isFile }

    /** Where the recording [item] of [course] goes, without the ending of its name. */
    private fun place(course: String, item: ContentItem) = videos()?.let { File(File(it, Toledo.safeName(course)), Toledo.safeName(item.title.removeSuffix(".mp4"))) }

    /** Puts the downloaded [file] at [place], next to another recording with the same name. */
    private fun put(url: String, file: File, place: File) {
        place.parentFile.mkdirs()
        val target = generateSequence(1) { it + 1 }.map { File("${place.path}${if (it == 1) "" else " ($it)"}.mp4") }.first { !it.exists() }
        try {
            Files.move(file.toPath(), target.toPath())
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        places.put(url, target.path)
    }

    /** Looks which of [items] are on this computer. The ones that an older version of the app saved also get their place. */
    suspend fun look(course: String, items: List<ContentItem>) {
        val recordings = items.filter { it.url != null && Archive.isRecording(it.url) }
        if (recordings.isEmpty()) return
        val urls = recordings.map { it.url!! }
        val here = withContext(Dispatchers.IO) {
            for (item in recordings) if (visible(item.url!!) == null && kept.fileDate(item.url) != null) {
                val place = place(course, item) ?: break
                runCatching { put(item.url, kept.file(item.url)!!, place) }.onSuccess { kept.remove(item.url) }
            }
            urls.filter { visible(it) != null || kept.fileDate(it) != null }
        }
        mutable.update { it.copy(saved = it.saved - urls.toSet() + here, visible = videos() != null) }
    }

    /** Saves the recordings in [items] one by one. [onStop] gets a message when they are all done, or when it can't go on. */
    fun save(course: String, items: List<ContentItem>, onStop: (String) -> Unit) {
        val new = items.filter { it.url != null && Archive.isRecording(it.url) }
        synchronized(waiting) { new.forEach { waiting[it.url!!] = place(course, it) } }
        mutable.update { now -> now.copy(queue = now.queue + new.map { it.url!! }.filter { it !in now.queue && (it !in now.saved || file(it) == null) }) }
        if (work?.isActive == true) return
        work = scope.launch {
            var failed = 0
            try {
                while (true) {
                    val url = state.value.queue.firstOrNull() ?: break
                    val done = try {
                        withContext(Dispatchers.IO) { download(url, synchronized(waiting) { waiting.remove(url) }) }
                        true
                    } catch (_: DiskFull) {
                        onStop(t("There's not enough space on this computer for this recording.", "Er is niet genoeg plaats op deze computer voor deze opname.", "Il n'y a pas assez de place sur cet ordinateur pour cet enregistrement."))
                        return@launch
                    } catch (_: TooLarge) {
                        onStop(t("There's no more space for Toledo files. You can change that in the settings.", "Er is geen plaats meer voor Toledo-bestanden. Dat kun je aanpassen in de instellingen.", "Il n'y a plus de place pour les fichiers Toledo. Tu peux changer cela dans les réglages."))
                        return@launch
                    } catch (_: IOException) {
                        failed++
                        false
                    }
                    mutable.update { it.copy(saved = if (done) it.saved + url else it.saved, queue = it.queue - url, percent = 0) }
                }
                onStop(
                    if (failed == 0 && videos() != null) t("The recordings are in your Videos folder", "De opnames staan in je map Video's", "Les enregistrements sont dans ton dossier Vidéos")
                    else if (failed == 0) t("The recordings are on your computer", "De opnames staan op je computer", "Les enregistrements sont sur ton ordinateur")
                    else t("Couldn't save $failed recordings. Try those again later.", "$failed opnames niet kunnen bewaren. Probeer die later opnieuw.", "$failed enregistrements n'ont pas pu être gardés. Réessaie plus tard."),
                )
            } finally {
                mutable.update { it.copy(queue = emptyList(), percent = 0) }
            }
        }
    }

    suspend fun delete(url: String) {
        withContext(Dispatchers.IO) {
            kept.remove(url)
            // Only an empty folder of a course goes too.
            visible(url)?.let { if (it.delete()) it.parentFile.delete() }
            if (visible(url) == null) places.put(url, null)
        }
        // Another program can have it open.
        if (file(url) != null) return
        mutable.update { it.copy(saved = it.saved - url) }
    }

    /** After a logout. */
    fun clear() {
        work?.cancel()
        mutable.value = RecordingsState()
    }

    private suspend fun download(url: String, place: File?) {
        val number = url.removePrefix(Archive.PLAYER)
        // 720 lines high if there is such a version, and otherwise what the site picks.
        val connection = open("$site/p/$PARTNER/sp/${PARTNER}00/playManifest/entryId/$number/format/url/protocol/https/flavorParamIds/$HIGH/a.mp4")
            ?: open("$site/p/$PARTNER/sp/${PARTNER}00/playManifest/entryId/$number/format/url/protocol/https/a.mp4") ?: throw IOException("No recording")
        folder.mkdirs()
        val file = File(folder, "$number.mp4")
        try {
            val size = connection.contentLengthLong
            if (place != null && size > minOf(folder.usableSpace, place.parentFile.apply { mkdirs() }.usableSpace) - SPARE) throw DiskFull()
            // Otherwise it would push out the files that the student saved before.
            if (place == null && size > minOf(kept.room(), kept.largest())) throw TooLarge()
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
            if (place != null) put(url, file, place)
            else if (kept.keep(url, file, always = true) == file) throw TooLarge()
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

    private class DiskFull : IOException()

    private companion object {
        /** Windows itself needs some room too. */
        const val SPARE = 1_000_000_000L
        const val SITE = "https://cdnapisec.kaltura.com"
        const val PARTNER = "2375821"
        const val HIGH = "487081"
    }
}
