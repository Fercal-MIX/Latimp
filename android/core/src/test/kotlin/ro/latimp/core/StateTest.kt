package ro.latimp.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class StateTest {
    private fun res(n: String) = javaClass.getResource("/web/$n")!!.readText()

    @Test fun freshMatchesWeb() = assertEquals(Json.parseToJsonElement(res("fresh.json")), LtState.fresh())

    @Test fun migrateMatchesWebOracle() {
        Json.parseToJsonElement(res("mig-cases.json")).jsonArray.forEach {
            assertEquals(it.toString(), it.jsonObject["out"], LtState.migrate(it.jsonObject["in"]!!.jsonObject))
        }
    }

    // Termenele reale rămân neatinse, în ordinea lor, cu tot ce au pe ele; `ex` ca în JavaScript. Restul stării nu se schimbă.
    @Test fun examplesLeaveRealItemsStay() {
        fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
        val real = listOf("""{"id":"a","g":"sub","n":"Netflix","p":40,"zz":{"k":[1,null]}}""", """{"id":"b","ex":0}""", """{"id":"c","ex":false,"n":"Exemplu"}""", """{"id":"d","ex":null}""", """{"id":"e","ex":""}""", """{"n":"fără id"}""", "null", "7")
        val examples = listOf("""{"id":"x","ex":1}""", """{"id":"a","ex":true}""", """{"ex":"da"}""")
        fun state(l: List<String>) = obj("""{"items":[${l.joinToString(",")}],"cars":[{"id":"k","ex":1}],"saved":[{"t":"Idee","ex":1}],"xyz":{"ex":1},"at":5}""")
        val want = LtState.fresh() + state(real)
        for (mixed in listOf(examples + real, real + examples, real.flatMapIndexed { i, r -> listOf(examples[i % 3], r) })) assertEquals(want, LtState.migrate(state(mixed)))
        assertEquals(want, LtState.migrate(state(real)))
        assertEquals(0, LtState.migrate(state(examples))["items"]!!.jsonArray.size)
    }

    @Test fun numbersAreWrittenAsInJavaScript() {
        for ((d, want) in listOf(12345678.5 to "12345678.5", 1e15 to "1000000000000000", 450.0 to "450", 45.5 to "45.5", 0.0005 to "0.0005", -3.25 to "-3.25")) assertEquals(want, LtState.num(d).toString())
    }

    @Test fun roundTripKeepsUnknownFields() {
        val s = """{"xyz":{"k":[1,2]},"items":[{"id":"a","zz":true}]}"""
        assertEquals(Json.parseToJsonElement(s), Json.parseToJsonElement(LtState.encode(LtState.parse(s))))
    }

    @Test fun invalidJsonGivesFresh() {
        assertEquals(LtState.fresh(), LtState.parse(""))
        assertEquals(LtState.fresh(), LtState.parse("{nu"))
    }
}
