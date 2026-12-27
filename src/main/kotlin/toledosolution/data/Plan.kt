package toledosolution.data

import java.time.LocalDateTime

enum class PlanKind { CLASS, DEADLINE, PERSONAL, EXAM }

/** Something that the student has to be at or finish, for the reminders. */
data class PlanItem(
    val kind: PlanKind,
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime?,
    val location: String?,
    val allDay: Boolean = false,
) {
    /** When it no longer matters. */
    val over: LocalDateTime get() = if (allDay) start.toLocalDate().plusDays(1).atStartOfDay() else end?.takeIf { it > start } ?: start
}

data class Reminder(val at: LocalDateTime, val item: PlanItem)

object Plan {
    fun items(calendar: List<CalendarEntry>, personal: List<PersonalItem>, exams: List<Exam>, now: LocalDateTime, days: Long = 14): List<PlanItem> {
        val until = now.plusDays(days)
        val own = (0..days).flatMap { day -> personal.mapNotNull { it.on(now.toLocalDate().plusDays(day)) } }
        return (
            calendar.map {
                PlanItem(if (it.source == CalendarSource.TIMETABLE) PlanKind.CLASS else PlanKind.DEADLINE, it.title, it.start, it.end, it.location, it.allDay)
            } + exams.map { PlanItem(PlanKind.EXAM, it.title, it.start, it.end, it.location, it.allDay) } +
                own.map { PlanItem(if (it.exam) PlanKind.EXAM else PlanKind.PERSONAL, it.title, it.start, it.end, it.location, it.allDay) }
            ).filter { it.over > now && it.start < until }.distinct().sortedBy { it.start }
    }

    /** Reminders after [after], soonest first. [minutes] holds the time before the start for each kind. */
    fun reminders(items: List<PlanItem>, minutes: Map<PlanKind, Int>, after: LocalDateTime): List<Reminder> =
        items.filter { !it.allDay }
            .mapNotNull { item -> minutes[item.kind]?.let { Reminder(item.start.minusMinutes(it.toLong()), item) } }
            .filter { it.at > after }.sortedBy { it.at }
}
