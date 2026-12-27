package toledosolution.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import toledosolution.AppState
import toledosolution.data.CalendarSource
import toledosolution.data.Rooms
import toledosolution.t
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** A week of the agenda, with a column for each day. */
@Composable
fun WeekScreen(state: AppState, onPersonal: (Long) -> Unit, onRoom: (String) -> Unit, onAdd: (LocalDate) -> Unit, onConnect: () -> Unit) {
    // Weeks from now. In the weekend, the next week matters more.
    var ahead by rememberSaveable { mutableStateOf(if (state.today.dayOfWeek >= DayOfWeek.SATURDAY && state.dayItems(state.today).isEmpty()) 1 else 0) }
    val monday = state.today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(ahead.toLong())
    // The weekend only takes space when there is something in it.
    val days = (0..6L).map { monday.plusDays(it) }.let { all -> if (all.drop(5).any { state.dayItems(it).isNotEmpty() || it == state.today }) all else all.take(5) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { ScreenTitle("${monday.short()} – ${monday.plusDays(6).short()}") }
            if (ahead != 0) OutlinedButton({ ahead = 0 }) { Text(t("This week", "Deze week", "Cette semaine")) }
            IconButton({ ahead-- }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, t("Previous week", "Vorige week", "Semaine précédente")) }
            IconButton({ ahead++ }) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, t("Next week", "Volgende week", "Semaine suivante")) }
        }
        if (!state.hasTimetable) Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(t("Your classes aren't here yet.", "Je lessen staan hier nog niet.", "Tes cours ne sont pas encore ici."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onConnect) { Text(t("Add my timetable", "Lessenrooster toevoegen", "Ajouter mon horaire")) }
        }
        Row(Modifier.weight(1f).padding(bottom = 16.dp)) {
            days.forEachIndexed { i, day ->
                if (i > 0) VerticalDivider(Modifier.padding(horizontal = 6.dp))
                Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
                    val today = day == state.today
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .background(if (today) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background).padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(day.short(), Modifier.weight(1f), fontWeight = if (today) FontWeight.Bold else null, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        IconButton({ onAdd(day) }) { Icon(Icons.Rounded.Add, t("Add something on ${day.long()}", "Iets toevoegen op ${day.long()}", "Ajouter quelque chose le ${day.long()}")) }
                    }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        state.dayItems(day).forEach { WeekItem(it, day, onPersonal, onRoom) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekItem(item: DayItem, day: LocalDate, onPersonal: (Long) -> Unit, onRoom: (String) -> Unit) {
    val look = item.look(day)
    // A class in a room at Groep T opens where that room is.
    val room = (item as? DayItem.Entry)?.entry?.takeIf { it.source == CalendarSource.TIMETABLE }?.location?.let(Rooms::page)
    val onClick: (() -> Unit)? = when (item) {
        is DayItem.Personal -> ({ onPersonal(item.item.id) })
        is DayItem.ExamItem -> item.exam.personalId?.let { { onPersonal(it) } }
        is DayItem.Entry -> room?.let { { onRoom(it) } }
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(tint(look.accent), MaterialTheme.colorScheme.onSurface)) {
        Column(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier) {
            Box(Modifier.fillMaxWidth().padding(bottom = 6.dp).background(look.accent).padding(vertical = 2.dp))
            Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
                Text(
                    if (look.allDay) t("All day", "Hele dag", "Toute la journée") else item.start.clock() + look.end?.let { " – ${it.clock()}" }.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(look.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(look.kind, look.place).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
