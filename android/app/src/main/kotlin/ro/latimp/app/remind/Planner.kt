package ro.latimp.app.remind

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.agenda.item
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.truthy
import ro.latimp.core.AgendaView
import ro.latimp.core.Reminders
import ro.latimp.core.Reminders.Item
import ro.latimp.core.Reminders.Reminder

/** Memento-urile cerute de [state], cu datele deja reînnoite; un termen amânat tace până la clipa aleasă. */
internal class Planner(private val state: JsonObject, private val zone: ZoneId, private val rl: JsonObject, private val names: Map<String, String>, private val english: Boolean) {
    /** Ce se arată acum (din [saved], ce a ajuns la termen și starea mai cere) și programul de după. */
    fun step(saved: List<Reminder>, now: Instant, shown: Set<String>, allowed: Boolean): Pair<List<Reminder>, List<Reminder>> {
        val today = now.atZone(zone).toLocalDate()
        // Programul nou sare peste următorul minut și, pe 1 ale lunii, peste recapitularea de azi: acestea rămân din cel salvat.
        val kept = saved.filter { it.at <= now.plusSeconds(60) || (it.items.isEmpty() && it.at.atZone(zone).toLocalDate() == today) }
        val (due, soon) = kept.mapNotNull { still(it, shown) }.filterNot { seen(it, zone, shown) }.distinctBy { it.tag }.partition { it.at <= now }
        val show = if (allowed) due.map { asOf(it, today) } else emptyList()
        val after = shown + show.flatMap { allMarks(it, zone) }
        val coming = soon.flatMap { it.items }.map(::key) // sună în minutul următor: nu e ratat, deci nu primește și unul „prea aproape”
        return show to (soon + from(now) { key(it) in after || key(it) in coming }).filterNot { seen(it, zone, after) }.distinctBy { it.tag }.sortedBy { it.at }
    }

    private fun from(now: Instant, skipLate: (Item) -> Boolean) = Reminders.plan(state, now, zone, rl, names, skipLate, quiet = true)

    /** Memento-ul programat [r], cum îl cere starea de acum; `null` dacă nu-l mai cere (termen șters, rezolvat, mutat, amânat, fără memento, pauză). */
    private fun still(r: Reminder, shown: Set<String>): Reminder? {
        val was = r.items.map(::key).toSet()
        val now = if (r.items.isNotEmpty()) from(r.at.minusSeconds(61)) { key(it) in shown || key(it) !in was }.filter { n -> n.items.any { key(it) in was } } // cele târzii, doar dacă au fost programate atunci
            else from(r.at.minus(1, ChronoUnit.DAYS)) { true }.filter { it.items.isEmpty() } // din ajun: recapitularea lunii nu mai e în programul făcut pe 1
        return now.firstOrNull { it.at == r.at && kind(it.tag) == kind(r.tag) }
    }

    /** Arătat în altă zi decât cea programată: zilele rămase se numără de azi. */
    private fun asOf(r: Reminder, today: LocalDate): Reminder {
        if (kind(r.tag) != "lt-" || r.items.isEmpty() || r.at.atZone(zone).toLocalDate() == today) return r
        val due = LocalDate.parse(r.items[0].due)
        return r.copy(body = Reminders.dueText(ChronoUnit.DAYS.between(today, due).toInt(), due, r.items.size - 1, english))
    }
}

private val OF_ITEM = Regex("^lt-(?:tr|ci)-(.+)-\\d+$")

/** Când planificarea eșuează: ce se vede direct în [state] despre un memento salvat. Ca în program, probele, buletinul vechi, planul anual și testul nu țin de pauză. */
internal fun stillThere(state: JsonObject, r: Reminder, zone: ZoneId): Boolean {
    fun live(id: String) = state.item(id)?.takeIf { !truthy(it["mu"]) && !truthy(it["ex"]) }
    OF_ITEM.find(r.tag)?.let { return live(it.groupValues[1]) != null }
    if (r.tag.startsWith("lt-ren-") || r.tag.startsWith("lt-test-")) return true
    if (Reminders.paused(state, r.at.atZone(zone).toLocalDate())) return false
    return r.items.isEmpty() || r.items.any { i -> live(i.id)?.let { it.str("d") == i.due && !AgendaView.snoozed(it, r.at) } ?: false }
}

// ---- ce s-a arătat deja ----

private const val MAX_SHOWN = 500
private val MILLIS = Regex("\\d{13}")

internal fun key(i: Item) = "${i.id}|${i.due}"
/** Felul memento-ului: eticheta fără clipă și fără termen (`lt-`, `lt-rn-`, `lt-wk-`, `lt-tr-<id>-1`…). */
internal fun kind(tag: String) = tag.replace(MILLIS, "").substringBefore('~')
/** Clipe alese de utilizator, nu „ziua X la ora memento-urilor”: nu se mută cu fusul și pot fi mai multe într-o zi. */
internal fun fixed(tag: String) = tag.startsWith("lt-sz-") || tag.startsWith("lt-test-")

/** Semnele memento-ului: un fel pe zi pentru fiecare termen, ca ora dată înapoi, alt fus sau altă oră aleasă în aceeași zi să nu-l repete. */
internal fun marks(r: Reminder, zone: ZoneId): List<String> {
    if (fixed(r.tag)) return listOf(r.tag)
    val day = kind(r.tag) + r.at.atZone(zone).toLocalDate()
    return if (r.items.isEmpty()) listOf(day) else r.items.map { "$day|${key(it)}" }
}
internal fun seen(r: Reminder, zone: ZoneId, shown: Set<String>) = shown.containsAll(marks(r, zone))
/** Plus termenul cu data lui, după care memento-ul târziu nu mai vine. */
internal fun allMarks(r: Reminder, zone: ZoneId) = marks(r, zone) + r.items.map(::key)

/** Semnele memento-urilor din [l], fiecare cu clipa de la care e adevărat ([since]); doar cele mai noi [MAX_SHOWN]. Unul care era deja își păstrează clipa mai veche. */
internal fun Map<String, Instant>.plusMarks(l: List<Reminder>, zone: ZoneId, since: (Reminder) -> Instant): Map<String, Instant> {
    val new = l.flatMap { r -> allMarks(r, zone).map { it to minOf(since(r), this[it] ?: Instant.MAX) } }.toMap()
    return if (new.isEmpty()) this else (this - new.keys + new).toList().takeLast(MAX_SHOWN).toMap()
}
