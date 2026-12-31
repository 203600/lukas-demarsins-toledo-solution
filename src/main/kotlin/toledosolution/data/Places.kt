package toledosolution.data

import org.json.JSONObject
import toledosolution.Lang

/** A building in KU Leuven's campus guide. [code] is how KU Loket writes it, such as "MSI1". */
class Building(val number: String, val code: String, val name: String, val address: String)

/** A room as KU Loket writes it, such as "MSI1 - 00.20 (aula)". */
class Place(val text: String) {
    private val parts = SHAPE.find(text)?.destructured
    private val number = parts?.component2()
    val building: Building? = parts?.let { (code) -> BUILDINGS[code] }

    /** The room's own page in the campus guide, with its plan and photos. */
    val page: String? get() = building?.let { "https://www.kuleuven.be/kulag/${if (Lang.code == "nl") "nl" else "en"}/lokaal/${it.number}-${digits(number!!)}/onderwijs" }

    companion object {
        /** Campus Groep T numbers its rooms like 00.2.02. */
        private val SHAPE = Regex("""^(\S+) - (\d\d\.\d\d|\d\d\.\d{1,2}\.\d\d)(?![\d.])""")
        private const val BETWEEN = "; "

        /** Lines of number, code, name and address, taken from https://www.kuleuven.be/kulag. */
        private val BUILDINGS: Map<String, Building> by lazy {
            Place::class.java.getResourceAsStream("/buildings.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }
                .map { line -> line.split('|').let { (number, code, name, address) -> Building(number, code, name, address) } }.associateBy { it.code }
        }

        fun all(location: String?): List<Place> = location?.split(BETWEEN)?.map(::Place).orEmpty()

        fun join(places: List<String>) = places.distinct().joinToString(BETWEEN).ifEmpty { null }

        /** The guide leaves the dots out: 00.2.02 is 00202. A number of two parts gets zeros in the middle: 00.20 is 000020. */
        private fun digits(number: String) = number.split('.').let { if (it.size == 2) "${it[0]}00${it[1]}" else it.joinToString("") }

        /** A room in KU Loket's answer. Its name alone, such as "aula", doesn't say where it is. */
        fun read(room: JSONObject): String? {
            fun text(key: String) = if (room.isNull(key)) null else room.optString(key).trim().ifEmpty { null }
            val name = text("roomName")
            val where = listOfNotNull(text("mnemonic"), text("roomNumber")).joinToString(" - ")
            val head = when {
                where.isEmpty() -> name
                name == null || name == where -> where
                else -> "$where ($name)"
            }
            return listOfNotNull(head, text("buildingName"), text("street"), text("city")).distinct().joinToString(", ").ifEmpty { null }
        }
    }
}
