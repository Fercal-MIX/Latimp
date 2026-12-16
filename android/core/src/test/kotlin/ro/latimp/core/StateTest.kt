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

    @Test fun roundTripKeepsUnknownFields() {
        val s = """{"xyz":{"k":[1,2]},"items":[{"id":"a","zz":true}]}"""
        assertEquals(Json.parseToJsonElement(s), Json.parseToJsonElement(LtState.encode(LtState.parse(s))))
    }

    @Test fun invalidJsonGivesFresh() {
        assertEquals(LtState.fresh(), LtState.parse(""))
        assertEquals(LtState.fresh(), LtState.parse("{nu"))
    }
}
