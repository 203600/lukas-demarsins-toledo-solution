package toledosolution

import toledosolution.ui.LocalRecordings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import toledosolution.data.Disk
import toledosolution.data.Kept
import toledosolution.data.Opener
import toledosolution.data.Store
import toledosolution.ui.AppTheme
import toledosolution.ui.BackSteps
import toledosolution.ui.Root
import toledosolution.web.CookieJar
import toledosolution.web.WebEngine
import toledosolution.web.WindowsVault
import java.awt.Dimension
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Where Microsoft offers the browser part for a Windows that doesn't have it. */
private const val WEBVIEW2 = "https://go.microsoft.com/fwlink/p/?LinkId=2124703"

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // KU Leuven can see which app this is.
    System.setProperty("http.agent", "ToledoSolution/${App.version}")
    val folder = Disk.appFolder
    folder.mkdirs()
    val show = File(folder, "show")
    if (lock(File(folder, Wipe.LOCK)) == null) {
        // It's open already, maybe only next to the clock.
        show.createNewFile()
        return
    }
    val wipe = Wipe(folder)
    wipe.run()
    Thread.setDefaultUncaughtExceptionHandler { _, e -> Errors.note(e) }
    val disk = Disk(folder)
    Kept.public = Kept(File(disk.cache, "public"))
    val store = Store(disk)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> Errors.note(e) })
    val opener = Opener(File(disk.cache, "opened"))
    val jar = CookieJar(File(disk.files, "logins"), WindowsVault) { store.settings.ownComputer == true }
    var missing by mutableStateOf(false)
    val web = WebEngine(
        disk.web, jar, icon = { App::class.java.getResourceAsStream("/icon.png") },
        external = { opener.address(it) }, onMissing = { Errors.note(it); missing = true },
    )
    val model = AppModel(store, scope)
    val toledo = ToledoModel(disk, web, scope)
    val desk = Desk(model, toledo, web, opener, scope, wipe)

    fun quit() {
        if (wipe.wanted) {
            web.clear()
            web.awaitClear()
            wipe.run()
        }
        exitProcess(0)
    }
    desk.quit = ::quit

    application {
        val state by model.state.collectAsState()
        val toledoState by toledo.state.collectAsState()
        var visible by remember { mutableStateOf(true) }
        val icon = remember { BitmapPainter(ImageIO.read(App::class.java.getResource("/icon.png")).toComposeImageBitmap()) }
        val tray = rememberTrayState()
        val back = remember { BackSteps() }

        LaunchedEffect(Unit) {
            Background(store, model, toledo) { title, text -> tray.sendNotification(Notification(title, text)) }.run()
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(700)
                if (show.exists()) {
                    show.delete()
                    visible = true
                }
            }
        }
        LaunchedEffect(toledoState.signedIn) { if (toledoState.signedIn) desk.signedIn() }
        LaunchedEffect(state.examImport) { if (state.examImport) desk.importExams() }
        LaunchedEffect(toledoState.portalLogin, toledoState.signedIn, toledoState.down) {
            if (toledoState.portalLogin && (toledoState.signedIn || toledoState.down)) desk.importPortal()
        }
        LaunchedEffect(state.settings.toledoSave, state.settings.toledoSaveVideos, state.settings.toledoSpace, state.settings.ownComputer) { toledo.saveSettingsChanged() }

        if (isTraySupported && (state.settings.background || !visible)) Tray(
            icon, tray, App.name, onAction = { visible = true },
            menu = {
                Item(t("Open", "Openen", "Ouvrir"), onClick = { visible = true })
                Item(t("Quit", "Afsluiten", "Quitter"), onClick = ::quit)
            },
        )
        val windowState = rememberWindowState(size = DpSize(1240.dp, 820.dp), position = WindowPosition(Alignment.Center))
        // An error in one screen must not close the app. The window starts again at its first screen instead.
        var starts by remember { mutableIntStateOf(0) }
        val failures = remember { ArrayDeque<Long>() }
        val handlers = remember {
            WindowExceptionHandlerFactory { window ->
                WindowExceptionHandler { e ->
                    Errors.note(e)
                    SwingUtilities.invokeLater {
                        val now = System.currentTimeMillis()
                        failures.removeAll { it < now - 60_000 }
                        failures += now
                        // The first screen fails too.
                        if (failures.size > 3) exitProcess(1)
                        window.isVisible = false
                        starts++
                        model.show(t("Something went wrong, so the app went back to the start", "Er ging iets mis, dus de app begint opnieuw bij het begin", "Une erreur s'est produite, l'appli est revenue au début"))
                    }
                }
            }
        }
        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides handlers) { key(starts) { Window(
            onCloseRequest = {
                if (state.settings.background && isTraySupported) {
                    visible = false
                    if (!store.backgroundTold) {
                        store.backgroundTold = true
                        tray.sendNotification(Notification(App.name, t("Stays open here for your reminders. Right-click to quit.", "Blijft hier open voor je herinneringen. Klik met rechts om af te sluiten.", "Reste ouvert ici pour tes rappels. Clic droit pour quitter.")))
                    }
                } else {
                    visible = false
                    thread { quit() }
                }
            },
            state = windowState,
            visible = visible, title = App.name, icon = icon,
            onKeyEvent = {
                if (it.type != KeyEventType.KeyDown) false
                else if (it.key == Key.F5) {
                    toledo.refresh()
                    true
                } else if (it.key == Key.Escape || it.key == Key.DirectionLeft && it.isAltPressed) back.back()
                else false
            },
        ) {
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(760, 560)
                window.contentPane.addMouseListener(object : MouseAdapter() {
                    override fun mousePressed(e: MouseEvent) {
                        if (e.button == 4) back.back()
                    }
                })
            }
            LaunchedEffect(visible) { if (visible) window.toFront() }
            AppTheme(state.darkMode) {
                val recordings by toledo.recordings.state.collectAsState()
                CompositionLocalProvider(LocalRecordings provides recordings) {
                    Root(state, toledoState, desk.source, desk.actions, back, onMessageShown = model::messageShown)
                }
                if (missing) AlertDialog(
                    { missing = false },
                    title = { Text(t("Windows is missing a part", "Er ontbreekt een deel van Windows", "Il manque un composant de Windows")) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(t("KU Leuven's pages need Microsoft Edge WebView2. Download it from Microsoft, install it and open the app again.", "De pagina's van KU Leuven hebben Microsoft Edge WebView2 nodig. Download het bij Microsoft, installeer het en open de app opnieuw.", "Les pages de KU Leuven ont besoin de Microsoft Edge WebView2. Télécharge-le chez Microsoft, installe-le et rouvre l'appli."))
                        }
                    },
                    confirmButton = { TextButton({ missing = false; opener.address(WEBVIEW2) }) { Text(t("Download", "Downloaden", "Télécharger")) } },
                    dismissButton = { TextButton({ missing = false }) { Text(t("Close", "Sluiten", "Fermer")) } },
                )
            }
        } } }
    }
}

/** Kept for as long as the app runs, because the lock ends with it. */
private var lock: FileLock? = null

/** Null when the app is open already. */
private fun lock(file: File): FileLock? = runCatching { RandomAccessFile(file, "rw").channel.tryLock() }.getOrNull().also { lock = it }
