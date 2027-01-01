package ro.latimp.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.TreeMap
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Programul memento-urilor, portat din lanțul final al site-ului: `remPlan` (q7p, învelit în q7x, q8a, q8b, q8c, q8e, q9w), `remDays` (q5c, q8a), `remAt`, `ntSet` (q5c),
 * pauza și istoricul (q5f). Textele (ro sau en, după `state.lang`) se fac aici fiindcă programul pleacă și la server. Verificat cu `reminder-cases.json`, generat din codul site-ului.
 * shortcut: funcțiile Control (`reminders_extra`, `weekly_summary`, `custom_reminder`) sunt deschise tuturor de lansarea gratuită; `can()` vine la etapa 6.
 * shortcut: memento-urile probei Control (q8e, `ACX()`) lipsesc, au nevoie de accesul de pe server; vin la etapa 6.
 */
object Reminders {
    /** Un termen din spatele unui memento. [late] = „adăugat prea aproape”: memento-ul lui a trecut deja, așa că programul pune unul la următoarea oră, din nou la fiecare refacere. */
    data class Item(val id: String, val due: String, val late: Boolean = false)

    /** [items] e gol la mesajele care nu sunt despre data unui termen (rezumate, probă, buletin vechi, abonament, test). [late] = toate termenele din el sunt târzii. */
    data class Reminder(val at: Instant, val title: String, val body: String, val tag: String, val late: Boolean = false, val items: List<Item> = emptyList())
    data class Banner(val title: String, val body: String)

    private class Entry(val x: JsonObject, val due: LocalDate, val k: Int, val late: Boolean)

    private const val MAX = 200
    private const val WINDOW_DAYS = 60L
    private val HM = Regex("""([01]\d|2[0-3]):[0-5]\d""")
    private val ITEM = Regex("~([A-Za-z0-9_-]{3,40})")
    private val NT0 by lazy { LtState.fresh()["nt"] as JsonObject }
    // `nice` și `MONL`: scrise aici, fiindcă formatele din `java.time` diferă între versiunile de Android
    private val SHORT_RO = listOf("ian.", "feb.", "mar.", "apr.", "mai", "iun.", "iul.", "aug.", "sept.", "oct.", "nov.", "dec.")
    private val SHORT_EN = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sept", "Oct", "Nov", "Dec")
    private val LONG_RO = listOf("ianuarie", "februarie", "martie", "aprilie", "mai", "iunie", "iulie", "august", "septembrie", "octombrie", "noiembrie", "decembrie")
    private val LONG_EN = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

    private fun text(x: JsonObject, k: String) = ItemRules.text(x[k])
    private fun on(x: JsonObject, k: String) = Agenda.truthy(x[k])
    /** `x!==false` din JS. */
    private fun notOff(e: JsonElement?) = !(e is JsonPrimitive && !e.isString && e.content == "false")
    private fun nt(state: JsonObject) = state["nt"] as? JsonObject ?: NT0
    private fun items(state: JsonObject) = (state["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    private fun date(x: JsonObject, k: String = "d"): LocalDate? = text(x, k)?.takeIf { Agenda.okDate(it) }?.let(Agenda::pd)
    /** Limba memento-urilor: cea a aplicației (`S.lang`). */
    fun english(state: JsonObject) = text(state, "lang") == "en"
    /** `nice`: „17 dec.”. */
    fun short(d: LocalDate, en: Boolean) = "${d.dayOfMonth} ${(if (en) SHORT_EN else SHORT_RO)[d.monthValue - 1]}"
    /** `ntH`: ora memento-urilor; una stricată devine 09:00. */
    fun hour(state: JsonObject): LocalTime = LocalTime.parse(text(nt(state), "h")?.takeIf { HM.matches(it) } ?: "09:00")
    /** `Math.max(min,Math.min(max,Math.round(v)||or))`. */
    private fun clamp(v: Double, or: Int, min: Int, max: Int): Int =
        ItemRules.round(v).let { if (it.isNaN() || it == 0.0) or.toDouble() else it }.coerceIn(min.toDouble(), max.toDouble()).toInt()

    /** Id-ul termenului din eticheta memento-ului, ca în q9n; `null` la mesajele fără termen. */
    fun itemId(tag: String): String? = ITEM.find(tag)?.groupValues?.get(1)

    /** `remDays` final: cu câte zile înainte vin memento-urile lui [item] (`null` = setările generale) și dacă repetările nu au încăput toate (`RCUT`). */
    fun days(state: JsonObject, item: JsonObject?, rl: JsonObject): Pair<List<Int>, Boolean> {
        val nt = nt(state)
        val rd = item?.get("rd")?.takeUnless { it is JsonNull || it == JsonPrimitive("") }
        val first = clamp(ItemRules.plus(if (ItemRules.plus(rd).isFinite()) rd else nt["d"]), 0, 0, 365)
        val out = mutableListOf(first)
        var cut = false
        if (on(nt, "rep")) {
            val step = clamp(ItemRules.plus(nt["i"]), 1, 1, 60)
            for (k in 1 until clamp(ItemRules.plus(nt["n"]), 2, 2, 10)) { val v = first - k * step; if (v < 0) { cut = true; break }; out += v }
        }
        if (on(nt, "day") && 0 !in out) out += 0
        // memento-ul din timp al actelor importante (q8a)
        val early = item?.let { Agenda.numOr0((rl["early"] as? JsonObject)?.get(text(it, "t") ?: "")).toInt() } ?: 0
        if (early > first && rd == null && notOff(nt["smart"]) && early !in out) out += early
        return out to cut
    }

    /** `remAt`: cu [k] zile înainte de [due], la ora memento-urilor; o oră sărită la schimbarea orei trece mai târziu, ca în JS. */
    fun at(state: JsonObject, due: LocalDate, k: Int, zone: ZoneId): Instant = at(due, k, hour(state), zone)
    private fun at(due: LocalDate, k: Int, hour: LocalTime, zone: ZoneId): Instant = due.minusDays(k.toLong()).atTime(hour).atZone(zone).toInstant()

    /** `firstRem` (1.42): cu câte zile înainte vine primul memento care mai poate veni; `null` = au trecut toate sau termenul nu are dată. */
    fun firstRem(state: JsonObject, item: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject): Int? =
        date(item)?.let { due -> days(state, item, rl).first.filter { at(state, due, it, zone) > now }.maxOrNull() }

    /** Termenul despre care vorbește întrebarea de după primele termene: cel mai apropiat care mai primește un memento, altfel cel mai apropiat netrecut; `null` = nu e niciunul. */
    fun example(state: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject): JsonObject? {
        val today = now.atZone(zone).toLocalDate()
        val ahead = items(state).filter { x -> !Agenda.isEx(x) && !on(x, "mu") && date(x)?.let { it >= today } == true }.sortedBy { date(it) }
        return ahead.firstOrNull { firstRem(state, it, now, zone, rl) != null } ?: ahead.firstOrNull()
    }

    /** „Termenul e…” (diferență voită: „20 de zile”, pe site „20 zile”): [n] zile rămase, [more] = câte alte termene. Și pentru un memento ratat, arătat în altă zi. */
    fun dueText(n: Int, due: LocalDate, more: Int, en: Boolean, enDate: Boolean = en): String {
        val nd = short(due, enDate).removeSuffix(".")
        if (en) return (if (n < 0) "Expired on $nd." else if (n == 0) "Due today." else "Due ${if (n == 1) "tomorrow" else "in $n days"}, on $nd.") + if (more > 0) " And $more more." else ""
        return (if (n < 0) "A expirat pe $nd." else if (n == 0) "Termenul e azi." else "Termenul e ${if (n == 1) "mâine" else "în $n ${if (n % 100 in 1..19) "" else "de "}zile"}, pe $nd.") +
            if (more > 0) " Și încă $more ${if (more == 1) "termen" else "termene"}." else ""
    }

    /** `actCode` (q8b): butonul din notificare. */
    private fun act(x: JsonObject) = when (text(x, "g")) {
        "fac", "fis" -> "p"; "auto", "doc" -> "r"; "casa", "san" -> "f"; "per" -> if (on(x, "auto")) "" else "g"; else -> ""
    }
    private fun id(x: JsonObject) = text(x, "id") ?: "undefined"
    /** `remTagX`. */
    private fun ref(x: JsonObject) = "~" + id(x) + act(x).let { if (it.isEmpty()) "" else "~$it" }

    /**
     * `remPlan` final: cel mult 200 de memento-uri din următoarele 60 de zile, în ordinea orei; termenele cu aceeași oră se adună într-unul.
     * [shown] spune că un termen, cu data lui, a avut deja un memento pe acest telefon: atunci cel târziu ([Item.late]) nu mai vine, iar textul numără doar ce rămâne. [quiet]: un termen amânat tace până la clipa aleasă (pe site sună și memento-urile lui obișnuite de până atunci). Fără ele, programul e al site-ului.
     */
    fun plan(state: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject, names: Map<String, String>, shown: (Item) -> Boolean = { false }, quiet: Boolean = false): List<Reminder> {
        val en = english(state); val nt = nt(state); val hour = hour(state)
        val today = now.atZone(zone).toLocalDate()
        val soon = now.plusSeconds(60); val end = now.plus(WINDOW_DAYS, ChronoUnit.DAYS)
        // Diferență voită: site-ul adună 24 de ore la miezul nopții, deci la schimbarea orei pauza se termina la 01:00 (memento-uri pierdute) sau la 23:00.
        val resume = if (paused(state, today)) date(state, "np")!!.plusDays(1).atStartOfDay(zone).toInstant() else Instant.EPOCH
        fun fits(t: Instant) = t > soon && t <= end
        fun title(x: JsonObject) = Agenda.title(x, names).ifEmpty { "LaTimp" }.take(120)
        val all = items(state).filter { !Agenda.isEx(it) && !on(it, "mu") }
        val dated = all.mapNotNull { x -> date(x)?.let { x to it } }
        val out = mutableListOf<Reminder>()
        fun asleep(x: JsonObject, t: Instant) = quiet && AgendaView.snoozed(x, t)

        // memento-ul de test (q8b): întâiul la aceeași oră, fără limita de 60 de zile
        text(nt, "test")?.let { AgendaView.jsInstant(it) }?.takeIf { it > now.plusSeconds(30) }?.let {
            out += Reminder(it, "LaTimp", if (en) "Test reminder: this is how a reminder looks. If you see it, reminders reach you." else "Memento de test: așa arată un memento. Dacă îl vezi, memento-urile ajung la tine.", "lt-test-${it.toEpochMilli()}")
        }

        // termenele (q7p)
        val by = TreeMap<Instant, MutableList<Entry>>()
        for ((x, due) in dated) {
            var missed = false; var ahead = false
            for (k in days(state, x, rl).first) {
                val t = at(due, k, hour, zone)
                if (t <= soon) { if (k > 0) missed = true } else if (t <= end && t >= resume) { if (k > 0) ahead = true; if (!asleep(x, t)) by.getOrPut(t) { mutableListOf() } += Entry(x, due, k, false) }
            }
            if (missed && !ahead) {
                // prin ora locală, ca pe site: o oră sărită azi rămâne mutată și mâine
                var s = today.atTime(hour).atZone(zone)
                if (s.toInstant() <= soon) s = s.toLocalDateTime().plusDays(1).atZone(zone)
                val t = s.toInstant(); val k = ChronoUnit.DAYS.between(s.toLocalDate(), due).toInt()
                if (k >= 0 && t <= end && t >= resume && by[t].orEmpty().none { it.x === x } && !asleep(x, t) && !shown(Item(id(x), due.toString(), true))) by.getOrPut(t) { mutableListOf() } += Entry(x, due, k, true)
            }
        }
        by.forEach { (t, l0) ->
            val l = l0.sortedBy { it.k }; val e = l[0]
            out += Reminder(t, title(e.x), dueText(e.k, e.due, l.size - 1, en).take(300), "lt-${t.toEpochMilli()}${ref(e.x)}", l.all { it.late }, l.map { Item(id(it.x), it.due.toString(), it.late) })
        }

        if (on(nt, "wk")) out += weekly(dated, today.atTime(hour).atZone(zone).toLocalDateTime().let { it.plusDays((8L - it.dayOfWeek.value) % 7) }, zone, en, names) { fits(it) && it >= resume }

        // probele și buletinul vechi (q8a); ca pe site, nu țin cont de pauză
        for (x in all) if (text(x, "g") == "sub") date(x, "tr")?.let { tr -> for (k in listOf(2, 1)) at(tr, k, hour, zone).takeIf(::fits)?.let {
            out += Reminder(it, (text(x, "n")?.ifEmpty { null } ?: "LaTimp").take(120), if (en) "Free trial ends ${if (k == 1) "tomorrow" else "in 2 days"}. Keep it or cancel?" else "Proba gratuită se termină ${if (k == 1) "mâine" else "în 2 zile"}. Rămâi sau anulezi?", "lt-tr-${id(x)}-$k")
        } }
        for (x in all) if (text(x, "g") == "doc" && text(x, "t") == "ci" && on(x, "old")) for (k in listOf(180, 30)) at(OLD_ID_END, k, hour, zone).takeIf(::fits)?.let {
            out += Reminder(it, if (en) "Old ID card" else "Buletin vechi", if (en) "Old ID cards without a chip stop being valid on 3 August 2031. Book an appointment for the electronic ID card." else "Buletinele vechi, fără cip, nu mai sunt valabile din 3 august 2031. Programează-te pentru cartea electronică.", "lt-ci-${id(x)}-$k")
        }

        // recapitularea lunară (q8c)
        if (notOff(nt["mr"])) {
            val months = Money.forecast(items(state), today).first
            for (i in 1..2) {
                val m = months[i].d; val t = m.atTime(hour).atZone(zone).toInstant()
                if (!fits(t) || t < resume) continue
                val l = dated.filter { (_, d) -> d >= m && d < m.plusMonths(1) }.sortedBy { it.second }; val sum = ItemRules.round(months[i].v).toLong()
                if (l.isEmpty() && sum == 0L) continue
                val name = l.firstOrNull()?.let { Agenda.title(it.first, names).take(40) }.orEmpty(); val day = l.firstOrNull()?.second?.dayOfMonth
                out += Reminder(t, if (en) "Your month" else "Luna ta", (if (en) "In ${LONG_EN[m.monthValue - 1]}: ${l.size} ${if (l.size == 1) "due date" else "due dates"}${if (sum != 0L) ", about $sum lei to pay" else ""}.${if (name.isNotEmpty()) " First: $name, on the $day." else ""}"
                    else "În ${LONG_RO[m.monthValue - 1]}: ${if (l.size == 1) "un termen" else "${l.size} termene"}${if (sum != 0L) ", cam ${"%,d".format(Locale.GERMANY, sum)} lei de plătit" else ""}.${if (name.isNotEmpty()) " Primul: $name, pe $day." else ""}").take(300), "lt-mr-${t.toEpochMilli()}")
            }
        }

        // reînnoirea planului anual (q8e)
        (state["sub"] as? JsonObject)?.takeIf { on(it, "auto") && text(it, "pl") == "y" }?.let { date(it, "ren") }?.let { ren -> at(ren, 14, hour, zone).takeIf(::fits)?.let {
            out += Reminder(it, "LaTimp Control", if (en) "Your yearly plan renews on ${short(ren, true)}. You can cancel it any time in More." else "Abonamentul anual se reînnoiește pe ${short(ren, false)}. Îl poți anula oricând din Mai mult.", "lt-ren-${it.toEpochMilli()}")
        } }

        // amânările și pregătirea reînnoirii (q9w)
        for ((x, due) in dated) {
            val item = listOf(Item(id(x), due.toString()))
            AgendaView.snoozeEnd(x)?.takeIf { it > now && it <= end && it >= resume }?.let {
                out += Reminder(it, title(x), if (en) "You asked to be reminded now." else "Ai cerut să-ți amintim acum.", "lt-sz-${it.toEpochMilli()}${ref(x)}", items = item)
            }
            // Diferență voită: site-ul scade 24 de ore × zile, deci pregătirea venea cu o zi mai devreme peste schimbarea orei de primăvară (sau se pierdea, la un termen adăugat în ajun).
            Config.guide(text(x, "t"), rl)?.let { at(due, it.lead, hour, zone) }?.takeIf { fits(it) && it >= resume && !asleep(x, it) }?.let {
                out += Reminder(it, title(x), if (en) "Time to get ready: see what you need in LaTimp." else "E momentul să te pregătești: vezi în LaTimp ce îți trebuie.", "lt-rn-${it.toEpochMilli()}${ref(x)}", items = item)
            }
        }
        return out.sortedBy { it.at }.take(MAX)
    }

    /** Ultima zi a buletinelor fără cip (q8a). */
    private val OLD_ID_END = LocalDate.of(2031, 8, 3)

    /** `wkPlan` (q7x): lunea, termenele săptămânii; [first] = prima luni, la ora memento-urilor. */
    private fun weekly(dated: List<Pair<JsonObject, LocalDate>>, first: LocalDateTime, zone: ZoneId, en: Boolean, names: Map<String, String>, ok: (Instant) -> Boolean): List<Reminder> = (0L..8L).mapNotNull { w ->
        val s = first.plusWeeks(w); val t = s.atZone(zone).toInstant(); val monday = s.toLocalDate()
        // Diferență voită: site-ul adună 7 × 24 de ore, deci în săptămâna schimbării orei de primăvară lua și termenele de lunea următoare.
        val l = dated.filter { (_, d) -> d >= monday && d < monday.plusDays(7) }.sortedBy { it.second }
        if (!ok(t) || l.isEmpty()) return@mapNotNull null
        val n = l.take(2).joinToString(", ") { Agenda.title(it.first, names).take(40) }; val r = l.size - 2
        val body = if (en) (if (l.size == 1) "1 due date this week: " else "${l.size} due dates this week: ") + n + (if (r > 0) " and $r more." else ".")
            else (if (l.size == 1) "Un termen săptămâna asta: " else "${l.size} termene săptămâna asta: ") + n + (if (r > 0) " și încă $r." else ".")
        Reminder(t, if (en) "Your week" else "Săptămâna ta", body.take(300), "lt-wk-${t.toEpochMilli()}")
    }

    /** `ntSet`: setările cu [key] schimbat; `rep`, `day` și `wk` se comută, indiferent de [value]. `null` = valoare sau cheie refuzată. */
    fun set(nt: JsonObject, key: String, value: String): JsonObject? {
        val v = ItemRules.plus(JsonPrimitive(value))
        val out = when (key) {
            "rep", "day", "wk" -> JsonPrimitive(!on(nt, key))
            "d" -> JsonPrimitive(clamp(v, 0, 0, 365))
            "h" -> if (HM.matches(value)) JsonPrimitive(value) else return null
            "n" -> JsonPrimitive(clamp(v, 2, 2, 10))
            "i" -> JsonPrimitive(clamp(v, 1, 1, 60))
            else -> return null
        }
        return JsonObject(nt + (key to out))
    }

    /** `pauseOn`: pauza ține până la sfârșitul zilei `np`. */
    fun paused(state: JsonObject, today: LocalDate): Boolean = date(state, "np")?.let { it >= today } ?: false

    /** `pauseSet`: pauză până la [until] inclusiv; `null` o oprește. Rezultat `null` = dată din trecut, refuzată. */
    fun pause(state: JsonObject, until: LocalDate?, today: LocalDate): JsonObject? =
        if (until != null && until < today) null else JsonObject(state + ("np" to JsonPrimitive(until?.toString() ?: "")))

    /**
     * `remCheck` cu istoricul din q5f: ce a ajuns la termen de la ultima verificare (`nl`), cel mult 3 zile în urmă. Starea nouă are `nl` și, dacă apare un banner, istoricul `nh` (cel mult 50).
     * Textul e mereu în română, ca pe site, fiindcă `nh` ajunge și acolo, unde se traduce la afișare. Cu ecranul blocat nu se apelează (site-ul iese la început; PIN-ul vine în 3c).
     */
    fun banner(state: JsonObject, now: Instant, zone: ZoneId, rl: JsonObject, names: Map<String, String>): Pair<JsonObject, Banner?> {
        val today = now.atZone(zone).toLocalDate(); val ms = now.toEpochMilli(); val hour = hour(state)
        val checked = JsonObject(state + ("nl" to JsonPrimitive(ms)))
        if (paused(state, today)) return checked to null
        if (!on(state, "onb")) return state to null
        val from = maxOf(Agenda.numOr0(state["nl"]).toLong(), ms - 3 * 86_400_000L)
        // Diferență voită: site-ul arată și numără aici și termenele „fără memento”; la noi, mut înseamnă mut peste tot.
        val due = items(state).filter { !Agenda.isEx(it) && !on(it, "mu") }.flatMap { x ->
            val d = date(x) ?: return@flatMap emptyList<Pair<JsonObject, LocalDate>>()
            days(state, x, rl).first.filter { at(d, it, hour, zone).toEpochMilli() in from + 1..ms }.map { x to d }
        }.sortedBy { it.second }
        val (x, d) = due.firstOrNull() ?: return checked to null
        val more = due.distinctBy { id(it.first) }.size - 1
        val b = Banner(Agenda.title(x, names), dueText(ChronoUnit.DAYS.between(today, d).toInt(), d, more, en = false, enDate = english(state)).replace(" de zile", " zile")) // istoricul ajunge și pe site, în forma lui; ecranul îl rescrie (`historyBody`)
        val entry = JsonObject(mapOf("t" to JsonPrimitive(b.title.take(80)), "b" to JsonPrimitive(b.body.take(200)), "ts" to JsonPrimitive(ms)))
        return JsonObject(checked + ("nh" to JsonArray((listOf(entry) + (state["nh"] as? JsonArray).orEmpty()).take(50)))) to b
    }
}
