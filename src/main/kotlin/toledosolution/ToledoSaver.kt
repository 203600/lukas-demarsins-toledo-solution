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

/** The space that the student gave Toledo files is used up. */
class NoRoom : IOException()

/**
 * Opens everything in a course, so that [kept] has it for later. Videos only count with [videos]. It goes one file at a time with
 * a [pause] in between, and skips the files that didn't change.
 */
class ToledoSaver(
    private val toledo: Toledo, private val archive: Archive, private val kept: Kept, private val folder: File,
    private val videos: Boolean = false, private val pause: Long = PAUSE, private val onFile: (Int) -> Unit = {},
) {
    private var files = 0

    suspend fun save(course: Course, userId: String?) {
        files = 0
        if (!Archive.has(course.id)) {
            skipRefused { toledo.announcements(course) }
            if (userId != null) skipRefused { toledo.grades(course.id, userId) }
        }
        folder(course.id, null, 0)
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
        if (!videos && name != null && Kept.isVideo(name)) return
        val saved = kept.fileDate(url)
        if (saved == null || item.modified?.isAfter(saved) == true) {
            // Otherwise it would push out the files that the student opened.
            if (kept.room() < MIN_ROOM) throw NoRoom()
            val file = skipRefused { toledo.download(url, folder, name, videos, minOf(kept.room(), kept.largest())) } ?: return
            // It was too large to keep.
            if (file.parentFile == folder) file.delete()
            delay(pause)
        }
        onFile(++files)
    }

    /** One item that Toledo doesn't give must not stop the rest. */
    private suspend fun <T> skipRefused(load: suspend () -> T): T? = try {
        load()
    } catch (e: NotSignedIn) {
        throw e
    } catch (e: SiteBusy) {
        throw e
    } catch (_: IsVideo) {
        null
    } catch (_: TooLarge) {
        null
    } catch (e: IOException) {
        if (e is ToledoRefused && !e.down && !e.busy) null else throw e
    }

    companion object {
        private const val MAX_DEPTH = 12
        /** Many students can use the app at the same time, so each one goes slowly. */
        private const val PAUSE = 1000L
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
