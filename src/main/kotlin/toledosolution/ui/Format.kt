package toledosolution.ui

import toledosolution.Lang
import toledosolution.t
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private fun pattern(text: String) = DateTimeFormatter.ofPattern(text, Lang.locale)
private val clock = DateTimeFormatter.ofPattern("HH:mm")

fun LocalDate.long(): String = format(pattern("EEEE d MMMM"))
fun LocalDate.short(): String = format(pattern("EEE d MMM"))
fun LocalDateTime.clock(): String = format(clock)

fun LocalDate.relative(today: LocalDate): String = when (this) {
    today -> t("Today", "Vandaag", "Aujourd'hui")
    today.plusDays(1) -> t("Tomorrow", "Morgen", "Demain")
    else -> long().replaceFirstChar { it.uppercase() }
}

/** Such as "1.4 GB". */
fun fileSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(Lang.locale, bytes / 1e9)
    bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
    else -> "${(bytes + 999) / 1000} kB"
}
