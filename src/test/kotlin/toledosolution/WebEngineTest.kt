package toledosolution

import okhttp3.Protocol
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.coroutines.runBlocking
import toledosolution.data.KuLoket
import toledosolution.data.Lessons
import toledosolution.data.Opener
import toledosolution.data.Toledo
import toledosolution.data.VideoStream
import toledosolution.web.CookieJar
import toledosolution.web.PageRequest
import toledosolution.web.PageResults
import toledosolution.web.WebEngine
import toledosolution.web.WindowsVault
import toledosolution.web.importExams
import toledosolution.web.importPortal
import toledosolution.web.play
import toledosolution.web.readRecordings
import toledosolution.web.show
import java.awt.Rectangle
import java.awt.Robot
import java.awt.Toolkit
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/**
 * Logs in with the real browser part of Windows, on a pretend KU Leuven that runs on this computer. The browser
 * part gets every address from it, so nothing here reaches the real sites.
 */
class WebEngineTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val asked = ConcurrentLinkedQueue<String>()
    private val events = LinkedBlockingQueue<String>()
    private val problems = ConcurrentLinkedQueue<Throwable>()
    /** Cookies that reached another site. */
    private val leaked = ConcurrentLinkedQueue<String>()
    private val external = ConcurrentLinkedQueue<String>()

    private val results = PageResults(
        exams = { events += "exams ${it?.map { exam -> exam.title }}" },
        portalLogin = { events += "portal $it" }, closed = { events += "closed $it" },
    )

    @Before fun start() {
        assumeTrue(Opener.windows)
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answer(request.getHeader("Host").orEmpty(), request.path!!, request.getHeader("Cookie").orEmpty())
        }
        // Newer versions leave out the Host header.
        server.protocols = listOf(Protocol.HTTP_1_1)
        server.start()
        System.setProperty("org.eclipse.swt.browser.EdgeArgs", "--ignore-certificate-errors --no-proxy-server --host-resolver-rules=\"MAP * 127.0.0.1:${server.port}\"")
    }

    @After fun stop() = server.shutdown()

    private fun page(html: String) = MockResponse().setHeader("Content-Type", "text/html").setBody("<!doctype html><title>Example</title>$html")
    private fun json(text: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(text)
    private fun to(address: String) = MockResponse().setResponseCode(302).setHeader("Location", address)

    private fun answer(host: String, path: String, cookies: String): MockResponse {
        asked += "$host$path"
        if (cookies.isNotEmpty() && !host.endsWith("kuleuven.be") && !host.endsWith("kuleuven.cloud")) leaked += "$host: $cookies"
        val toledo = "toledo=1" in cookies
        return when {
            host == "idp.kuleuven.be" -> page("<h1>Pretend login</h1><input type=password><script>setTimeout(function(){location='https://ultra.edu.kuleuven.cloud/callback'},5000)</script>")
                .addHeader("Set-Cookie", "idp=1; Path=/idp; Secure; HttpOnly").addHeader("Set-Cookie", "known=1; Domain=.kuleuven.be; Path=/; Max-Age=86400; Secure")
            path == "/callback" -> to("/ultra/course").addHeader("Set-Cookie", "toledo=1; Path=/; Secure; HttpOnly; SameSite=None")
            path == "/ultra/course" -> if (toledo) page("<h1>Courses</h1>") else to("https://idp.kuleuven.be/idp/login")
            path == "/learn/api/public/v1/users/me" -> if (toledo) json("""{"id":"_1_1"}""") else MockResponse().setResponseCode(401)
            path == "/portal/" -> page("<h1>Portal</h1>")
            path == "/portal/api/enrollments" -> if ("known=1" in cookies) json("[]") else json("<html>")
            "StudentSet" in path -> json("""{"d":{"results":[{"Schedulelink":"https://example.org/me.ics"}]}}""")
            "EvaluationSet" in path -> if ("expand" in path) json("""{"error":{"code":"x"}}""") else json("""{"d":{"results":[{"moduleTitle":"Dynamics","examDate":"20270120"}]}}""")
            path == "/robots.txt" -> MockResponse().setHeader("Content-Type", "text/plain").setBody("User-agent: *")
            path == "/film.mp4" -> MockResponse().setHeader("Content-Type", "video/mp4").setBody("not a film")
            path == "/leave" -> page("<script>location='http://example.org/plain'</script>")
            path == "/window" -> page("<h1>First</h1><script>window.open('https://www.kuleuven.be/second')</script>")
            "/launchPlacement?" in path -> if (toledo) page("<form method=post action='https://${Lessons.HOST}/hosted/index/course-gallery'></form><script>document.forms[0].submit()</script>") else to("https://idp.kuleuven.be/idp/login")
            path == "/hosted/index/course-gallery" -> page("<ul></ul><script>setTimeout(function(){document.querySelector('ul').innerHTML='<li><a href=\"/media/t/1_example0\">Lesson 1</a></li><li><a href=\"/media/Lesson/0_example1/9\">Lesson 2</a></li>'},1500)</script>")
            else -> page("<h1>$host$path</h1>")
        }
    }

    private fun engine(jar: CookieJar) = WebEngine(folder.root.resolve("web"), jar, external = { external += it }, onMissing = { problems += it })
    private fun next(what: String) = events.poll(60, TimeUnit.SECONDS).also { if (it == null) shot("missing-$what") } ?: throw AssertionError("No $what. Asked: $asked. Problems: ${problems.map { it.stackTraceToString() }}")

    private fun shot(name: String) = runCatching {
        val image = Robot().createScreenCapture(Rectangle(Toolkit.getDefaultToolkit().screenSize))
        ImageIO.write(image, "png", File(System.getProperty("shots")).apply { mkdirs() }.resolve("windows-$name.png"))
    }

    @Test fun `logs in, stays logged in and logs out`() {
        val file = folder.root.resolve("logins")
        val jar = CookieJar(file, WindowsVault) { true }
        val first = engine(jar)
        first.show(Toledo.LOGIN, results)
        for (i in 1..100) if ("idp.kuleuven.be/idp/login" in asked) break else Thread.sleep(200)
        Thread.sleep(2500)
        shot("login")
        assertEquals("closed ${Toledo.LOGIN}", next("login"))
        assertTrue("$asked", "idp.kuleuven.be/idp/login" in asked)
        assertEquals("toledo=1", jar.header("${Toledo.SITE}/learn/api/public/v1/users/me"))
        assertEquals("known=1", jar.header("https://www.kuleuven.be/"))
        assertEquals("idp=1; known=1", jar.header("https://idp.kuleuven.be/idp/x"))
        assertTrue(jar.all.first { it.name == "toledo" }.let { it.httpOnly && it.secure && it.expires == null })
        assertNotNull(jar.all.first { it.name == "known" }.expires)
        assertFalse("toledo" in String(file.readBytes(), Charsets.ISO_8859_1))

        first.importExams(results)
        assertEquals("exams [Dynamics]", next("exams"))
        first.importPortal(results)
        assertEquals("portal true", next("portal"))
        first.show(KuLoket.EXAMS, results)
        assertEquals(setOf("exams [Dynamics]", "closed ${KuLoket.EXAMS}"), setOf(next("feed"), next("feed closed")))

        // Links out of the app don't open next to the login.
        first.show("https://www.kuleuven.be/leave", results)
        first.show("https://www.kuleuven.be/window", results)
        Thread.sleep(4000)
        shot("windows")
        assertEquals(listOf("http://example.org/plain"), external.toList())
        // The browser part may try the encrypted version of that address by itself, but never with a login.
        assertEquals(emptyList<String>(), leaked.toList())
        assertTrue("$asked", "www.kuleuven.be/second" in asked)

        // After a logout, nothing knows who the student was.
        first.clear()
        first.awaitClear()
        assertFalse(file.exists())
        assertFalse(folder.root.resolve("web").walk().any { it.isFile })
        asked.clear()
        events.clear()
        first.open(PageRequest("${Toledo.SITE}/ultra/course", visible = false) { events += it.address })
        assertEquals("https://idp.kuleuven.be/idp/login", next("page after the logout"))
        assertTrue(problems.isEmpty())
        first.clear()
        first.awaitClear()
    }

    @Test fun `an earlier login still counts when the app starts again`() {
        val file = folder.root.resolve("logins")
        val cookie = toledosolution.web.Cookie("toledo", "1", "ultra.edu.kuleuven.cloud", "/", true, true, 0, null)
        CookieJar(file, WindowsVault) { true }.replaceAll(listOf(cookie))
        val again = engine(CookieJar(file, WindowsVault) { true })
        again.show(Toledo.LOGIN, results)
        assertEquals("closed ${Toledo.LOGIN}", next("login"))
        assertFalse("$asked", asked.any { it.startsWith("idp.") })
        val list = runBlocking { again.readRecordings(Lessons.list("_1_1")) }
        assertEquals("$asked", listOf("Lesson 1", "Lesson 2"), Lessons.recordings(list!!)!!.map { it.title })
        again.play("Lecture 1", VideoStream("${Toledo.SITE}/film.mp4", "toledo=1")) {}
        Thread.sleep(6000)
        shot("video")
        assertTrue("$asked", "ultra.edu.kuleuven.cloud/film.mp4" in asked)
        // A saved recording plays from this computer, also from a folder with odd characters.
        val film = folder.root.resolve("Lukas' vidéo #1").apply { mkdirs() }.resolve("film.mp4")
        javaClass.getResourceAsStream("/film.mp4")!!.use { input -> film.outputStream().use { input.copyTo(it) } }
        var seen = false
        again.open(PageRequest("", title = "Film", file = film, poll = true) {
            if (!seen && (it.evaluate("var v=document.querySelector('video');return v&&v.readyState>=2?v.videoWidth:0") as? Number)?.toInt() == 160) {
                seen = true
                shot("saved-video")
                events += "film"
            }
        })
        assertEquals("film", next("saved video"))
        again.clear()
        again.awaitClear()
        assertNull(problems.peek())
    }
}
