package toledosolution

import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.SpanStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import toledosolution.data.Announcement
import toledosolution.data.Attachment
import toledosolution.data.CalendarEntry
import toledosolution.data.ContentItem
import toledosolution.data.ContentKind
import toledosolution.data.Archive
import toledosolution.data.Portal
import toledosolution.data.Course
import toledosolution.data.Exam
import toledosolution.data.Grade
import toledosolution.data.RecordingsState
import toledosolution.data.Settings
import toledosolution.data.SiteBusy
import toledosolution.ui.AppTheme
import toledosolution.ui.BackSteps
import toledosolution.ui.CourseSource
import toledosolution.ui.Loaded
import toledosolution.ui.LocalRecordings
import toledosolution.ui.Page
import toledosolution.ui.Root
import toledosolution.ui.UiActions
import toledosolution.ui.styled
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import javax.imageio.ImageIO

/** Draws the screens with made-up courses, clicks through them, and leaves pictures in build/shots. */
@OptIn(ExperimentalTestApi::class)
class ScreensTest {
    private val now = LocalDateTime.of(2027, 2, 9, 9, 30)
    private val names = listOf("Dynamics", "Thermodynamics", "Statistics", "Electronics", "Programming", "Materials", "Economics")
    private val courses = names.mapIndexed { i, name -> Course("_${i}_1", name, "X$i", false, null) }
    private val state = AppState(
        now = now, settings = Settings(ownComputer = true),
        loketExams = listOf(Exam("Dynamics", now.plusDays(120), now.plusDays(120).plusHours(4), "MSI1 - 00.20 (aula)", "Written"), Exam("Statistics", now.plusDays(126), null, allDay = true)),
    )
    private val toledo = ToledoState(
        userId = "_9_1", courses = courses, keptAt = Instant.now(),
        news = listOf(Announcement("n", "Dynamics", "Lab groups are online", "<p>See the <b>list</b>.</p>", Instant.parse("2027-02-08T10:00:00Z"))),
        calendar = listOf(CalendarEntry("Report lab 1", now.plusDays(1).withHour(23), now.plusDays(1).withHour(23), "Electronics")),
    )
    private val source = object : CourseSource {
        override suspend fun contents(courseId: String, folder: String?) = if (folder != null) emptyList() else listOf(
            ContentItem("1", "Slides", "", ContentKind.FOLDER, null), ContentItem("2", "Exercises week 1", "<p>Prepare <b>exercise 3</b> before class.</p>", ContentKind.DOCUMENT, null),
            ContentItem("3", "Hand in lab 1", "", ContentKind.TASK, null),
        )
        override suspend fun attachments(courseId: String, contentId: String) = listOf(Attachment("a", "exercises.pdf", "application/pdf"))
        override suspend fun announcements(course: Course) = toledo.news
        override suspend fun grades(courseId: String) = listOf(Grade("g", "Lab 1", "14 / 20", null))
    }

    /** 2 gives sharper pictures for docs/. */
    private val scale = System.getenv("SHOT_SCALE")?.toInt() ?: 1

    @Before fun english() = Lang.use("en")

    private fun screen(name: String, page: Page, state: AppState = this.state, toledo: ToledoState = this.toledo, width: Int = 1240, height: Int = 820, course: String? = null, actions: UiActions = UiActions(), source: CourseSource = this.source, recordings: RecordingsState = RecordingsState(), steps: androidx.compose.ui.test.DesktopComposeUiTest.(BackSteps) -> Unit = {}) =
        runDesktopComposeUiTest(width * scale, height * scale) {
            val back = BackSteps()
            setContent { CompositionLocalProvider(LocalDensity provides Density(scale.toFloat()), LocalRecordings provides recordings) { AppTheme(state.darkMode) { Root(state, toledo, source, actions, back, page, course) } } }
            steps(back)
            waitForIdle()
            val folder = File(System.getProperty("shots")).apply { mkdirs() }
            ImageIO.write(onAllNodes(isRoot()).onFirst().captureToImage().toAwtImage(), "png", File(folder, "$name.png"))
        }

    @Test fun `a busy archive is asked again by itself`() = runDesktopComposeUiTest(1240, 820) {
        var asked = 0
        mainClock.autoAdvance = false
        setContent {
            AppTheme(false) {
                Loaded("course", load = { if (++asked < 3) throw SiteBusy() else "The files" }) { androidx.compose.material3.Text(it) }
            }
        }
        mainClock.advanceTimeBy(2000)
        onNodeWithText("The archive is busy. The app tries again by itself in", substring = true).assertIsDisplayed()
        assertEquals(1, asked)
        mainClock.advanceTimeBy(45_000)
        assertEquals(2, asked)
        mainClock.advanceTimeBy(90_000)
        assertEquals(3, asked)
        onNodeWithText("The files").assertIsDisplayed()
    }

    @Test fun `another course can go in the queue while one is being saved`() {
        val archived = courses.map { it.copy(id = "archive ${it.id}") }
        var asked: Course? = null
        val busy = ToledoState(failed = true, signedIn = false, archive = archived, saving = Saving(archived[0].id, total = 9), toSave = listOf(archived[1]))
        screen("queue", Page.TOLEDO, toledo = busy, course = archived[2].id, actions = UiActions(saveCourse = { asked = it })) {
            onNodeWithText("Save all files of this course").performClick()
        }
        assertEquals(archived[2], asked)
        screen("queued", Page.TOLEDO, toledo = busy, course = archived[1].id) { onNodeWithText("In the queue", substring = true).assertIsDisplayed() }
        screen("saving", Page.TOLEDO, toledo = busy, course = archived[0].id) { onNodeWithText("Saving file 1 of 9").assertIsDisplayed() }
    }

    @Test fun `asks before logging out, because that erases the files`() {
        var out = 0
        screen("log-out", Page.TOLEDO, actions = UiActions(logOutToledo = { out++ })) {
            onNodeWithText("Log out").performClick()
            onNodeWithText("Cancel").performClick()
            assertEquals(0, out)
            onNodeWithText("Log out").performClick()
            onNodeWithText("Log out and erase").performClick()
        }
        assertEquals(1, out)
        screen("not-logged-in", Page.TOLEDO, toledo = ToledoState()) { onNodeWithText("Log out").assertDoesNotExist() }
    }

    @Test fun `shows how far saving is`() {
        Lang.use("nl")
        assertEquals("Bestand 3 van 48 bewaren: Part 0.pdf (12 MB)", savingText(Saving("c", done = 2, total = 48, name = "Part 0.pdf", bytes = 12_400_000)))
        assertTrue(savingText(Saving("c", waitsUntil = Instant.now())).startsWith("Het archief is druk bezet."))
        assertEquals("Bestanden op je computer: 2. Niet gekregen van het archief: 1 (404).", savedText(Saving("c", done = 2, failed = 1, code = 404)))
    }

    @Test fun `the archive while Toledo is down`() = screen(
        "archive", Page.TOLEDO, toledo = ToledoState(failed = true, down = true, signedIn = false, archive = courses.map { it.copy(id = "archive ${it.id}") }),
    ) { onNodeWithText("Toledo itself isn't back yet.").assertExists() }

    @Test fun `a new student goes to the archive while Toledo is down`() {
        val opened = mutableListOf<String>()
        val down = ToledoState(failed = true, down = true, signedIn = false)
        val actions = UiActions(open = { opened += it })
        screen("down-new", Page.TOLEDO, toledo = down, actions = actions) {
            onNodeWithText("Log in with KU Leuven").assertDoesNotExist()
            onNodeWithText("Log in to the Toledo archive").performClick()
        }
        // The courses from the start page have no files, so they go there too.
        screen("down-portal", Page.TOLEDO, toledo = down.copy(portal = Portal(courses.take(1), emptyList())), actions = actions) {
            onNodeWithText(courses[0].name).performClick()
        }
        assertEquals(listOf(Archive.LOGIN, Archive.LOGIN), opened)
        screen("down-busy", Page.TOLEDO, toledo = down.copy(archiveBusy = true)) { onNodeWithText("The archive is very busy. The app keeps trying by itself.").assertExists() }
    }

    @Test fun `saves lesson recordings`() {
        val urls = List(4) { "${Archive.PLAYER}1_$it" }
        val archive = object : CourseSource by source {
            override suspend fun contents(courseId: String, folder: String?) =
                if (folder == null) listOf(ContentItem("recordings", "Lesson recordings", "", ContentKind.FOLDER, null)) else urls.mapIndexed { i, url -> ContentItem(url, "Lecture ${i + 1}", "<p>Week ${i + 1}</p>", ContentKind.LINK, url) }
        }
        val course = courses[0].copy(id = "archive X0")
        val saved = mutableListOf<List<String>>()
        val deleted = mutableListOf<String>()
        val shown = mutableListOf<String>()
        val shared = mutableListOf<String>()
        val played = mutableListOf<String>()
        screen(
            "recordings", Page.TOLEDO, toledo = ToledoState(failed = true, down = true, signedIn = false, archive = listOf(course)), course = course.id, source = archive,
            recordings = RecordingsState(saved = setOf(urls[0]), queue = urls.subList(1, 3), percent = 40, visible = true),
            actions = UiActions(saveRecordings = { of, items -> assertEquals(course, of); saved += items.map { it.url!! } }, showRecording = { shown += it }, playRecording = { _, item -> played += item.url!! }, shareRecording = { _, item -> shared += item.url!! }, deleteRecording = { deleted += it }),
        ) {
            onNodeWithText("Lesson recordings").performClick()
            onNodeWithText("Saving: 40%").assertExists()
            onNodeWithText("In the queue").assertExists()
            onNodeWithText("Show in folder").performClick()
            onAllNodesWithText("Share as MP4").onFirst().performClick()
            onAllNodesWithText("Share as MP4").onLast().performClick()
            onAllNodesWithText("Play").onFirst().performClick()
            onNodeWithText("Delete").performClick()
            onNodeWithText("Save to watch without internet").performClick()
            onNodeWithText("Save all recordings to watch without internet").performClick()
        }
        assertEquals(listOf(urls.takeLast(1), urls), saved)
        assertEquals(listOf(urls[0], urls[3]), shared)
        assertEquals(urls.take(1), played)
        assertEquals(urls.take(1), shown)
        assertEquals(urls.take(1), deleted)
    }

    @Test fun `asks whose computer it is before the first login`() {
        var own: Boolean? = null
        screen("start", Page.TOLEDO, AppState(now = now), ToledoState(), actions = UiActions(setOwnComputer = { own = it })) {
            onNodeWithText("Others use it too").performClick()
            assertEquals(false, own)
            onNodeWithText("Log in with KU Leuven").assertDoesNotExist()
        }
        screen("login", Page.TOLEDO, AppState(now = now, settings = Settings(ownComputer = false)), ToledoState()) {
            onNodeWithText("Log in with KU Leuven").assertIsDisplayed()
            onNodeWithText("Everything on this computer is erased when you close the app.").assertIsDisplayed()
        }
    }

    @Test fun `opens the folder of a course`() {
        val opened = mutableListOf<String>()
        screen("course-folder", Page.TOLEDO, course = "_0_1", actions = UiActions(openFolder = { opened += it.id })) { onNodeWithText("Open folder").performClick() }
        assertEquals(listOf("_0_1"), opened)
    }

    @Test fun `opens a course next to the list`() = screen("course", Page.TOLEDO, course = "_0_1") { back ->
        onNodeWithText("Exercises week 1").performClick()
        onNodeWithText("exercises.pdf").assertIsDisplayed()
        onNodeWithText("Slides").performClick()
        onNodeWithText("This folder is empty.").assertIsDisplayed()
        runOnIdle { assertTrue(back.back()) }
        onNodeWithText("Slides").assertIsDisplayed()
        onNodeWithText("Exercises week 1").performClick()
    }

    @Test fun `a small window shows one at a time`() = screen("small", Page.TOLEDO, width = 760, height = 600) {
        onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Dynamics"))
    }

    @Test fun `adds something to the agenda`() = screen("add", Page.EXAMS) { onNodeWithText("Add an exam").performClick() }

    @Test fun `updates with one click`() {
        var clicks = 0
        val old = state.copy(update = toledosolution.data.AppUpdate("9.9.9"))
        screen("update", Page.TOLEDO, old, actions = UiActions(update = { clicks++ })) { onNodeWithText("Version 9.9.9 is ready. Click here to update.").performClick() }
        screen("update-busy", Page.TOLEDO, old.copy(updatePercent = 40), actions = UiActions(update = { clicks++ })) { onNodeWithText("Downloading the new version: 40%").performClick() }
        assertEquals(1, clicks)
    }

    @Test fun `shows the other screens`() {
        screen("exams", Page.EXAMS) { onNodeWithText("The buildings and room numbers are missing", substring = true).assertExists() }
        val opened = mutableListOf<String>()
        screen("exams-read", Page.EXAMS, state.copy(examsChecked = Instant.now()), actions = UiActions(open = { opened += it })) {
            onNodeWithText("Mgr. Sencie Instituut, Erasmusplein 2, 3000 Leuven").assertExists()
            onNodeWithText("Map").performClick()
            onNodeWithText("Room in the campus guide").performClick()
        }
        assertEquals(listOf("https://www.google.com/maps/search/?api=1&query=Erasmusplein+2%2C+3000+Leuven", "https://www.kuleuven.be/kulag/en/lokaal/118-01-000020/onderwijs"), opened)
        screen("dark", Page.EXAMS, state.copy(darkMode = true))
        screen("toledo", Page.TOLEDO)
    }

    @Test fun `keeps nothing for a shared computer`() {
        screen("settings", Page.SETTINGS) { onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Also the videos")) }
        screen("settings-shared", Page.SETTINGS, state.copy(settings = Settings(ownComputer = false))) { onNodeWithText("Save all my courses").assertDoesNotExist() }
    }

    @Test fun `draws what teachers write`() {
        var opened = ""
        val text = styled("<p>Read <b>this</b></p><ol><li>One</li><li>Two</li></ol><a href='https://example.org'>Site</a>", SpanStyle()) { opened = it }
        assertEquals("Read this\n1. One\n2. Two\nSite", text.text)
        (text.getLinkAnnotations(0, text.length).single().item as androidx.compose.ui.text.LinkAnnotation.Clickable).linkInteractionListener!!.onClick(text.getLinkAnnotations(0, text.length).single().item)
        assertEquals("https://example.org", opened)
    }
}
