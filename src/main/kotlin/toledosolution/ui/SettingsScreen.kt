package toledosolution.ui

import androidx.compose.material3.Button
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import toledosolution.App
import toledosolution.AppState
import toledosolution.data.AppUpdate
import toledosolution.data.Disk
import toledosolution.data.PlanKind
import toledosolution.data.Settings
import toledosolution.t

/** The kinds that can have reminders, with the times to choose from in minutes. */
private val reminderChoices = listOf(
    PlanKind.DEADLINE to listOf(60, 180, 1440, 2880),
    PlanKind.EXAM to listOf(60, 120, 1440, 2880),
)

private fun reminderName(kind: PlanKind) = when (kind) {
    PlanKind.DEADLINE -> t("Toledo deadlines", "Toledo-deadlines", "Échéances Toledo")
    PlanKind.EXAM -> t("Exams", "Examens", "Examens")
}

private fun before(minutes: Int) = when {
    minutes < 60 -> "$minutes min"
    minutes < 1440 -> t("${minutes / 60} h", "${minutes / 60} u", "${minutes / 60} h")
    minutes == 1440 -> t("1 day", "1 dag", "1 jour")
    else -> t("${minutes / 1440} days", "${minutes / 1440} dagen", "${minutes / 1440} jours")
}

/** The languages to choose from, by code. Null follows Windows. */
fun languages() = listOf(null to t("Computer", "Computer", "Ordinateur"), "en" to "English", "nl" to "Nederlands", "fr" to "Français")

@Composable
fun SettingsScreen(state: AppState, actions: UiActions) {
    val settings = state.settings
    val own = settings.ownComputer
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle(t("Settings", "Instellingen", "Réglages")) }
        item { SectionTitle(t("Language", "Taal", "Langue")) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                languages().forEach { (code, name) ->
                    FilterChip(settings.language == code, { actions.changeSettings(settings.copy(language = code)) }, { Text(name) })
                }
            }
        }
        item { SectionTitle(t("This computer", "Deze computer", "Cet ordinateur")) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(own == true, { actions.setOwnComputer(true) }, { Text(t("Only I use it", "Alleen ik gebruik hem", "Je suis seul à l'utiliser")) })
                FilterChip(own == false, { actions.setOwnComputer(false) }, { Text(t("Others use it too", "Anderen gebruiken hem ook", "D'autres l'utilisent aussi")) })
            }
        }
        item {
            Text(
                if (own == true) t("Your login, courses and grades stay on this computer. Anyone who can use your Windows account can see them.", "Je login, vakken en punten blijven op deze computer. Wie je Windows-account kan gebruiken, kan ze zien.", "Ta connexion, tes cours et tes notes restent sur cet ordinateur. Toute personne qui a accès à ton compte Windows peut les voir.")
                else t("Everything is erased when you close the app. Reminders and saving courses need a computer of your own.", "Alles wordt gewist als je de app sluit. Voor herinneringen en het bewaren van vakken is een eigen computer nodig.", "Tout est effacé quand tu fermes l'appli. Les rappels et l'enregistrement des cours demandent un ordinateur à toi."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (own == true) reminders(settings, actions)
        item { SectionTitle(t("Your data", "Je gegevens", "Tes données")) }
        item { DataCard(actions) }
        item {
            Text(t("You have version ${App.version}.", "Je hebt versie ${App.version}.", "Tu as la version ${App.version}."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(t("${App.name} isn't an official app of KU Leuven.", "${App.name} is geen officiële app van KU Leuven.", "${App.name} n'est pas une appli officielle de KU Leuven."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val update = state.update
            // The Store has its own updates.
            if (update == null && Disk.storeName == null) OutlinedButton(actions.checkUpdate) { Text(t("Look for a new version", "Zoeken naar een nieuwe versie", "Chercher une nouvelle version")) }
            if (update != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(actions.update, enabled = state.updatePercent == null) { Text(t("Update to version ${update.version}", "Updaten naar versie ${update.version}", "Mettre à jour vers la version ${update.version}")) }
                TextButton({ actions.openLink(AppUpdate.DOWNLOAD) }) { Text(t("Download it yourself", "Zelf downloaden", "La télécharger toi-même")) }
            }
        }
    }
}

/** What only makes sense on the student's own computer. */
private fun LazyListScope.reminders(settings: Settings, actions: UiActions) {
    item { SectionTitle(t("Reminders", "Herinneringen", "Rappels")) }
    item { Text(t(
            "A notification before something starts. For this, the app stays open next to the clock when you close its window. After a restart of Windows, open it again.",
            "Een melding voor iets begint. Daarvoor blijft de app open naast de klok als je het venster sluit. Open hem opnieuw nadat Windows is herstart.",
            "Une notification avant que quelque chose commence. Pour cela, l'appli reste ouverte à côté de l'horloge quand tu fermes sa fenêtre. Rouvre-la après un redémarrage de Windows.",
        )) }
    item {
        SettingsCard {
            reminderChoices.forEach { (kind, choices) ->
                val chosen = settings.reminders[kind]
                val name = reminderName(kind)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f))
                    Switch(
                        chosen != null,
                        { on ->
                            val reminders = if (on) settings.reminders + (kind to choices[1]) else settings.reminders - kind
                            actions.changeSettings(settings.copy(reminders = reminders))
                        },
                        Modifier.semantics { contentDescription = name },
                    )
                }
                if (chosen != null) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        choices.forEach {
                            FilterChip(chosen == it, { actions.changeSettings(settings.copy(reminders = settings.reminders + (kind to it))) }, { Text(before(it)) })
                        }
                    }
                }
            }
        }
    }
    item { SectionTitle(t("New on Toledo", "Nieuw op Toledo", "Nouveau sur Toledo")) }
    item {
        val name = t("Notifications for new updates", "Meldingen voor nieuwe updates", "Notifications des nouveautés")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f))
                Switch(settings.toledoNews, { on -> actions.changeSettings(settings.copy(toledoNews = on)) }, Modifier.semantics { contentDescription = name })
            }
            Text(
                t(
                    "For new files, grades, tests and messages. The app looks about once an hour, so a notification can come late. When KU Leuven logs you out, you get one asking you to log in again.",
                    "Voor nieuwe bestanden, punten, tests en berichten. De app kijkt ongeveer elk uur, dus een melding kan wat later komen. Als KU Leuven je uitlogt, vraagt een melding je om opnieuw in te loggen.",
                    "Pour les nouveaux fichiers, notes, tests et messages. L'appli regarde environ une fois par heure, donc une notification peut arriver en retard. Si KU Leuven te déconnecte, une notification te demande de te reconnecter.",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    item { SectionTitle(t("Toledo without internet", "Toledo zonder internet", "Toledo sans internet")) }
    item { SpaceCard(settings, actions) }
}

/** Saving all courses, and how much space that may take. */
@Composable
private fun SpaceCard(settings: Settings, actions: UiActions) {
    var used by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(settings.toledoSpace) { used = actions.usedSpace() }
    @Composable
    fun choice(name: String, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Settings) = Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f))
        Switch(on, { actions.changeSettings(change(it)) }, Modifier.semantics { contentDescription = name }, enabled = enabled)
    }
    SettingsCard {
        choice(t("Save all my courses", "Al mijn vakken bewaren", "Enregistrer tous mes cours"), settings.toledoSave) { settings.copy(toledoSave = it) }
        choice(t("Also the videos", "Ook de video's", "Aussi les vidéos"), settings.toledoSaveVideos, settings.toledoSave) { settings.copy(toledoSaveVideos = it) }
        Text(
            t(
                "While the app is open, it saves the files of your courses one by one, at most once a day. Videos can take a lot of space. One that is larger than a quarter of the space below isn't saved, and neither is one that only plays on Toledo's own page. While Toledo is down, you save a course yourself from the Toledo archive.",
                "Zolang de app open is, bewaart hij de bestanden van je vakken een voor een, hoogstens een keer per dag. Video's kunnen veel plaats innemen. Een video die groter is dan een kwart van de ruimte hieronder wordt niet bewaard, en een video die alleen op de pagina van Toledo zelf speelt ook niet. Als Toledo plat ligt, bewaar je zelf een vak uit het Toledo-archief.",
                "Tant que l'appli est ouverte, elle enregistre les fichiers de tes cours un par un, au plus une fois par jour. Les vidéos peuvent prendre beaucoup de place. Une vidéo plus grande qu'un quart de l'espace ci-dessous n'est pas enregistrée, ni une vidéo qui ne se lit que sur la page de Toledo. Quand Toledo est en panne, tu enregistres toi-même un cours depuis les archives de Toledo.",
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        )
        Text(t("Space for Toledo files", "Ruimte voor Toledo-bestanden", "Espace pour les fichiers Toledo"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (size in listOf(2, 5, 10, 25, 50, 0)) {
                FilterChip(settings.toledoSpace == size, { actions.changeSettings(settings.copy(toledoSpace = size)) }, { Text(if (size == 0) t("No limit", "Geen limiet", "Sans limite") else "$size GB") })
            }
        }
        used?.let {
            val amount = fileSize(it)
            Text(t("Now in use: $amount", "Nu in gebruik: $amount", "Utilisé : $amount"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DataCard(actions: UiActions) {
    var asking by remember { mutableStateOf(false) }
    SettingsCard {
        Text(t(
            "Logging out of Toledo doesn't remove your exams from this computer. This button does.",
            "Als je uitlogt bij Toledo, blijven je examens op deze computer staan. Met deze knop wis je alles.",
            "Quand tu te déconnectes de Toledo, tes examens restent sur cet ordinateur. Ce bouton efface tout.",
        ))
        OutlinedButton({ asking = true }) { Text(t("Erase all my data", "Wis al mijn gegevens", "Effacer toutes mes données"), color = MaterialTheme.colorScheme.error) }
        TextButton({ actions.openLink(AppUpdate.PRIVACY) }) { Text(t("How the app handles your data", "Hoe de app met je gegevens omgaat", "Comment l'appli traite tes données")) }
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(t("Erase everything?", "Alles wissen?", "Tout effacer ?")) },
        text = {
            Text(t(
                "This removes your logins, courses, exams and settings from this computer. Course files and recordings in your Videos folder stay. You can't undo it. The app then closes. Nothing changes in Toledo.",
                "Dit verwijdert je logins, vakken, examens en instellingen van deze computer. Bestanden en opnames in je map Video's blijven staan. Je kunt het niet ongedaan maken. De app sluit daarna. In Toledo verandert er niets.",
                "Cela supprime tes connexions, tes cours, tes examens et tes réglages de cet ordinateur. Les fichiers et enregistrements dans ton dossier Vidéos restent. C'est irréversible. L'appli se ferme ensuite. Rien ne change dans Toledo.",
            ))
        },
        confirmButton = {
            TextButton({ asking = false; actions.eraseEverything() }) { Text(t("Erase", "Wissen", "Effacer"), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ asking = false }) { Text(t("Cancel", "Annuleren", "Annuler")) } },
    )
}
