package toledosolution.web

import toledosolution.data.Archive
import toledosolution.data.Exam
import toledosolution.data.KuLoket
import toledosolution.data.Lessons
import toledosolution.data.Toledo
import toledosolution.data.VideoStream
import java.net.URI
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Sites that open in a window of the app, so that they share one login with it. Others open in the student's own browser. */
fun opensInApp(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host ?: return false
    return url.startsWith(Archive.PLAYER) || uri.scheme == "https" && listOf("kuleuven.be", "kuleuven.cloud").any { host == it || host.endsWith(".$it") }
}

/** True when [address] is the page that a login started with [loginUrl] ends on. */
fun loginFinished(loginUrl: String, address: String) = when (loginUrl) {
    Toledo.LOGIN -> address.startsWith("${Toledo.SITE}/ultra")
    Toledo.PORTAL_LOGIN -> address.startsWith("${Toledo.PORTAL}/portal")
    Archive.LOGIN -> address.startsWith(Archive.SITE)
    else -> false
}

private fun host(address: String) = runCatching { URI(address.substringBefore('?').substringBefore('#')).host }.getOrNull().orEmpty()

/** What the pages can tell the rest of the app. These run on the thread of the pages. */
class PageResults(
    val exams: (List<Exam>?) -> Unit,
    val portalLogin: (Boolean) -> Unit,
    val closed: (url: String) -> Unit,
)

/**
 * Opens [url]. The app uses the login cookies afterwards, but never reads what is typed on a page: its scripts
 * only run on the pages below, and never on the login page.
 */
fun WebEngine.show(url: String, results: PageResults) = open(
    PageRequest(url, poll = url in setOf(Toledo.LOGIN, Toledo.PORTAL_LOGIN, Archive.LOGIN), onClosed = { results.closed(url) }) { page ->
        if (loginFinished(url, page.address)) {
            if (signedIn(url, page)) page.close()
        } else if (url == KuLoket.EXAMS) {
            exams(page) { results.exams(it); page.close() }
        }
    },
)


/** Plays a lesson recording: the saved [file], also without internet, or else the player at [url]. */
fun WebEngine.playRecording(url: String, title: String, file: java.io.File?, onShare: () -> Unit) = open(
    PageRequest(if (file == null) url else "", title = title, file = file, button = PageButton(toledosolution.t("Share as MP4", "Delen als mp4", "Partager en MP4"), onShare)),
)

/** Reads the list of all lesson recordings at [link] out of sight, which fills itself while it loads. Null when that takes too long. */
suspend fun WebEngine.readRecordings(link: String): String? = suspendCancellableCoroutine { result ->
    var best: String? = null
    var count = 0
    var same = 0
    hidden<String>(link, { result.resume(it ?: best.takeIf { count > 0 }) }, poll = true) { page, done ->
        if (host(page.address) != Lessons.HOST) return@hidden
        val answer = page.evaluate(Lessons.LIST_SCRIPT) as? String ?: return@hidden
        val now = Lessons.recordings(answer)?.size ?: return@hidden
        if (now > count || best == null) {
            best = answer
            count = now
            same = 0
        } else same++
        if (same >= (if (count == 0) 4 else if (Lessons.hasMore(answer)) 3 else 1)) done(best!!)
    }
}

fun WebEngine.importExams(results: PageResults) = hidden(KuLoket.EXAMS, results.exams) { page, done -> exams(page, done) }

/** Logs in to Toledo's start page out of sight. */
fun WebEngine.importPortal(results: PageResults) = hidden<Boolean>(Toledo.PORTAL_LOGIN, { results.portalLogin(it == true) }) { page, done ->
    if (loginFinished(Toledo.PORTAL_LOGIN, page.address) && signedIn(Toledo.PORTAL_LOGIN, page)) done(true)
}

/** [onDone] gets null when it didn't work in time. */
private fun <T> WebEngine.hidden(url: String, onDone: (T?) -> Unit, poll: Boolean = url == Toledo.PORTAL_LOGIN, onPage: (WebPage, (T) -> Unit) -> Unit) {
    var answered = false
    fun answer(value: T?) {
        if (answered) return
        answered = true
        onDone(value)
    }
    open(PageRequest(url, visible = false, poll = poll, onClosed = { answer(null) }) { page ->
        onPage(page) {
            answer(it)
            page.close()
        }
    })
}

private fun signedIn(url: String, page: WebPage): Boolean {
    val script = when (url) {
        Toledo.LOGIN -> Toledo.SIGNED_IN_SCRIPT
        Toledo.PORTAL_LOGIN -> Toledo.PORTAL_SIGNED_IN_SCRIPT
        else -> Archive.SIGNED_IN_SCRIPT
    }
    return (page.evaluate("return $script") as? Number)?.toInt() == 200
}

/** KU Loket's answer once [page] has one, and not a login page. The browser part draws JSON in its own way, so this asks for it again. */
private fun answer(page: WebPage): String? =
    if (KuLoket.isFeed(page.address)) page.evaluate("var r=new XMLHttpRequest();r.open('GET',location.href,false);r.send();return r.responseText") as? String else null

/** Asks again without the rooms when KU Loket's answer has no exams in it. */
private fun exams(page: WebPage, onExams: (List<Exam>) -> Unit) {
    val text = answer(page) ?: return
    val exams = Exam.parse(text)
    if (exams != null) onExams(exams) else if ("expand" in page.address && text.trimStart().startsWith("{")) page.load(KuLoket.EXAMS_PLAIN)
}

/** Plays a video from Toledo without downloading it first. */
fun WebEngine.play(name: String, stream: VideoStream, onDownload: () -> Unit) {
    fun text(value: String) = value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
    // Toledo only gives a file to its own pages, so the player goes on one.
    val origin = URI(stream.url.replace(" ", "%20")).let { "${it.scheme}://${it.authority}" }
    val player = """<video controls autoplay style="position:fixed;inset:0;width:100%;height:100%;background:black" src="${text(stream.url)}"></video>"""
    var asked = false
    open(PageRequest("$origin/robots.txt", html = if (stream.cookie == null) "<body style='background:black'>$player</body>" else null, title = name, poll = true) { page ->
        val video = "document.querySelector('video')"
        val state = page.evaluate("return !$video?'none':$video.dataset.asked?'asked':$video.error?'failed':'fine'")
        if (state == "none") {
            page.evaluate("document.body.innerHTML=${org.json.JSONObject.quote(player)};document.body.style.background='black';return 1")
        } else if (state == "failed") {
            val message = toledosolution.t("This video doesn't play here.", "Deze video speelt hier niet af.", "Cette vidéo ne se lit pas ici.")
            val button = toledosolution.t("Download and open it", "Downloaden en openen", "Télécharger et ouvrir")
            page.evaluate(
                "var v=$video;v.dataset.asked='1';v.style.display='none';var d=document.createElement('div');d.style.cssText='position:fixed;inset:0;display:grid;place-content:center;gap:16px;justify-items:center;color:white;font:18px Segoe UI,sans-serif';" +
                    "var p=document.createElement('div');p.textContent=${org.json.JSONObject.quote(message)};var b=document.createElement('button');b.textContent=${org.json.JSONObject.quote(button)};b.style.cssText='font:inherit;padding:8px 16px';b.onclick=function(){v.dataset.download='1'};d.append(p,b);document.body.append(d);return 1",
            )
        } else if (state == "asked" && !asked && page.evaluate("return $video.dataset.download||''") == "1") {
            asked = true
            page.close()
            onDownload()
        }
    })
}
