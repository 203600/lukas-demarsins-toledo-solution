package toledosolution

import toledosolution.data.Disk
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Notes what went wrong in errors.txt, for students to send along when they report a problem.
 * It only has the kind of error and the place in the code. The message of an error can hold an address or a name, so that stays out.
 */
object Errors {
    private const val MAX_SIZE = 200_000L

    /** Tests write somewhere else. */
    var file = File(Disk.appFolder, "errors.txt")

    @Synchronized
    fun note(error: Throwable) {
        runCatching {
            if (file.length() > MAX_SIZE) file.delete()
            file.parentFile.mkdirs()
            file.appendText(describe(error))
        }
    }

    fun describe(error: Throwable) = buildString {
        appendLine("${LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)}, version ${App.version}, ${System.getProperty("os.name")} ${System.getProperty("os.version")}")
        generateSequence(error) { it.cause }.take(5).forEach {
            appendLine(it.javaClass.name)
            it.stackTrace.take(25).forEach { place -> appendLine("    at $place") }
        }
        appendLine()
    }
}
