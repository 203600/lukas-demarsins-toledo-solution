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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import toledosolution.data.CalendarEntry
import toledosolution.t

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

@Composable
fun DeadlineRow(entry: CalendarEntry) {
    val colors = MaterialTheme.colorScheme
    val accent = LocalCourseColors.current[entry.location] ?: colors.secondary
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(tint(accent), colors.onSurface)) {
        Row(Modifier.padding(14.dp).heightIn(min = 44.dp).height(IntrinsicSize.Min)) {
            Text(if (entry.allDay) t("All day", "Hele dag", "Toute la journée") else entry.start.clock(), Modifier.width(64.dp), style = MaterialTheme.typography.titleMedium)
            Box(Modifier.width(5.dp).fillMaxHeight().clip(CircleShape).background(accent))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                entry.location?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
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
