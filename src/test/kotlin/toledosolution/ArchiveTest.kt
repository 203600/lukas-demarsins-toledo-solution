package toledosolution

import toledosolution.data.Archive
import toledosolution.data.ContentKind
import toledosolution.data.IsVideo
import toledosolution.data.Kept
import toledosolution.data.NotSignedIn
import toledosolution.data.SiteBusy
import toledosolution.data.Toledo
import toledosolution.data.VideoStream
import toledosolution.data.Disk
import toledosolution.data.Settings
import toledosolution.data.Store
import toledosolution.data.ToledoRefused
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.jsoup.Jsoup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Instant

/** The pages in resources/ have the structure of KU Leuven's archive, with made-up content. */
class ArchiveTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var kept: Kept
    private val base get() = server.url("").toString().trimEnd('/')
    private fun resource(name: String) = javaClass.getResource("/$name.html")!!.readText()

    @Before fun start() {
        server.start()
        kept = Kept(folder.newFolder("kept"), spare = 0) { 10_000_000_000 }
    }

    @After fun stop() = server.shutdown()

    @Test fun `reads the courses, with communities last`() {
        val courses = Archive.courses(Jsoup.parse(resource("archive-courses")))
        assertEquals(listOf("Example & course A", "Example community"), courses.map { it.name })
        assertEquals("ULTRA-C100-B-2627", courses[0].code)
        assertTrue(courses.all { Archive.has(it.id) })
        assertEquals("${Archive.SITE}/courses/ULTRA-C100-B-2627", Archive.url(courses[0].id))
    }

    @Test fun `reads folders, files and recordings`() {
        val page = Jsoup.parse(resource("archive-course"), Archive.SITE)
        val top = Archive.contents(page, null)
        assertEquals(listOf("Slides" to ContentKind.FOLDER, "Practical information" to ContentKind.DOCUMENT), top.dropLast(1).map { it.title to it.kind })
        val slides = Archive.contents(page, top[0].id)
        assertEquals(listOf("Slides" to ContentKind.FILE, "Week 1" to ContentKind.DOCUMENT, "Week 2" to ContentKind.FOLDER), slides.map { it.title to it.kind })
        assertEquals("overview.pdf", Archive.attachments(page, slides[0].id).single().name)
        val file = Archive.attachments(page, slides[1].id).single()
        assertEquals("week 1.pdf", file.name)
        assertEquals("${Archive.SITE}/courses/ULTRA-C100-B-2627/files/xid-2_1", file.id)
        assertTrue(Archive.isFile(file.id))
        val exercises = Archive.contents(page, slides[2].id).single()
        assertEquals("film.MOV", Archive.attachments(page, exercises.id).single().name)
        assertEquals(emptyList<Any>(), Archive.attachments(page, top[1].id))
        val recording = Archive.contents(page, top.last().id).single()
        assertEquals("First lecture (07:49)", recording.title)
        assertEquals("${Archive.PLAYER}1_example", recording.url)
        // Also without the number next to the link, and any other site stays as it is.
        fun link(html: String) = Archive.contents(Jsoup.parse(resource("archive-course").replace(Regex("<a href=\"https://kaltura[^>]*>"), html)), top.last().id).single().url
        assertEquals("${Archive.PLAYER}1_example", link("<a href=\"https://kaltura.kuleuven.be/media/t/1_example\">"))
        assertEquals("https://example.org/film", link("<a href=\"https://example.org/film\">"))
        assertTrue("Lectures / Week 1" in recording.html)
    }

    @Test fun `reads a course without tabs, which has only files or only recordings`() = runBlocking {
        val archive = Archive({ "session=1" }, kept, base)
        server.enqueue(MockResponse().setBody(resource("archive-course-files")))
        val course = "archive ULTRA-C200-B-2627"
        val top = archive.contents(course, null)
        assertEquals(listOf("Slides", "Exercises"), top.map { it.title })
        val week = archive.contents(course, top[0].id).single()
        assertEquals("week 1.pdf", archive.attachments(course, week.id).single().name)
        assertEquals("exercises.pdf", archive.attachments(course, top[1].id).single().name)
        assertEquals(1, server.requestCount)

        val recordings = Jsoup.parse(resource("archive-course-files").replace("portal-file\"", "portal-file portal-kaltura-item\"").replace("href=\"/courses", "href=\"https://example.org/courses"))
        val only = Archive.contents(recordings, null).single()
        assertEquals(2, Archive.contents(recordings, only.id).size)
    }

    @Test fun `asks the busy site once, and keeps the page`() = runBlocking {
        val archive = Archive({ "session=1" }, kept, base)
        server.enqueue(MockResponse().setBody(resource("archive-courses")))
        assertEquals(2, archive.courses().size)
        assertEquals(2, archive.courses().size)
        assertEquals(1, server.requestCount)
        // An old page is read again, and stays when the site is too busy.
        folder.root.walk().filter { it.isFile }.forEach { it.setLastModified(System.currentTimeMillis() - 2 * 3600_000) }
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(2, archive.courses().size)
        assertEquals(2, server.requestCount)
    }

    @Test fun `sees that the student isn't logged in, or that a course isn't ready`() {
        val archive = Archive({ null }, kept, base)
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://idp.kuleuven.be/idp/"))
        assertThrows(NotSignedIn::class.java) { runBlocking { archive.courses() } }
        server.enqueue(MockResponse().setBody("<form>Log in</form>"))
        assertThrows(NotSignedIn::class.java) { runBlocking { archive.courses() } }
        server.enqueue(MockResponse().setBody(resource("archive-courses")))
        assertThrows(SiteBusy::class.java) { runBlocking { archive.contents("archive ULTRA-C100-B-2627", null) } }
        assertNull(kept.text("$base/courses/ULTRA-C100-B-2627"))
    }

    @Test fun `never saves a login page as a file`() {
        val toledo = Toledo({ "session=1" }, base, base, kept)
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://idp.kuleuven.be/idp/"))
        assertThrows(NotSignedIn::class.java) { runBlocking { toledo.download("$base/file", folder.newFolder("a"), "week 1.pdf") } }
    }

    @Test fun `keeps answers and files, but not videos`() = runBlocking {
        val online = Toledo({ "session=1" }, base, base, kept)
        val offline = Toledo({ null }, base, base, kept, offline = true)
        server.enqueue(MockResponse().setBody("""{"id":"_9_1"}"""))
        assertThrows(IOException::class.java) { runBlocking { offline.userId() } }
        assertEquals("_9_1", online.userId())
        assertEquals("_9_1", offline.userId())

        val downloads = folder.newFolder("downloads")
        server.enqueue(MockResponse().setBody("slides"))
        val file = online.download("$base/1", downloads, "week 1.pdf")
        assertEquals("week 1.pdf", file.name)
        assertEquals("slides", offline.download("$base/1", downloads).readText())
        assertEquals(0, downloads.listFiles()!!.size)
        // The newest version of the file takes its place, and the last one stays when it fails.
        server.enqueue(MockResponse().setBody("new slides"))
        online.download("$base/1", downloads, "week 1b.pdf")
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals("new slides", online.download("$base/1", downloads, "week 1b.pdf").readText())

        server.enqueue(MockResponse().setBody("film"))
        assertEquals(downloads, online.download("$base/2", downloads, "film.MOV").parentFile)
        assertThrows(IOException::class.java) { runBlocking { offline.download("$base/2", downloads) } }
        kept.clear()
        assertThrows(IOException::class.java) { runBlocking { offline.userId() } }
        Unit
    }

    @Test fun `plays a video without downloading it`() = runBlocking {
        val toledo = Toledo({ "session=1" }, base, base, kept)
        val downloads = folder.newFolder("downloads")
        server.enqueue(MockResponse().setHeader("Content-Type", "video/mp4").setHeader("Content-Disposition", "attachment; filename=\"lecture.bin\"").setBody("film"))
        assertEquals("lecture.mp4", assertThrows(IsVideo::class.java) { runBlocking { toledo.download("$base/1", downloads, videos = false) } }.name)
        assertEquals(0, downloads.listFiles()!!.size)
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/film.mp4"))
        server.enqueue(MockResponse().setBody("film"))
        assertEquals(VideoStream("$base/film.mp4", "session=1"), toledo.stream("$base/1"))
    }

    @Test fun `saves a whole course, except its videos`() = runBlocking {
        val asked = mutableListOf<String>()
        val modified = "2026-01-01T10:00:00.000Z"
        var broken = false
        var busy = false
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!.substringBefore('?').removePrefix("/learn/api/public")
                asked += path
                fun items(vararg all: String) = MockResponse().setBody("""{"results":[${all.joinToString(",")}]}""")
                fun item(id: String, kind: String, body: String = "") = """{"id":"$id","title":"$id","modified":"$modified","body":"$body","contentHandler":{"id":"resource/$kind"}}"""
                if (busy && "courses/" in path) return MockResponse().setResponseCode(429)
                return when (path) {
                    "/v1/users/me" -> MockResponse().setBody("""{"id":"_9_1"}""")
                    "/v1/users/_9_1/courses" -> items("""{"course":{"id":"_1_1","name":"A","courseId":"A"}}""")
                    "/v1/courses/_1_1/contents" -> items(item("f", "x-bb-folder"), item("closed", "x-bb-folder"))
                    "/v1/courses/_1_1/contents/f/children" -> items(item("d", "x-bb-document", "<a href='https://example.org/x.pdf'>x</a>"))
                    "/v1/courses/_1_1/contents/d/attachments" -> items("""{"id":"1","fileName":"week 1.pdf"}""", """{"id":"2","fileName":"film.mp4"}""")
                    "/v1/courses/_1_1/contents/d/attachments/1/download" -> if (broken) MockResponse().setResponseCode(503) else MockResponse().setBody("file")
                    "/v1/courses/_1_1/announcements" -> items()
                    "/v1/courses/_1_1/contents/d/attachments/2/download" -> MockResponse().setBody("film")
                    else -> MockResponse().setResponseCode(403)
                }
            }
        }
        val disk = Disk(folder.newFolder("disk"))
        val toledo = Toledo({ "session=1" }, base, base, kept)
        suspend fun all(now: Instant) = ToledoSaver.saveAll(disk, toledo, Archive({ null }, kept, base), kept, now, pause = 0)
        val now = Instant.now()
        broken = true
        assertThrows(IOException::class.java) { runBlocking { all(now) } }
        broken = false
        all(now)
        val offline = Toledo({ null }, base, base, kept, offline = true)
        assertEquals("week 1.pdf", offline.download(offline.attachmentUrl("_1_1", "d", "1"), folder.root).name)
        assertEquals("f", offline.contents("_1_1").first().title)
        assertFalse(asked.any { it.endsWith("/2/download") || "example" in it })
        // Not again on the same day, and the next day only what changed.
        asked.clear()
        all(now.plusSeconds(3600))
        assertFalse(asked.any { "contents" in it })
        all(now.plusSeconds(25 * 3600))
        assertTrue(asked.any { "contents" in it })
        assertFalse(asked.any { it.endsWith("/download") })
        // With the videos too, when the student wants that.
        Store(disk).settings = Settings(toledoSaveVideos = true)
        ToledoSaver.startOver(disk)
        val withVideos = Kept(folder.root.resolve("kept"), spare = 0, videos = { true }) { 10_000_000_000 }
        ToledoSaver.saveAll(disk, Toledo({ "session=1" }, base, base, withVideos), Archive({ null }, withVideos, base), withVideos, now.plusSeconds(26 * 3600), pause = 0)
        assertEquals("film.mp4", withVideos.file(toledo.attachmentUrl("_1_1", "d", "2"))?.name)
        // Toledo asks to slow down, so it stops at once.
        asked.clear()
        busy = true
        ToledoSaver.startOver(disk)
        assertEquals(429, assertThrows(ToledoRefused::class.java) { runBlocking { all(now) } }.code)
        assertEquals(3, asked.size)
    }

    @Test fun `saves a course from the archive and stops without room`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when {
                "/files/" in request.path!! -> MockResponse().setBody("file")
                else -> MockResponse().setBody(resource("archive-course").replace("href=\"/courses", "href=\"$base/courses"))
            }
        }
        val course = Archive.courses(Jsoup.parse(resource("archive-courses"))).first()
        var last = Saving("")
        ToledoSaver(Toledo({ "session=1" }, base, base, kept), Archive({ "session=1" }, kept, base), kept, folder.newFolder("saving"), pause = 0) { last = it }.save(course, null)
        assertEquals(listOf(2, 3, 1, 0), listOf(last.done, last.total, last.videos, last.failed))
        assertEquals("overview.pdf", kept.file("$base/courses/ULTRA-C100-B-2627/files/xid-1_1")?.name)
        val full = Kept(folder.newFolder("full"), spare = 0) { 1000 }
        assertThrows(NoRoom::class.java) {
            runBlocking { ToledoSaver(Toledo({ "session=1" }, base, base, full), Archive({ "session=1" }, full, base), full, folder.newFolder("saving2"), pause = 0).save(course, null) }
        }
        Unit
    }

    /** Saves the example course from a site that gives [answer] for its files. */
    private fun saveCourse(own: Kept, page: () -> MockResponse = { coursePage() }, othersWait: Boolean = false, answer: (String) -> MockResponse): Pair<List<Saving>, Throwable?> {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = if ("/files/" in request.path!!) answer(request.path!!) else page()
        }
        val steps = mutableListOf<Saving>()
        val course = Archive.courses(Jsoup.parse(resource("archive-courses"))).first()
        val saver = ToledoSaver(
            Toledo({ "session=1" }, base, base, own), Archive({ "session=1" }, own, base), own, folder.newFolder(), videos = true, pause = 0, waits = List(4) { 1L }, othersWait = { othersWait },
        ) { steps += it }
        return steps to runBlocking { runCatching { saver.save(course, null) } }.exceptionOrNull()
    }

    private fun coursePage() = MockResponse().setBody(resource("archive-course").replace("href=\"/courses", "href=\"$base/courses"))
    private fun roomy() = Kept(folder.newFolder(), spare = 0, videos = { true }) { 1_000_000_000 }

    @Test fun `waits for a busy archive and goes on with the other files`() {
        // One file fails the first time.
        var first = true
        val (steps, problem) = saveCourse(roomy()) {
            if (it.endsWith("xid-1_1") && first) MockResponse().setResponseCode(503).also { first = false } else MockResponse().setBody("file")
        }
        assertNull(problem)
        assertEquals(listOf(3, 3, 0), steps.last().let { listOf(it.done, it.total, it.failed) })
        assertTrue(steps.any { it.waitsUntil != null } && steps.last().waitsUntil == null)

        // One file never works.
        val (broken, none) = saveCourse(roomy()) { if (it.endsWith("xid-1_1")) MockResponse().setResponseCode(500) else MockResponse().setBody("file") }
        assertNull(none)
        assertEquals(listOf(2, 1, 500), broken.last().let { listOf(it.done, it.failed, it.code) })

        // Nothing works: it stops after the last wait.
        val before = server.requestCount
        val (down, stopped) = saveCourse(roomy()) { MockResponse().setResponseCode(503) }
        assertTrue(stopped is ToledoRefused)
        assertEquals(0, down.last().done)
        assertEquals(1 + 5, server.requestCount - before)
        // Another course can go first after the second failure.
        val between = server.requestCount
        saveCourse(roomy(), othersWait = true) { MockResponse().setResponseCode(503) }
        assertEquals(1 + 2, server.requestCount - between)
    }

    @Test fun `asks a busy archive for an old course page only once`() {
        val own = roomy()
        saveCourse(own) { MockResponse().setBody("file") }
        folder.root.walk().filter { it.isFile }.forEach { it.setLastModified(System.currentTimeMillis() - 2 * 3600_000) }
        val before = server.requestCount
        val (steps, problem) = saveCourse(own, { MockResponse().setResponseCode(503) }) { MockResponse().setBody("file") }
        assertNull(problem)
        assertEquals(3, steps.last().done)
        assertEquals(1, server.requestCount - before)
    }

    @Test fun `removes the files that weren't opened for the longest time`() {
        val small = Kept(folder.newFolder("small"), spare = 0) { 1000 }
        val files = (1..5).map { i ->
            val file = File(folder.newFolder("f$i"), "$i.pdf").apply { writeText("x".repeat(240)) }
            small.keep("https://example.org/$i", file).also { it.parentFile!!.setLastModified(1000L * i) }
        }
        assertFalse(files[0].exists())
        assertTrue(files.drop(1).all { it.exists() })
    }
}
