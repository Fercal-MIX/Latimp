package ro.latimp.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * `RL()` și `fxRate` din `src/parts/q8a.html`. Valorile implicite (`RULES0`, ghidurile din q9w) sunt generate din site
 * de `android/tools/web-fixtures.mjs` în `web/actions-defaults.json`, nu copiate de mână.
 * shortcut: nu se descarcă regulile sau cursul de pe server (legătura cu serverul vine la etapa 3); contează doar copia salvată.
 */
object Config {
    private val defaults: JsonObject by lazy {
        Json.parseToJsonElement(Config::class.java.getResource("/web/actions-defaults.json")!!.readText()) as JsonObject
    }
    private val rules0: JsonObject get() = defaults["rules"] as JsonObject

    /** Tipurile de termen care au ghid („Rezolvă”): `GUIDE0` din q9w. shortcut: ghidurile din `content.rules.guides` (server) vin la etapa 3. */
    val guideTypes: Set<String> by lazy { (defaults["guideTypes"] as JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }.toSet() }

    /** `RL()`: implicitele site-ului, cu [cached] (`rules` din copia salvată `latimp.cnt`) peste ele; obiectele se îmbină pe un nivel, restul se înlocuiește. */
    fun rl(cached: JsonObject?): JsonObject = JsonObject(rules0.mapValues { (k, a) ->
        val b = cached?.get(k)
        if (b is JsonObject && a is JsonObject) JsonObject(a + b) else b ?: a
    })

    /** `fxRate`: 1 pentru lei, altfel cursul din [fx] (copia `latimp.fx`), apoi `RL().fx`; 0 dacă nu există niciunul. */
    fun fxRate(cu: String?, fx: JsonObject?, rl: JsonObject): Double {
        if (cu.isNullOrEmpty() || cu == "RON") return 1.0
        val v = ItemRules.plus(fx?.get(cu)).takeIf { it > 0 } ?: ItemRules.plus((rl["fx"] as? JsonObject)?.get(cu))
        return if (v > 0) v else 0.0
    }

    /** Ghidul „Rezolvă” al unui tip: `GUIDE0` din q9w; [risks] = (gravitate, text), [links] = `gLinks` (ale ghidului, apoi `RL().links`, fără duplicate, doar https). `null` dacă tipul n-are ghid. */
    class Guide(val lead: Int, val risks: List<Pair<String, String>>, val prep: List<String>, val steps: List<String>, val links: List<Pair<String, String>>)

    private fun strs(a: JsonArray?) = a.orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
    private fun pairs(a: JsonArray?) = a.orEmpty().mapNotNull { e ->
        val l = (e as? JsonArray)?.takeIf { it.size >= 2 }
        val x = (l?.get(0) as? JsonPrimitive)?.content; val y = (l?.get(1) as? JsonPrimitive)?.content
        if (x != null && y != null) x to y else null
    }

    /** shortcut: ghidurile din `content.rules.guides` (server/copie salvată) vin la etapa 3; acum doar `GUIDE0`. */
    fun guide(t: String?): Guide? {
        val g = (defaults["guides"] as JsonObject)[t ?: return null] as? JsonObject ?: return null
        val links = (pairs(g["l"] as? JsonArray) + pairs(((rl(null)["links"] as? JsonObject)?.get(t)) as? JsonArray))
            .filter { Regex("""^https://\S+$""").matches(it.second) }.distinctBy { it.second }
        return Guide(ItemRules.plus(g["lead"]).let { if (it.isNaN() || it == 0.0) 30 else it.toInt() }, pairs(g["r"] as? JsonArray), strs(g["p"] as? JsonArray), strs(g["s"] as? JsonArray), links)
    }

    /** `cxOpen`: pașii de anulare ai furnizorului cu numele [n] (`SVC` + `CXG` din q8a); [CancelGuide.group] = indexul din `CXG`; [site] = domeniul lui, `null` dacă nu e în catalog (atunci pașii generici, `CXG[1]`). */
    class CancelGuide(val group: Int, val steps: List<String>, val site: String?)

    fun cancelGuide(n: String?): CancelGuide {
        val k = ItemRules.normC(n ?: "")
        val s = (defaults["svc"] as JsonArray).map { it as JsonArray }.firstOrNull { ItemRules.normC((it[0] as JsonPrimitive).content) == k }
        val i = s?.let { ItemRules.plus(it[4]).toInt() } ?: 1
        return CancelGuide(i, strs((defaults["cxg"] as JsonArray)[i] as JsonArray), s?.let { (it[3] as JsonPrimitive).content })
    }

    /** Un furnizor din `SVC` (q8a): [group] = „sub” sau „fac”, [color] = fundalul inițialei, [site] = domeniul, [guide] = indexul din `CXG`. */
    class Svc(val name: String, val group: String, val color: String, val site: String, val guide: Int)

    /** `SVC`, în ordinea site-ului: indexul din listă e cel pe care îl scrie `svcPick` în `cur.svc`. */
    val svc: List<Svc> by lazy {
        (defaults["svc"] as JsonArray).map { e ->
            val a = e as JsonArray
            Svc((a[0] as JsonPrimitive).content, (a[1] as JsonPrimitive).content, (a[2] as JsonPrimitive).content, (a[3] as JsonPrimitive).content, ItemRules.plus(a[4]).toInt())
        }
    }

    private class Cat(val key: String, val label: String, val re: Regex?)
    private val abc: List<Cat> by lazy {
        (defaults["abc"] as JsonArray).map { e -> val a = e as JsonArray
            Cat((a[0] as JsonPrimitive).content, (a[1] as JsonPrimitive).content, (a[2] as? JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.let { java.util.regex.Pattern.compile(it.content, java.util.regex.Pattern.CASE_INSENSITIVE or java.util.regex.Pattern.UNICODE_CASE).toRegex() }) }
    }

    /** Cheile categoriilor de abonament dintre care alege formularul (`ABC` fără „fac”, ca în `f_cat` din q8j), în ordinea site-ului. */
    val subCategories: List<String> by lazy { abc.map { it.key }.filter { it != "fac" } }

    /** `abCatOf` din q8j: [g] = grupul, [cat] = categoria aleasă (contează dacă e una cunoscută, alta decât „fac”), altfel prima regulă care se potrivește cu [n], altfel „alt”. */
    fun abCat(n: String?, g: String?, cat: String?): String {
        if (g == "fac") return "fac"
        if (!cat.isNullOrEmpty() && cat != "fac" && abc.any { it.key == cat }) return cat
        val name = n ?: ""
        return abc.firstOrNull { it.re?.containsMatchIn(name) == true }?.key ?: "alt"
    }
}
