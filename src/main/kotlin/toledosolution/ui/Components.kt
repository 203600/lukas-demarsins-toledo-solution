package toledosolution.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import toledosolution.AppState
import toledosolution.data.Exam
import toledosolution.data.CalendarEntry
import toledosolution.data.CalendarSource
import toledosolution.data.PersonalItem
import toledosolution.t
import java.time.LocalDate
import java.time.LocalDateTime

/** The space around the content of a screen. */
val screenPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)

@Composable
fun ScreenTitle(title: String) =
    Text(title, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)

@Composable
fun SettingsCard(content: @Composable () -> Unit) =
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(6.dp)) { content() }
    }

@Composable
fun SectionTitle(text: String) = Text(
    text,
    Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
)

/** One line of a day. */
sealed interface DayItem {
    val start: LocalDateTime

    data class Personal(val item: PersonalItem) : DayItem {
        override val start get() = item.start
    }

    data class ExamItem(val exam: Exam) : DayItem {
        override val start get() = exam.start
    }

    data class Entry(val entry: CalendarEntry) : DayItem {
        override val start get() = entry.start
    }
}

fun AppState.dayItems(day: LocalDate): List<DayItem> =
    (calendar.filter { it.occursOn(day) }.map { DayItem.Entry(it) } +
        allExams.filter { it.day == day }.map { DayItem.ExamItem(it) } +
        personal.filter { !it.exam }.mapNotNull { it.on(day) }.map { DayItem.Personal(it) }).sortedBy { it.start }

private val PersonalColor = Color(0xFF9333EA)

/** How an item shows on one day. */
class DayLook(val kind: String, val title: String, val place: String?, val end: LocalDateTime?, val allDay: Boolean, val accent: Color)

@Composable
fun DayItem.look(day: LocalDate): DayLook = when (this) {
    is DayItem.Personal -> DayLook(
        if (item.weekly) t("Personal, every week", "Persoonlijk, elke week", "Personnel, chaque semaine") else t("Personal", "Persoonlijk", "Personnel"),
        item.title, item.location, item.end.takeIf { it > item.start }, item.allDay || start.toLocalDate() != day, PersonalColor,
    )
    is DayItem.ExamItem -> DayLook(listOfNotNull(t("Exam", "Examen", "Examen"), exam.note).joinToString(", "), exam.title, exam.location, exam.end, exam.allDay, ExamColor)
    is DayItem.Entry -> {
        val course = LocalCourseColors.current
        val timetable = entry.source == CalendarSource.TIMETABLE
        DayLook(
            if (timetable) t("Class", "Les", "Cours") else "Toledo", entry.title, entry.location, entry.end.takeIf { it > entry.start },
            entry.allDay || start.toLocalDate() != day,
            course[entry.title] ?: course[entry.location] ?: if (timetable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
fun DayItemRow(item: DayItem, day: LocalDate) {
    val look = item.look(day)
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(tint(look.accent), colors.onSurface)) {
        Row(Modifier.padding(14.dp).heightIn(min = 44.dp).height(IntrinsicSize.Min)) {
            Column(Modifier.width(64.dp)) {
                if (look.allDay) {
                    Text(t("All day", "Hele dag", "Toute la journée"), style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(item.start.clock(), style = MaterialTheme.typography.titleMedium)
                    look.end?.let { Text(it.clock(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Box(Modifier.width(5.dp).fillMaxHeight().clip(CircleShape).background(look.accent))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(look.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(look.kind, look.place).joinToString(" · "), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.fillMaxWidth().padding(vertical = 20.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
