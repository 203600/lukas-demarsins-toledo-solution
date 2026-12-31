package toledosolution

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import toledosolution.data.AppUpdate
import toledosolution.data.Archive
import toledosolution.data.ContentItem
import toledosolution.data.ContentKind
import toledosolution.data.Course
import toledosolution.data.IsVideo
import toledosolution.data.Kept
import toledosolution.data.KuLoket
import toledosolution.data.Lessons
import toledosolution.data.NotSignedIn
import toledosolution.data.Opener
import toledosolution.data.Toledo
import toledosolution.data.Updater
import toledosolution.ui.CourseSource
import toledosolution.ui.UiActions
import toledosolution.ui.isToledoFile
import toledosolution.web.PageResults
import toledosolution.web.WebEngine
import toledosolution.web.importExams
import toledosolution.web.importPortal
import toledosolution.web.opensInApp
import toledosolution.web.play
import toledosolution.web.playRecording
import toledosolution.web.readRecordings
import toledosolution.web.show
import java.io.IOException
import kotlin.concurrent.thread

/** Does what the screens ask for: opening pages, files and videos, and handing on what the pages answer. */
class Desk(
    private val model: AppModel, private val toledo: ToledoModel, private val web: WebEngine,
    private val opener: Opener, private val scope: CoroutineScope, private val wipe: Wipe,
) {
    var quit: () -> Unit = {}

    /** The pages answer on their own thread. */
    private fun <T> later(block: (T) -> Unit): (T) -> Unit = { value -> scope.launch { block(value) } }

    private val results = PageResults(
        exams = later(model::examsFound), portalLogin = later(toledo::portalLoginDone),
        closed = later { url ->
            if (url == Archive.LOGIN) toledo.archiveLoginDone(model::show)
            else if ("kuleuven" in url) toledo.refresh()
        },
    )

    fun signedIn() {
        model.importExams()
    }

    fun importExams() = web.importExams(results)
    fun importPortal() = web.importPortal(results)

    private fun open(url: String) {
        // A login must not stay behind on a computer of others.
        if (opensInApp(url) && model.state.value.settings.ownComputer == null) model.show(t("First say under Toledo whose computer this is", "Zeg eerst bij Toledo van wie deze computer is", "Indique d'abord sous Toledo à qui est cet ordinateur"))
        else if (opensInApp(url)) web.show(url, if (url == KuLoket.EXAMS) results.telling() else results)
        else if (!opener.address(url)) model.show(t("Couldn't open that", "Kon dat niet openen", "Impossible d'ouvrir ça"))
    }

    /** The student asked for the exams, so the app says what it found. */
    private fun PageResults.telling() = PageResults({
        exams(it)
        val count = it.orEmpty().size
        scope.launch {
            model.show(if (count == 0) t("KU Loket has no exams for you yet", "KU Loket heeft nog geen examens voor jou", "KU Loket n'a pas encore d'examens pour toi") else t("Exams found: $count", "Examens gevonden: $count", "Examens trouvés : $count"))
        }
    }, portalLogin, closed)

    /** Opens a file from Toledo. A video plays without downloading it, unless the student wants the [whole] file. */
    private fun download(url: String, name: String?, whole: Boolean = false) {
        val label = name ?: t("file", "bestand", "fichier")
        model.show(t("Opening $label…", "$label openen…", "Ouverture de $label…"))
        scope.launch {
            try {
                if (!whole && name != null && Kept.isVideo(name) && toledo.keptFile(url) == null) throw IsVideo(name)
                if (!opener.file(toledo.download(url, name, whole || toledo.keptFile(url) != null))) model.show(t("No program on this computer can open $label", "Geen programma op deze computer kan $label openen", "Aucun programme sur cet ordinateur ne peut ouvrir $label"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IsVideo) {
                play(url, e.name)
            } catch (_: NotSignedIn) {
                logIn(url)
            } catch (_: Exception) {
                model.show(t("Couldn't download $label", "Kon $label niet downloaden", "Impossible de télécharger $label"))
            }
        }
    }

    private fun playRecording(course: Course, item: ContentItem) {
        val url = item.url ?: return
        scope.launch {
            val file = withContext(Dispatchers.IO) { toledo.recordings.file(url) }
            web.playRecording(url, item.title, file, onShare = { share(course, item) })
        }
    }

    private fun share(course: Course, item: ContentItem) {
        val url = item.url ?: return
        scope.launch {
            val recordings = toledo.recordings
            if (withContext(Dispatchers.IO) { recordings.file(url) } == null) {
                model.show(t("Saving the recording first. That can take a few minutes.", "De opname wordt eerst bewaard. Dat kan een paar minuten duren.", "L'enregistrement est d'abord gardé. Cela peut prendre quelques minutes."))
                // When it can't be saved, the message says why.
                var problem: String? = null
                recordings.save(course.name, listOf(item)) { problem = it }
                recordings.state.first { url !in it.queue }
                if (withContext(Dispatchers.IO) { recordings.file(url) } == null) {
                    model.show(problem ?: t("Couldn't save this recording", "Kon deze opname niet bewaren", "Impossible de garder cet enregistrement"))
                    return@launch
                }
            }
            val file = withContext(Dispatchers.IO) { recordings.file(url) }
            // From there, the student can also drag it.
            withContext(Dispatchers.IO) { recordings.visible(url) }?.let(opener::show)
            model.show(
                if (file != null && opener.copy(file)) t("The MP4 file is copied. Paste it with Ctrl+V, or drag it from the folder. Only share it with someone who may see it.", "Het mp4-bestand is gekopieerd. Plak het met Ctrl+V, of sleep het uit de map. Deel het alleen met iemand die het mag zien.", "Le fichier MP4 est copié. Colle-le avec Ctrl+V, ou fais-le glisser depuis le dossier. Ne le partage qu'avec quelqu'un qui peut le voir.")
                else t("Couldn't copy the file. Try again.", "Kon het bestand niet kopiëren. Probeer het opnieuw.", "Impossible de copier le fichier. Réessaie."),
            )
        }
    }

    /** Shows everything of [course] that is on this computer in File Explorer. */
    private fun openFolder(course: Course) {
        if (model.state.value.settings.ownComputer != true) return model.show(t("This only works on a computer that only you use", "Dit werkt enkel op een computer die alleen jij gebruikt", "Cela ne marche que sur un ordinateur que tu es seul à utiliser"))
        scope.launch {
            try {
                val folder = toledo.folder(course)
                if (folder != null) {
                    if (!opener.folder(folder)) model.show(t("Couldn't open the folder", "Kon de map niet openen", "Impossible d'ouvrir le dossier"))
                } else {
                    model.show(t("Nothing of this course is on your computer yet. The app is saving it now.", "Er staat nog niets van dit vak op je computer. De app bewaart het nu.", "Rien de ce cours n'est encore sur ton ordinateur. L'appli l'enregistre maintenant."))
                    toledo.save(course) { model.show(it) }
                }
            } catch (_: IOException) {
                model.show(t("Couldn't make the folder. Is there enough space on this computer?", "Kon de map niet maken. Is er genoeg plaats op deze computer?", "Impossible de créer le dossier. Y a-t-il assez de place sur cet ordinateur ?"))
            }
        }
    }

    /** Installs the new version. The app closes for that and opens again by itself. */
    private fun update() {
        val update = model.state.value.update ?: return
        val program = Updater.program
        if (update.installer == null || program == null) {
            opener.address(AppUpdate.DOWNLOAD)
            return
        }
        if (model.state.value.updatePercent != null) return
        model.updating(0)
        scope.launch {
            try {
                val file = Updater.download(update.installer, model::updating)
                if (toledo.recordings.state.value.queue.isNotEmpty()) {
                    model.show(t("The update waits until your recordings are saved", "De update wacht tot je opnames bewaard zijn", "La mise à jour attend que tes enregistrements soient gardés"))
                    toledo.recordings.state.first { it.queue.isEmpty() }
                }
                withContext(Dispatchers.IO) { Updater.start(file, program) }
                thread { quit() }
            } catch (_: IOException) {
                model.updating(null)
                model.show(t("Couldn't update. Try again, or download it yourself in the settings.", "Kon niet updaten. Probeer opnieuw, of download hem zelf in de instellingen.", "Mise à jour impossible. Réessaie, ou télécharge-la toi-même dans les réglages."))
            }
        }
    }

    private suspend fun play(url: String, name: String) {
        try {
            web.play(name, toledo.api.stream(url)) { scope.launch { download(url, name, whole = true) } }
        } catch (_: NotSignedIn) {
            logIn(url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            model.show(t("Couldn't play $name", "Kon $name niet afspelen", "Impossible de lire $name"))
        }
    }

    private fun logIn(file: String) {
        model.show(t("Log in and open the file again", "Log in en open het bestand opnieuw", "Connecte-toi et rouvre le fichier"))
        open(if (Archive.isFile(file)) Archive.LOGIN else Toledo.LOGIN)
    }

    private fun courseName(id: String) = toledo.state.value.courses.find { it.id == id }?.name ?: t("Course", "Vak", "Cours")

    /** For a recording in the text of a teacher, which doesn't say of which course it is. */
    private fun noCourse() = Course("", t("Course", "Vak", "Cours"), "", community = false, lastOpened = null)

    val actions = UiActions(
        open = ::open,
        openLink = { url ->
            if (Archive.isRecording(url)) playRecording(noCourse(), ContentItem(url, Lessons.name(), "", ContentKind.LINK, url))
            else if (isToledoFile(url)) download(url, null)
            else if (listOf("https://", "http://", "mailto:").any { url.startsWith(it, ignoreCase = true) }) open(url)
        },
        openFile = { course, content, file -> download(if (Archive.has(course)) file.id else toledo.api.attachmentUrl(course, content, file.id), file.name) },
        openFolder = ::openFolder,
        update = ::update,
        checkUpdate = model::checkUpdate,
        toggleDarkMode = model::toggleDarkMode,
        changeSettings = model::changeSettings,
        setOwnComputer = { own ->
            wipe.wanted = !own
            model.changeSettings(model.state.value.settings.copy(ownComputer = own))
        },
        eraseEverything = {
            wipe.wanted = true
            quit()
        },
        savePersonal = model::savePersonal,
        deletePersonal = model::deletePersonal,
        refreshToledo = toledo::refresh,
        logOutToledo = toledo::logOut,
        saveCourse = { course -> toledo.save(course) { model.show(it) } },
        playRecording = ::playRecording,
        saveRecordings = { course, items -> toledo.recordings.save(course.name, items) { model.show(it) } },
        showRecording = { url ->
            scope.launch {
                val file = withContext(Dispatchers.IO) { toledo.recordings.visible(url) }
                if (file == null || !opener.show(file)) model.show(t("Couldn't find that recording", "Kon die opname niet vinden", "Impossible de trouver cet enregistrement"))
            }
        },
        shareRecording = ::share,
        deleteRecording = { url -> scope.launch { toledo.recordings.delete(url) } },
        usedSpace = toledo::usedSpace,
    )

    val source = object : CourseSource {
        override suspend fun contents(courseId: String, folder: String?) =
            if (Archive.has(courseId)) toledo.archive.contents(courseId, folder).also { items -> toledo.recordings.look(toledo.state.value.archive?.find { it.id == courseId }?.name ?: t("Course", "Vak", "Cours"), items) }
            else if (folder == Lessons.LIST) toledo.lessons(courseId, web::readRecordings).also { items -> toledo.recordings.look(courseName(courseId), items) }
            else toledo.read { contents(courseId, folder) }.also { items -> toledo.recordings.look(courseName(courseId), items) }
        override suspend fun attachments(courseId: String, contentId: String) =
            if (Archive.has(courseId)) toledo.archive.attachments(courseId, contentId) else toledo.read { attachments(courseId, contentId) }
        override suspend fun announcements(course: Course) = toledo.read { announcements(course) }
        override suspend fun grades(courseId: String) =
            (toledo.state.value.userId ?: throw NotSignedIn()).let { toledo.read { grades(courseId, it) } }
    }
}
