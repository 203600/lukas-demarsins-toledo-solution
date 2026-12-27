package toledosolution.data

import java.time.LocalDate
import java.time.LocalDateTime

enum class CalendarSource { TIMETABLE, TOLEDO }

/** A class or a deadline. */
data class CalendarEntry(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val location: String?,
    val source: CalendarSource,
    val allDay: Boolean = false,
) {
    fun occursOn(day: LocalDate) =
        start.toLocalDate() == day || (start.toLocalDate() < day && end > day.atStartOfDay())
}
