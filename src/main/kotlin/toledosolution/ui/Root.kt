package toledosolution.ui

import toledosolution.data.RecordingsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import toledosolution.AppState
import toledosolution.ToledoState
import toledosolution.data.Attachment
import toledosolution.data.ContentItem
import toledosolution.data.Course
import toledosolution.data.Settings
import toledosolution.data.PersonalItem
import toledosolution.t

object Links {
    const val KU_LOKET = "https://www.kuleuven.be/kuloket"
}

enum class Page(private val text: () -> String, val icon: ImageVector) {
    TOLEDO({ "Toledo" }, Icons.Rounded.School),
    EXAMS({ t("Exams", "Examens", "Examens") }, Icons.Rounded.HistoryEdu),
    SETTINGS({ t("Settings", "Instellingen", "Réglages") }, Icons.Rounded.Settings);

    val label get() = text()
}

/** What the screens can ask for. */
class UiActions(
    /** A page of KU Leuven opens in a window of the app, anything else in the student's browser. */
    val open: (String) -> Unit = {},
    /** A link in a text: a Toledo file is downloaded, anything else is opened. */
    val openLink: (String) -> Unit = {},
    val openFile: (courseId: String, contentId: String, file: Attachment) -> Unit = { _, _, _ -> },
    val toggleDarkMode: () -> Unit = {},
    val changeSettings: (Settings) -> Unit = {},
    val setOwnComputer: (Boolean) -> Unit = {},
    val eraseEverything: () -> Unit = {},
    val savePersonal: (PersonalItem) -> Unit = {},
    val deletePersonal: (Long) -> Unit = {},
    val refreshToledo: () -> Unit = {},
    val logOutToledo: () -> Unit = {},
    val saveCourse: (Course) -> Unit = {},
    val playRecording: (Course, ContentItem) -> Unit = { _, _ -> },
    /** Keeps lesson recordings of a course on this computer. */
    val saveRecordings: (Course, List<ContentItem>) -> Unit = { _, _ -> },
    /** Shows a saved recording in File Explorer, by the address of its player. */
    val showRecording: (String) -> Unit = {},
    /** Copies a recording as an MP4 file, to paste it somewhere else. Saves it first when needed. */
    val shareRecording: (Course, ContentItem) -> Unit = { _, _ -> },
    val deleteRecording: (String) -> Unit = {},
    /** How many bytes the files from Toledo take. */
    val usedSpace: suspend () -> Long = { 0 },
)

/** The lesson recordings on this computer, for the screen of a course. */
val LocalRecordings = compositionLocalOf { RecordingsState() }

/** Goes back one step. Esc, Alt+Left and the back button of a mouse do this too. */
class BackSteps {
    private val steps = mutableListOf<() -> Unit>()

    fun add(step: () -> Unit) = steps.add(step)
    fun remove(step: () -> Unit) = steps.remove(step)

    /** False when there is nothing to go back to. */
    fun back(): Boolean = steps.lastOrNull()?.invoke() != null
}

@Composable
fun Root(state: AppState, toledo: ToledoState, source: CourseSource, actions: UiActions, back: BackSteps, start: Page = Page.TOLEDO, startCourse: String? = null, onMessageShown: () -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf(start) }
    var courseId by rememberSaveable { mutableStateOf(startCourse) }
    // The own agenda item that is being changed, or the day to add one on.
    var openPersonal by rememberSaveable { mutableStateOf<Long?>(null) }
    var addExam by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }
    val colors = remember(toledo.courses, toledo.archived, toledo.portal) {
        CourseColors(toledo.courses.ifEmpty { toledo.archived }.ifEmpty { toledo.portal?.courses.orEmpty() }.sortedBy { it.id }.map { it.name })
    }
    CompositionLocalProvider(LocalCourseColors provides colors) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Row(Modifier.fillMaxSize().padding(padding)) {
                NavigationRail(Modifier.width(112.dp), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxHeight().padding(vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                        Page.entries.forEach {
                            if (it == Page.SETTINGS) {
                                Spacer(Modifier.weight(1f))
                                IconButton(actions.toggleDarkMode) {
                                    Icon(if (state.darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, if (state.darkMode) t("Light mode", "Lichte modus", "Mode clair") else t("Dark mode", "Donkere modus", "Mode sombre"))
                                }
                            }
                            // Clicking the open page again returns to its first screen.
                            NavigationRailItem(page == it, { if (page == it) courseId = null; page = it }, { Icon(it.icon, contentDescription = null) }, label = { Text(it.label, maxLines = 1) })
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (page) {
                        Page.TOLEDO -> ToledoPanes(state, toledo, source, actions, back, courseId) { courseId = it }
                        Page.EXAMS -> Narrow { ExamsScreen(state, actions, onPersonal = { openPersonal = it }, onAdd = { addExam = true }) }
                        Page.SETTINGS -> Narrow { SettingsScreen(state, actions) }
                    }
                }
            }
        }
        if (addExam) PersonalItemSheet(null, state.today, actions, onDismiss = { addExam = false })
        state.personal.find { it.id == openPersonal }?.let {
            PersonalItemSheet(it, it.start.toLocalDate(), actions, onDismiss = { openPersonal = null })
        }
    }
}

/** Lines of text get hard to read when they are as wide as the screen. */
@Composable
private fun Narrow(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) { Box(Modifier.widthIn(max = 900.dp)) { content() } }

/** The overview, with the open course next to it when there is room. */
@Composable
private fun ToledoPanes(state: AppState, toledo: ToledoState, source: CourseSource, actions: UiActions, back: BackSteps, open: String?, onOpen: (String?) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val course = (toledo.courses + toledo.archive.orEmpty()).find { it.id == open }
    val details = @Composable { it: Course ->
        key(it.id) { CourseScreen(it, source, actions, back, toledo.keptAt.takeIf { toledo.offline }, toledo.saving, toledo.toSave.any { waiting -> waiting.id == it.id }) { onOpen(null) } }
    }
    if (maxWidth >= 860.dp && (toledo.known || toledo.archived.isNotEmpty())) Row(Modifier.fillMaxSize()) {
        Box(Modifier.width(430.dp)) { ToledoScreen(state, toledo, actions, onOpen) }
        VerticalDivider()
        Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
            if (course != null) details(course)
            else Text(t("Choose a course", "Kies een vak", "Choisis un cours"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
        }
    } else if (course != null) details(course)
    else Box(Modifier.fillMaxSize(), Alignment.TopCenter) { Box(Modifier.widthIn(max = 700.dp)) { ToledoScreen(state, toledo, actions, onOpen) } }
}
