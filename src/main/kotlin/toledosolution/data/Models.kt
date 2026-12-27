package toledosolution.data

import java.time.LocalDateTime

/** A deadline in Toledo. */
data class CalendarEntry(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val location: String?,
    val allDay: Boolean = false,
)
