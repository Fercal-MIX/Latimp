package ro.latimp.core

import java.io.File
import java.security.SecureRandom
import java.time.LocalDate
import java.util.Base64
import kotlin.system.measureTimeMillis
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Oracolul `family-cases.json` vine din `famPush`/`famPull` (q7f), `famGifts` (q5e) și `famCard` (q4b). */
class FamilyTest {
    private val fx = obj(javaClass.getResource("/web/family-cases.json")!!.readText())
    private val today = LocalDate.parse(str(fx["today"]))
    private val names = fx["tyn"]!!.jsonObject.mapValues { str(it.value) }
    private val payloads = fx["payload"]!!.jsonArray.map { it.jsonObject }
    private val members = fx["members"]!!.jsonArray.map { it.jsonObject }

    private fun obj(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun str(e: JsonElement?) = e!!.jsonPrimitive.content
    private fun items(state: JsonObject) = Family.payload(state, names)!!["it"]!!.jsonArray.map { it.jsonObject }
    private fun titles(state: JsonObject) = items(state).map { str(it["n"]) }

    // text cu text: aceeași ordine a cheilor și aceleași tipuri
    @Test fun payloadMatchesWebOracle() = payloads.forEachIndexed { i, c ->
        assertEquals("starea $i", c["plain"]!!.jsonPrimitive.contentOrNull, Family.payload(c["state"]!!.jsonObject, names)?.let(LtState::encode))
    }

    // Aplicația dă numele tipurilor din resursele ei românești: trebuie să fie chiar cele ale site-ului.
    @Test fun romanianNamesAreTheSites() {
        val xml = File("../app/src/main/res/values/strings.xml").readText()
        assertEquals(names, Regex("""<string name="tyn_(\w+)">(.*?)</string>""").findAll(xml).associate { it.groupValues[1] to it.groupValues[2] })
    }

    @Test fun onlyCheckedItemsLeave() {
        fun item(id: String, sh: Boolean, g: String = "per", n: String = id) = """{"id":"$id","g":"$g","t":"alt","n":"$n","d":"2027-01-05","rep":0,"note":"","sh":$sh}"""
        fun state(vararg l: String) = obj("""{"fam":{"code":"ABCDE12345","who":"Ana"},"cars":[],"items":[${l.joinToString(",")}]}""")
        fun save(s: JsonObject, id: String, vararg ch: Pair<String, JsonElement>) =
            (ItemRules.save(s, JsonObject(ItemRules.draftEdit(s, id)!! + ch), today) { "nou" } as Saved.Ok).state
        val s = state(item("da", true), item("nu", false))
        assertEquals(listOf("da"), titles(s))
        // editarea: debifat, apoi bifat din nou; mutat în „Abonamente”, cu `sh` rămas sau nu
        val off = save(s, "da", "sh" to JsonPrimitive(false))
        assertEquals(emptyList<String>(), titles(off))
        assertEquals(listOf("da"), titles(save(off, "da", "sh" to JsonPrimitive(true))))
        assertEquals(emptyList<String>(), titles(save(s, "da", "g" to JsonPrimitive("sub"), "t" to JsonPrimitive("sub"), "p" to JsonPrimitive("10"))))
        assertEquals(emptyList<String>(), titles(state(item("abonament", true, "sub"))))
        // unirea cu agenda din cont: debifat aici și schimbat acolo; termen nou, nebifat, venit de acolo
        assertEquals(listOf("bifat"), titles(Sync.merge(s, off, state(item("da", true, n = "redenumit"), item("nu", false), item("altul", false), item("bifat", true)))))
        // ieșirea din familie: nimic, iar la o familie nouă nimic din ce era bifat
        val left = Family.left(JsonObject(s + ("ppl" to obj("""{"ana":{"n":"Ana","gifts":[{"t":"cizme","sh":true}]},"x":5}"""))))
        assertNull(Family.payload(left, names))
        assertEquals("""{"w":"Ana","it":[],"gc":[]}""", Family.payload(JsonObject(left + ("fam" to s["fam"]!!)), names).toString())
        assertEquals("cizme", str(left["ppl"]!!.jsonObject["ana"]!!.jsonObject["gifts"]!!.jsonArray[0].jsonObject["t"])); assertEquals(2, left["items"]!!.jsonArray.size)
    }

    // Formularul scrie `sh: false` pe orice termen nebifat: ieșirea nu are voie să atingă ce nu era bifat, altfel la unire ar câștiga agenda veche de aici.
    @Test fun leavingKeepsTheOtherPhonesChanges() {
        fun state(items: String, ppl: String) = obj("""{"fam":null,"items":[$items],"ppl":$ppl}""")
        fun item(id: String, d: String, sh: Boolean) = """{"id":"$id","g":"per","t":"alt","n":"$id","d":"$d","sh":$sh}"""
        val people = """{"ana":{"n":"Ana","note":"","gifts":[{"t":"cizme","sh":false},{"t":"carte"}]}}"""; val base = state(listOf(item("mutat", "2027-01-05", false), item("sters", "2027-01-06", false), item("bifat", "2027-01-07", true)).joinToString(","), people)
        val local = Family.left(JsonObject(base + ("fam" to obj("""{"code":"ABCDE12345","who":"Ana"}"""))))
        val merged = Sync.merge(base, local, state(item("mutat", "2027-02-20", false) + "," + item("bifat", "2027-01-07", true), people.replace("\"note\":\"\"", "\"note\":\"nou\"")))
        assertEquals(mapOf("mutat" to "2027-02-20", "bifat" to "2027-01-07"), merged["items"]!!.jsonArray.associate { str(it.jsonObject["id"]) to str(it.jsonObject["d"]) })
        assertFalse("sh" in merged["items"]!!.jsonArray.first { str(it.jsonObject["id"]) == "bifat" }.jsonObject)
        assertEquals("nou", str(merged["ppl"]!!.jsonObject["ana"]!!.jsonObject["note"]))
    }

    @Test fun noteAndPriceNeverLeave() {
        val sent = payloads.mapNotNull { Family.payload(it["state"]!!.jsonObject, names) }
        assertEquals(4, sent.size)
        for (p in sent) {
            assertEquals(setOf("w", "it", "gc"), p.keys)
            p["it"]!!.jsonArray.forEach { assertTrue("$it", (it.jsonObject.keys - setOf("n", "d", "t", "g", "rep", "a")).isEmpty()) }
            p["gc"]!!.jsonArray.forEach { assertEquals(setOf("p", "t", "me"), it.jsonObject.keys) }
            assertFalse(Regex("SECRET|98765").containsMatchIn(p.toString()))
        }
        // o stare stricată nu strecoară obiecte întregi și nu oprește trimiterea
        val odd = obj("""{"fam":{"who":7},"ppl":{"a":5,"b":{"gifts":"x"},"c":{"gifts":[null,3]}},"items":[null,4,{"sh":true},{"sh":true,"g":"per","t":["x"],"n":"Bun","d":{"note":"SECRET"},"rep":"12","auto":"da"}]}""")
        assertEquals("""{"w":"7","it":[{"n":"","rep":0,"a":0},{"n":"Bun","g":"per","rep":12,"a":1}],"gc":[]}""", Family.payload(odd, names).toString())
    }

    @Test fun memberMatchesWebOracle() = members.forEach { c ->
        val got = Family.member("altul", str(c["plain"]))
        val out = c["out"] as? JsonObject
        val want = out?.let { o -> Family.Member(str(o["u"]), str(o["w"]), o["it"]!!.jsonArray.map { it.jsonObject }, o["gc"]!!.jsonArray.map { it.jsonObject }) }
        assertEquals(str(c["plain"]).take(80), want, got)
    }

    @Test fun rowsMatchWebOracle() {
        val all = members.mapNotNull { Family.member("altul", str(it["plain"])) }
        for (c in fx["rows"]!!.jsonArray.map { it.jsonObject }) {
            val want = c["out"]!!.jsonArray.map { it.jsonObject }.map { Family.Row(str(it["w"]), str(it["n"]), LocalDate.parse(str(it["d"]))) }
            assertEquals(str(c["today"]), want, Family.rows(all, LocalDate.parse(str(c["today"]))))
        }
    }

    // Pachete la care site-ul arată prostii sau își strică tot cardul; aici se sar, iar ce e bun rămâne.
    @Test fun brokenPacketsAreSkipped() {
        val deep = 200_000
        for (p in listOf("5", "\"x\"", "true", "[1]", "[]", "[".repeat(deep), "[".repeat(deep) + "]".repeat(deep), "{\"a\":".repeat(deep), "{\"it\":" + "[".repeat(deep) + "]".repeat(deep) + "}", "{\"it\":[" + "{\"n\":".repeat(deep) + "1" + "}".repeat(deep) + "]}"))
            assertNull(p.take(20), Family.member("u", p)?.takeIf { it.items.any { x -> x.isNotEmpty() } })
        fun it(vararg l: String) = """{"w":{"x":1},"it":[${l.joinToString(",")}],"gc":[null,1,{"p":"Ana","t":{"x":1}}]}"""
        fun t(n: String, more: String) = """{"n":"$n",$more}"""
        val past = "\"d\":\"2026-01-31\",\"a\":1"
        val m = Family.member("u", it("null", "5", "\"x\"", "[1]", "{\"n\":{\"x\":1},\"d\":[\"2027-01-05\"]}", t("dată obiect", "\"d\":{\"x\":1}"), t("rep text", "$past,\"rep\":\"12\""),
            t("rep obiect", "$past,\"rep\":{\"x\":1}"), t("rep uriaș", "$past,\"rep\":2147483647"), t("rep 1e308", "$past,\"rep\":1e308"), t("rep -1e308", "$past,\"rep\":-1e308"), t("rep lung", "$past,\"rep\":\"${"1".repeat(300_000)}x\""),
            t("peste 9999", "$past,\"rep\":99999"), t("bun", "\"d\":\"2027-01-05\"")))!!
        assertEquals("", m.name); assertEquals(1, m.gifts.size); assertFalse("t" in m.gifts[0])
        assertEquals(listOf("rep obiect" to "2026-01-31", "rep -1e308" to "2026-01-31", "rep lung" to "2026-01-31", "bun" to "2027-01-05", "rep text" to "2027-01-31"), Family.rows(listOf(m), today).map { it.title to "${it.date}" })
        // cel mai lent pachet: mii de termene, fiecare cu 600 de pași și text uriaș
        val slow = it(*Array(5000) { t("n", "\"d\":\"1000-01-01\",\"rep\":1,\"a\":1") }, t("x".repeat(300_000), "\"d\":\"${"9".repeat(300_000)}\""))
        val ms = measureTimeMillis { assertEquals(100 * 10, Family.rows(List(10) { Family.member("u$it", slow)!! }, today).size) }
        assertTrue("$ms ms", ms < 3000)
    }

    // Același text și același IV dau același pachet ca `encr` al site-ului, pe care `decr` al lui l-a citit înapoi când s-a făcut oracolul.
    @Test fun sitePacketIsReadAndBack() {
        val c = fx["ct"]!!.jsonObject; val from = payloads[c["of"]!!.jsonPrimitive.int]
        val keys = FamilyCrypto.derive(str(c["code"]))
        val plain = FamilyCrypto.decrypt(keys, str(c["blob"]))!!
        assertEquals(str(from["plain"]), plain)
        val m = Family.member("altul", plain)!!
        assertEquals("Măriuca 👩‍👧 ș", m.name); assertEquals(100, m.items.size); assertEquals(50, m.gifts.size); assertEquals(100, Family.rows(listOf(m), today).size)
        val mine = LtState.encode(Family.payload(from["state"]!!.jsonObject, names)!!)
        assertEquals(str(c["blob"]), FamilyCrypto.encrypt(keys, mine, Base64.getDecoder().decode(str(c["iv"]))))
    }

    @Test fun codeUsesSiteAlphabet() {
        val codes = List(300) { Family.newCode(SecureRandom()) }
        assertEquals(str(fx["alphabet"]).toSet(), codes.joinToString("").toSet())
        codes.forEach { assertEquals(10, it.length); assertEquals(it, FamilyCrypto.normCode(Family.format(it))) }
        assertEquals(300, codes.toSet().size)
        assertEquals(str(fx["formatted"]), Family.format(str(fx["ct"]!!.jsonObject["code"])))
    }
}
