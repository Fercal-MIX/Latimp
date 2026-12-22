package ro.latimp.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Regulile vederii Agendei, portate din site: filtrele și numărătorile (`agenda()` din q3a), `dia` (q3c), căutarea (`srRun`, q5f),
 * luna (`calView`, q5e), zilele libere legale (`holYear`, q4c), „Ce urmează” (`nxHtml`/`islNext`, q8k) și termenele urgente ale insulei (`urg`, q9i).
 * Verificate cu `view-cases.json`, generat din codul site-ului. Ziua de azi vine mereu ca parametru.
 * shortcut: datele invalide la sfârșitul listei (site-ul le sortează după NaN, adică în ordine nedefinită); apar doar în stări corupte, la etapa 6.
 */
object AgendaView {
    data class Day(val date: LocalDate, val today: Boolean, val holiday: String?, val dot: Agenda.Sev?, val count: Int)

    private fun text(x: JsonObject, k: String): String? = (x[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    private fun items(state: JsonObject): List<JsonObject> = (state["items"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    fun filtered(items: List<JsonObject>, fil: String, today: LocalDate): List<JsonObject> =
        Agenda.sorted(items.filter { fil == "all" || text(it, "g") == fil }, today)

    /** „Toate” numără tot, inclusiv exemplele, apoi grupurile în ordinea [ItemRules.GORD]. */
    fun chips(items: List<JsonObject>): List<Pair<String, Int>> =
        listOf("all" to items.size) + ItemRules.GORD.map { g -> g to items.count { text(it, "g") == g } }

    /** `dia` din q3c: fără majuscule și diacritice, inclusiv ş/ţ cu sedilă. */
    fun dia(s: String): String = s.lowercase().replace('ă', 'a').replace('â', 'a').replace('î', 'i').replace('ș', 's').replace('ş', 's').replace('ț', 't').replace('ţ', 't')

    /**
     * Grupul „Termene” din `srRun`; `null` sub două litere. [tyn] și [gn] sunt numele tipurilor și grupurilor în limba aplicației (în `:core` nu există texte).
     * [today] nu intră în potrivire; rămâne în semnătură ca la restul regulilor vederii.
     * shortcut: grupurile Persoane, Idei salvate și Liste din căutare vin la etapele 4 și 5, când există ecranele lor.
     */
    @Suppress("UNUSED_PARAMETER")
    fun search(state: JsonObject, q: String, today: LocalDate, tyn: Map<String, String>, gn: Map<String, String>): List<JsonObject>? {
        val n = dia(ItemRules.jsTrim(q))
        if (n.length < 2) return null
        fun has(e: String?) = dia(e ?: "").contains(n)
        fun str(e: JsonElement?) = (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
        return items(state).filter { x ->
            !Agenda.isEx(x) && (has(Agenda.title(x, tyn)) || has(str(x["note"])) || has(tyn[text(x, "t")]) || has(gn[text(x, "g")]))
        }.take(12)
    }

    /**
     * `calView`: decalajul de început (luni = 0) și zilele lunii `today + cmo`. [items] sunt termenele deja filtrate.
     * Punct `D` dacă un termen are cel mult o zi (și cele trecute), `WA` dacă are cel mult `mT`, altfel `NONE`; `null` fără termene.
     * shortcut: `mT(x)` = `max(1, maxT)` (memento personalizat pe element, `custom_reminder`, la etapa 6).
     */
    fun month(items: List<JsonObject>, today: LocalDate, cmo: Int, maxT: Int): Pair<Int, List<Day>> {
        val first = today.withDayOfMonth(1).plusMonths(cmo.toLong())
        val by = items.filter { Agenda.okDate(text(it, "d")) }.groupBy { text(it, "d")!! }
        val hol = holidays(first.year).toMap()
        val limit = maxOf(1, maxT)
        val days = (1..first.lengthOfMonth()).map { d ->
            val date = first.withDayOfMonth(d)
            val it = by[date.toString()].orEmpty()
            val left = it.map { x -> Agenda.left(text(x, "d")!!, today) }
            Day(date, date == today, hol[date], when {
                it.isEmpty() -> null
                left.any { l -> l <= 1 } -> Agenda.Sev.D
                left.any { l -> l <= limit } -> Agenda.Sev.WA
                else -> Agenda.Sev.NONE
            }, it.size)
        }
        return (first.dayOfWeek.value - 1) to days
    }

    /** `holYear` (q4c): zilele libere legale ale anului, cu Paștele ortodox; numele zilelor care coincid se unesc cu „, ”, ca în `HOL`. */
    fun holidays(year: Int): List<Pair<LocalDate, String>> {
        val a = year % 4; val b = year % 7; val c = year % 19
        val d = (19 * c + 15) % 30; val e = (2 * a + 4 * b - d + 34) % 7
        val easter = LocalDate.of(year, (d + e + 114) / 31, 1).plusDays(((d + e + 114) % 31).toLong()).plusDays(13)
        fun f(m: Int, day: Int) = LocalDate.of(year, m, day)
        val raw = listOf(f(1, 1) to "Anul Nou", f(1, 2) to "A doua zi de Anul Nou", f(1, 6) to "Boboteaza", f(1, 7) to "Sfântul Ioan", f(1, 24) to "Ziua Unirii",
            easter.minusDays(2) to "Vinerea Mare", easter to "Paștele", easter.plusDays(1) to "A doua zi de Paște", f(5, 1) to "Ziua Muncii", f(6, 1) to "Ziua Copilului",
            easter.plusDays(49) to "Rusaliile", easter.plusDays(50) to "A doua zi de Rusalii", f(8, 15) to "Adormirea Maicii Domnului", f(11, 30) to "Sfântul Andrei",
            f(12, 1) to "Ziua Națională", f(12, 25) to "Crăciunul", f(12, 26) to "A doua zi de Crăciun")
        val m = LinkedHashMap<LocalDate, String>()
        raw.forEach { (dt, n) -> m[dt] = m[dt]?.let { "$it, $n" } ?: n }
        return m.entries.sortedBy { it.key }.map { it.key to it.value }
    }

    /** `islNext` (n = 1) și `nxHtml` (n = 10): termenele de azi încolo, fără exemple, în ordinea zilelor rămase. */
    fun upcoming(items: List<JsonObject>, today: LocalDate, n: Int = 10): List<JsonObject> =
        items.filter { !Agenda.isEx(it) && Agenda.okDate(text(it, "d")) && Agenda.left(text(it, "d")!!, today) >= 0 }
            .sortedBy { Agenda.left(text(it, "d")!!, today) }.take(n)

    /** `new Date(s)` pentru datele pe care le scrie aplicația: ISO cu fus, sau doar ziua (miezul nopții UTC). `null` și pentru o dată care nu încape în milisecunde. */
    internal fun jsInstant(s: String): Instant? =
        (runCatching { Instant.parse(s) }.getOrNull() ?: runCatching { LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull())
            ?.takeIf { runCatching { it.toEpochMilli() }.isSuccess }

    /** Clipa până la care e amânat termenul (`x.snz`); `null` fără amânare sau dacă e stricată. */
    internal fun snoozeEnd(x: JsonObject): Instant? = text(x, "snz")?.let(::jsInstant)

    /** `snzOn` (q9w): amânat până la o clipă din viitor. */
    fun snoozed(x: JsonObject, now: Instant): Boolean = snoozeEnd(x)?.isAfter(now) ?: false

    /**
     * `urg()` din q9i: ce ține insula aprinsă. Fără exemple și fără termenele amânate, cu cel mult `mT` zile rămase (și cele trecute), în ordinea zilelor.
     * shortcut: `mT(x)` = `max(1, maxT)` (memento personalizat pe element, `custom_reminder`, la etapa 6); datele invalide nu intră (site-ul le rostogolește în luna următoare).
     */
    fun urgent(state: JsonObject, today: LocalDate, maxT: Int, now: Instant): List<JsonObject> {
        val m = maxOf(1, maxT)
        return items(state).filter { !Agenda.isEx(it) && !snoozed(it, now) && Agenda.okDate(text(it, "d")) && Agenda.left(text(it, "d")!!, today) <= m }
            .sortedBy { Agenda.left(text(it, "d")!!, today) }
    }

    /** `urgent()` din q3a: numărul de pe insigna filei Agendă (nu scoate termenele amânate, ca site-ul). */
    fun urgentCount(state: JsonObject, today: LocalDate, maxT: Int): Int =
        items(state).count { !Agenda.isEx(it) && Agenda.okDate(text(it, "d")) && Agenda.left(text(it, "d")!!, today) <= minOf(7, maxT) }
}
