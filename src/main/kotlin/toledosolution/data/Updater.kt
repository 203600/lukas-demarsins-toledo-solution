package toledosolution.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.security.MessageDigest

/** Replaces the app with a newer version, after the student asked for it. */
object Updater {
    /** The installed program. Null when the app runs in another way, such as from its code. */
    val program: File? get() = System.getProperty("jpackage.app-path")?.let(::File)?.takeIf { it.isFile }

    /** Downloads [installer] to a new folder. Throws when it isn't exactly the file that GitHub has. */
    suspend fun download(installer: AppUpdate.Installer, onPercent: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        // Not in the app's own folder, because that is erased on a shared computer when the app closes.
        val folder = Files.createTempDirectory("ToledoSolution").toFile()
        try {
            val file = File(folder, "Toledo-solution.msi")
            val connection = URI(installer.url).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                val size = connection.contentLengthLong
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            total += count
                            if (size > 0) onPercent((total * 100 / size).toInt())
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            if (digest.digest().joinToString("") { "%02x".format(it) } != installer.sum) throw IOException("Not the right file")
            file
        } catch (e: Throwable) {
            folder.deleteRecursively()
            throw e
        }
    }

    /** Waits until the app is closed, installs, cleans up and opens the app again, also when the installer failed. */
    private const val SCRIPT = "\$end = (Get-Date).AddSeconds(60); " +
        "while ((Get-Process | Where-Object { \$_.Path -eq \$env:TOLEDO_APP }) -and (Get-Date) -lt \$end) { Start-Sleep -Milliseconds 300 }; " +
        "\$q = [string][char]34; " +
        "Start-Process msiexec.exe -Wait -ArgumentList ('/i ' + \$q + \$env:TOLEDO_MSI + \$q + ' /passive /norestart INSTALLDIR=' + \$q + (Split-Path \$env:TOLEDO_APP) + \$q); " +
        "Remove-Item -LiteralPath (Split-Path \$env:TOLEDO_MSI) -Recurse -Force; " +
        "Start-Process -FilePath \$env:TOLEDO_APP"

    /** Starts what installs [file]. The app has to close right after this. */
    fun start(file: File, program: File) {
        val shell = File(System.getenv("SystemRoot") ?: "C:\\Windows", "System32\\WindowsPowerShell\\v1.0\\powershell.exe")
        ProcessBuilder(shell.path, "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", SCRIPT).apply {
            // The app must start again as if the student opened it.
            environment().keys.removeIf { it.startsWith("_JPACKAGE") }
            environment()["TOLEDO_APP"] = program.path
            environment()["TOLEDO_MSI"] = file.path
            directory(File(System.getProperty("java.io.tmpdir")))
            redirectOutput(ProcessBuilder.Redirect.DISCARD)
            redirectError(ProcessBuilder.Redirect.DISCARD)
        }.start()
    }
}
