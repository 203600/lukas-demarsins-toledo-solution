package toledosolution

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import toledosolution.data.AppUpdate
import toledosolution.data.CalendarEntry
import toledosolution.data.CalendarFeed
import toledosolution.data.CalendarParser
import toledosolution.data.CalendarSource
import toledosolution.data.Exam
import toledosolution.data.PersonalItem
import toledosolution.data.PrintCredit
import toledosolution.data.Settings
import toledosolution.data.Store
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

enum class TimetableImportState { IDLE, LOADING, NO_LINK, FAILED }

data class AppState(
    val now: LocalDateTime = LocalDateTime.now(),
    /** Classes, and Toledo's deadlines once the student logged in. */
    val calendar: List<CalendarEntry> = emptyList(),
    val personal: List<PersonalItem> = emptyList(),
    val hasTimetable: Boolean = false,
    /** The app is reading the calendar link. */
    val connecting: Boolean = false,
    val message: String? = null,
    val darkMode: Boolean = false,
    val settings: Settings = Settings(),
    val timetableImport: TimetableImportState = TimetableImportState.IDLE,
    val printCredit: PrintCredit? = null,
    /** From KU Loket, also the ones that are over. */
    val loketExams: List<Exam> = emptyList(),
    val examImport: Boolean = false,
    /** A newer version of the app, or null when this is the newest. */
    val update: AppUpdate? = null,
) {
    /** Also the ones that are over. */
    val allExams get() = loketExams + personal.filter { it.exam }.map(Exam::of)

    /** The exams to come, soonest first. */
    val exams get() = allExams.filter { it.over > now }.sortedBy { it.start }

    val today: LocalDate get() = now.toLocalDate()
}

/** The timetable, the exams, the student's own items and the settings. */
class AppModel(private val store: Store, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(
        AppState(
            personal = store.personal,
            hasTimetable = store.timetableLink != null,
            darkMode = store.darkMode,
            settings = store.settings,
            printCredit = store.printCredit,
            loketExams = store.exams,
        ),
    )
    val state = mutable.asStateFlow()

    private var refreshed: Instant? = null

    init {
        Lang.use(store.settings.language)
        scope.launch { loadCalendar() }
    }

    /** Call every now and then: it moves the clock and reads the timetable again after a few hours. */
    fun tick() {
        mutable.update { it.copy(now = LocalDateTime.now()) }
        if (refreshed?.let { Duration.between(it, Instant.now()) < Duration.ofHours(6) } == true) return
        refreshed = Instant.now()
        scope.launch {
            // Older versions keep working, so nothing happens when this fails.
            attempt { AppUpdate.check(App.version) }.onSuccess { update -> mutable.update { it.copy(update = update) } }
        }
        scope.launch {
            val link = store.timetableLink ?: return@launch
            // Without an answer the last timetable stays.
            attempt {
                val ics = CalendarFeed.load(link)
                withContext(Dispatchers.IO) { store.timetable = ics }
            }
            loadCalendar()
        }
    }

    /** Looks up the timetable in KU Loket, unless there is one or the student removed it. */
    fun importTimetable() {
        if (state.value.hasTimetable || !store.autoTimetable) return
        mutable.update { it.copy(timetableImport = TimetableImportState.LOADING) }
    }

    /** [link] is empty when KU Loket has none, and null when KU Loket could not be read. */
    fun timetableFound(link: String?) {
        val result = when {
            link == null -> TimetableImportState.FAILED
            link.isEmpty() -> TimetableImportState.NO_LINK
            else -> TimetableImportState.IDLE
        }
        mutable.update { it.copy(timetableImport = result) }
        if (!link.isNullOrEmpty()) connect(link)
    }

    /** Looks for the exams in KU Loket, at most twice a day. */
    fun importExams() {
        val checked = store.examsChecked
        if (checked != null && Duration.between(checked, Instant.now()) < Duration.ofHours(12)) return
        mutable.update { it.copy(examImport = true) }
    }

    /** [exams] is null when KU Loket could not be read. Then the ones from last time stay. */
    fun examsFound(exams: List<Exam>?) {
        if (exams != null) {
            store.exams = exams
            store.examsChecked = Instant.now()
        }
        mutable.update { it.copy(examImport = false, loketExams = exams ?: it.loketExams) }
    }

    fun printCreditFound(amount: String) {
        val credit = PrintCredit(amount, LocalDateTime.now())
        store.printCredit = credit
        mutable.update { it.copy(printCredit = credit) }
    }

    fun changeSettings(settings: Settings) {
        store.settings = settings
        Lang.use(settings.language)
        mutable.update { it.copy(settings = settings) }
    }

    fun toggleDarkMode() {
        store.darkMode = !state.value.darkMode
        mutable.update { it.copy(darkMode = store.darkMode) }
    }

    fun savePersonal(item: PersonalItem) = setPersonal(state.value.personal.filter { it.id != item.id } + item)

    fun deletePersonal(id: Long) = setPersonal(state.value.personal.filter { it.id != id })

    private fun setPersonal(items: List<PersonalItem>) {
        store.personal = items
        mutable.update { it.copy(personal = items) }
    }

    fun connect(input: String) {
        val link = CalendarFeed.normaliseLink(input)
        if (link == null) {
            show(t("That doesn't look like a calendar link. It should start with https://", "Dat lijkt geen agendalink. Een link begint met https://", "Ça ne ressemble pas à un lien d'agenda. Il doit commencer par https://"))
            return
        }
        mutable.update { it.copy(connecting = true) }
        scope.launch {
            attempt {
                val ics = CalendarFeed.load(link)
                parse(ics)
                withContext(Dispatchers.IO) { store.timetable = ics }
                store.timetableLink = link
                store.autoTimetable = true
                mutable.update { it.copy(hasTimetable = true) }
                loadCalendar()
            }.onSuccess { show(t("Your timetable is in your agenda", "Je lessenrooster staat in je agenda", "Ton horaire est dans ton agenda")) }
                .onFailure { show(t("Couldn't read a calendar from that link. Check that you copied all of it.", "Kon geen agenda lezen via die link. Kijk na of je de hele link hebt gekopieerd.", "Impossible de lire un agenda avec ce lien. Vérifie que tu l'as copié en entier.")) }
            mutable.update { it.copy(connecting = false) }
        }
    }

    fun disconnect() {
        store.autoTimetable = false
        store.timetableLink = null
        mutable.update { it.copy(hasTimetable = false, calendar = emptyList()) }
    }

    fun messageShown() = mutable.update { it.copy(message = null) }

    fun show(message: String) = mutable.update { it.copy(message = message) }

    private suspend fun loadCalendar() {
        val entries = withContext(Dispatchers.IO) { store.timetable?.let { ics -> attempt { parse(ics) }.getOrNull() }.orEmpty() }
        mutable.update { it.copy(calendar = entries) }
    }

    private suspend fun parse(ics: String) = withContext(Dispatchers.Default) {
        val today = LocalDate.now()
        CalendarParser.parse(ics, CalendarSource.TIMETABLE, today.minusMonths(4), today.plusMonths(8))
    }

    /** runCatching that lets coroutine cancellation through. */
    private inline fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
