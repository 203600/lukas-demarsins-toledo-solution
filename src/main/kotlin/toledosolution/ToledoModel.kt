package toledosolution

import toledosolution.data.Lessons
import toledosolution.data.ContentItem
import toledosolution.data.Announcement
import toledosolution.data.Archive
import toledosolution.data.CalendarEntry
import toledosolution.data.Course
import toledosolution.data.CourseFolder
import toledosolution.data.Disk
import toledosolution.data.NotSignedIn
import toledosolution.data.Portal
import toledosolution.data.Recordings
import toledosolution.data.Store
import toledosolution.data.Toledo
import toledosolution.data.ToledoRefused
import toledosolution.data.ToledoUpdate
import toledosolution.data.UpdateKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit

data class ToledoState(
    /** Null until the student has logged in on this computer. Without a login now, the rest is what was kept. */
    val userId: String? = null,
    val courses: List<Course> = emptyList(),
    val news: List<Announcement> = emptyList(),
    val calendar: List<CalendarEntry> = emptyList(),
    val loading: Boolean = false,
    /** The student was logged in before, but Toledo ended the session. */
    val expired: Boolean = false,
    val failed: Boolean = false,
    /** It failed because Toledo itself has a problem. */
    val down: Boolean = false,
    /** From Toledo's start page, which has its own login. */
    val portal: Portal? = null,
    /** The app should try to log in to the start page out of sight, see PortalImport. */
    val portalLogin: Boolean = false,
    /** Toledo accepted the login since the app started. */
    val signedIn: Boolean = userId != null,
    /** When Toledo last answered, for what was kept. */
    val keptAt: Instant? = null,
    /** From KU Leuven's temporary archive. Null when the student isn't logged in there. */
    val archive: List<Course>? = null,
    /** The archive didn't give the courses yet, and the app tries again by itself. */
    val archiveBusy: Boolean = false,
    /** The course whose files the app is saving because the student asked. */
    val saving: Saving? = null,
    /** The courses that come after it. */
    val toSave: List<Course> = emptyList(),
) {
    /** There are courses to show, maybe from an earlier time. */
    val known get() = userId != null

    /** Toledo can't be read now, so this shows what was kept on the computer. */
    val offline get() = known && (!signedIn || failed)

    /** The archive has older files, so it's only for when Toledo can't be read. */
    val archived get() = if (signedIn && !failed) emptyList() else archive.orEmpty()

    /** Without the announcements that [news] already has, with their text. */
    val updates: List<ToledoUpdate> get() {
        val titles = news.map { it.title }.toSet()
        return portal?.updates.orEmpty().filter { it.kind != UpdateKind.ANNOUNCEMENT || it.title !in titles }
    }

    /** The course that [update] is about, when Blackboard gave the courses. */
    fun course(update: ToledoUpdate) = courses.find { it.code == update.courseCode } ?: courses.find { it.name == update.course } ?: archived.find { it.code == update.courseCode || it.name == update.course }
}

/** The logins that the student did on web pages in the app. */
interface Logins {
    /** The cookies for [url], as a browser would send them. */
    fun cookies(url: String): String?

    /** Ends all logins. */
    fun clear()
}

/** The student's Toledo data. What Toledo answered and the files the student opened stay on the computer until they log out. */
class ToledoModel(private val disk: Disk, private val logins: Logins, private val scope: CoroutineScope) {
    private val prefs = disk.prefs("toledo")
    private val store = Store(disk)
    private val folder = File(disk.cache, "downloads")
    private val kept = ToledoSaver.kept(disk)
    val api = Toledo(logins::cookies, kept = kept)
    val archive = Archive(logins::cookies, kept)
    val recordings = Recordings(kept, File(folder, "recordings"), scope, disk.prefs("recordings"), videos = ::visibleFolder)
    private val saved = Toledo({ null }, kept = kept, offline = true)

    private val courseFolder = CourseFolder(
        kept, disk.prefs("course-files"),
        contents = { course, id -> if (Archive.has(course)) archive.contents(course, id) else saved.contents(course, id) },
        attachments = { course, id -> if (Archive.has(course)) archive.attachments(course, id) else saved.attachments(course, id) },
        address = { course, item, id -> if (Archive.has(course)) id else api.attachmentUrl(course, item, id) },
    )

    /** Where the student finds saved files. Others who use this computer must not find them. */
    private fun visibleFolder() = if (store.settings.ownComputer == true) File(Disk.videos, App.name) else null

    /** The folder with everything of [course] that is on this computer. Null when that is nothing, or when others use this computer. */
    suspend fun folder(course: Course): File? = withContext(Dispatchers.IO) {
        val folder = File(visibleFolder() ?: return@withContext null, Toledo.safeName(course.name))
        courseFolder.fill(course.id, folder)
        folder.takeIf { !it.list().isNullOrEmpty() }
    }

    private val mutable = MutableStateFlow(ToledoState())
    val state = mutable.asStateFlow()

    init {
        folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 24 * 3600_000 }?.forEach { it.delete() }
        scope.launch {
            if (prefs.getBoolean("used", false)) showSaved()
            // Also before the first login, so that a new student doesn't log in to a Toledo that is down.
            refresh()
        }
    }

    private suspend fun loadArchive() {
        val courses = try {
            archive.courses()
        } catch (_: NotSignedIn) {
            null
        } catch (_: IOException) {
            mutable.update { it.copy(archiveBusy = it.archive == null) }
            return
        }
        if (courses != null) prefs.put("used", true)
        mutable.update { it.copy(archive = courses, archiveBusy = false) }
    }

    private var waitingForArchive: Job? = null

    /** Reads the courses in the archive, and goes on by itself when it's too busy, with longer and longer pauses. */
    private suspend fun openArchive() {
        loadArchive()
        if (!state.value.archiveBusy || waitingForArchive?.isActive == true) return
        waitingForArchive = scope.launch {
            for (seconds in listOf(30, 60, 120, 300, 600)) {
                delay(seconds * 1000L)
                loadArchive()
                if (!state.value.archiveBusy) break
            }
            mutable.update { it.copy(archiveBusy = false) }
        }
    }

    /** The student closed the login page of the archive, or it closed by itself after the login. */
    fun archiveLoginDone(onDone: (String) -> Unit) {
        scope.launch {
            openArchive()
            val now = state.value
            onDone(
                if (now.archive != null) t("You're logged in to the archive", "Je bent ingelogd bij het archief", "Tu es connecté aux archives")
                else if (now.archiveBusy) t("The archive is very busy. The app keeps trying.", "Het archief is erg druk. De app blijft proberen.", "Les archives sont très occupées. L'appli continue d'essayer.")
                else t("You're not logged in to the archive yet", "Je bent nog niet ingelogd bij het archief", "Tu n'es pas encore connecté aux archives"),
            )
            refresh()
        }
    }

    /** What was kept, until Toledo answers. */
    private suspend fun showSaved() {
        val portal = quietly { saved.portal() }
        val userId = quietly { saved.userId() }
        val courses = userId?.let { quietly { saved.courses(it) } }
        val news = courses.orEmpty().take(NEWS_COURSES).mapNotNull { quietly { saved.announcements(it, NEWS_EACH) } }
        mutable.update {
            it.copy(
                portal = portal, userId = userId.takeIf { courses != null }, courses = courses.orEmpty(),
                news = latest(news), calendar = store.deadlines, signedIn = false, keptAt = saved.keptAt,
            )
        }
    }

    private fun latest(news: List<List<Announcement>>) = news.flatten().sortedByDescending { it.posted ?: Instant.EPOCH }.take(20)

    /** Reads Toledo, or what was kept when that isn't possible. While Toledo is down, what was kept comes first, because it can take long to fail. */
    suspend fun <T> read(block: suspend Toledo.() -> T): T {
        if (!state.value.offline) return try {
            api.block()
        } catch (e: IOException) {
            if (e is NotSignedIn) mutable.update { it.copy(signedIn = false, expired = true) }
            quietly { saved.block() } ?: throw e
        }
        return quietly { saved.block() } ?: api.block()
    }

    private var triedPortalLogin = false

    private fun loadPortal() {
        scope.launch {
            try {
                val portal = api.portal()
                prefs.put("used", true)
                // What is on screen here needs no notification.
                store.toledoKnown = portal.updates.map { it.id }.toSet()
                store.toledoLoginAsked = false
                mutable.update { it.copy(portal = portal, portalLogin = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: NotSignedIn) {
                mutable.update { it.copy(portal = null, portalLogin = !triedPortalLogin && prefs.getBoolean("used", false)) }
            } catch (_: Exception) {
                // The last version stays.
            }
        }
    }

    /** The app tried to log in to the start page. */
    fun portalLoginDone(worked: Boolean) {
        triedPortalLogin = true
        mutable.update { it.copy(portalLogin = false) }
        if (worked) loadPortal()
    }

    fun refresh() {
        if (state.value.loading) return
        loadPortal()
        mutable.update { it.copy(loading = true, failed = false, down = false) }
        scope.launch {
            try {
                val userId = api.userId()
                prefs.put("used", true)
                // Someone else logged in on this computer.
                if (state.value.userId.let { it != null && it != userId }) {
                    stopSaving()
                    kept.clear()
                }
                val courses = api.courses(userId)
                mutable.update { it.copy(userId = userId, courses = courses, expired = false, signedIn = true, keptAt = Instant.now()) }
                coroutineScope {
                    val calendar = async { quietly { api.calendar(Instant.now().minus(1, ChronoUnit.DAYS)) } }
                    val news = courses.take(NEWS_COURSES).map { async { quietly { api.announcements(it, NEWS_EACH) } } }
                    val allNews = latest(news.awaitAll().filterNotNull())
                    calendar.await()?.let { store.deadlines = it }
                    mutable.update { it.copy(news = allNews, calendar = calendar.await() ?: it.calendar) }
                }
                saveAll()
            } catch (e: CancellationException) {
                throw e
            } catch (_: NotSignedIn) {
                mutable.update { it.copy(expired = prefs.getBoolean("used", false), signedIn = false) }
            } catch (e: Exception) {
                mutable.update { it.copy(failed = true, down = (e as? ToledoRefused)?.down == true) }
                openArchive()
            }
            mutable.update { it.copy(loading = false) }
        }
    }

    /** Stops with [IsVideo] when it's a video, unless the student asks for the whole [videos]. */
    suspend fun download(url: String, name: String?, videos: Boolean = false): File = read { download(url, folder, name, videos) }

    /** All lesson recordings of a course in Toledo. [read] opens their page, which is slow, so the app remembers them for a while. */
    suspend fun lessons(courseId: String, read: suspend (String) -> String?): List<ContentItem> {
        val url = Lessons.list(courseId)
        fun kept() = kept.text(url)?.let(Lessons::recordings)
        val recent = withContext(Dispatchers.IO) { kept.date(url)?.isAfter(Instant.now().minusSeconds(600)) == true }
        if (recent || state.value.offline) withContext(Dispatchers.IO) { kept() }?.let { return it }
        val answer = read(url) ?: return withContext(Dispatchers.IO) { kept() } ?: throw IOException("The recordings didn't load")
        val recordings = Lessons.recordings(answer).orEmpty()
        if (recordings.isNotEmpty()) withContext(Dispatchers.IO) { kept.keep(url, answer) }
        return recordings
    }

    /** The file from [url] when it's on the computer already. */
    suspend fun keptFile(url: String): File? = withContext(Dispatchers.IO) { kept.file(url) }

    suspend fun usedSpace(): Long = withContext(Dispatchers.IO) { kept.size() }

    /** After the student changed the settings for saving courses. */
    fun saveSettingsChanged() {
        saveAll()
        scope.launch(Dispatchers.IO) { kept.makeRoom() }
    }

    private var savingAll: Job? = null
    private var savedWith: List<Any>? = null

    /** Saves the files of all courses, each at most once a day. This goes on for as long as the app runs. */
    fun saveAll() {
        val settings = store.settings
        // With other settings, more files can fit.
        val now = listOf(settings.toledoSave, settings.toledoSaveVideos, settings.toledoSpace, settings.ownComputer == true)
        val changed = savedWith != null && savedWith != now
        savedWith = now
        val wanted = settings.toledoSave && settings.ownComputer == true
        if (!wanted || changed) savingAll?.cancel()
        if (!wanted || !state.value.signedIn || savingAll?.isActive == true) return
        savingAll = scope.launch(Dispatchers.IO) {
            if (changed) ToledoSaver.startOver(disk)
            // Without an answer, or when the space is full, it goes on from here the next time.
            quietly { ToledoSaver.saveAll(disk, api, archive, kept) }
        }
    }

    private fun stopSaving() {
        savingAll?.cancel()
        ToledoSaver.startOver(disk)
    }

    private var saving: Job? = null

    /** Saves all files of [course], after the courses that the student asked for before. Gives a message for each one when it stops. */
    fun save(course: Course, onDone: (String) -> Unit) {
        val now = state.value
        if (now.saving?.course == course.id || course in now.toSave) return
        mutable.update { it.copy(toSave = it.toSave + course) }
        if (saving?.isActive == true) return
        saving = scope.launch {
            val tries = mutableMapOf<String, Int>()
            try {
                while (true) {
                    val next = state.value.toSave.firstOrNull() ?: break
                    mutable.update { it.copy(toSave = it.toSave - next, saving = Saving(next.id)) }
                    val message = saveNow(next, again = tries.merge(next.id, 1, Int::plus)!! < MAX_TURNS)
                    if (message == null) mutable.update { it.copy(toSave = it.toSave + next) } else onDone("${next.name}: $message")
                }
            } finally {
                mutable.update { it.copy(saving = null, toSave = emptyList()) }
            }
        }
    }

    /** The message for the student, or null when [course] has to try [again] after the others. */
    private suspend fun saveNow(course: Course, again: Boolean): String? {
        var last = Saving(course.id)
        val saver = ToledoSaver(api, archive, kept, File(folder, "saving"), store.settings.toledoSaveVideos, othersWait = { state.value.toSave.isNotEmpty() }) { now ->
            last = now
            mutable.update { it.copy(saving = now) }
        }
        return try {
            withContext(Dispatchers.IO) { saver.save(course, state.value.userId) }
            savedText(last)
        } catch (_: NotSignedIn) {
            t("Log in to the archive again, then try once more", "Log opnieuw in bij het archief en probeer nog eens", "Reconnecte-toi aux archives, puis réessaie")
        } catch (_: NoRoom) {
            t("There's no more space for Toledo files. You can change that in the settings.", "Er is geen plaats meer voor Toledo-bestanden. Dat kun je aanpassen in de instellingen.", "Il n'y a plus de place pour les fichiers Toledo. Tu peux changer cela dans les réglages.")
        } catch (_: IOException) {
            if (again && state.value.toSave.isNotEmpty()) null
            else t("The archive stopped answering. Try again later to get the rest.", "Het archief antwoordt niet meer. Probeer later opnieuw voor de rest.", "Les archives ne répondent plus. Réessaie plus tard pour le reste.") + " " + savedText(last)
        }
    }

    fun logOut() {
        logins.clear()
        prefs.clear()
        saving?.cancel()
        recordings.clear()
        waitingForArchive?.cancel()
        stopSaving()
        folder.deleteRecursively()
        kept.clear()
        store.deadlines = emptyList()
        store.toledoKnown = null
        triedPortalLogin = false
        mutable.value = ToledoState()
        refresh()
    }

    /** One course that fails must not hide the others. */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val NEWS_COURSES = 8
        const val MAX_TURNS = 3
        const val NEWS_EACH = 5
    }
}
