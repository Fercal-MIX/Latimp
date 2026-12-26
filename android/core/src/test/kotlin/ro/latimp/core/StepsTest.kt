package ro.latimp.core

import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Oracolul `steps-cases.json` vine din `stepBox`, `stepTag`, `stepAdd`, `stepTg` și `stepDel` (q5f). */
class StepsTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/steps-cases.json")!!.readText()).jsonObject
    private val state = fx["state"]!!.jsonObject
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content

    @Test fun stepsMatchWebOracle() {
        val byId = state["items"]!!.jsonArray.map { it.jsonObject }.associateBy { str(it["id"]) }
        for (c in fx["items"]!!.jsonArray.map { it.jsonObject }) {
            val x = byId.getValue(str(c["id"]))
            assertEquals("$x", c["sug"]!!.jsonArray.map(::str), Steps.suggested(x))
            assertEquals("$x", (c["progress"] as? JsonArray)?.let { it[0].jsonPrimitive.int to it[1].jsonPrimitive.int }, Steps.progress(x))
        }
        for (c in fx["cases"]!!.jsonArray.map { it.jsonObject }) {
            val id = str(c["id"])
            val out = when (str(c["fn"])) { "add" -> Steps.add(state, id, str(c["a"])); "toggle" -> Steps.toggle(state, id, c["a"]!!.jsonPrimitive.int); else -> Steps.remove(state, id, c["a"]!!.jsonPrimitive.int) }
            assertEquals("$id ${c["fn"]} ${c["a"]}", JsonObject(state + ("items" to c["out"]!!)), out)
        }
    }

    // q8a adaugă la `STP`
    @Test fun laterAdditionsOfTheSiteAreIn() {
        fun of(t: String) = Steps.suggested(JsonObject(mapOf("t" to JsonPrimitive(t))))
        assertEquals(listOf("Sună o firmă autorizată ANRE", "Programează revizia"), of("rgz")); assertEquals(listOf("Citește indexul", "Trimite-l în aplicația furnizorului"), of("idx"))
    }

    @Test fun wrongTypesDoNotThrow() {
        for (bad in listOf("null", "5", "\"x\"", "{}", "[null,5,\"x\",[1]]")) {
            val s = Json.parseToJsonElement("""{"items":[null,7,{"id":"a","t":$bad,"ss":$bad}]}""").jsonObject; val x = s["items"]!!.jsonArray[2].jsonObject
            assertEquals(emptyList<String>(), Steps.suggested(x))
            if (x["ss"] !is JsonArray) assertNull(Steps.progress(x)) else assertEquals(0 to 4, Steps.progress(x))
            for (i in listOf(-1, 0, 2, 99)) assertEquals(s, Steps.toggle(s, "a", i))
            for (i in listOf(-1, 99)) assertEquals(s, Steps.remove(s, "a", i))
            assertEquals("Nou", str(Steps.add(s, "a", "Nou")["items"]!!.jsonArray[2].jsonObject["ss"]!!.jsonArray.last().jsonObject["t"]))
            assertEquals(JsonObject(emptyMap()), Steps.add(JsonObject(emptyMap()), "a", "Nou"))
        }
    }
}
