package toledosolution.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import toledosolution.AppState
import toledosolution.data.Exam
import toledosolution.data.ExamPeriod
import toledosolution.data.KuLoket
import toledosolution.t
import java.time.LocalDate
import java.time.temporal.ChronoUnit

val ExamColor = Color(0xFF9F1239)

fun Exam.countdown(today: LocalDate): String = when (val days = ChronoUnit.DAYS.between(today, day).toInt()) {
    0 -> t("today", "vandaag", "aujourd'hui")
    1 -> t("tomorrow", "morgen", "demain")
    else -> t("in $days days", "over $days dagen", "dans $days jours")
}

private fun Exam.whenText() = if (allDay) day.long() else "${day.long()}, ${start.clock()}" + end?.let { " – ${it.clock()}" }.orEmpty()

@Composable
fun ExamsScreen(state: AppState, actions: UiActions, onPersonal: (Long) -> Unit, onAdd: () -> Unit) = Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle(t("Exams", "Examens", "Examens")) }
        if (state.exams.isEmpty()) item {
            EmptyNote(t(
                "No exams yet. KU Loket only gives them once your exam schedule is published. Until then you can add them yourself.",
                "Nog geen examens. KU Loket geeft ze pas door als je examenrooster gepubliceerd is. Tot dan kun je ze zelf toevoegen.",
                "Pas encore d'examens. KU Loket ne les donne qu'une fois ton horaire publié. D'ici là, tu peux les ajouter toi-même.",
            ))
        }
        state.exams.groupBy { ExamPeriod.of(it.day) }.forEach { (period, exams) ->
            item { SectionTitle(period.first.label(period.second)) }
            items(exams) { ExamCard(it, state.today, onPersonal) }
        }
        item { Button({ actions.open(KuLoket.EXAMS) }, Modifier.fillMaxWidth()) { Text(t("Get them from KU Loket", "Ophalen uit KU Loket", "Récupérer depuis KU Loket")) } }
        item { OutlinedButton(onAdd, Modifier.fillMaxWidth()) { Text(t("Add an exam", "Examen toevoegen", "Ajouter un examen")) } }
    }
}

@Composable
private fun ExamCard(exam: Exam, today: LocalDate, onPersonal: (Long) -> Unit) {
    Card(
        { exam.personalId?.let(onPersonal) }, Modifier.fillMaxWidth(), enabled = exam.personalId != null,
        colors = tint(ExamColor).let { CardDefaults.cardColors(it, MaterialTheme.colorScheme.onSurface, it, MaterialTheme.colorScheme.onSurface) },
    ) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(exam.title, style = MaterialTheme.typography.titleMedium)
                Text(exam.whenText())
                listOfNotNull(exam.note, exam.location).joinToString(" · ").ifEmpty { null }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(exam.countdown(today), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}
