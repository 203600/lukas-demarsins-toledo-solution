package toledosolution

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
import toledosolution.data.CalendarSource
import toledosolution.data.ContentItem
import toledosolution.data.ContentKind
import toledosolution.data.Course
import toledosolution.data.Exam
import toledosolution.data.Grade
import toledosolution.data.PersonalItem
import toledosolution.data.Settings
import toledosolution.ui.AppTheme
import toledosolution.ui.BackSteps
import toledosolution.ui.CourseSource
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
    private fun lesson(name: String, day: Long, hour: Int, length: Long = 2) =
        now.toLocalDate().plusDays(day).atTime(hour, 0).let { CalendarEntry(name, it, it.plusHours(length), "GT 03.13.05", CalendarSource.TIMETABLE) }
    private val state = AppState(
        now = now, hasTimetable = true, settings = Settings(ownComputer = true),
        calendar = listOf(lesson("Dynamics", -1, 8), lesson("Statistics", -1, 11), lesson("Electronics", 0, 10, 3), lesson("Programming", 1, 14, 3), lesson("Thermodynamics", 2, 8), lesson("Materials", 3, 13)),
        personal = listOf(PersonalItem(1, "Study group", now.plusHours(8), now.plusHours(10), "Agora")),
        loketExams = listOf(Exam("Dynamics", now.plusDays(120), now.plusDays(120).plusHours(4), "A101", "Written"), Exam("Statistics", now.plusDays(126), null, allDay = true)),
    )
    private val toledo = ToledoState(
        userId = "_9_1", courses = courses, keptAt = Instant.now(),
        news = listOf(Announcement("n", "Dynamics", "Lab groups are online", "<p>See the <b>list</b>.</p>", Instant.parse("2027-02-08T10:00:00Z"))),
        calendar = listOf(CalendarEntry("Report lab 1", now.plusDays(1).withHour(23), now.plusDays(1).withHour(23), "Electronics", CalendarSource.TOLEDO)),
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

    private fun screen(name: String, page: Page, state: AppState = this.state, toledo: ToledoState = this.toledo, width: Int = 1240, height: Int = 820, course: String? = null, actions: UiActions = UiActions(), steps: androidx.compose.ui.test.DesktopComposeUiTest.(BackSteps) -> Unit = {}) =
        runDesktopComposeUiTest(width * scale, height * scale) {
            val back = BackSteps()
            setContent { CompositionLocalProvider(LocalDensity provides Density(scale.toFloat())) { AppTheme(state.darkMode) { Root(state, toledo, source, actions, back, page, course) } } }
            steps(back)
            waitForIdle()
            val folder = File(System.getProperty("shots")).apply { mkdirs() }
            ImageIO.write(onAllNodes(isRoot()).onFirst().captureToImage().toAwtImage(), "png", File(folder, "$name.png"))
        }

    @Test fun `the archive while Toledo is down`() = screen(
        "archive", Page.TOLEDO, toledo = ToledoState(failed = true, down = true, signedIn = false, archive = courses.map { it.copy(id = "archive ${it.id}") }),
    ) { onNodeWithText("Toledo itself isn't back yet.").assertExists() }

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

    @Test fun `shows the week`() = screen("week", Page.AGENDA) {
        onNodeWithText("Study group").assertIsDisplayed()
        onNodeWithText("Report lab 1").assertIsDisplayed()
    }

    @Test fun `adds something to the agenda`() = screen("add", Page.EXAMS) { onNodeWithText("Add an exam").performClick() }

    @Test fun `shows the other screens`() {
        screen("exams", Page.EXAMS)
        screen("print", Page.PRINT)
        screen("dark", Page.AGENDA, state.copy(darkMode = true))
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
