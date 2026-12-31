package toledosolution.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDateTime

/** Everything the app keeps on the computer, apart from Toledo's own data. */
class Store(private val disk: Disk) {
    private val prefs = disk.prefs("app")

    var darkMode: Boolean
        get() = prefs.getBoolean("dark", false)
        set(value) = prefs.put("dark", value)

    var settings: Settings
        get() = Settings.read(prefs.getString("settings"))
        set(value) = prefs.put("settings", value.write())

    /** Reminders up to this time were shown. */
    var remindedUntil: LocalDateTime?
        get() = prefs.getString("remindedUntil")?.let(LocalDateTime::parse)
        set(value) = prefs.put("remindedUntil", value?.toString())

    /** Toledo's deadlines, kept for the reminders. */
    var deadlines: List<CalendarEntry>
        get() = runCatching {
            val array = JSONArray(prefs.getString("deadlines") ?: "[]")
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                CalendarEntry(
                    o.getString("title"), LocalDateTime.parse(o.getString("start")), LocalDateTime.parse(o.getString("end")),
                    if (o.isNull("location")) null else o.getString("location"), o.getBoolean("allDay"),
                )
            }
        }.getOrDefault(emptyList())
        set(value) {
            val list = value.map {
                JSONObject().put("title", it.title).put("start", it.start.toString()).put("end", it.end.toString())
                    .putOpt("location", it.location).put("allDay", it.allDay)
            }
            prefs.put("deadlines", JSONArray(list).toString())
        }

    /** The numbers of Toledo's updates that the student saw or was told about. Null before the first time. */
    var toledoKnown: Set<String>?
        get() = prefs.getStringSet("toledoKnown")
        set(value) = prefs.put("toledoKnown", value)

    /** The app already asked to log in to Toledo again. */
    var toledoLoginAsked: Boolean
        get() = prefs.getBoolean("toledoLoginAsked", false)
        set(value) = prefs.put("toledoLoginAsked", value)

    /** The app already said that it stays open in the background. */
    var backgroundTold: Boolean
        get() = prefs.getBoolean("backgroundTold", false)
        set(value) = prefs.put("backgroundTold", value)

    /** From KU Loket. */
    var exams: List<Exam>
        get() = Exam.read(prefs.getString("exams"))
        set(value) = prefs.put("exams", Exam.write(value))

    /** Has a new name since the app keeps the whole place of an exam, so that it asks KU Loket again after the update. */
    var examsChecked: Instant?
        get() = prefs.getLong("examsChecked2").takeIf { it > 0 }?.let(Instant::ofEpochMilli)
        set(value) = prefs.put("examsChecked2", value?.toEpochMilli() ?: 0)

    private val personalFile get() = File(disk.files, "personal.json")

    /** The exams that the student added. */
    var personal: List<PersonalItem>
        get() = if (personalFile.exists()) PersonalItem.read(personalFile.readText()) else emptyList()
        set(value) = write(personalFile, PersonalItem.write(value))

    /** Written next to the old file first, so that a crash never loses it. */
    private fun write(file: File, text: String) {
        val next = File(file.path + ".new")
        next.writeText(text)
        next.replace(file)
    }
}
