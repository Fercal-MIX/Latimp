package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `weather-cases.json`: `wxWord`, `wxKind`, `wxDay`, `wxSat` (q8f). */
class WeatherTest {
    private val fx = Json.parseToJsonElement(javaClass.getResource("/web/weather-cases.json")!!.readText()).jsonObject
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun read(s: String) = Weather.read(Json.parseToJsonElement(s))

    @Test fun daysMatchWebOracle() {
        val f = Weather.read(fx["data"])!!
        for (c in fx["days"]!!.jsonArray.map { it.jsonObject }) {
            val day = LocalDate.parse(str(c["today"])); fun sy(d: Weather.Day?) = d?.let { "${it.d} ${it.mn} ${it.mx}" }
            assertEquals("$day", c["at"]!!.jsonPrimitive.contentOrNull, sy(f.day(day)))
            // site-ul ia duminica sâmbăta viitoare, care nu e niciodată în prognoză
            if (day.dayOfWeek.value != 7) assertEquals("sâmbăta din $day", c["sat"]!!.jsonPrimitive.contentOrNull, sy(f.day(Breaks.weekend(day).first)))
        }
        assertEquals(3, f.now)
    }

    @Test fun filterFromForecastMatchesWeb() {
        val seen = mutableSetOf<String?>(); val values = Leisure.filters.first { it.k == "wx" }.values
        for (c in fx["kinds"]!!.jsonArray.map { it.jsonArray }) {
            val x = c[0].jsonObject; val d = read("""{"days":[${JsonObject(x + ("d" to JsonPrimitive("2027-01-02")))}]}""")!!.days.single()
            assertEquals("$x", str(c[1]), Weather.kind(d).orEmpty()); assertEquals("$x", str(c[2]) to str(c[3]), Weather.word(d)); seen += Weather.kind(d)
            if (str(c[3]).isNotEmpty()) assertNotEquals("traducerea lui ${str(c[3])}", str(c[3]), Leisure.en(str(c[3])))
        }
        assertEquals("toate filtrele și niciunul", values.toSet() + null, seen)
    }

    @Test fun damagedForecastIsHidden() {
        for (s in listOf("null", "5", "[]", "\"x\"")) assertNull(s, read(s))
        for (s in listOf("{}", """{"days":null}""", """{"days":{}}""", """{"days":[null,5,{},[]]}""", """{"days":[{"d":"2027-01-02","mn":null,"mx":9}]}""", """{"days":[{"d":"2027-01-02","mn":1}]}""", """{"days":[{"d":"2027-02-30","mn":1,"mx":9},{"d":{},"mn":1,"mx":9},{"mn":1,"mx":9}]}""", """{"days":[{"d":"2027-01-02","mn":"NaN","mx":1e300}]}""")) assertTrue(s, read(s)!!.days.isEmpty())
        val f = read("""{"now":null,"days":[{"d":"2027-01-02","mn":1,"mx":9,"pr":null,"wet":"x","sy":null}${",{}".repeat(9)}]}""")!!
        assertNull(f.now); assertEquals("temp" to "", Weather.word(f.days.single())); assertNull(Weather.kind(f.days.single())); assertNull(read("""{"now":{"tp":null}}""")!!.now)
    }
}
