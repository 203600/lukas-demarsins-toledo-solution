package toledosolution

import toledosolution.data.ContentKind
import toledosolution.data.Course
import toledosolution.data.NotSignedIn
import toledosolution.data.Toledo
import toledosolution.data.ToledoRefused
import toledosolution.data.ToledoUpdate
import toledosolution.data.UpdateKind
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Answers follow Blackboard's published REST API description. */
class ToledoTest {
    private val server = MockWebServer()
    private val answers = mutableMapOf<String, MockResponse>()
    private lateinit var toledo: Toledo
    private val course = Course("_1_1", "Dynamics", "B-KUL-T1", false, null)
    private val api = "/learn/api/public"

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Cookie") != "session=1") MockResponse().setResponseCode(401)
                else answers[request.path!!.substringBefore("&since")] ?: MockResponse().setResponseCode(404)
        }
        server.start()
        server.url("").toString().trimEnd('/').let { toledo = Toledo({ "session=1" }, it, it) }
    }

    @After fun stop() = server.shutdown()

    private fun answer(path: String, json: String) {
        answers[path] = MockResponse().setBody(json)
    }

    @Test fun `reads this year's courses and the updates from the start page`() = runBlocking {
        answer(
            "/portal/api/enrollments",
            """[{"title":"Dynamics","learningUnitId":"U1","academicYear":2627,"available":true,"favorite":false,"type":"bcourse"},
              {"title":"Students","learningUnitId":"U2","academicYear":0,"available":true,"favorite":true,"type":"community"},
              {"title":"Statics","learningUnitId":"U3","academicYear":2526,"available":true,"type":"bcourse"},
              {"title":"Closed","learningUnitId":"U4","academicYear":2627,"available":false,"type":"bcourse"}]""",
        )
        answer(
            "/portal/api/events",
            """[{"id":1,"title":"Old","source":"Dynamics","date":1700000000000,"dismissed":false},
              {"id":2,"title":"New slides","source":"Dynamics","sourceId":"U1","subType":"gradebook","read":true,"date":1800000000000,"dismissed":false},
              {"id":3,"title":"Gone","source":"Dynamics","date":1800000000001,"dismissed":true}]""",
        )
        val portal = toledo.portal()
        assertEquals(listOf("Students" to true, "Dynamics" to false), portal.courses.map { it.name to it.community })
        assertEquals(listOf("New slides", "Old"), portal.updates.map { it.title })
        assertEquals(ToledoUpdate("2", "New slides", "Dynamics", "U1", UpdateKind.GRADE, Instant.ofEpochMilli(1800000000000), true), portal.updates[0])
    }

    @Test fun `a login page instead of the start page's data means not logged in`() {
        answer("/portal/api/enrollments", "<!DOCTYPE html><html></html>")
        assertThrows(NotSignedIn::class.java) { runBlocking { toledo.portal() } }
    }

    @Test fun `lists open courses from every page, last opened first`() = runBlocking {
        answer(
            "$api/v1/users/_9_1/courses?expand=course&limit=100",
            """{"results":[
              {"courseId":"_1_1","lastAccessed":"2026-12-01T10:00:00.000Z","availability":{"available":"Yes"},
               "course":{"id":"_1_1","courseId":"T1","name":"Dynamics","organization":false,"availability":{"available":"Yes"}}},
              {"courseId":"_2_1","course":{"id":"_2_1","courseId":"T2","name":"Closed","availability":{"available":"No"}}}],
              "paging":{"nextPage":"/learn/api/public/v1/users/_9_1/courses?offset=100"}}""",
        )
        answer(
            "$api/v1/users/_9_1/courses?offset=100",
            """{"results":[{"courseId":"_3_1","lastAccessed":"2026-12-20T10:00:00.000Z",
              "course":{"id":"_3_1","courseId":"T3","name":"Students","organization":true}}]}""",
        )
        val courses = toledo.courses("_9_1")
        assertEquals(listOf("Students", "Dynamics"), courses.map { it.name })
        assertEquals(listOf(true, false), courses.map { it.community })
    }

    @Test fun `a page that can't have attachments has none`() = runBlocking {
        val path = "$api/v1/courses/_1_1/contents/_2_1/attachments"
        answers[path] = MockResponse().setResponseCode(400)
        assertEquals(emptyList<Any>(), toledo.attachments("_1_1", "_2_1"))
        answers[path] = MockResponse().setResponseCode(500)
        assertEquals(500, (runCatching { toledo.attachments("_1_1", "_2_1") }.exceptionOrNull() as? toledosolution.data.ToledoRefused)?.code)
    }

    @Test fun `tells folders, files, links and tasks apart`() = runBlocking {
        fun item(id: Int, handler: String, extra: String = "") =
            """{"id":"_${id}_1","title":"Item $id","contentHandler":{"id":"resource/$handler"$extra},"availability":{"available":"Yes"}}"""
        answer(
            "$api/v1/courses/_1_1/contents?limit=100",
            """{"results":[${item(1, "x-bb-folder")},${item(2, "x-bb-file")},
              ${item(3, "x-bb-externallink", ""","url":"https://example.org"""")},${item(4, "x-bb-asmt-test-link")},
              ${item(5, "x-bb-document")},${item(6, "x-bb-blti-link")}]}""",
        )
        val items = toledo.contents("_1_1")
        assertEquals(
            listOf(ContentKind.FOLDER, ContentKind.FILE, ContentKind.LINK, ContentKind.TASK, ContentKind.DOCUMENT, ContentKind.OTHER),
            items.map { it.kind },
        )
        assertEquals("https://example.org", items[2].url)
    }

    @Test fun `finds lesson recordings`() = runBlocking {
        answer(
            "$api/v1/courses/_1_1/contents?limit=100",
            """{"results":[
              {"id":"_1_1","title":"Kaltura Media Gallery","contentHandler":{"id":"resource/x-bb-bltiplacement-KalturaMediaGalleryCourseContent","placementHandle":"x"}},
              {"id":"_2_1","title":"Example lesson","contentHandler":{"id":"resource/x-bb-blti-link","url":"https://kaltura-kaf.edu.kuleuven.cloud/browseandembed/index/media/entryid/1_example0/showDescription/false/playerSkin/12345678/"}},
              {"id":"_3_1","title":"Feedback","contentHandler":{"id":"resource/x-bb-blti-link","url":"https://example.org/lti/launch"}},
              {"id":"_4_1","title":"Media Gallery rules","contentHandler":{"id":"resource/x-bb-document"}}]}""",
        )
        val items = toledo.contents("_1_1")
        assertEquals(listOf(ContentKind.RECORDINGS, ContentKind.LINK, ContentKind.OTHER, ContentKind.DOCUMENT), items.map { it.kind })
        assertEquals("Lesson recordings", items[0].title)
        assertEquals("${toledosolution.data.Archive.PLAYER}1_example0", items[1].url)

        val found = """{"items":[{"id":"1_example0","title":"Room 1 (01.02) 2026-01-05 10:58 1 of 10 01:48:57duration 1 hour 48 minutes Room 1 (01.02) 2026-01-05 10:58","length":"01:48:57"},{"id":"0_example1","title":"","length":""}],"more":true}"""
        val recordings = toledosolution.data.Lessons.recordings(found)!!
        assertEquals(listOf("Room 1 (01.02) 2026-01-05 10:58", "Lesson recording"), recordings.map { it.title })
        assertEquals(listOf("1_example0", "0_example1"), recordings.map { it.url!!.removePrefix(toledosolution.data.Archive.PLAYER) })
        assertTrue(toledosolution.data.Lessons.hasMore(found))
        assertEquals(null, toledosolution.data.Lessons.recordings("null"))
        assertTrue(toledosolution.data.Lessons.LIST_SCRIPT.startsWith("return (function"))

        // A recording inside a page.
        val html = """<p><iframe title="Example lesson" src="https://kaltura-kaf.edu.kuleuven.cloud/browseandembed/index/media/entryid/1_example0/showDescription/false"></iframe></p>"""
        assertEquals(listOf(toledosolution.ui.TeacherBlock.File("Example lesson", items[1].url!!, true)), toledosolution.ui.teacherBlocks(html))
    }

    @Test fun `matches grades to their columns`() = runBlocking {
        answer(
            "$api/v2/courses/_1_1/gradebook/columns?limit=100",
            """{"results":[{"id":"_5_1","name":"Lab","score":{"possible":20},"grading":{"due":"2026-12-10T22:59:00.000Z"}},
              {"id":"_6_1","name":"Exam","score":{"possible":20}},{"id":"_7_1","name":"Attendance","score":{"possible":0}}]}""",
        )
        answer(
            "$api/v2/courses/_1_1/gradebook/users/_9_1?limit=100",
            """{"results":[{"columnId":"_5_1","displayGrade":{"scaleType":"Score","score":14.5}},
              {"columnId":"_7_1","text":"Pass"}]}""",
        )
        assertEquals(listOf("14.5 / 20", null, "Pass"), toledo.grades("_1_1", "_9_1").map { it.score })
    }

    @Test fun `shows deadlines at the time they are due`() = runBlocking {
        answer(
            "$api/v1/calendars/items?since=2027-02-01T00:00:00Z&until=2027-05-17T00:00:00Z&limit=200",
            """{"results":[{"id":"1","type":"GradebookColumn","title":"Report","calendarName":"Dynamics",
              "start":"2027-02-16T10:00:00.000Z","end":"2027-02-16T22:59:00.000Z"}]}""",
        )
        val entry = toledo.calendar(Instant.parse("2027-02-01T00:00:00Z"), ZoneId.of("Europe/Brussels")).single()
        assertEquals(LocalDateTime.of(2027, 2, 16, 23, 59), entry.start)
        assertEquals("Dynamics", entry.location)
    }

    @Test fun `reads announcements and downloads through a redirect`() = runBlocking {
        answer("$api/v1/courses/_1_1/announcements?limit=50", """{"results":[{"id":"1","title":"Hi","body":"<p>Text</p>","created":"2026-12-01T10:00:00.000Z"}]}""")
        assertEquals("<p>Text</p>", toledo.announcements(course).single().html)
        val url = toledo.attachmentUrl("_1_1", "_2_1", "_3_1")
        answers[url.removePrefix(server.url("").toString().trimEnd('/'))] = MockResponse().setResponseCode(302).setHeader("Location", "/file")
        answer("/file", "content")
        val folder = File(System.getProperty("java.io.tmpdir"), "toledo-test")
        val file = toledo.download(url, folder, "../week 1.pdf")
        assertEquals("content", file.readText())
        assertEquals(folder, file.parentFile)
    }

    @Test fun `says when the login has ended`() {
        val expired = Toledo({ null }, server.url("").toString().trimEnd('/'))
        assertThrows(NotSignedIn::class.java) { runBlocking { expired.userId() } }
    }

}
