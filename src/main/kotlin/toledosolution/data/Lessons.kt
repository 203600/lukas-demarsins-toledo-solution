package toledosolution.data

import org.json.JSONException
import org.json.JSONObject
import toledosolution.t

/**
 * Lesson recordings in Toledo itself, which KU Leuven keeps at Kaltura. A link to one recording has its number.
 * For the list of all recordings, a page that nobody sees goes there with the student's login and `gallery.js` reads it.
 */
object Lessons {
    const val HOST = "kaltura-kaf.edu.kuleuven.cloud"

    /** The place of the list with all recordings of a course, instead of the id of a folder. */
    const val LIST = "recordings of the course"

    /** Toledo's place for the list, the same in every course. This passes the student's login on to Kaltura. */
    fun list(courseId: String) = "${Toledo.SITE}/webapps/blackboard/execute/blti/launchPlacement?blti_placement_id=_83_1&course_id=$courseId&from_ultra=true"

    private val entry = Regex("""kaltura[^"'\s]*?(?:/entryid/|entry_id[=/]|/media/(?:[^"'\s?#]*/)?)([01]_[a-z0-9]{8})(?![a-z0-9])""", RegexOption.IGNORE_CASE)

    /** The player for the recording that a link or its settings lead to. */
    fun player(link: String): String? = entry.find(link.replace("\\/", "/"))?.let { Archive.PLAYER + it.groupValues[1] }

    /** What the page adds to a title for screen readers, such as "Lesson 1 1 of 10 01:48:57duration 1 hour 48 minutes Lesson 1". */
    private val extra = Regex("""\s+\d+ \p{L}+ \d+\s+(\d{1,2}:)?\d{1,2}:\d{2}.*$""")

    /** The recordings in what `gallery.js` found, or null when that isn't an answer. */
    fun recordings(answer: String): List<ContentItem>? = try {
        val items = JSONObject(answer).getJSONArray("items")
        List(items.length()) { items.getJSONObject(it) }.map {
            val url = Archive.PLAYER + it.getString("id")
            ContentItem(url, it.optString("title").replace(extra, "").ifBlank { name() }, "", ContentKind.LINK, url)
        }
    } catch (_: JSONException) {
        null
    }

    /** True while the page has more recordings to load. */
    fun hasMore(answer: String) = runCatching { JSONObject(answer).optBoolean("more") }.getOrDefault(false)

    fun name() = t("Lesson recording", "Lesopname", "Enregistrement du cours")

    val LIST_SCRIPT by lazy { "return " + Lessons::class.java.getResource("/gallery.js")!!.readText().lines().dropWhile { it.startsWith("//") }.joinToString("\n") }
}
