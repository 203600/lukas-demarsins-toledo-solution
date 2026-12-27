package toledosolution

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import toledosolution.data.CalendarEntry
import toledosolution.data.Plan
import toledosolution.data.PlanItem
import toledosolution.data.PlanKind
import toledosolution.data.Store
import toledosolution.ui.clock
import toledosolution.ui.relative
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/** What the app does every minute, also while its window is closed. */
class Background(
    private val store: Store, private val model: AppModel, private val toledo: ToledoModel,
    private val notify: (title: String, text: String) -> Unit,
) {
    private val news = ToledoNews(store, toledo.api, notify)
    private var checked = Instant.now()

    suspend fun run() {
        while (true) {
            model.tick()
            try {
                remind(store, model.state.value, toledo.state.value.calendar.ifEmpty { store.deadlines }, LocalDateTime.now(), notify)
            } catch (e: Exception) {
                Errors.note(e)
            }
            if (Duration.between(checked, Instant.now()) >= Duration.ofHours(1)) {
                checked = Instant.now()
                toledo.saveAll()
                try {
                    news.check()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // No answer now. It tries again in an hour.
                }
            }
            delay(30_000)
        }
    }

    companion object {
        /** Shows the reminders that became due since the last time, unless the item already started. */
        fun remind(store: Store, state: AppState, deadlines: List<CalendarEntry>, now: LocalDateTime, notify: (String, String) -> Unit) {
            val items = Plan.items(state.calendar + deadlines, state.personal, state.loketExams, now)
            val since = store.remindedUntil?.takeIf { it < now } ?: now
            Plan.reminders(items, state.settings.reminders, since).filter { it.at <= now && it.item.start > now }.forEach { notify(it.item.title, it.item.describe(now)) }
            store.remindedUntil = now
        }

        private fun PlanItem.describe(now: LocalDateTime) =
            listOfNotNull("${kind.label}, ${start.toLocalDate().relative(now.toLocalDate())} ${start.clock()}", location).joinToString(" · ")
    }
}

val PlanKind.label
    get() = when (this) {
        PlanKind.CLASS -> t("Class", "Les", "Cours")
        PlanKind.DEADLINE -> t("Deadline", "Deadline", "Échéance")
        PlanKind.PERSONAL -> t("Personal", "Persoonlijk", "Personnel")
        PlanKind.EXAM -> t("Exam", "Examen", "Examen")
    }
