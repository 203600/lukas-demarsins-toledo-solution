package toledosolution

import java.io.File

/**
 * Erases everything that the app stored. A mark on the disk makes sure of that: when something is left, or when a
 * shared computer was turned off with the app still open, the rest goes as soon as the app starts again.
 */
class Wipe(private val folder: File) {
    private val mark = File(folder, "erase")

    /** Whether to erase everything when the app closes. */
    var wanted: Boolean
        get() = mark.exists()
        set(value) {
            if (value) {
                folder.mkdirs()
                mark.createNewFile()
            } else {
                mark.delete()
            }
        }

    /** Call before anything else reads or writes the folder, and just before the app stops. */
    fun run() {
        if (!wanted) return
        val rest = folder.listFiles().orEmpty().filter { it != mark && it.name != LOCK }
        if (rest.map { it.deleteRecursively() }.all { it }) mark.delete()
    }

    companion object {
        /** Tells that the app is open. */
        const val LOCK = "open"
    }
}
