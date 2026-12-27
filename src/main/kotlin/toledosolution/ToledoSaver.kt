package toledosolution

import toledosolution.data.Archive
import toledosolution.data.Attachment
import toledosolution.data.ContentItem
import toledosolution.data.ContentKind
import toledosolution.data.Course
import toledosolution.data.Disk
import toledosolution.data.IsVideo
import toledosolution.data.Kept
import toledosolution.data.NotSignedIn
import toledosolution.data.SiteBusy
import toledosolution.data.Store
import toledosolution.data.Toledo
import toledosolution.data.ToledoRefused
import toledosolution.data.TooLarge
import toledosolution.ui.isToledoFile
import toledosolution.ui.readableHtml
import kotlinx.coroutines.delay
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/** The space that the student gave Toledo files is used up. */
class NoRoom : IOException()

/** How far the saving of one course is. [name] is the file that it's downloading now, with [bytes] so far. */
data class Saving(
    val course: String, val done: Int = 0, val total: Int? = null, val name: String? = null, val bytes: Long = 0,
    val videos: Int = 0, val tooLarge: Int = 0, val failed: Int = 0,
    /** What the site answered to the last file that failed. */
    val code: Int? = null,
    /** The archive is too busy, so the app tries again at this time. */
    val waitsUntil: Instant? = null,
)

/**
 * Opens everything in a course, so that [kept] has it for later. Videos only count with [videos]. It goes one file at a time with
 * a [pause] in between, and skips the files that didn't change.
 */
class ToledoSaver(
    private val toledo: Toledo, private val archive: Archive, private val kept: Kept, private val folder: File,
    private val videos: Boolean = false, private val pause: Long = PAUSE, private val waits: List<Long> = WAITS,
    /** Whether another course can go first when this one keeps failing. */
    private val othersWait: () -> Boolean = { false },
    private val onProgress: (Saving) -> Unit = {},
) {
    private class Wanted(val url: String, val name: String?, val item: ContentItem)

    /** The files of a course in the archive, which has them all on one page. */
    private var wanted: MutableList<Wanted>? = null
    private var failuresInARow = 0
    private var saving = Saving("")
        set(value) {
            field = value
            onProgress(value)
        }

    suspend fun save(course: Course, userId: String?) {
        saving = Saving(course.id)
        failuresInARow = 0
        wanted = if (Archive.has(course.id)) mutableListOf() else null
        if (!Archive.has(course.id)) {
            skipRefused { toledo.announcements(course) }
            if (userId != null) skipRefused { toledo.grades(course.id, userId) }
        }
        if (wanted != null) patiently { archive.contents(course.id, null) }
        folder(course.id, null, 0)
        val files = wanted?.distinctBy { it.url } ?: return
        wanted = null
        saving = saving.copy(total = files.size)
        val queue = ArrayDeque(files)
        val tries = mutableMapOf<String, Int>()
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            try {
                file(next.url, next.name, next.item)
                failuresInARow = 0
            } catch (e: IOException) {
                rest(e)
                // It comes back after the other files, because the problem can be with this one alone.
                if (tries.merge(next.url, 1, Int::plus)!! < MAX_TRIES) queue.addLast(next) else failed(e)
            }
        }
    }

    /** Tries [load] again later for as long as the archive is too busy. */
    private suspend fun <T> patiently(load: suspend () -> T): T {
        while (true) {
            try {
                return load().also { failuresInARow = 0 }
            } catch (e: IOException) {
                rest(e)
            }
        }
    }

    /** Leaves the archive alone for a while, longer each time. Throws [e] when waiting doesn't help, or when it took too long. */
    private suspend fun rest(e: IOException) {
        if (e is NotSignedIn || e is NoRoom || e is ToledoRefused && !e.down && !e.busy) throw e
        if (failuresInARow > 0 && othersWait()) throw e
        val wait = waits.getOrNull(failuresInARow++) ?: throw e
        // Not all students at the same moment.
        val time = wait + (wait * Random.nextDouble(0.5)).toLong()
        saving = saving.copy(waitsUntil = Instant.now().plusMillis(time))
        delay(time)
        saving = saving.copy(waitsUntil = null)
    }

    private fun failed(e: IOException) {
        saving = saving.copy(failed = saving.failed + 1, code = (e as? ToledoRefused)?.code)
    }

    private suspend fun folder(course: String, id: String?, depth: Int) {
        if (depth > MAX_DEPTH) return
        val items: List<ContentItem> = skipRefused { if (Archive.has(course)) archive.contents(course, id) else toledo.contents(course, id) }.orEmpty()
        for (item in items) {
            for (link in Jsoup.parse(readableHtml(item.html)).select("a[href]")) {
                // The text of a link isn't always the name of the file.
                if (isToledoFile(link.attr("href")) && (videos || !Kept.isVideo(link.text()))) file(link.attr("href"), null, item)
            }
            when (item.kind) {
                ContentKind.FOLDER -> folder(course, item.id, depth + 1)
                ContentKind.DOCUMENT, ContentKind.FILE -> {
                    val attachments: List<Attachment> = skipRefused { if (Archive.has(course)) archive.attachments(course, item.id) else toledo.attachments(course, item.id) }.orEmpty()
                    for (it in attachments) file(if (Archive.has(course)) it.id else toledo.attachmentUrl(course, item.id, it.id), it.name, item)
                }
                else -> Unit
            }
        }
    }

    private suspend fun file(url: String, name: String?, item: ContentItem) {
        wanted?.let {
            it += Wanted(url, name, item)
            return
        }
        if (!videos && name != null && Kept.isVideo(name)) {
            saving = saving.copy(videos = saving.videos + 1)
            return
        }
        val saved = kept.fileDate(url)
        if (saved == null || item.modified?.isAfter(saved) == true) {
            // Otherwise it would push out the files that the student opened.
            if (kept.room() < MIN_ROOM) throw NoRoom()
            saving = saving.copy(name = name ?: item.title, bytes = 0)
            val file = skipRefused {
                toledo.download(url, folder, name, videos, minOf(kept.room(), kept.largest())) { if (it - saving.bytes >= STEP) saving = saving.copy(bytes = it) }
            } ?: return
            // It was too large to keep.
            if (file.parentFile == folder) {
                file.delete()
                saving = saving.copy(tooLarge = saving.tooLarge + 1)
                return
            }
            delay(pause)
        }
        saving = saving.copy(done = saving.done + 1)
    }

    /** One item that Toledo doesn't give must not stop the rest. */
    private suspend fun <T> skipRefused(load: suspend () -> T): T? = try {
        load()
    } catch (e: NotSignedIn) {
        throw e
    } catch (e: SiteBusy) {
        throw e
    } catch (_: IsVideo) {
        saving = saving.copy(videos = saving.videos + 1)
        null
    } catch (_: TooLarge) {
        saving = saving.copy(tooLarge = saving.tooLarge + 1)
        null
    } catch (e: IOException) {
        if (e !is ToledoRefused || e.down || e.busy) throw e
        failed(e)
        null
    }

    companion object {
        private const val MAX_DEPTH = 12
        /** Many students can use the app at the same time, so each one goes slowly. */
        private const val PAUSE = 1000L
        private const val MAX_TRIES = 3
        /** In milliseconds, after each failure in a row. */
        private val WAITS = listOf(1L, 2, 5, 10, 15, 15).map { it * 60_000 }
        private const val STEP = 500_000L
        private const val ALL = "all"
        private const val MIN_ROOM = 100_000_000L

        fun kept(disk: Disk): Kept {
            val store = Store(disk)
            return Kept(File(disk.files, "toledo"), videos = { store.settings.toledoSaveVideos }) {
                store.settings.toledoSpace.let { if (it == 0) Long.MAX_VALUE else it * 1_000_000_000L }
            }
        }

        /** The times that each course was last saved, by its id. */
        private fun times(disk: Disk) = disk.prefs("saved-courses")

        /** Forgets when each course was saved, so that the next time starts with all of them. */
        fun startOver(disk: Disk) = times(disk).clear()

        /** Saves the courses that weren't saved in the last day. The archive isn't part of this, because KU Leuven asks to spare it. */
        suspend fun saveAll(disk: Disk, toledo: Toledo, archive: Archive, kept: Kept, now: Instant = Instant.now(), pause: Long = PAUSE) {
            val saver = ToledoSaver(toledo, archive, kept, File(disk.cache, "saving"), Store(disk).settings.toledoSaveVideos, pause)
            val times = times(disk)
            if (Duration.between(Instant.ofEpochMilli(times.getLong(ALL)), now) < Duration.ofDays(1)) return
            val userId = toledo.userId()
            for (course in toledo.courses(userId).sortedBy { it.community }) {
                if (Duration.between(Instant.ofEpochMilli(times.getLong(course.id)), now) < Duration.ofDays(1)) continue
                saver.save(course, userId)
                times.put(course.id, now.toEpochMilli())
            }
            times.put(ALL, now.toEpochMilli())
        }
    }
}

/** Which file is on its way, so that a slow archive doesn't look stuck. */
fun savingText(saving: Saving): String {
    saving.waitsUntil?.let {
        val time = DateTimeFormatter.ofPattern("HH:mm").format(it.atZone(ZoneId.systemDefault()))
        return t("The archive is busy. The app tries again at $time.", "Het archief is druk bezet. De app probeert het opnieuw om $time.", "Les archives sont surchargées. L'app réessaie à $time.") +
            saving.total?.let { total -> " (${saving.done}/$total)" }.orEmpty()
    }
    val total = saving.total ?: return t("Looking for the files…", "Bestanden zoeken…", "Recherche des fichiers…")
    val at = minOf(saving.done + saving.videos + saving.tooLarge + saving.failed + 1, total)
    val size = if (saving.bytes > 0) " (${saving.bytes / 1_000_000} MB)" else ""
    return t("Saving file $at of $total", "Bestand $at van $total bewaren", "Enregistrement du fichier $at sur $total") + saving.name?.let { ": $it$size" }.orEmpty()
}

/** What was saved, and why the rest wasn't. */
fun savedText(saving: Saving) = listOfNotNull(
    t("Files on your computer: ${saving.done}.", "Bestanden op je computer: ${saving.done}.", "Fichiers sur ton ordinateur : ${saving.done}."),
    saving.videos.takeIf { it > 0 }?.let { t("Videos skipped: $it. You can turn them on in the settings.", "Video's overgeslagen: $it. Je kunt ze aanzetten in de instellingen.", "Vidéos ignorées : $it. Tu peux les activer dans les réglages.") },
    saving.tooLarge.takeIf { it > 0 }?.let { t("Too large: $it.", "Te groot: $it.", "Trop volumineux : $it.") },
    saving.failed.takeIf { it > 0 }?.let {
        val code = saving.code?.let { code -> " ($code)" }.orEmpty()
        t("Not given by the archive: $it$code.", "Niet gekregen van het archief: $it$code.", "Refusés par les archives : $it$code.")
    },
).joinToString(" ")
