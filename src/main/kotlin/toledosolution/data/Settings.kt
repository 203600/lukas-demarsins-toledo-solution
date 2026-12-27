package toledosolution.data

import org.json.JSONObject

/** What the student chose in the app's settings. */
data class Settings(
    /** "nl", "fr", "en", or null to follow Windows. */
    val language: String? = null,
    /** Minutes before the start that a reminder comes, for each kind that has reminders. */
    val reminders: Map<PlanKind, Int> = emptyMap(),
    /** The library at the top of the list. */
    val favouriteLibrary: String? = null,
    /** Notifications for what is new on Toledo. */
    val toledoNews: Boolean = false,
    /** Saves the files of all courses by itself. */
    val toledoSave: Boolean = true,
    /** Also saves the videos. They can take a lot of space. */
    val toledoSaveVideos: Boolean = false,
    /** The space for files from Toledo in GB, or 0 for no limit. */
    val toledoSpace: Int = 10,
    /** Whether only this student uses the computer. Null until the student said so. Otherwise nothing stays when the app closes. */
    val ownComputer: Boolean? = null,
) {
    /** The app has something to do while its window is closed. */
    val background get() = ownComputer == true && (reminders.isNotEmpty() || toledoNews)

    fun write(): String = JSONObject()
        .putOpt("language", language)
        .put("reminders", JSONObject(reminders.mapKeys { it.key.name }))
        .putOpt("favouriteLibrary", favouriteLibrary)
        .put("toledoNews", toledoNews)
        .put("toledoSave", toledoSave).put("toledoSaveVideos", toledoSaveVideos).put("toledoSpace", toledoSpace).putOpt("ownComputer", ownComputer)
        .toString()

    companion object {
        fun read(json: String?): Settings = runCatching {
            val o = JSONObject(json!!)
            val reminders = o.getJSONObject("reminders")
            Settings(
                language = o.optString("language").ifEmpty { null },
                reminders = PlanKind.entries.filter { reminders.has(it.name) }.associateWith { reminders.getInt(it.name) },
                favouriteLibrary = o.optString("favouriteLibrary").ifEmpty { null },
                toledoNews = o.optBoolean("toledoNews"),
                toledoSave = o.optBoolean("toledoSave", true),
                toledoSaveVideos = o.optBoolean("toledoSaveVideos"),
                toledoSpace = o.optInt("toledoSpace", 10),
                ownComputer = if (o.has("ownComputer")) o.getBoolean("ownComputer") else null,
            )
        }.getOrDefault(Settings())
    }
}
