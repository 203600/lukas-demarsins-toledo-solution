package toledosolution.web

import org.eclipse.swt.SWT
import org.eclipse.swt.browser.Browser
import org.eclipse.swt.browser.LocationEvent
import org.eclipse.swt.browser.LocationAdapter
import org.eclipse.swt.browser.ProgressAdapter
import org.eclipse.swt.browser.ProgressEvent
import org.eclipse.swt.graphics.Color
import org.eclipse.swt.graphics.Image
import org.eclipse.swt.internal.ole.win32.COM
import org.eclipse.swt.internal.ole.win32.ICoreWebView2Cookie
import org.eclipse.swt.internal.ole.win32.ICoreWebView2CookieList
import org.eclipse.swt.internal.ole.win32.ICoreWebView2CookieManager
import org.eclipse.swt.internal.ole.win32.IUnknown
import org.eclipse.swt.layout.FillLayout
import org.eclipse.swt.layout.GridData
import org.eclipse.swt.layout.GridLayout
import org.eclipse.swt.widgets.Button
import org.eclipse.swt.widgets.Composite
import org.eclipse.swt.widgets.Display
import org.eclipse.swt.widgets.Label
import org.eclipse.swt.widgets.Shell
import toledosolution.Errors
import toledosolution.Logins
import toledosolution.t
import java.io.File
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.function.ToIntFunction

/** A page that is open. Only use it on the thread that calls [PageRequest.onPage]. */
interface WebPage {
    val address: String

    /** Runs [script], which has to `return` its answer. Null when that fails. */
    fun evaluate(script: String): Any?
    fun load(url: String)
    fun close()
}

/** A button at the top of a page. */
class PageButton(val text: String, val onClick: () -> Unit)

/** What to open, and what to do with it. */
class PageRequest(
    val url: String,
    /** Hidden pages work out of sight, such as for reading the exams, and stop after a while. */
    val visible: Boolean = true,
    /** Shown instead of the page at [url], for a video. */
    val html: String? = null,
    val title: String? = null,
    /** A video on this computer, instead of the page at [url]. */
    val file: File? = null,
    val button: PageButton? = null,
    /** Calls [onPage] again every two seconds, for pages that change without loading again. */
    val poll: Boolean = false,
    val onClosed: () -> Unit = {},
    val onPage: (WebPage) -> Unit = {},
)

/**
 * Shows web pages in windows of their own, with WebView2, the browser part that Windows has and keeps up to date.
 * It starts with the first page. All its work happens on one thread, which never waits for the rest of the app.
 */
class WebEngine(
    private val folder: File, private val jar: CookieJar, private val icon: () -> java.io.InputStream? = { null },
    /** Opens an address in the student's own browser or mail program. */
    private val external: (String) -> Unit,
    /** Windows doesn't have WebView2, or it can't start. */
    private val onMissing: (Throwable) -> Unit,
) : Logins {
    /** Null while it isn't running, also right after a logout. */
    @Volatile private var display: Display? = null
    private var profile = 0

    /**
     * How many calls to the browser part are waiting for their answer. Other events go on in the meantime, but
     * closing a page then would crash the whole app. Only the thread of the pages uses this.
     */
    private var busy = 0

    private inline fun <T> waiting(call: () -> T): T {
        busy++
        try {
            return call()
        } finally {
            busy--
        }
    }

    /** Runs [end] once no call is waiting. */
    private fun whenQuiet(display: Display, end: () -> Unit) {
        display.timerExec(20) { if (busy > 0) whenQuiet(display, end) else end() }
    }

    init {
        // A Windows account must not log in to anything by itself, because someone else could be using this computer.
        System.setProperty("org.eclipse.swt.browser.Edge.allowSingleSignOnUsingOSPrimaryAccount", "false")
        // What an earlier logout couldn't delete yet, and the pages' own data, which nothing needs again.
        folder.deleteRecursively()
    }

    override fun cookies(url: String) = jar.header(url)

    /** Starts and stops the browser part, one after the other and away from the app's own thread. */
    private val starter = Executors.newSingleThreadExecutor { Thread(it, "web starter").apply { isDaemon = true } }

    /** Closes all pages, and forgets the logins and everything the pages stored. */
    override fun clear() {
        val old = synchronized(jar) {
            jar.clear()
            display.also { display = null }
        } ?: return
        starter.execute {
            val done = CountDownLatch(1)
            runCatching {
                old.asyncExec {
                    whenQuiet(old) {
                        old.dispose()
                        done.countDown()
                    }
                }
            }
            done.await(5, TimeUnit.SECONDS)
            val place = place()
            profile++
            // The browser part lets go of its files a moment later. What is left goes when the app starts again.
            Thread {
                repeat(20) { if (delete(place)) return@Thread else Thread.sleep(500) }
            }.apply { isDaemon = true }.start()
        }
    }

    /** Waits a little until [clear] is done, for just before the app stops. */
    fun awaitClear() {
        runCatching { starter.submit {}.get(6, TimeUnit.SECONDS) }
        for (i in 1..15) if (delete(folder)) return else Thread.sleep(200)
    }

    /** One at a time, because deleting the same folder twice at once fails. */
    private fun delete(place: File) = synchronized(starter) { runCatching { place.deleteRecursively() }.getOrDefault(false) }

    fun open(request: PageRequest) = starter.execute {
        if (display == null) {
            val ready = CountDownLatch(1)
            Thread({ run(ready) }, "web").apply { isDaemon = true }.start()
            ready.await(30, TimeUnit.SECONDS)
        }
        val now = display
        if (now == null) request.onClosed() else now.asyncExec { Window(now, request) }
    }

    private fun place() = File(folder, "$profile")

    private fun run(ready: CountDownLatch) {
        val display: Display
        try {
            System.setProperty("org.eclipse.swt.browser.EdgeDataDir", place().path)
            display = Display()
            // One page that nobody sees stays open, because the cookies are only there while a page is.
            val keeper = Browser(Shell(display).apply { layout = FillLayout() }, SWT.EDGE)
            NativeCookies.write(jar.all)
            keeper.url = "about:blank"
            this.display = display
        } catch (e: Throwable) {
            onMissing(e)
            return
        } finally {
            ready.countDown()
        }
        while (!display.isDisposed) {
            try {
                if (!display.readAndDispatch()) display.sleep()
            } catch (e: Throwable) {
                // One page that fails must not close the others.
                Errors.note(e)
            }
        }
    }

    private inner class Window(private val display: Display, private val request: PageRequest, parent: Boolean = false) : WebPage {
        private val shell = Shell(display, SWT.SHELL_TRIM)
        private val host: Label?
        val browser: Browser
        private var closed = false
        private var closing = false
        private var loaded = false

        init {
            shell.layout = GridLayout(if (request.button == null) 4 else 5, false).apply { marginWidth = 0; marginHeight = 0; verticalSpacing = 0; marginTop = 0 }
            shell.text = request.title ?: t("Loading…", "Laden…", "Chargement…")
            icon()?.use { stream -> Image(display, stream).let { image -> shell.image = image; shell.addDisposeListener { image.dispose() } } }
            if (request.html == null) {
                button("←", t("Back", "Terug", "Retour")) { browser.back() }
                button("⟳", t("Load again", "Opnieuw laden", "Recharger")) { browser.refresh() }
                host = Label(shell, SWT.NONE).apply { layoutData = GridData(SWT.FILL, SWT.CENTER, true, false).apply { horizontalIndent = 8 } }
                request.button?.let { extra -> button(extra.text, extra.text) { extra.onClick() } }
                button(t("Close", "Sluiten", "Fermer"), t("Close", "Sluiten", "Fermer")) { close() }
            } else {
                host = null
                shell.background = Color(0, 0, 0)
            }
            val place = Composite(shell, SWT.NONE).apply { layout = FillLayout(); layoutData = GridData(SWT.FILL, SWT.FILL, true, true, (shell.layout as GridLayout).numColumns, 1) }
            browser = waiting { Browser(place, SWT.EDGE) }
            browser.addLocationListener(object : LocationAdapter() {
                override fun changing(event: LocationEvent) {
                    if (!event.top) return
                    val scheme = event.location.substringBefore(':').lowercase()
                    if (scheme == "https" || scheme == "file" && request.file != null || request.html != null || event.location == "about:blank") return
                    // Never an unencrypted page next to the login, and never a file or a program on this computer.
                    event.doit = false
                    if (request.visible && scheme in setOf("http", "mailto")) external(event.location)
                }
            })
            browser.addProgressListener(object : ProgressAdapter() {
                override fun completed(event: ProgressEvent) = pageChanged()
            })
            browser.addTitleListener { if (request.title == null) shell.text = it.title }
            browser.addOpenWindowListener { event ->
                event.required = true
                if (request.visible) event.browser = Window(display, PageRequest("", title = null), parent = true).browser
            }
            browser.addCloseWindowListener { close() }
            shell.addDisposeListener {
                if (!closed) {
                    closed = true
                    request.onClosed()
                }
            }
            shell.addListener(SWT.Close) {
                it.doit = false
                close()
            }
            if (request.visible) {
                val area = display.primaryMonitor.clientArea
                val width = minOf(1100, area.width - 40)
                val height = minOf(820, area.height - 40)
                shell.setBounds(area.x + (area.width - width) / 2, area.y + (area.height - height) / 2, width, height)
                shell.open()
                shell.forceActive()
            } else {
                // Without a size, the page has nothing in view.
                shell.setSize(1080, 1400)
                shell.layout()
                display.timerExec(45_000) { close() }
            }
            if (request.html != null) browser.setText(request.html) else if (!parent) browser.url = request.file?.toURI()?.toASCIIString()?.replaceFirst("file:/", "file:///") ?: request.url
            if (request.poll) poll()
            if (host != null) watchAddress()
        }

        private fun button(text: String, tip: String, click: () -> Unit) = Button(shell, SWT.PUSH or SWT.FLAT).apply {
            this.text = text
            toolTipText = tip
            addListener(SWT.Selection) { click() }
        }

        /** Students can always see whose page they log in on. This asks again and again, because not every change of page gives an event. */
        private fun watchAddress() {
            if (host == null || closing || shell.isDisposed) return
            val name = runCatching { URI(browser.url.substringBefore('?').substringBefore('#')).host }.getOrNull()
            val text = if (name == null) "" else "https://$name"
            if (host.text != text) host.text = text
            display.timerExec(300) { watchAddress() }
        }

        private fun pageChanged() {
            if (closing || shell.isDisposed) return
            loaded = true
            waiting {
                readCookies()
                request.onPage(this)
            }
        }

        private fun poll() {
            display.timerExec(2000) {
                if (closing || shell.isDisposed) return@timerExec
                if (loaded && busy == 0) {
                    readCookies()
                    request.onPage(this)
                }
                poll()
            }
        }

        private fun readCookies() {
            val now = runCatching { waiting { NativeCookies.read() } }.getOrNull() ?: return
            // Not after a logout in the meantime.
            synchronized(jar) { if (this@WebEngine.display === display) jar.replaceAll(now) }
        }

        override val address: String get() = if (shell.isDisposed) "" else browser.url

        override fun evaluate(script: String): Any? = if (closing || shell.isDisposed) null else runCatching { waiting { browser.evaluate(script) } }.getOrNull()

        override fun load(url: String) {
            if (!closing && !shell.isDisposed) browser.url = url
        }

        override fun close() {
            if (closing || shell.isDisposed) return
            // The student can have logged in or out on the page.
            readCookies()
            closing = true
            shell.isVisible = false
            whenQuiet(display) { shell.dispose() }
        }
    }
}

/**
 * The cookies of WebView2. SWT only gives one cookie by its name, so this goes through SWT's own link to WebView2.
 * The numbers are the places of the functions in ICoreWebView2Cookie, which Microsoft never changes.
 */
private object NativeCookies {
    private val edge = Class.forName("org.eclipse.swt.browser.Edge")
    private val manager = edge.getDeclaredMethod("getCookieManager").apply { isAccessible = true }
    private val wait = edge.getDeclaredMethod("callAndWait", LongArray::class.java, ToIntFunction::class.java).apply { isAccessible = true }
    private val toText = edge.getDeclaredMethod("wstrToString", Long::class.java, Boolean::class.java).apply { isAccessible = true }

    fun read(): List<Cookie> {
        val manager = manager.invoke(null) as ICoreWebView2CookieManager
        try {
            val answer = LongArray(1)
            val result = wait.invoke(null, answer, ToIntFunction<IUnknown> { manager.GetCookies(null, it) }) as Int
            check(result == COM.S_OK) { "Cookies: $result" }
            val list = ICoreWebView2CookieList(answer[0])
            try {
                val count = IntArray(1).also { list.get_Count(it) }[0]
                return List(count) { i ->
                    list.GetValueAtIndex(i, answer)
                    val cookie = ICoreWebView2Cookie(answer[0])
                    try {
                        read(cookie)
                    } finally {
                        cookie.Release()
                    }
                }
            } finally {
                list.Release()
            }
        } finally {
            manager.Release()
        }
    }

    private fun read(cookie: ICoreWebView2Cookie): Cookie {
        val address = cookie.address
        fun text(place: Int) = LongArray(1).also { COM.VtblCall(place, address, it) }.let { toText.invoke(null, it[0], true) as String }
        fun number(place: Int) = IntArray(1).also { COM.VtblCall(place, address, it) }[0]
        // A double is as large as a long.
        val expires = LongArray(1).also { COM.VtblCall(8, address, it) }[0].let(Double::fromBits)
        return Cookie(text(3), text(4), text(6), text(7), secure = number(14) != 0, httpOnly = number(10) != 0, sameSite = number(12), expires = expires.takeIf { number(16) == 0 })
    }

    fun write(cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val manager = manager.invoke(null) as ICoreWebView2CookieManager
        fun text(value: String) = (value + "\u0000").toCharArray()
        for (it in cookies) {
            val answer = LongArray(1)
            if (manager.CreateCookie(text(it.name), text(it.value), text(it.domain), text(it.path), answer) != COM.S_OK) continue
            val cookie = ICoreWebView2Cookie(answer[0])
            it.expires?.let(cookie::put_Expires)
            cookie.put_IsHttpOnly(it.httpOnly)
            cookie.put_IsSecure(it.secure)
            COM.VtblCall(13, cookie.address, it.sameSite)
            manager.AddOrUpdateCookie(cookie)
            cookie.Release()
        }
        manager.Release()
    }
}
