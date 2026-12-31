package toledosolution

import toledosolution.data.Exam
import toledosolution.data.ExamPeriod
import toledosolution.data.PersonalItem
import toledosolution.data.Place
import toledosolution.data.Plan
import toledosolution.data.PlanKind
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.json.JSONObject

class ExamsTest {
    @Test fun readsExamsFromKuLoket() {
        // 1799712000000 is 12 January 2027 in UTC.
        val answer = """{"d":{"results":[
            {"moduleCode":"X2","moduleTitle":"Later","examDate":"20270120","examBegtime":"PT00H00M00S","examEndtime":"PT00H00M00S","groupInfo":"See Toledo"},
            {"moduleCode":"X1","moduleTitle":"Example","evaluationText":"Written","examDate":"/Date(1799712000000)/","examBegtime":"PT09H00M00S","examEndtime":"PT12H30M00S",
             "toLocation":{"results":[{"roomName":"aula","mnemonic":"MSI1","roomNumber":"00.20","buildingName":"","street":""},{"roomName":"lab","buildingName":"Campus X","city":"Aalst"}]}},
            {"moduleCode":"X3","moduleTitle":"No date yet","examDate":null}]}}"""
        val exams = Exam.parse(answer)!!
        assertEquals(
            listOf(
                Exam("Example", LocalDateTime.of(2027, 1, 12, 9, 0), LocalDateTime.of(2027, 1, 12, 12, 30), "MSI1 - 00.20 (aula); lab, Campus X, Aalst", "Written"),
                Exam("Later", LocalDateTime.of(2027, 1, 20, 0, 0), null, "See Toledo", allDay = true),
            ), exams,
        )
        assertEquals(exams, Exam.read(Exam.write(exams)))
        assertEquals(emptyList<Exam>(), Exam.parse("""{"d":{"results":[]}}"""))
        assertEquals(null, Exam.parse("Log in"))
        assertEquals(null, Exam.parse("""{"error":{"code":"x"}}"""))
    }

    @Test fun roomsSayWhereTheyAre() {
        fun room(code: String, number: String, name: String) = Place.read(JSONObject().put("mnemonic", code).put("roomNumber", number).put("roomName", name).put("buildingName", ""))!!
        Lang.use("en")
        // The address of each page was looked up in the campus guide.
        val rooms = listOf(room("AV", "01.12", "aula"), room("GT", "00.2.02", "aula"), room("VHI", "01.24", "ICTS PC-klas F1 (31pc)")).map(::Place)
        assertEquals(listOf("AV - 01.12 (aula)", "GT - 00.2.02 (aula)", "VHI - 01.24 (ICTS PC-klas F1 (31pc))"), rooms.map { it.text })
        assertEquals(listOf("Parkstraat 49", "Andreas Vesaliusstraat 13", "Dekenstraat 2").map { "$it, 3000 Leuven" }, rooms.map { it.building?.address })
        assertEquals(listOf("122-20-010012", "861-02-00202", "108-01-010024").map { "https://www.kuleuven.be/kulag/en/lokaal/$it/onderwijs" }, rooms.map { it.page })
        assertEquals(null, Place("aula").building)
        assertEquals(null, Place(room("NEW", "01.12", "aula")).page)
    }

    @Test fun examsBelongToAPeriod() {
        fun period(year: Int, month: Int, day: Int) = ExamPeriod.of(LocalDate.of(year, month, day))
        assertEquals(List(3) { ExamPeriod.WINTER to 2027 }, listOf(period(2026, 11, 9), period(2027, 1, 11), period(2027, 2, 5)))
        assertEquals(listOf(ExamPeriod.SUMMER to 2027, ExamPeriod.SUMMER to 2027, ExamPeriod.RESIT to 2027, ExamPeriod.RESIT to 2027), listOf(period(2027, 6, 1), period(2027, 7, 2), period(2027, 8, 16), period(2027, 9, 4)))
    }

    @Test fun examsJoinThePlan() {
        val now = LocalDateTime.of(2027, 1, 10, 8, 0)
        val own = PersonalItem(1, "Oral", now.plusDays(1), now.plusDays(1).plusHours(1), exam = true)
        assertEquals(listOf(own), PersonalItem.read(PersonalItem.write(listOf(own))))
        val written = Exam("Written", now.plusDays(2), null)
        val items = Plan.items(emptyList(), listOf(own), listOf(written), now)
        assertEquals(listOf("Oral" to PlanKind.EXAM, "Written" to PlanKind.EXAM), items.map { it.title to it.kind })
    }
}
