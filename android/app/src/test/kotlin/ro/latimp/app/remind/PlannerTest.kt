package ro.latimp.app.remind

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.latimp.core.Agenda
import ro.latimp.core.LtState
import ro.latimp.core.Reminders.Item
import ro.latimp.core.Reminders.Reminder

/** Ce rămâne din programul salvat când planificarea eșuează. */
class PlannerTest {
    private val zone = ZoneId.of("Europe/Bucharest")
    private fun state(items: String, more: String = ""): JsonObject = LtState.parse("""{"items":[$items]$more}""")
    private fun saved(tag: String, vararg items: Item, at: String = "2027-04-13T09:00") = Reminder(LocalDateTime.parse(at).atZone(zone).toInstant(), "t", "b", tag, items = items.toList())

    // Programul e făcut pe datele reînnoite în memorie, iar starea de pe disc e încă cu data veche: comparate cu ea, abonamentele ar tăcea.
    @Test fun renewedDateComesFromTheRolledState() {
        val raw = state("""{"id":"net1111","g":"sub","c":"m","d":"2027-03-20"}"""); val r = saved("lt-1~net1111", Item("net1111", "2027-04-20"))
        assertFalse(stillThere(raw, r, zone)); assertTrue(stillThere(Agenda.roll(raw, LocalDate.of(2027, 4, 1)), r, zone))
    }

    @Test fun pauseSilencesOnlyWhatItSilencesOnTheSite() {
        val st = state("""{"id":"aaa1111","g":"sub","d":"2027-04-20"}""", ""","np":"2027-04-13"""")
        val item = Item("aaa1111", "2027-04-20")
        val tags = listOf("lt-1~aaa1111", "lt-rn-1~aaa1111", "lt-wk-1", "lt-mr-1", "lt-tr-aaa1111-1", "lt-ci-aaa1111-30", "lt-ren-1", "lt-test-1")
        fun rings(at: String) = tags.filter { stillThere(st, saved(it, *(if ('~' in it) arrayOf(item) else emptyArray()), at = at), zone) }
        assertEquals(listOf("lt-tr-aaa1111-1", "lt-ci-aaa1111-30", "lt-ren-1", "lt-test-1"), rings("2027-04-13T09:00"))
        assertEquals("după pauză", tags, rings("2027-04-14T09:00"))
    }

    @Test fun trialAndOldCardFollowTheirItem() {
        for (tag in listOf("lt-tr-a_b-c11-2", "lt-ci-a_b-c11-180")) {
            assertTrue(tag, stillThere(state("""{"id":"a_b-c11"}"""), saved(tag), zone))
            for (gone in listOf("", """{"id":"a_b-c11","mu":true}""", """{"id":"a_b-c11","ex":true}""")) assertFalse("$tag $gone", stillThere(state(gone), saved(tag), zone))
        }
    }
}
