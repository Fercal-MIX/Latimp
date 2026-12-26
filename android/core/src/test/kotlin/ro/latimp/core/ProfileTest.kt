package ro.latimp.core

import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `profile-cases.json` vine din `profSugs`, `profSave`, `profHide`, `profSkip` și `profAdd` (q5f). */
class ProfileTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/profile-cases.json")!!.readText()).jsonObject
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun profileMatchesWebOracle() {
        assertEquals(listOf("car", "apt", "house", "rent", "kids", "pet"), Profile.KEYS)
        obj("""{"prof":{"sel":["car","pet"],"hide":false}}""").let { assertEquals(listOf("car", "pet"), Profile.selected(it)); assertFalse(Profile.hidden(it)); assertTrue(Profile.hidden(Profile.hide(it))) }
        for (c in fx["cases"]!!.jsonArray.map { it.jsonObject }) {
            val s = c["state"]!!.jsonObject; val name = "${s["prof"]}"
            assertEquals(name, c["sugs"]!!.jsonArray.map { str(it.jsonArray[0]) to str(it.jsonArray[1]) }, Profile.suggestions(s))
            assertEquals(name, c["hide"], Profile.hide(s))
            c["select"]!!.jsonArray.forEach { p -> assertEquals(name, p.jsonArray[1], Profile.select(s, p.jsonArray[0].jsonArray.map(::str))) }
            (c["skip"] as? JsonObject)?.let { assertEquals(name, it, Profile.skip(s, "fac", "cur")) }
        }
        for (d in fx["drafts"]!!.jsonArray.map { it.jsonObject }) assertEquals(d["out"], Profile.draft(str(d["g"]), str(d["t"])))
    }

    // q8a adaugă la listele din q5f
    @Test fun laterAdditionsOfTheSiteAreIn() {
        fun of(k: String) = Profile.suggestions(Profile.select(obj("{}"), listOf(k)))
        assertEquals(listOf("fis" to "imp"), of("car").drop(4)); assertEquals(listOf("casa" to "igz"), of("apt").drop(4))
        assertEquals(listOf("casa" to "igz", "casa" to "rgz", "fis" to "imp"), of("house").drop(5))
    }

    @Test fun wrongTypesDoNotThrow() {
        for (bad in listOf("null", "5", "\"x\"", "[]", """{"sel":"car","skip":5}""", """{"sel":[null,{},5],"skip":[null,{}]}""")) {
            val s = obj("""{"items":$bad,"prof":$bad}""")
            assertEquals(bad, emptyList<Pair<String, String>>(), Profile.suggestions(s)); assertFalse(bad, Profile.hidden(s)); assertFalse(bad, "car" in Profile.selected(s))
            assertEquals(bad, listOf("auto" to "rca", "auto" to "rov", "auto" to "ulei", "fis" to "imp"), Profile.suggestions(Profile.skip(Profile.select(Profile.hide(s), listOf("car")), "auto", "itp")))
        }
    }
}
