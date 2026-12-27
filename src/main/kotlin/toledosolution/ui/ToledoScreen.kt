package toledosolution.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import toledosolution.AppState
import toledosolution.TimetableImportState
import toledosolution.ToledoState
import toledosolution.data.Announcement
import toledosolution.data.Archive
import toledosolution.data.Course
import toledosolution.data.KuLoket
import toledosolution.data.Toledo
import toledosolution.data.ToledoUpdate
import toledosolution.data.UpdateKind
import toledosolution.t
import java.time.Instant
import java.time.ZoneId

fun Instant.day(): String = atZone(ZoneId.systemDefault()).toLocalDate().short()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToledoScreen(state: AppState, toledo: ToledoState, actions: UiActions, onCourse: (String) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val deadlines = toledo.calendar.filter { it.end > state.now }.take(5)
    val courses = toledo.courses.filter { it.name.contains(query.trim(), true) || it.code.contains(query.trim(), true) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { ScreenTitle("Toledo") }
                    if (toledo.loading && toledo.known) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
                    else if (toledo.known) IconButton(actions.refreshToledo) { Icon(Icons.Rounded.Refresh, t("Refresh", "Vernieuwen", "Actualiser")) }
                }
            }
            // With the archive below, a small line is enough.
            val archived = toledo.archived.isNotEmpty() && (toledo.failed || toledo.loading)
            if (!toledo.signedIn && !archived && !(toledo.loading && toledo.known)) item { state.settings.ownComputer?.let { LoginCard(toledo, it, actions) } ?: ComputerCard(actions) }
            if (state.settings.ownComputer != null) item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ToledoTile("Mail", Icons.Rounded.Mail, Modifier.weight(1f), toledo.portal?.unreadMail ?: 0) { actions.open(Links.MAIL) }
                    ToledoTile("KU Loket", Icons.Rounded.ManageAccounts, Modifier.weight(1f)) { actions.open(Links.KU_LOKET) }
                }
            }
            if (toledo.archived.isNotEmpty()) {
                item { SectionTitle(t("Toledo archive", "Toledo-archief", "Archives de Toledo")) }
                if (archived) item { ToledoDown(toledo, actions) }
                item { EmptyNote(t("The files and lesson recordings of your courses. KU Leuven offers these while Toledo is down, and asks to only open what you need now. Files can be up to 4 weeks old.", "De bestanden en lesopnames van je vakken. KU Leuven biedt ze aan zolang Toledo plat ligt, en vraagt om enkel te openen wat je nu nodig hebt. Bestanden kunnen tot 4 weken oud zijn.", "Les fichiers et enregistrements de tes cours. KU Leuven les propose tant que Toledo est en panne, et demande de n'ouvrir que ce qu'il te faut maintenant. Les fichiers peuvent dater de 4 semaines.")) }
                items(toledo.archived, key = { it.id }) { CourseRow(it) { onCourse(it.id) } }
                item { TextButton({ actions.open(Archive.LOGIN) }) { Text(t("Log in to the archive again", "Log opnieuw in bij het archief", "Se reconnecter aux archives")) } }
            }
            if (toledo.known) {
                if (toledo.signedIn && toledo.failed) item { EmptyNote(if (toledo.down) t("Your courses can't be reached right now", "Je vakken zijn even niet bereikbaar", "Tes cours sont inaccessibles pour le moment") + ". " + t("The part of Toledo with your courses isn't answering. Its start page, with your updates, may still work.", "Het deel van Toledo met je vakken antwoordt niet. De startpagina met je updates werkt misschien nog wel.", "La partie de Toledo avec tes cours ne répond pas. Sa page d'accueil, avec tes nouveautés, fonctionne peut-être encore.") else t("Couldn't refresh Toledo. Press F5 to try again.", "Kon Toledo niet vernieuwen. Druk op F5 om opnieuw te proberen.", "Impossible d'actualiser Toledo. Appuie sur F5 pour réessayer.") + " " + keptText(toledo.keptAt)) }
                updates(toledo, all, { all = true }, onCourse)
                item { SectionTitle("Deadlines") }
                if (deadlines.isEmpty()) item { EmptyNote(t("Nothing due in the coming weeks.", "De komende weken hoef je niets in te dienen.", "Rien à remettre dans les prochaines semaines.")) }
                deadlines.groupBy { it.start.toLocalDate() }.forEach { (day, entries) ->
                    item { Text(day.relative(state.today), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(entries) { DayItemRow(DayItem.Entry(it), day) }
                }
                item { SectionTitle(t("Courses", "Vakken", "Cours")) }
                if (toledo.courses.size > 6) item {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text(t("Search courses", "Zoek vakken", "Chercher un cours")) }, shape = MaterialTheme.shapes.medium,
                    )
                }
                if (courses.isEmpty() && !toledo.loading) item { EmptyNote(t("No courses found.", "Geen vakken gevonden.", "Aucun cours trouvé.")) }
                items(courses, key = { it.id }) { CourseRow(it) { onCourse(it.id) } }
                if (toledo.news.isNotEmpty()) {
                    item { SectionTitle(t("Announcements", "Aankondigingen", "Annonces")) }
                    items(toledo.news) { AnnouncementCard(it, true, actions) }
                }
            }
            if (!toledo.known) {
                updates(toledo, all, { all = true }, onCourse)
                toledo.portal?.takeIf { toledo.archived.isEmpty() }?.let { portal ->
                    item { SectionTitle(t("Courses", "Vakken", "Cours")) }
                    items(portal.courses, key = { "portal ${it.id}" }) { CourseRow(it, onClick = null) }
                }
            }
            if (state.settings.ownComputer != null) item { SectionTitle(t("Class timetable", "Lessenrooster", "Horaire de cours")) }
            if (state.settings.ownComputer != null) item { TimetableCard(state, actions) }
            if (toledo.known || toledo.portal != null || toledo.archive != null) item { TextButton(actions.logOutToledo) { Text(t("Log out of Toledo", "Uitloggen bij Toledo", "Se déconnecter de Toledo")) } }
        }
    }
}

/** Says that this is from an earlier time. */
fun keptText(at: Instant?): String {
    val day = at?.day()
    return if (day == null) t("What you opened before is still here.", "Wat je eerder opende, staat hier nog.", "Ce que tu as déjà ouvert est encore ici.")
    else t("What you opened before is still here, as it was on $day.", "Wat je eerder opende, staat hier nog, zoals het was op $day.", "Ce que tu as déjà ouvert est encore ici, tel que le $day.")
}

/** Toledo itself doesn't answer, but the archive does. */
@Composable
private fun ToledoDown(toledo: ToledoState, actions: UiActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (toledo.loading) t("Checking whether Toledo is back…", "Kijken of Toledo terug is…", "Vérification de Toledo…") else t("Toledo itself isn't back yet.", "Toledo zelf werkt nog niet.", "Toledo ne fonctionne pas encore."),
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(actions.refreshToledo, enabled = !toledo.loading) { Text(t("Try again", "Opnieuw proberen", "Réessayer")) }
    }
}

@Composable
private fun LoginCard(toledo: ToledoState, own: Boolean, actions: UiActions) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(colors.primaryContainer, colors.onPrimaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(if (toledo.down) t("Your courses can't be reached right now", "Je vakken zijn even niet bereikbaar", "Tes cours sont inaccessibles pour le moment") else if (toledo.known && toledo.failed) t("Toledo can't be reached", "Toledo is niet bereikbaar", "Toledo est inaccessible") else if (toledo.expired) t("Log in to Toledo again", "Log opnieuw in bij Toledo", "Reconnecte-toi à Toledo") else t("Log in to Toledo", "Log in bij Toledo", "Connecte-toi à Toledo"), style = MaterialTheme.typography.titleMedium)
            Text(
                if (toledo.known) keptText(toledo.keptAt)
                else if (toledo.archived.isNotEmpty()) t("Below are your files, from KU Leuven's temporary archive.", "Hieronder staan je bestanden, uit het tijdelijke archief van KU Leuven.", "Voici tes fichiers, des archives temporaires de KU Leuven.")
                else if (toledo.down && toledo.portal != null) t("Below are your courses and what's new, from Toledo's start page. You can open courses and files again when Toledo is back.", "Hieronder staan je vakken en wat er nieuw is, van de startpagina van Toledo. Vakken en bestanden kun je weer openen als Toledo terug is.", "Voici tes cours et les nouveautés, depuis la page d'accueil de Toledo. Tu pourras rouvrir les cours et fichiers quand Toledo sera de retour.")
                else if (toledo.down) t("The part of Toledo with your courses isn't answering. Its start page, with your updates, may still work.", "Het deel van Toledo met je vakken antwoordt niet. De startpagina met je updates werkt misschien nog wel.", "La partie de Toledo avec tes cours ne répond pas. Sa page d'accueil, avec tes nouveautés, fonctionne peut-être encore.")
                else if (toledo.failed) t("Couldn't reach Toledo. Check your connection and try again.", "Kon Toledo niet bereiken. Controleer je verbinding en probeer opnieuw.", "Impossible de joindre Toledo. Vérifie ta connexion et réessaie.")
                else t("See your courses, files, announcements, grades and deadlines here. You log in on KU Leuven's own page.", "Zie hier je vakken, bestanden, aankondigingen, punten en deadlines. Je logt in op de pagina van KU Leuven zelf.", "Vois ici tes cours, fichiers, annonces, notes et échéances. Tu te connectes sur la page de KU Leuven même."),
            )
            if (!own) Text(t("Everything on this computer is erased when you close the app.", "Alles op deze computer wordt gewist als je de app sluit.", "Tout est effacé de cet ordinateur quand tu fermes l'appli."), style = MaterialTheme.typography.bodySmall)
            // The login on this computer may still be fine when only the connection failed.
            Button({ if (toledo.failed) actions.refreshToledo() else actions.open(Toledo.LOGIN) }, Modifier.fillMaxWidth(), enabled = !toledo.loading) {
                if (toledo.loading) CircularProgressIndicator(Modifier.padding(4.dp))
                else Text(if (toledo.failed) t("Try again", "Opnieuw proberen", "Réessayer") else t("Log in with KU Leuven", "Inloggen met KU Leuven", "Se connecter avec KU Leuven"))
            }
            if (toledo.down && toledo.archive == null) Button({ actions.open(Archive.LOGIN) }, Modifier.fillMaxWidth()) { Text(t("Open my files in the Toledo archive", "Open mijn bestanden in het Toledo-archief", "Ouvrir mes fichiers dans les archives")) }
            if (toledo.down && toledo.portal == null) OutlinedButton({ actions.open(Toledo.PORTAL_LOGIN) }, Modifier.fillMaxWidth()) { Text(t("Show my courses and updates", "Toon mijn vakken en updates", "Afficher mes cours et nouveautés")) }
            if (toledo.down) OutlinedButton({ actions.open(Toledo.PORTAL) }, Modifier.fillMaxWidth()) { Text(t("Open Toledo's start page", "Startpagina van Toledo openen", "Ouvrir la page d'accueil de Toledo")) }
            if (toledo.failed && toledo.portal == null) TextButton({ actions.open(Toledo.LOGIN) }, Modifier.fillMaxWidth()) { Text(t("Log in with KU Leuven", "Inloggen met KU Leuven", "Se connecter avec KU Leuven")) }
        }
    }
}

/** Comes before the first login, because courses, grades and a login must not stay behind on a computer of others. */
@Composable
private fun ComputerCard(actions: UiActions) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(colors.primaryContainer, colors.onPrimaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(t("Whose computer is this?", "Van wie is deze computer?", "À qui est cet ordinateur ?"), style = MaterialTheme.typography.titleMedium)
            Text(t(
                "On your own computer you stay logged in, and your courses also open without internet. On a shared computer, everything is erased when you close the app.",
                "Op je eigen computer blijf je ingelogd en openen je vakken ook zonder internet. Op een gedeelde computer wordt alles gewist als je de app sluit.",
                "Sur ton propre ordinateur, tu restes connecté et tes cours s'ouvrent aussi sans internet. Sur un ordinateur partagé, tout est effacé quand tu fermes l'appli.",
            ))
            Button({ actions.setOwnComputer(true) }, Modifier.fillMaxWidth()) { Text(t("Only I use it", "Alleen ik gebruik hem", "Je suis seul à l'utiliser")) }
            OutlinedButton({ actions.setOwnComputer(false) }, Modifier.fillMaxWidth()) { Text(t("Others use it too", "Anderen gebruiken hem ook", "D'autres l'utilisent aussi")) }
        }
    }
}

@Composable
private fun ToledoTile(label: String, icon: ImageVector, modifier: Modifier, unread: Int = 0, onClick: () -> Unit) {
    Card(onClick, modifier, colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 4.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
            BadgedBox({
                if (unread > 0) {
                    val description = t("$unread unread", "$unread ongelezen", "$unread non lus")
                    Badge(Modifier.semantics { contentDescription = description }) { Text(if (unread > 99) "99+" else "$unread") }
                }
            }) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun CourseRow(course: Course, onClick: (() -> Unit)?) {
    val color = LocalCourseColors.current[course.name] ?: MaterialTheme.colorScheme.primary
    val text = MaterialTheme.colorScheme.onSurface
    Card(onClick ?: {}, enabled = onClick != null, colors = CardDefaults.cardColors(tint(color), text, tint(color), text)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.medium).background(color), Alignment.Center) {
                Icon(
                    if (course.community) Icons.Rounded.Groups else Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = if (course.community) "Community" else null, tint = Color.White,
                )
            }
            Text(course.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** What is new on Toledo. Just the first few, unless the student asked for [all]. */
private fun LazyListScope.updates(toledo: ToledoState, all: Boolean, onAll: () -> Unit, onCourse: (String) -> Unit) {
    if (toledo.portal == null) return
    val updates = toledo.updates
    item { SectionTitle(t("What's new on Toledo", "Nieuw op Toledo", "Nouveautés sur Toledo")) }
    if (updates.isEmpty()) item { EmptyNote(t("No updates right now.", "Geen updates op dit moment.", "Aucune nouveauté pour le moment.")) }
    items(if (all) updates else updates.take(FIRST_UPDATES), key = { "update ${it.id}" }) { update ->
        UpdateRow(update, toledo.course(update)?.let { { onCourse(it.id) } })
    }
    if (!all && updates.size > FIRST_UPDATES) item { TextButton(onAll) { Text(t("Show all ${updates.size}", "Alle ${updates.size} tonen", "Tout afficher (${updates.size})")) } }
}

private const val FIRST_UPDATES = 5

private val UpdateKind.label
    get() = when (this) {
        UpdateKind.ANNOUNCEMENT -> t("Announcement", "Aankondiging", "Annonce")
        UpdateKind.CONTENT -> t("New in the course", "Nieuw in het vak", "Nouveau dans le cours")
        UpdateKind.DEADLINE -> t("Deadline", "Deadline", "Échéance")
        UpdateKind.GRADE -> t("Grade", "Punten", "Note")
        UpdateKind.TEST -> t("Test", "Test", "Test")
        UpdateKind.MESSAGE -> t("Message", "Bericht", "Message")
        UpdateKind.OTHER -> null
    }

/** Something new according to the start page, which only gives a title. */
@Composable
private fun UpdateRow(update: ToledoUpdate, onClick: (() -> Unit)?) {
    val card = MaterialTheme.colorScheme.surfaceContainerLow
    val text = MaterialTheme.colorScheme.onSurface
    Card(onClick ?: {}, enabled = onClick != null, colors = CardDefaults.cardColors(card, text, card, text)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Text(update.title, style = MaterialTheme.typography.titleMedium)
            LocalCourseColors.current[update.course]?.let { Box(Modifier.size(width = 32.dp, height = 4.dp).clip(CircleShape).background(it)) }
            Text(
                listOfNotNull(update.kind.label, update.course.ifBlank { null }, update.posted?.day()).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
fun AnnouncementCard(announcement: Announcement, showCourse: Boolean, actions: UiActions) {
    var open by rememberSaveable(announcement.id) { mutableStateOf(false) }
    Card({ open = !open }, colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Text(announcement.title, style = MaterialTheme.typography.titleMedium)
            val color = LocalCourseColors.current[announcement.course].takeIf { showCourse }
            if (color != null) Box(Modifier.size(width = 32.dp, height = 4.dp).clip(CircleShape).background(color))
            Text(
                listOfNotNull(announcement.course.takeIf { showCourse }, announcement.posted?.day()).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
            if (open) Box(Modifier.padding(top = 8.dp)) { TeacherContent(announcement.html, actions.openLink) }
        }
    }
}

@Composable
private fun TimetableCard(state: AppState, actions: UiActions) {
    val linked = state.hasTimetable
    val loading = !linked && (state.timetableImport == TimetableImportState.LOADING || state.connecting)
    var open by rememberSaveable(linked) { mutableStateOf(false) }
    // Not saved across process death, because the link gives access to the student's calendar.
    var link by remember(linked) { mutableStateOf("") }
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (linked) t("In your agenda", "In je agenda", "Dans ton agenda") else if (loading) t("Loading from KU Loket…", "Laden uit KU Loket…", "Chargement depuis KU Loket…") else t("Not in your agenda yet", "Nog niet in je agenda", "Pas encore dans ton agenda"),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                )
                if (linked) TextButton({ actions.disconnect() }) { Text(t("Remove", "Verwijderen", "Retirer")) }
                if (loading) CircularProgressIndicator(Modifier.size(24.dp))
            }
            if (!linked && !loading) {
                if (state.timetableImport == TimetableImportState.NO_LINK) {
                    Text(t("KU Loket has no calendar for you yet. Turn on Agenda Sync there, then close the page.", "KU Loket heeft nog geen agenda voor jou. Zet daar Agenda Sync aan en sluit dan de pagina.", "KU Loket n'a pas encore d'agenda pour toi. Active Agenda Sync là-bas, puis ferme la page."))
                    Button({ actions.open(KuLoket.AGENDA_SYNC) }, Modifier.fillMaxWidth()) { Text(t("Turn on in KU Loket", "Aanzetten in KU Loket", "Activer dans KU Loket")) }
                } else {
                    if (state.timetableImport == TimetableImportState.FAILED) Text(t("KU Loket needs you to log in once more.", "Je moet nog eens inloggen bij KU Loket.", "Tu dois te connecter encore une fois à KU Loket."))
                    Button({ actions.open(KuLoket.FEED) }, Modifier.fillMaxWidth()) { Text(t("Load my timetable", "Mijn lessenrooster laden", "Charger mon horaire")) }
                }
                TextButton({ open = !open }) { Text(if (open) t("Close", "Sluiten", "Fermer") else t("Use a calendar link instead", "Gebruik een agendalink", "Utiliser un lien d'agenda")) }
            }
            if (open && !linked) {
                OutlinedTextField(
                    link, { link = it }, Modifier.fillMaxWidth(),
                    label = { Text(t("Calendar link", "Agendalink", "Lien d'agenda")) }, placeholder = { Text("https://…/calendar.ics") }, singleLine = true,
                )
                Text(
                    t("The link stays on this computer. Anyone who has it can read your timetable, so don't share it.", "De link blijft op deze computer. Wie de link heeft, kan je rooster lezen, dus deel hem niet.", "Le lien reste sur cet ordinateur. Toute personne qui l'a peut lire ton horaire, donc ne le partage pas."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                )
                Button({ actions.connect(link) }, enabled = link.isNotBlank() && !loading) { Text(t("Save link", "Link bewaren", "Enregistrer le lien")) }
            }
        }
    }
}
