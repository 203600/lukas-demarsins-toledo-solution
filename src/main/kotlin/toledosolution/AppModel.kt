package toledosolution

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import toledosolution.data.Disk
import toledosolution.data.AppUpdate
import toledosolution.data.Exam
import toledosolution.data.PersonalItem
import toledosolution.data.Settings
import toledosolution.data.Store
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime


data class AppState(
    val now: LocalDateTime = LocalDateTime.now(),
    val personal: List<PersonalItem> = emptyList(),
    val message: String? = null,
    val darkMode: Boolean = false,
    val settings: Settings = Settings(),
    /** From KU Loket, also the ones that are over. */
    val loketExams: List<Exam> = emptyList(),
    /** When KU Loket last gave the exams. Null when that was before the app kept their whole place, or never. */
    val examsChecked: Instant? = null,
    val examImport: Boolean = false,
    /** A newer version of the app, or null when this is the newest. */
    val update: AppUpdate? = null,
    /** How much of the new version is downloaded. Null when that isn't going on. */
    val updatePercent: Int? = null,
) {
    /** Also the ones that are over. */
    val allExams get() = loketExams + personal.filter { it.exam }.map(Exam::of)

    /** The exams to come, soonest first. */
    val exams get() = allExams.filter { it.over > now }.sortedBy { it.start }

    val today: LocalDate get() = now.toLocalDate()
}

/** The exams and the settings. */
class AppModel(private val store: Store, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(
        AppState(
            personal = store.personal,
            darkMode = store.darkMode,
            settings = store.settings,
            loketExams = store.exams,
            examsChecked = store.examsChecked,
        ),
    )
    val state = mutable.asStateFlow()

    private var refreshed: Instant? = null

    init {
        Lang.use(store.settings.language)
    }

    /** Call every now and then: it moves the clock and looks for a new version after a few hours. */
    fun tick() {
        mutable.update { it.copy(now = LocalDateTime.now()) }
        if (refreshed?.let { Duration.between(it, Instant.now()) < Duration.ofHours(6) } == true) return
        refreshed = Instant.now()
        // The Store has its own updates.
        if (Disk.storeName != null) return
        scope.launch {
            // Older versions keep working, so nothing happens when this fails.
            attempt { AppUpdate.check(App.version) }.onSuccess { update -> mutable.update { it.copy(update = update) } }
        }
    }

    /** The student asks for a new version. */
    fun checkUpdate() {
        scope.launch {
            attempt { AppUpdate.check(App.version) }.onSuccess { update ->
                mutable.update { it.copy(update = update) }
                if (update == null) show(t("You have the newest version", "Je hebt de nieuwste versie", "Tu as la dernière version"))
            }.onFailure { show(t("Couldn't look for a new version. Try again later.", "Kon niet zoeken naar een nieuwe versie. Probeer het later opnieuw.", "Impossible de chercher une nouvelle version. Réessaie plus tard.")) }
        }
    }

    fun updating(percent: Int?) {
        if (percent != state.value.updatePercent) mutable.update { it.copy(updatePercent = percent) }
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
        mutable.update { it.copy(examImport = false, loketExams = exams ?: it.loketExams, examsChecked = store.examsChecked) }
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

    fun messageShown() = mutable.update { it.copy(message = null) }

    fun show(message: String) = mutable.update { it.copy(message = message) }

    /** runCatching that lets coroutine cancellation through. */
    private inline fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
