package toledosolution

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import toledosolution.data.CalendarEntry
import toledosolution.data.CalendarSource
import toledosolution.data.Disk
import toledosolution.data.PersonalItem
import toledosolution.data.Plan
import toledosolution.data.PlanKind
import toledosolution.data.Settings
import toledosolution.data.Store
import java.time.LocalDateTime
import java.util.Locale

class PlanTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = LocalDateTime.of(2027, 2, 9, 8, 0)
    private val lesson = CalendarEntry("Example class", now.plusHours(1), now.plusHours(3), "GT 03", CalendarSource.TIMETABLE)
    private val past = lesson.copy(title = "Past class", start = now.minusHours(3), end = now.minusHours(1))
    private val report = CalendarEntry("Example report", now.plusDays(1), now.plusDays(1), null, CalendarSource.TOLEDO)
    private val training = PersonalItem(1, "Training", now.minusDays(7).plusHours(10), now.minusDays(7).plusHours(11), weekly = true)
    private val items = Plan.items(listOf(past, lesson, report), listOf(training), emptyList(), now)

    @Test fun `follows the language of Windows`() {
        val before = Locale.getDefault()
        try {
            for ((locale, code) in listOf("nl-BE" to "nl", "fr-FR" to "fr", "en-US" to "en", "de-DE" to "en")) {
                Locale.setDefault(Locale.forLanguageTag(locale))
                Lang.use(null)
                assertEquals(code, Lang.code)
            }
            Lang.use("fr")
            assertEquals("fr", Lang.code)
        } finally {
            Locale.setDefault(before)
            Lang.use("en")
        }
    }

    @Test fun `lists what is still to come`() =
        assertEquals(listOf("Example class", "Training", "Example report", "Training"), items.map { it.title })

    @Test fun `gives reminders only for chosen kinds`() {
        val chosen = mapOf(PlanKind.CLASS to 15, PlanKind.DEADLINE to 60)
        assertEquals(listOf(now.plusMinutes(45), now.plusHours(23)), Plan.reminders(items, chosen, now).map { it.at })
        assertEquals(1, Plan.reminders(items, chosen, now.plusMinutes(45)).size)
    }

    @Test fun `shows a reminder once, and not after the start`() {
        val store = Store(Disk(folder.root))
        val state = AppState(calendar = listOf(lesson), settings = Settings(reminders = mapOf(PlanKind.CLASS to 15)))
        val shown = mutableListOf<String>()
        fun at(time: LocalDateTime) = Background.remind(store, state, emptyList(), time) { title, text -> shown += "$title: $text" }
        at(now)
        at(now.plusMinutes(44))
        assertEquals(emptyList<String>(), shown)
        at(now.plusMinutes(46))
        at(now.plusMinutes(47))
        assertEquals(listOf("Example class: Class, Today 09:00 · GT 03"), shown)
        // The computer was asleep.
        store.remindedUntil = now
        at(now.plusHours(2))
        assertEquals(1, shown.size)
    }

    @Test fun `keeps settings`() {
        val settings = Settings("nl", mapOf(PlanKind.CLASS to 30), toledoSaveVideos = true, ownComputer = false)
        assertEquals(settings, Settings.read(settings.write()))
        assertEquals(Settings(), Settings.read(null))
        assertEquals(null, Settings.read(Settings().write()).ownComputer)
    }
}
