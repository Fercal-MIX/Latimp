package ro.latimp.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Acțiunile cardului, portate din lanțul final al site-ului: `renew` (q3c, apoi învelitoarele q8h, q8i, q9w), Smart Snooze (q9w),
 * `itpCalc`, `fxApply` (q8a) și butonul principal al cardului (card() cu învelitorile lui și cardMore din q9y). Ziua și ora vin ca parametri.
 */
object Actions {
    sealed interface Renewed {
        data class Moved(val state: JsonObject, val d: String) : Renewed
        data class Removed(val state: JsonObject) : Renewed
        /** „Am reînnoit” pe un termen fără repetare: site-ul deschide editarea; [state] are obiceiul (`hab`) și clipa liniștită, scrise înainte, ca pe site. */
        data class OpenEdit(val state: JsonObject) : Renewed
        /** Nimic de făcut (termen negăsit, abonament, termen personal care se repetă); [state] are totuși `hab` și `peakM`, ca pe site. */
        data class NoOp(val state: JsonObject) : Renewed
    }
    data class SnoozeOpt(val label: String, val until: String)
    enum class Primary { DONE, PAID, RENEWED, MADE, DETAILS, SOLVE, CELEBRATE, GIFT, PERSON, SNOOZE, EDIT }

    private val text = ItemRules::text
    private val plus = ItemRules::plus
    private val DATE = Regex("""\d+-\d+-\d+""")
    private const val DAY = 86_400_000L
    private val XT_GROUPS = setOf("fac", "casa", "san", "doc", "fis")
    private val SPT = setOf("zi", "onom", "anv", "ev")
    private val PDT = setOf("zi", "onom", "anv")

    // `pd`, dar `null` pentru ce nu e o dată (în JS ar fi Invalid Date, cu NaN peste tot)
    private fun pd(s: String?): LocalDate? = s?.takeIf { DATE.matches(it) }?.let { Agenda.pd(it) }
    private fun left(d: JsonElement?, today: LocalDate): Double = pd(text(d))?.let { ChronoUnit.DAYS.between(today, it).toDouble() } ?: Double.NaN
    private fun items(state: JsonObject) = state["items"] as? JsonArray ?: JsonArray(emptyList())
    private fun idOf(e: JsonElement) = text((e as? JsonObject)?.get("id"))
    private fun withItem(state: JsonObject, i: Int, x: JsonObject): JsonObject =
        JsonObject(state + ("items" to JsonArray(items(state).toMutableList().also { it[i] = x })))
    private fun JsonObject.put(vararg kv: Pair<String, JsonElement>) = JsonObject(this + kv)
    private fun s(v: String) = JsonPrimitive(v)
    private fun n(d: Double) = ItemRules.num(d)

    // ---- renew ----

    fun renew(state: JsonObject, id: String, today: LocalDate, now: LocalDateTime): Renewed {
        val st = habRec(state, now) // q9w: înainte de orice decizie
        val i = items(st).indexOfFirst { idOf(it) == id }
        if (i < 0) return Renewed.NoOp(peak(st, today))
        val x = items(st)[i] as JsonObject
        val g = text(x["g"])
        val after: JsonObject; var moved: String? = null
        if (g == "auto" || g in XT_GROUPS) {
            val step = if (g == "fac") 1.0 else plus(x["rep"]).let { if (it.isNaN()) 0.0 else it }
            if (step <= 0) return Renewed.OpenEdit(peak(st, today))
            val d = nextDate(x, g == "fac", step.toInt(), today) ?: return Renewed.NoOp(peak(st, today))
            val cars = st["cars"] as? JsonArray ?: JsonArray(emptyList())
            val car = cars.firstOrNull { it is JsonObject && text(it["id"]) == text(x["car"]) } as? JsonObject
            val carKm = plus(car?.get("km")).takeIf { it != 0.0 && !it.isNaN() }
            val entry = buildMap<String, JsonElement> {
                x["d"]?.let { put("d", it) }
                put("p", plus(x["p"]).let { if (it > 0) n(it) else JsonNull })
                put("km", (if (g == "auto") carKm else null)?.let { n(it) } ?: JsonNull)
            }
            var nx = x.put("hist" to JsonArray(((x["hist"] as? JsonArray).orEmpty() + JsonObject(entry)).takeLast(20)))
            (x["ss"] as? JsonArray)?.let { ss -> nx = nx.put("ss" to JsonArray(ss.map { if (it is JsonObject) it.put("dn" to JsonPrimitive(false)) else it })) }
            nx = nx.put("d" to s(d.toString()))
            if (g == "auto" && Agenda.truthy(x["kmi"]) && carKm != null) nx = nx.put("kml" to n(carKm))
            after = withItem(st, i, nx); moved = d.toString()
        } else if (g == "per" && !Agenda.truthy(x["auto"])) {
            after = JsonObject(st + ("items" to JsonArray(items(st).filterIndexed { k, _ -> k != i })))
        } else return Renewed.NoOp(peak(st, today))
        val done = peak(after, today)
        return moved?.let { Renewed.Moved(done, it) } ?: Renewed.Removed(done)
    }

    // data următoare: q3c `renew`; `fac` merge din luna termenului pe ziua `ad`, până trece de azi
    private fun nextDate(x: JsonObject, fac: Boolean, step: Int, today: LocalDate): LocalDate? {
        val d0 = pd(text(x["d"]))
        val ad = plus(x["ad"]).let { if (it.isNaN()) 0 else it.toInt() }
        if (fac) {
            d0 ?: return null // site-ul ar scrie „NaN-NaN-NaN”; formularul nu lasă un astfel de termen
            var d = Agenda.addMonths(d0, 1, if (ad != 0) ad else d0.dayOfMonth)
            var i = 0
            while (d < today && i < 120) { d = Agenda.addMonths(d, 1, if (ad != 0) ad else d.dayOfMonth); i++ }
            return d
        }
        val b = if (d0 != null && d0 >= today) d0 else today
        return Agenda.addMonths(b, step, b.dayOfMonth)
    }

    // `habRec` din q9w: (ziua săptămânii, ora) la fiecare „Gata”, ultimele 40
    internal fun habRec(state: JsonObject, now: LocalDateTime): JsonObject {
        val e: JsonElement = JsonArray(listOf(n((now.dayOfWeek.value % 7).toDouble()), n(now.hour.toDouble())))
        return state.put("hab" to JsonArray(((state["hab"] as? JsonArray).orEmpty() + listOf(e)).takeLast(40))) // `+ e` ar lipi elementele lui e (JsonArray e iterabil)
    }

    // `peakCheck` din q8h: când nu mai e nimic deschis luna asta, se notează luna (o dată pe lună); fără animație
    private fun peak(state: JsonObject, today: LocalDate): JsonObject {
        val mk = today.toString().take(7)
        if (text(state["peakM"]) == mk) return state
        val end = today.withDayOfMonth(today.lengthOfMonth())
        val open = items(state).any { e ->
            val x = e as? JsonObject ?: return@any false
            val d = text(x["d"])
            !Agenda.isEx(x) && Agenda.okDate(d) && !Agenda.truthy(x["k"]) && pd(d)!! <= end && (text(x["g"]) == "auto" || text(x["g"]) in XT_GROUPS)
        }
        return if (open) state else state.put("peakM" to s(mk))
    }

    // ---- Smart Snooze ----

    /** `DZ` din q9w: numele zilelor, de la duminică (ca `Date.getDay()`). */
    val DZ = listOf("duminică", "luni", "marți", "miercuri", "joi", "vineri", "sâmbătă")
    private val HM = Regex("""([01]\d|2[0-3]):[0-5]\d""")
    private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    // shortcut: intrările `hab` cu ziua în afara 0..6 se ignoră (site-ul ar lăsa NaN în numărătoare); datele vin doar din `habRec`
    /** `habit()` din q9w: (ziua săptămânii, ora, numărul de intrări `hab`); ziua 0 = duminică. */
    fun habit(state: JsonObject): Triple<Int, Int, Int> {
        val h = (state["hab"] as? JsonArray).orEmpty().mapNotNull { a ->
            val p = (a as? JsonArray)?.takeIf { it.size == 2 } ?: return@mapNotNull null
            plus(p[0]).toInt().takeIf { it in 0..6 }?.let { d -> plus(p[1]).takeIf { it in 0.0..23.0 }?.let { d to it } }
        }
        if (h.size < 3) return Triple(6, 10, h.size)
        val c = IntArray(7).also { c -> h.forEach { c[it.first]++ } }
        val d = c.indexOf(c.max())
        val hs = h.filter { it.first == d }.map { it.second }.sorted()
        return Triple(d, hs[hs.size / 2].toInt(), h.size)
    }
    private fun hm2(v: Int) = v.toString().padStart(2, '0')

    /** `snzOpts`: cel mult 4 momente, în ordine cronologică; [now] e ora locală din [zone]. */
    fun snoozeOptions(state: JsonObject, id: String, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): List<SnoozeOpt> {
        val x = items(state).firstOrNull { idOf(it) == id } as? JsonObject ?: return emptyList()
        val due0 = pd(text(x["d"])) ?: return emptyList()
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        val nowMs = ms(now)
        val dueMs = due0.atStartOfDay(zone).toInstant().toEpochMilli() + DAY - 1
        val hm = (text((state["nt"] as? JsonObject)?.get("h"))?.takeIf { HM.matches(it) } ?: "09:00").split(":").map { it.toInt() }
        val (hh, mm) = hm
        val hab = habit(state)
        val o = mutableListOf<Pair<Long, String>>()
        fun add(t: LocalDateTime, label: String) {
            val m = ms(t)
            if (m > nowMs + 30 * 60000 && m <= maxOf(dueMs, nowMs + DAY) && o.none { Math.abs(it.first - m) < 3_600_000 }) o += m to label
        }
        val day = now.toLocalDate()
        if (now.hour < 20) add(day.atStartOfDay().plusHours(now.hour + 3L), "Peste 3 ore")
        add(day.plusDays(1).atTime(hh, mm), "Mâine, " + hm2(hh) + ":" + hm2(mm))
        run {
            val base = day.atTime(hab.second, 0)
            var k = (hab.first - day.dayOfWeek.value % 7 + 7) % 7
            if (k == 0 && ms(base) <= nowMs) k = 7
            add(base.plusDays(k.toLong()), (if (k == 1) "Mâine" else DZ[hab.first].replaceFirstChar { it.uppercase() }) + ", " + hm2(hab.second) + ":00")
        }
        add(Instant.ofEpochMilli(due0.atStartOfDay(zone).toInstant().toEpochMilli() - DAY).atZone(zone).toLocalDate().atTime(hh, mm), "Cu o zi înainte de termen")
        return o.sortedBy { it.first }.map { SnoozeOpt(it.second, ISO.format(Instant.ofEpochMilli(it.first))) }
    }

    /** `snzSet`: termenul iese din „De rezolvat curând” până la [opt]; numără amânările (`snc`). */
    fun snooze(state: JsonObject, id: String, opt: SnoozeOpt): JsonObject {
        val i = items(state).indexOfFirst { idOf(it) == id }
        if (i < 0) return state
        val x = items(state)[i] as JsonObject
        val c = plus(x["snc"]).let { if (it.isNaN()) 0.0 else it }
        return withItem(state, i, x.put("snz" to s(opt.until), "snc" to n(c + 1)))
    }

    // ---- ITP și curs valutar ----

    /**
     * `itpCalc`: data următorului ITP din prima înmatriculare, după pragurile din [rl] (`Config.rl`); „” pentru o dată invalidă.
     * shortcut: vârsta se numără în zile/365,25, nu în milisecunde; diferă de site doar cu o oră de schimbare a orei, la exact 12 ani.
     */
    fun itpCalc(firstReg: String, today: LocalDate, rl: JsonObject): String {
        if (!Agenda.okDate(firstReg)) return ""
        val r = rl["itp"] as? JsonObject
        fun v(k: String, dflt: Double) = itpNum(r, k, dflt)
        val f = Agenda.pd(firstReg)
        var d = Agenda.addMonths(f, v("first", 36.0).toInt(), f.dayOfMonth)
        var i = 0
        while (d < today && i < 80) {
            val age = ChronoUnit.DAYS.between(f, d) / 365.25
            d = Agenda.addMonths(d, (if (age >= v("oldAge", 12.0)) v("old", 12.0) else v("next", 24.0)).toInt(), f.dayOfMonth); i++
        }
        return d.toString()
    }

    /** `+R.k||dflt` din q8a. */
    private fun itpNum(r: JsonObject?, k: String, dflt: Double) = plus(r?.get(k)).let { if (it.isNaN() || it == 0.0) dflt else it }

    // ---- foaia de editare: ITP, rovinietă, onomastici (q8a, q3c) ----

    /**
     * `itpGo` (q8a), partea de ciornă: [fr] = prima înmatriculare. `null` = data nu e validă (site-ul spune „Alege data primei înmatriculări” și nu schimbă nimic).
     * Altfel ciorna primește `fr`, `d` = [itpCalc] și `rep` (12 de la vârsta `oldAge`, altfel 24). Scrierea pe mașină: [ItemRules.setCarField].
     * shortcut: vârsta în zile/365,25, ca în [itpCalc].
     */
    fun itpGo(draft: JsonObject, fr: String, today: LocalDate, rl: JsonObject): JsonObject? {
        if (!Agenda.okDate(fr)) return null
        val age = ChronoUnit.DAYS.between(Agenda.pd(fr), today) / 365.25
        return draft.put("fr" to s(fr), "d" to s(itpCalc(fr, today, rl)), "rep" to n(if (age >= itpNum(rl["itp"] as? JsonObject, "oldAge", 12.0)) 12.0 else 24.0))
    }

    /** `rovDur` (q8a): [v] = durata aleasă (zile; 0 = „Aleg eu data”). De la 365 se repetă anual; mai scurt nu se repetă, iar la un termen nou sau fără dată valabilă data devine azi + [v] zile. */
    fun rovDur(draft: JsonObject, v: Int, today: LocalDate): JsonObject {
        val m = draft.put("dur" to n(v.toDouble()), "rep" to n(if (v >= 365) 12.0 else 0.0))
        return if (v >= 365 || (Agenda.truthy(draft["id"]) && Agenda.okDate(text(draft["d"]) ?: ""))) m else m.put("d" to s(today.plusDays(v.toLong()).toString()))
    }

    /** `autoExtra` (q8a) pentru rovinietă: ce arată câmpurile „Durata rovinietei”, „Norma Euro” și nota de preț. [car] = mașina ciornei (sau `null`). */
    class RovView(val dur: String, val eu: String, val note: String, val price: Double?, val durLabel: String, val priceFrom: String?)

    fun rovView(c: JsonObject, car: JsonObject?, rl: JsonObject): RovView {
        val r = rl["rov"] as? JsonObject
        val eu = if (c.containsKey("eu")) text(c["eu"]) ?: "" else text(car?.get("eu"))?.takeIf { it.isNotEmpty() } ?: ""
        val dd = plus(c["dur"]).let { if (it.isNaN() || it == 0.0) 365.0 else it }
        val key = if (dd == Math.rint(dd)) dd.toLong().toString() else dd.toString()
        val pt = if (dd == 365.0) r?.get("p12") else (r?.get("p") as? JsonObject)?.get(key)
        val p = plus((pt as? JsonObject)?.get(eu)).takeIf { !it.isNaN() && it != 0.0 }
        val dl = (r?.get("dur") as? JsonArray)?.firstOrNull { plus((it as? JsonArray)?.getOrNull(0)) == dd }?.let { text((it as JsonArray).getOrNull(1)) } ?: "12 luni"
        val dur = c["dur"].let { if (Agenda.truthy(it)) text(it) ?: "0" else "0" }
        return RovView(dur, eu, text(r?.get("note")) ?: "", p, dl, text(r?.get("pv"))?.takeIf { it.isNotEmpty() })
    }

    /** `c.fr||k.fr||""`: prima înmatriculare arătată în câmp. */
    fun frShown(c: JsonObject, car: JsonObject?): String = text(c["fr"])?.takeIf { it.isNotEmpty() } ?: text(car?.get("fr")) ?: ""

    /** `onomPick(i)` (q3c): sfântul [i] din [Config.onom]. `null` = indice necunoscut (nimic nu se schimbă). */
    fun onomPick(draft: JsonObject, i: Int, today: LocalDate): JsonObject? {
        val o = Config.onom.getOrNull(i) ?: return null
        val x = LocalDate.of(today.year, o.month + 1, o.day).let { if (it < today) it.plusYears(1) else it }
        val m = draft.put("d" to s(x.toString()), "rep" to n(12.0), "auto" to JsonPrimitive(true))
        return if (ItemRules.isBlank(draft["n"])) m.put("n" to s(o.name.substringBefore(","))) else m
    }

    /** `fxApply`: recalculează prețul în lei al abonamentelor în valută; aceeași stare dacă nu se schimbă nimic. */
    fun fxApply(state: JsonObject, fx: JsonObject?, rl: JsonObject): JsonObject {
        var changed = false
        val out = items(state).map { e ->
            val x = e as? JsonObject ?: return@map e
            val cu = text(x["cu"])
            val pa = plus(x["pa"])
            if (text(x["g"]) != "sub" || cu.isNullOrEmpty() || cu == "RON" || !(pa > 0)) return@map e
            val r = Config.fxRate(cu, fx, rl)
            if (r == 0.0) return@map e
            val p = ItemRules.round(pa * r * 100) / 100
            if (p == plus(x["p"])) e else { changed = true; x.put("p" to n(p)) }
        }
        return if (changed) JsonObject(state + ("items" to JsonArray(out))) else state
    }

    // ---- butonul principal al cardului ----

    /**
     * Prima acțiune fără clasa „g” din `.acts`, cum o alege `cardMore` (q9y): Rezolvă (q9w), Am sărbătorit (q8i), butonul grupului (q3c), Idei de cadou, Fișa;
     * dacă toate sunt „g”, prima: Amână (q9w) sau Editează. [maxT] e `mT(x)` al unui utilizator gratuit (`Agenda.maxT`).
     * shortcut: ghidurile din serverul de conținut (`content.rules.guides`) lipsesc până la etapa 3.
     */
    /** `spOn` (q8i): elementul are momentul special (steaua, „Am sărbătorit”). */
    fun spOn(x: JsonObject): Boolean = x["sp"].let { it == JsonPrimitive(true) || (it == null && text(x["g"]) == "per" && text(x["t"]) in SPT) }

    fun primaryAction(x: JsonObject, today: LocalDate, maxT: Int): Primary {
        val g = text(x["g"]); val t = text(x["t"]); val ex = Agenda.isEx(x); val auto = Agenda.truthy(x["auto"])
        val n = left(x["d"], today)
        if (!ex && t in Config.guideTypes) return Primary.SOLVE
        if (!ex && spOn(x) && g == "per" && auto && !(Agenda.truthy(x["spd"]) && text(x["spd"]) == text(x["d"])) && n <= 1) return Primary.CELEBRATE
        when {
            g == "sub" -> return Primary.DETAILS
            g == "auto" || g in XT_GROUPS -> return when (g) { "fac", "fis" -> Primary.PAID; "casa", "san" -> Primary.MADE; else -> Primary.RENEWED }
            !auto -> return Primary.DONE
        }
        if (g == "per" && t in PDT && n >= 0 && n <= 21) return Primary.GIFT // shortcut: „Idei de cadou” (Timp liber) apare la etapa 5
        if (g == "per" && t in PDT && text(x["n"])?.isNotBlank() == true) return Primary.PERSON
        return if (!ex && n >= 0 && n <= maxOf(1, maxT)) Primary.SNOOZE else Primary.EDIT
    }
}
