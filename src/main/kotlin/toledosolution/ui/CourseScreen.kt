package toledosolution.ui

import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import toledosolution.Errors
import toledosolution.data.Announcement
import toledosolution.data.Archive
import toledosolution.data.Attachment
import toledosolution.data.ContentItem
import toledosolution.data.ContentKind
import toledosolution.data.Course
import toledosolution.data.Grade
import toledosolution.data.NotSignedIn
import toledosolution.data.SiteBusy
import toledosolution.data.Lessons
import toledosolution.data.Toledo
import toledosolution.Saving
import toledosolution.savingText
import toledosolution.t
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Where a course screen gets its data. Tests replace it with fixed answers. */
interface CourseSource {
    suspend fun contents(courseId: String, folder: String?): List<ContentItem>
    suspend fun attachments(courseId: String, contentId: String): List<Attachment>
    suspend fun announcements(course: Course): List<Announcement>
    suspend fun grades(courseId: String): List<Grade>
}

/** Shows a spinner, then the result or what went wrong. A busy site is asked again by itself, after a longer wait each time. */
@Composable
fun <T> Loaded(vararg keys: Any?, load: suspend () -> T, content: @Composable (T) -> Unit) {
    var attempt by remember(*keys) { mutableIntStateOf(0) }
    var result by remember(*keys) { mutableStateOf<Result<T>?>(null) }
    var busyTimes by remember(*keys) { mutableIntStateOf(0) }
    // Seconds until the next try. Null while it's trying.
    var wait by remember(*keys) { mutableStateOf<Int?>(null) }
    LaunchedEffect(*keys, attempt) {
        result = null
        wait = null
        val answer = try {
            Result.success(load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (e !is IOException) Errors.note(e)
            Result.failure(e)
        }
        result = answer
        if (answer.exceptionOrNull() is SiteBusy) {
            val seconds = busyWait(busyTimes++)
            // Not all students at the same moment.
            for (left in seconds + Random.nextInt(seconds / 3) downTo 1) {
                wait = left
                delay(1000)
            }
            attempt++
        }
    }
    val current = result
    when {
        current == null && busyTimes > 0 -> Column(Modifier.padding(20.dp)) {
            EmptyNote(t("The archive is busy. Trying again now, which can take a minute or two…", "Het archief is druk bezet. De app probeert het nu opnieuw, dat kan een paar minuten duren…", "Les archives sont surchargées. L'app réessaie, cela peut prendre une ou deux minutes…"))
            CircularProgressIndicator()
        }
        current == null -> Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
        current.isSuccess -> content(current.getOrThrow())
        else -> Column(Modifier.padding(20.dp)) {
            val busy = current.exceptionOrNull() is SiteBusy
            EmptyNote(
                when {
                    current.exceptionOrNull() is NotSignedIn -> t("Your Toledo login has ended. Go back and log in again.", "Je bent uitgelogd bij Toledo. Ga terug en log opnieuw in.", "Ta session Toledo est terminée. Retourne en arrière et reconnecte-toi.")
                    busy -> (wait ?: 0).let {
                        val time = if (it < 100) "$it s" else "${(it + 59) / 60} min"
                        t("The archive is busy. The app tries again by itself in $time.", "Het archief is druk bezet. De app probeert het vanzelf opnieuw over $time.", "Les archives sont surchargées. L'app réessaie toute seule dans $time.")
                    }
                    else -> t("Couldn't load this. Check your connection and try again.", "Kon dit niet laden. Controleer je verbinding en probeer opnieuw.", "Chargement impossible. Vérifie ta connexion et réessaie.")
                },
            )
            OutlinedButton({ attempt++ }) { Text(if (busy) t("Try now", "Nu proberen", "Essayer maintenant") else t("Try again", "Opnieuw proberen", "Réessayer")) }
        }
    }
}

/** In seconds, after a busy site was asked [times] times before. */
private fun busyWait(times: Int) = listOf(30, 60, 120, 300, 600).let { it[minOf(times, it.lastIndex)] }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseScreen(course: Course, source: CourseSource, actions: UiActions, steps: BackSteps, keptAt: java.time.Instant? = null, saving: Saving? = null, queued: Boolean = false, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Ids and names of the open folders, outermost first.
    var path by rememberSaveable { mutableStateOf(emptyList<List<String>>()) }
    val back = { if (tab == 0 && path.isNotEmpty()) path = path.dropLast(1) else onBack() }
    val current by rememberUpdatedState(back)
    DisposableEffect(steps) {
        val step = { current() }
        steps.add(step)
        onDispose { steps.remove(step) }
    }

    val color = LocalCourseColors.current[course.name] ?: DeepBright
    Column(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
        Row(
            Modifier.padding(12.dp).fillMaxWidth().clip(MaterialTheme.shapes.large).background(color)
                .padding(start = 4.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, t("Back", "Terug", "Retour")) }
            Column(Modifier.weight(1f)) {
                Text(
                    path.lastOrNull()?.get(1)?.takeIf { tab == 0 } ?: course.name,
                    style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (tab == 0 && path.isNotEmpty()) {
                    Text(course.name, style = MaterialTheme.typography.bodySmall)
                }
            }
            TextButton({ actions.openFolder(course) }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, Modifier.padding(end = 8.dp))
                Text(t("Open folder", "Map openen", "Ouvrir le dossier"))
            }
        }
        }
        // The archive only has files.
        val archive = Archive.has(course.id)
        if (archive) Text(
            t("From Toledo's temporary archive. The files can be up to 4 weeks old.", "Uit het tijdelijke archief van Toledo. De bestanden kunnen tot 4 weken oud zijn.", "Des archives temporaires de Toledo. Les fichiers peuvent dater de 4 semaines."),
            Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        )
        if (archive && path.isEmpty()) TextButton({ actions.saveCourse(course) }, Modifier.padding(horizontal = 8.dp), enabled = !queued && saving?.course != course.id) {
            Text(
                if (saving?.course == course.id) savingText(saving)
                else if (queued) t("In the queue. Another course is being saved first.", "In de wachtrij. Er wordt eerst een ander vak bewaard.", "En attente. Un autre cours est d'abord enregistré.")
                else t("Save all files of this course", "Alle bestanden van dit vak bewaren", "Enregistrer tous les fichiers de ce cours"),
            )
        }
        if (!archive) PrimaryTabRow(tab, containerColor = MaterialTheme.colorScheme.background) {
            listOf(t("Content", "Inhoud", "Contenu"), t("News", "Nieuws", "Annonces"), t("Grades", "Punten", "Notes")).forEachIndexed { i, label ->
                Tab(tab == i, { tab = i }, text = { Text(label) })
            }
        }
        if (keptAt != null && !archive) Text(
            t("Kept on your computer on ${keptAt.day()}", "Op je computer bewaard op ${keptAt.day()}", "Gardé sur ton ordinateur le ${keptAt.day()}"),
            Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        )
        when (tab) {
            0 -> Loaded(course.id, path, load = { source.contents(course.id, path.lastOrNull()?.first()) }) { items ->
                if (Archive.isRecordings(path.lastOrNull()?.first()) || path.lastOrNull()?.first() == Lessons.LIST) SaveRecordings(course, items, actions)
                CourseList(items, t("This folder is empty.", "Deze map is leeg.", "Ce dossier est vide.")) { item ->
                    ContentCard(course, item, path.lastOrNull()?.first(), source, actions) { path = path + listOf(listOf(if (item.kind == ContentKind.RECORDINGS) Lessons.LIST else item.id, item.title)) }
                }
            }
            1 -> Loaded(course.id, load = { source.announcements(course) }) { news ->
                CourseList(news, t("No announcements in this course.", "Geen aankondigingen in dit vak.", "Aucune annonce dans ce cours.")) { AnnouncementCard(it, false, actions) }
            }
            else -> Loaded(course.id, load = { source.grades(course.id) }) { grades ->
                CourseList(grades, t("No grades in this course yet.", "Nog geen punten in dit vak.", "Pas encore de notes dans ce cours.")) { GradeRow(it) }
            }
        }
    }
}

@Composable
private fun <T> CourseList(entries: List<T>, empty: String, row: @Composable (T) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (entries.isEmpty()) item { EmptyNote(empty) }
        items(entries) { row(it) }
    }
}

/** The child that holds the text of an Ultra page. */
private const val PAGE_BODY = "ultraDocumentBody"

@Composable
private fun ContentCard(course: Course, item: ContentItem, folder: String?, source: CourseSource, actions: UiActions, onFolder: () -> Unit) {
    val hasBody = item.html.isNotBlank()
    // The text of an Ultra page is stored inside the page.
    val isBody = item.title == PAGE_BODY
    val page = if (Archive.has(course.id)) Archive.url(course.id) else Toledo.pageUrl(course.id, folder?.takeIf { isBody } ?: item.id)
    val expands = item.kind == ContentKind.DOCUMENT || item.kind == ContentKind.FILE
    var open by rememberSaveable(item.id) { mutableStateOf(isBody) }
    val recording = item.url != null && Archive.isRecording(item.url)
    val onClick = {
        when (item.kind) {
            ContentKind.FOLDER, ContentKind.RECORDINGS -> onFolder()
            ContentKind.LINK -> if (recording) actions.playRecording(course, item) else item.url?.let(actions.openLink) ?: actions.open(Toledo.courseUrl(course.id))
            ContentKind.DOCUMENT, ContentKind.FILE -> open = !open
            // Tests, assignments and discussions need Toledo itself.
            ContentKind.TASK, ContentKind.OTHER -> actions.open(Toledo.courseUrl(course.id))
        }
    }
    Card(onClick, colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            if (!isBody) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (recording) Icons.Rounded.PlayCircle else item.kind.icon, item.kind.label, tint = MaterialTheme.colorScheme.primary)
                    Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (recording) RecordingButtons(course, item, item.url!!, actions)
            if (hasBody && (open || !expands)) TeacherContent(item.html, actions.openLink, page)
            if (open && expands) {
                Loaded(item.id, load = { source.attachments(course.id, item.id) }) { files ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        files.forEach { file ->
                            FileRow(file.name) { actions.openFile(course.id, item.id, file) }
                        }
                        if (isBody || files.isEmpty() && !hasBody) {
                            TextButton({ actions.open(page) }) { Text(t("Open this in Toledo", "Open dit in Toledo", "Ouvrir dans Toledo")) }
                        }
                    }
                }
            }
        }
    }
}

/** Saves all recordings of the course that aren't on this computer yet. */
@Composable
private fun SaveRecordings(course: Course, items: List<ContentItem>, actions: UiActions) {
    val recordings = LocalRecordings.current
    val urls = items.mapNotNull { it.url }.filter(Archive::isRecording)
    if (urls.isEmpty()) return
    val saved = urls.count { it in recordings.saved }
    val waiting = urls.count { it in recordings.queue }
    TextButton({ actions.saveRecordings(course, items) }, Modifier.padding(horizontal = 8.dp), enabled = saved + waiting < urls.size) {
        Text(
            if (saved == urls.size) t("All recordings are on your computer", "Alle opnames staan op je computer", "Tous les enregistrements sont sur ton ordinateur")
            else if (waiting > 0 && saved + waiting == urls.size) t("Saving recordings: $saved of ${urls.size}", "Opnames bewaren: $saved van ${urls.size}", "Enregistrements gardés : $saved sur ${urls.size}")
            else t("Save all recordings to watch without internet", "Alle opnames bewaren om zonder internet te bekijken", "Garder tous les enregistrements pour les voir sans internet"),
        )
    }
}

/** What the student can do with the recording that plays at [url]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingButtons(course: Course, item: ContentItem, url: String, actions: UiActions) {
    val recordings = LocalRecordings.current
    val saved = url in recordings.saved
    val status = when {
        recordings.queue.firstOrNull() == url -> t("Saving: ${recordings.percent}%", "Bewaren: ${recordings.percent}%", "Enregistrement : ${recordings.percent} %")
        url in recordings.queue -> t("In the queue", "In de wachtrij", "En attente")
        saved -> t("On your computer", "Op je computer", "Sur ton ordinateur")
        else -> null
    }
    if (status != null) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ actions.playRecording(course, item) }) { Text(t("Play", "Afspelen", "Lire")) }
        if (url in recordings.queue) return@FlowRow
        TextButton({ actions.shareRecording(course, item) }) { Text(t("Share as MP4", "Delen als mp4", "Partager en MP4")) }
        if (!saved) TextButton({ actions.saveRecordings(course, listOf(item)) }) { Text(t("Save to watch without internet", "Bewaren om zonder internet te bekijken", "Garder pour voir sans internet")) }
        if (saved && recordings.visible) TextButton({ actions.showRecording(url) }) { Text(t("Show in folder", "Tonen in map", "Afficher dans le dossier")) }
        if (saved) TextButton({ actions.deleteRecording(url) }) { Text(t("Delete", "Verwijderen", "Supprimer")) }
    }
}

private val ContentKind.icon
    get() = when (this) {
        ContentKind.FOLDER -> Icons.Rounded.Folder
        ContentKind.DOCUMENT -> Icons.AutoMirrored.Rounded.Article
        ContentKind.FILE -> Icons.Rounded.AttachFile
        ContentKind.LINK -> Icons.Rounded.Link
        ContentKind.RECORDINGS -> Icons.Rounded.VideoLibrary
        ContentKind.TASK -> Icons.AutoMirrored.Rounded.Assignment
        ContentKind.OTHER -> Icons.Rounded.Extension
    }

private val ContentKind.label
    get() = when (this) {
        ContentKind.FOLDER -> t("Folder", "Map", "Dossier")
        ContentKind.DOCUMENT -> "Document"
        ContentKind.FILE -> t("File", "Bestand", "Fichier")
        ContentKind.LINK -> "Link"
        ContentKind.RECORDINGS -> t("Lesson recordings", "Lesopnames", "Enregistrements des cours")
        ContentKind.TASK -> t("Task", "Taak", "Tâche")
        ContentKind.OTHER -> t("Other", "Andere", "Autre")
    }

@Composable
private fun GradeRow(grade: Grade) {
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(grade.title, style = MaterialTheme.typography.titleMedium)
                grade.due?.let {
                    Text(t("Due ${it.day()}", "Indienen tegen ${it.day()}", "À remettre pour le ${it.day()}"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                grade.score ?: t("No grade yet", "Nog geen punt", "Pas encore de note"),
                color = if (grade.score == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                style = if (grade.score == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium,
            )
        }
    }
}
