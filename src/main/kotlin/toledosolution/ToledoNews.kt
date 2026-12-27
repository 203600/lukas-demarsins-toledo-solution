package toledosolution

import toledosolution.data.NotSignedIn
import toledosolution.data.Store
import toledosolution.data.Toledo
import toledosolution.data.ToledoUpdate
import java.time.Duration
import java.time.Instant

/** Notifications for what is new on Toledo. Only when the student turned them on. */
class ToledoNews(private val store: Store, private val toledo: Toledo, private val notify: (title: String, text: String) -> Unit) {
    suspend fun check(now: Instant = Instant.now()) {
        if (!store.settings.toledoNews) return
        try {
            val updates = toledo.portal().updates
            show(fresh(updates, store.toledoKnown, now))
            store.toledoKnown = updates.map { it.id }.toSet()
            store.toledoLoginAsked = false
        } catch (_: NotSignedIn) {
            // Once, until the student has logged in again.
            if (store.toledoKnown != null && !store.toledoLoginAsked) {
                notify(t("Log in to Toledo again", "Log opnieuw in bij Toledo", "Reconnecte-toi à Toledo"), t("Then the app can tell you about new updates.", "Dan kan de app je nieuwe updates melden.", "L'appli pourra alors te signaler les nouveautés."))
                store.toledoLoginAsked = true
            }
        }
    }

    private fun show(updates: List<ToledoUpdate>) {
        if (updates.size > MAX_SEPARATE) {
            notify(t("${updates.size} new updates on Toledo", "${updates.size} nieuwe updates op Toledo", "${updates.size} nouveautés sur Toledo"), updates.map { it.course }.filter { it.isNotEmpty() }.distinct().joinToString(", "))
        } else {
            updates.forEach { notify(it.title, it.course) }
        }
    }

    companion object {
        /** With more updates than this at once, there is one notification for all of them. */
        private const val MAX_SEPARATE = 3

        /** The updates that the student has not heard about. [known] holds the ones from last time, or null the first time. */
        fun fresh(updates: List<ToledoUpdate>, known: Set<String>?, now: Instant): List<ToledoUpdate> {
            if (known == null) return emptyList()
            // An old update can come back into the list when others disappear from it.
            val since = now.minus(Duration.ofDays(2))
            return updates.filter { it.id !in known && !it.read && it.posted != null && it.posted > since }
        }
    }
}
