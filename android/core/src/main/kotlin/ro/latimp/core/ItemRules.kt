package ro.latimp.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

sealed interface Saved {
    data class Ok(val state: JsonObject, val id: String) : Saved
    /** [message] e textul ro exact din `toast(...)` al site-ului; gol doar când elementul editat nu mai există (site-ul aruncă excepție). */
    data class Err(val message: String) : Saved
}

/**
 * Regula de salvare a site-ului (lanțul final `saveItem` din q3b, q3c, q8a, q8b, q8h, q8j, q8i), `editItem`/`delItem` și `carsMigrate`.
 * Funcții pure peste starea JSON; `draft` e obiectul `cur` de după `grab()`, iar câmpurile necunoscute rămân neatinse la editare.
 * Învelitoarele care schimbă datele salvate: q3c (regula de bază), q8a (cu/pa/tr/fr/dur/old/mu, cr, fr pe mașină), q8j (cat), q8i (sp).
 * Restul (q8b primeOpen, q8h animații și undoToast, q8i zborul cardului) sunt doar interfață.
 */
object ItemRules {
    val GORD = listOf("sub", "fac", "auto", "casa", "san", "doc", "fis", "per")
    val XT: Map<String, List<Pair<String, Int>>> = mapOf(
        "fac" to listOf("cur" to 1, "gaz" to 1, "apa" to 1, "net" to 1, "tel" to 1, "chi" to 1, "int" to 1, "idx" to 1, "xf" to 1),
        "casa" to listOf("cen" to 24, "igz" to 24, "rgz" to 120, "pad" to 12, "asl" to 12, "cos" to 12, "acd" to 12, "fil" to 6, "xc" to 0),
        "san" to listOf("den" to 6, "anl" to 12, "ofl" to 12, "med" to 12, "vac" to 12, "dep" to 3, "vet" to 12, "xs" to 0),
        "doc" to listOf("ci" to 0, "pas" to 0, "pc" to 0, "cb" to 0, "xd" to 0),
        "fis" to listOf("imp" to 12, "imp2" to 12, "du" to 12, "xt" to 12))
    val AT = listOf("itp" to 24, "rca" to 12, "rov" to 12, "cas" to 12, "ulei" to 12, "rev" to 12, "alt" to 0)
    val PT = listOf("zi" to 12, "onom" to 12, "anv" to 12, "prog" to 0, "ev" to 0, "alt" to 0)
    private val SPT = listOf("zi", "onom", "anv", "ev")

    // `uid()` din q2.html: Math.random().toString(36).slice(2,9)
    fun uid(): String = (1..7).map { "0123456789abcdefghijklmnopqrstuvwxyz".random() }.joinToString("")

    // ---- ajutoare cu semantica JavaScript ----
    internal const val WS = " \t\n\u000B\u000C\r      　﻿           "
    internal fun jsTrim(s: String) = s.trim { it in WS }
    internal fun text(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    private fun orEmpty(e: JsonElement?): String = if (Agenda.truthy(e)) text(e) ?: "" else ""
    /** `!(x||"").trim()` din JavaScript. */
    internal fun isBlank(e: JsonElement?): Boolean = jsTrim(orEmpty(e)).isEmpty()

    /** `k.fr=v` / `k.eu=v` (q8a `itpGo`, `euSet`): scrie [k] pe mașina cu id-ul [ref]; aceeași stare dacă mașina nu există. */
    fun setCarField(state: JsonObject, ref: JsonElement?, k: String, v: String): JsonObject {
        val cars = (state["cars"] as? JsonArray) ?: return state
        val i = cars.indexOfFirst { same((it as? JsonObject)?.get("id"), ref) }
        if (i < 0) return state
        return JsonObject(state + ("cars" to JsonArray(cars.toMutableList().also { it[i] = JsonObject((it[i] as JsonObject) + (k to s(v))) })))
    }

    private fun same(a: JsonElement?, b: JsonElement?): Boolean = a != null && b != null && a !is JsonNull && b !is JsonNull && text(a) == text(b)
    private val FLOAT = Regex("^[$WS]*([+-]?(?:Infinity|(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?))")
    private val NUMBER = Regex("[+-]?(?:Infinity|(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)")

    /** `parseFloat(x)` */
    private fun parseFloat(e: JsonElement?): Double = text(e)?.let { s -> FLOAT.find(s)?.groupValues?.get(1)?.toDouble() } ?: Double.NaN

    /** `+x`; shortcut: scrierile hex/binar/octal (`+"0x10"`) dau NaN, nu 16; formularul nu le produce. */
    internal fun plus(e: JsonElement?): Double = when {
        e == null -> Double.NaN
        e is JsonNull -> 0.0
        e is JsonPrimitive && e.isString -> jsTrim(e.content).let { if (it.isEmpty()) 0.0 else if (NUMBER.matches(it)) it.toDouble() else Double.NaN }
        e is JsonPrimitive -> if (e.content == "true") 1.0 else if (e.content == "false") 0.0 else e.content.toDouble()
        else -> Double.NaN
    }
    internal fun round(x: Double) = Math.floor(x + 0.5)
    private fun round2(p: Double) = round(p * 100) / 100
    internal fun num(d: Double): JsonElement = LtState.num(d)
    private fun s(v: String) = JsonPrimitive(v)

    internal fun normC(s: String): String = s.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it in "ăâîșțşţ" }
    fun findCar(cars: List<JsonElement>, n: String): JsonObject? { val k = normC(n); return if (k.isEmpty()) null else cars.firstOrNull { normC(text((it as? JsonObject)?.get("n")) ?: "") == k } as? JsonObject }
    private fun carOf(cars: List<JsonElement>, id: JsonElement?): JsonObject? = cars.firstOrNull { same((it as? JsonObject)?.get("id"), id) } as? JsonObject

    /** `carsMigrate()` din q3a.html (fără `save()`: cine apelează decide dacă scrie). */
    fun carsMigrate(state: JsonObject, newId: () -> String = { uid() }): JsonObject {
        val items = state["items"] as? JsonArray ?: return state
        val cars = ((state["cars"] as? JsonArray) ?: JsonArray(emptyList())).toMutableList()
        val out = items.map { e ->
            val x = e as? JsonObject ?: return@map e
            if (text(x["g"]) != "auto" || (Agenda.truthy(x["car"]) && carOf(cars, x["car"]) != null)) return@map e
            val nm = jsTrim(orEmpty(x["n"])).ifEmpty { "Mașina mea" }
            val k = findCar(cars, nm) ?: JsonObject(mapOf("id" to s(newId()), "n" to s(nm))).also { cars.add(it) }
            JsonObject(x + mapOf("car" to k["id"]!!, "n" to k["n"]!!))
        }
        return JsonObject(state + mapOf("cars" to JsonArray(cars), "items" to JsonArray(out)))
    }

    /**
     * `saveCar()` din q3a: [id] gol sau null = mașină nouă. Numele se taie la spații și la 30 de caractere; gol sau deja luat (după `normC`) = mesajul site-ului.
     * Redenumirea schimbă și `n` pe termenele mașinii. Id necunoscut: nu se schimbă nimic, dar e tot „Salvat” (ca `if(k){…}` pe site). Cine apelează scrie starea.
     * shortcut: limita FREE_CARS (`editCar`) rămâne deschisă, ca celelalte limite gratuite; etapa 6.
     */
    fun saveCar(state: JsonObject, id: String?, name: String, newId: () -> String = { uid() }): Saved {
        val nm = jsTrim(name).take(30)
        if (nm.isEmpty()) return Saved.Err("Completează numărul sau numele")
        val cars = ((state["cars"] as? JsonArray) ?: JsonArray(emptyList())).toMutableList()
        val d = findCar(cars, nm)
        if (d != null && text(d["id"]) != id) return Saved.Err("Ai deja o mașină cu acest nume")
        var items = state["items"]
        val out: String
        if (!id.isNullOrEmpty()) {
            out = id
            val i = cars.indexOfFirst { text((it as? JsonObject)?.get("id")) == id }
            if (i >= 0) {
                cars[i] = JsonObject((cars[i] as JsonObject) + ("n" to s(nm)))
                items = (items as? JsonArray)?.let { a -> JsonArray(a.map { e -> if (e is JsonObject && text(e["car"]) == id) JsonObject(e + ("n" to s(nm))) else e }) } ?: items
            }
        } else { out = newId(); cars.add(JsonObject(mapOf("id" to s(out), "n" to s(nm)))) }
        return Saved.Ok(JsonObject(state + mapOf("cars" to JsonArray(cars)) + (if (items != null) mapOf("items" to items) else emptyMap())), out)
    }

    /** Câte termene au `car == id` (numărul din „Apasă din nou ca să ștergi mașina și cele N termene”). */
    fun carItems(state: JsonObject, id: String): Int = (state["items"] as? JsonArray)?.count { text((it as? JsonObject)?.get("car")) == id } ?: 0

    /** `delCar()` din q3a: scoate mașina și toate termenele ei; aceeași stare dacă id-ul nu există. Cine apelează scrie starea. */
    fun delCar(state: JsonObject, id: String): JsonObject {
        val cars = state["cars"] as? JsonArray ?: return state
        if (cars.none { text((it as? JsonObject)?.get("id")) == id } && carItems(state, id) == 0) return state
        val items = (state["items"] as? JsonArray)?.let { a -> JsonArray(a.filter { text((it as? JsonObject)?.get("car")) != id }) }
        return JsonObject(state + mapOf("cars" to JsonArray(cars.filter { text((it as? JsonObject)?.get("id")) != id })) + (if (items != null) mapOf("items" to items) else emptyMap()))
    }

    /**
     * `fisPack()` din q3c: termenele fiscale obișnuite (impozit local pe 31 martie, declarația unică pe 25 mai, rata a doua pe 30 septembrie) care lipsesc din grupul „Taxe”.
     * `nextOcc`: anul acesta, sau cel viitor dacă data a trecut. Întoarce starea și câte s-au adăugat. Cine apelează scrie starea.
     */
    fun fisPack(state: JsonObject, today: LocalDate, newId: () -> String = { uid() }): Pair<JsonObject, Int> {
        val items = ((state["items"] as? JsonArray) ?: JsonArray(emptyList())).toMutableList()
        var n = 0
        listOf(Triple("imp", 3, 31), Triple("du", 5, 25), Triple("imp2", 9, 30)).forEach { (t, mo, day) ->
            if (items.any { val x = it as? JsonObject; x != null && text(x["g"]) == "fis" && text(x["t"]) == t }) return@forEach
            var d = LocalDate.of(today.year, mo, day); if (d.isBefore(today)) d = d.plusYears(1)
            items.add(JsonObject(linkedMapOf(
                "id" to s(newId()), "g" to s("fis"), "t" to s(t), "n" to s(""), "d" to s(d.toString()), "rep" to JsonPrimitive(12), "auto" to JsonPrimitive(false),
                "ad" to JsonPrimitive(day), "note" to s(""), "sh" to JsonPrimitive(false), "p" to JsonNull)))
            n++
        }
        return JsonObject(state + ("items" to JsonArray(items))) to n
    }

    /** Obiectul `cur` cu care se deschide foaia: `editItem()` cu `FIL`=[group] (orice alt text = „Altceva”), apoi `setT(type)` dacă tipul diferă. */
    fun draftNew(group: String, type: String?, today: LocalDate): JsonObject {
        val g = if (group in GORD) group else "sub"
        val m = linkedMapOf<String, JsonElement>()
        fun put(vararg kv: Pair<String, JsonElement>) = kv.forEach { m[it.first] = it.second }
        when {
            g == "sub" -> put("g" to s("sub"), "t" to s("sub"), "e" to s("📦"), "n" to s(""), "p" to s(""), "c" to s("m"), "d" to s(today.plusDays(30).toString()), "rep" to JsonPrimitive(0), "note" to s(""))
            g == "auto" -> put("g" to s("auto"), "t" to s("itp"), "n" to s(""), "d" to s(""), "rep" to JsonPrimitive(24), "note" to s(""))
            g == "per" -> put("g" to s("per"), "t" to s("zi"), "n" to s(""), "d" to s(""), "rep" to JsonPrimitive(12), "auto" to JsonPrimitive(true), "note" to s(""))
            else -> put("g" to s(g), "t" to s(XT.getValue(g)[0].first), "n" to s(""), "d" to s(""), "rep" to JsonPrimitive(XT.getValue(g)[0].second), "note" to s(""), "p" to s(""))
        }
        if (type != null && type != text(m["t"])) {
            val r = (XT[g] ?: (if (g == "auto") AT else PT)).firstOrNull { it.first == type }?.second ?: 0
            put("t" to s(type), "rep" to JsonPrimitive(r), "auto" to JsonPrimitive(g == "per" && r > 0))
        }
        return JsonObject(m)
    }

    /** `editItem(id)`: copia elementului, cu toate cheile lui. */
    fun draftEdit(state: JsonObject, id: String): JsonObject? =
        (state["items"] as? JsonArray)?.firstOrNull { text((it as? JsonObject)?.get("id")) == id } as? JsonObject

    /**
     * `saveItem(ed)` final. `ed` = [draft] are `id`. [today] ține locul lui `td()`. Cine apelează scrie starea (`save()`, inclusiv `at`).
     * shortcut: limitele (FREE_ITEMS, FREE_CARS) și gate() nu se aplică; accesul îl decide serverul (etapa 6). Scrie ce scrie site-ul unui utilizator gratuit: `can()` fals, deci fără `rd`, `kmi`/`kml`; costul pe auto (`item_history`) e deschis tuturor, ca istoricul.
     * Nu reproduce mutarea lui `x.sp`/`x.cat`/câmpurile q8a pe un element existent când validarea pică (site-ul o face fără să salveze mesajul de succes).
     */
    fun save(state: JsonObject, draft: JsonObject, today: LocalDate, newId: () -> String): Saved {
        val c = draft
        val g = text(c["g"]); val t = text(c["t"])
        val ed = Agenda.truthy(c["id"])
        // q8a: sfârșitul probei
        if (g == "sub" && Agenda.truthy(c["tr"]) && !Agenda.okDate(text(c["tr"]) ?: "")) return Saved.Err("Alege data la care se termină proba")
        // q3c: validări
        val d = text(c["d"])
        if (!Agenda.okDate(d)) return Saved.Err(if (t == "cb") "Alege luna și anul" else "Alege o dată validă")
        var p = 0.0
        if (g == "sub") { p = parseFloat(c["p"]); if (jsTrim(orEmpty(c["n"])).isEmpty() || !(p >= 0)) return Saved.Err("Completează numele și prețul") }
        if ((g == "per" || (t != null && Regex("x[a-z]").matches(t))) && jsTrim(orEmpty(c["n"])).isEmpty()) return Saved.Err("Completează un nume")
        val cars = ((state["cars"] as? JsonArray) ?: JsonArray(emptyList())).toMutableList()
        var name = orEmpty(c["n"]); var carRef = c["car"]
        if (g == "auto") {
            if (text(carRef) == "new" || carOf(cars, carRef) == null) {
                val nm = jsTrim(name); if (nm.isEmpty()) return Saved.Err("Completează numărul sau numele mașinii")
                val k = findCar(cars, nm) ?: JsonObject(mapOf("id" to s(newId()), "n" to s(nm.take(30)))).also { cars.add(it) }
                carRef = k["id"]
            }
            name = orEmpty(carOf(cars, carRef)?.get("n"))
        }
        // q3c: obiectul `o` (null = `undefined`, cheia nu se scrie)
        val o = linkedMapOf<String, JsonElement?>("g" to c["g"], "t" to c["t"], "n" to s(jsTrim(name)), "d" to c["d"], "note" to s(jsTrim(orEmpty(c["note"]))), "sh" to JsonPrimitive(Agenda.truthy(c["sh"]) && g != "sub"))
        val day = d!!.takeLast(2).toInt()
        fun price(): JsonElement { val q = parseFloat(c["p"]); return if (q >= 0) num(round2(q)) else JsonNull }
        if (g == "sub") {
            o["e"] = if (Agenda.truthy(c["e"])) c["e"] else s("📦"); o["p"] = num(p); o["c"] = if (Agenda.truthy(c["c"])) c["c"] else s("m"); o["ad"] = JsonPrimitive(day)
        } else if (g != null && XT.containsKey(g)) {
            o["rep"] = if (g == "fac") JsonPrimitive(1) else num(plus(c["rep"]).let { if (it.isNaN()) 0.0 else it }); o["auto"] = JsonPrimitive(false); o["ad"] = JsonPrimitive(day); o["p"] = price()
        } else {
            val rep = plus(c["rep"]).let { if (it.isNaN()) 0.0 else it }
            o["rep"] = num(rep); val auto = g == "per" && rep > 0; o["auto"] = JsonPrimitive(auto)
            if (auto) o["ad"] = JsonPrimitive(day)
            if (g == "auto") { o["car"] = carRef; o["p"] = price() }  // `rd`, `kmi`/`kml` cer can(): nu se scriu pentru utilizatorul gratuit
        }
        // q3c: scriere
        val items = (state["items"] as? JsonArray ?: JsonArray(emptyList())).toMutableList()
        var stateOut = state
        val x: MutableMap<String, JsonElement>; val idx: Int
        if (ed) {
            idx = items.indexOfFirst { same((it as? JsonObject)?.get("id"), c["id"]) }
            if (idx < 0) return Saved.Err("")
            val old = items[idx] as JsonObject; x = old.toMutableMap()
            if (text(old["g"]) == "sub" && g == "sub" && old.containsKey("p")) { val a = plus(old["p"]); if (a != p) {
                val ph = (old["ph"] as? JsonArray ?: JsonArray(emptyList())) + JsonObject(mapOf("d" to s(today.toString()), "p" to num(a)))
                x["ph"] = JsonArray(ph.takeLast(12)) } }
            o.forEach { (k, v) -> if (v == null) x.remove(k) else x[k] = v }
            x.remove("ex")
        } else {
            idx = items.size; x = linkedMapOf<String, JsonElement>("id" to s(newId()))
            o.forEach { (k, v) -> if (v != null) x[k] = v }
            if (g == "sub") x["uc"] = s(today.toString())
            if (Agenda.truthy(state["stats"])) {
                val st = state["st"] as? JsonObject ?: JsonObject(emptyMap())
                stateOut = JsonObject(stateOut + ("st" to JsonObject(st + ("adds" to num((plus(st["adds"]).let { if (it.isNaN() || it == 0.0) 0.0 else it }) + 1)))))
            }
        }
        // q8a: câmpurile păstrate, `cr`, `fr` pe mașină
        val cu = if (g == "sub") (if (Agenda.truthy(c["cu"])) c["cu"] else s("RON")) else null
        val dur = plus(c["dur"])
        val keep = linkedMapOf<String, JsonElement?>(
            "cu" to cu,
            "pa" to if (g == "sub" && Agenda.truthy(c["cu"]) && text(c["cu"]) != "RON") c["pa"] else null,
            "tr" to if (g == "sub" && Agenda.truthy(c["tr"])) c["tr"] else null,
            "fr" to if (g == "auto" && Agenda.okDate(text(c["fr"]) ?: "")) c["fr"] else null,
            "dur" to if (g == "auto" && t == "rov" && !dur.isNaN() && dur != 0.0) num(dur) else null,
            "old" to if (g == "doc" && t == "ci") JsonPrimitive(Agenda.truthy(c["old"])) else null,
            "mu" to JsonPrimitive(Agenda.truthy(c["mu"])))
        keep.forEach { (k, v) -> if (v == null || (v is JsonPrimitive && v !is JsonNull && !v.isString && v.content == "false") || (v is JsonPrimitive && v.isString && v.content == "") ) x.remove(k) else x[k] = v }
        if (text(x["g"]) == "sub" && text(x["cu"]) == "RON") x.remove("cu")
        if (!ed && !Agenda.truthy(x["cr"])) x["cr"] = s(today.toString())
        if (text(x["g"]) == "auto" && Agenda.truthy(x["fr"])) {
            val k = carOf(cars, x["car"]); if (k != null && !Agenda.truthy(k["fr"])) cars[cars.indexOf(k)] = JsonObject(k + ("fr" to x["fr"]!!))
        }
        // q8j: categoria; q8i: Special
        if (g == "sub" && text(x["g"]) == "sub") { val cat = orEmpty(c["cat"]); if (cat.isNotEmpty()) x["cat"] = s(cat) else x.remove("cat") }
        if (g != "sub" && !Agenda.truthy(c["ex"])) {
            val v = c["sp"]; val sp = v == JsonPrimitive(true) || (v == null && g == "per" && t in SPT)
            val def = text(x["g"]) == "per" && text(x["t"]) in SPT
            if (sp == def) x.remove("sp") else x["sp"] = JsonPrimitive(sp)
        }
        val item = JsonObject(x)
        if (idx < items.size) items[idx] = item else items.add(item)
        return Saved.Ok(JsonObject(stateOut + mapOf("cars" to JsonArray(cars), "items" to JsonArray(items))), text(x["id"])!!)
    }

    /** `delItem` final (q3b + q8h): scoate toate elementele cu [id]; întoarce și poziția și elementul pentru „Anulează”. */
    fun remove(state: JsonObject, id: String): Pair<JsonObject, Pair<Int, JsonObject>?> {
        val items = state["items"] as? JsonArray ?: return state to null
        val i = items.indexOfFirst { text((it as? JsonObject)?.get("id")) == id }
        if (i < 0) return state to null
        return JsonObject(state + ("items" to JsonArray(items.filter { text((it as? JsonObject)?.get("id")) != id }))) to (i to (items[i] as JsonObject))
    }

    /** „Anulează” din q8h: pune elementul înapoi la [pos] (limitat la lungime), doar dacă nu există deja unul cu același id. */
    fun restore(state: JsonObject, pos: Int, item: JsonObject): JsonObject {
        val items = (state["items"] as? JsonArray ?: JsonArray(emptyList())).toMutableList()
        if (items.any { same((it as? JsonObject)?.get("id"), item["id"]) }) return state
        items.add(Math.min(pos, items.size), item)
        return JsonObject(state + ("items" to JsonArray(items)))
    }
}
