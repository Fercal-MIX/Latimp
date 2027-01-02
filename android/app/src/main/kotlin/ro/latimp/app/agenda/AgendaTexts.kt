package ro.latimp.app.agenda

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.Locale
import ro.latimp.app.R
import ro.latimp.core.Agenda

/** Textele Agendei: formulările din `stat()`/`agenda()` (q3a.html), ro și en după resursele aplicației. */
@Composable
internal fun appLocale(): Locale = LocalConfiguration.current.locales[0]

/** `TYN` final al site-ului: q3a.html, apoi q3c.html (facturi, casă, sănătate, documente, taxe, onomastică) și q8a.html. */
@Composable
internal fun typeNames(): Map<String, String> = TYPE_NAMES.mapValues { stringResource(it.value) }

/** La fel, în afara ecranului (notificări), în limba lui [ctx]. */
internal fun typeNames(ctx: Context): Map<String, String> = TYPE_NAMES.mapValues { ctx.getString(it.value) }

private val TYPE_NAMES = mapOf(
    "sub" to R.string.tyn_sub, "itp" to R.string.tyn_itp, "rca" to R.string.tyn_rca, "rov" to R.string.tyn_rov,
    "ulei" to R.string.tyn_ulei, "rev" to R.string.tyn_rev, "zi" to R.string.tyn_zi, "prog" to R.string.tyn_prog,
    "ev" to R.string.tyn_ev, "alt" to R.string.tyn_alt,
    "cur" to R.string.tyn_cur, "gaz" to R.string.tyn_gaz, "apa" to R.string.tyn_apa,
    "net" to R.string.tyn_net, "tel" to R.string.tyn_tel, "chi" to R.string.tyn_chi, "int" to R.string.tyn_int,
    "xf" to R.string.tyn_xf, "cen" to R.string.tyn_cen, "igz" to R.string.tyn_igz, "pad" to R.string.tyn_pad,
    "asl" to R.string.tyn_asl, "cos" to R.string.tyn_cos, "acd" to R.string.tyn_acd, "fil" to R.string.tyn_fil,
    "xc" to R.string.tyn_xc, "den" to R.string.tyn_den, "anl" to R.string.tyn_anl, "ofl" to R.string.tyn_ofl,
    "med" to R.string.tyn_med, "vac" to R.string.tyn_vac, "dep" to R.string.tyn_dep, "vet" to R.string.tyn_vet,
    "xs" to R.string.tyn_xs, "ci" to R.string.tyn_ci, "pas" to R.string.tyn_pas, "pc" to R.string.tyn_pc,
    "cb" to R.string.tyn_cb, "xd" to R.string.tyn_xd, "imp" to R.string.tyn_imp, "imp2" to R.string.tyn_imp2,
    "du" to R.string.tyn_du, "xt" to R.string.tyn_xt, "onom" to R.string.tyn_onom, "anv" to R.string.tyn_anv,
    "idx" to R.string.tyn_idx, "rgz" to R.string.tyn_rgz, "cas" to R.string.tyn_cas,
)

/** `ttl` al site-ului: titlul cardului, și în foile acțiunilor. */
@Composable
internal fun itemTitle(x: kotlinx.serialization.json.JsonObject): String = Agenda.title(x, typeNames())

/** `GN` din q3c.html: eticheta grupului pe card. */
@Composable
internal fun groupName(g: String?): String? = when (g) {
    "fac" -> R.string.gn_fac; "casa" -> R.string.gn_casa; "san" -> R.string.gn_san; "doc" -> R.string.gn_doc; "fis" -> R.string.gn_fis; else -> null
}?.let { stringResource(it) }

private fun pattern(l: Locale, skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(l, skeleton), l)

/** `nice`: ziua și luna scurtă, ca „17 dec.”. */
internal fun shortDate(d: LocalDate, l: Locale): String = pattern(l, "dMMM").format(d)

/** `dt` (q5c): ziua săptămânii și data, ca „sâm., 2 ian.”; [year] = și anul. */
internal fun weekDate(d: LocalDate, l: Locale, year: Boolean = false): String = pattern(l, if (year) "EEEdMMMyyyy" else "EEEdMMM").format(d)

/** Ziua din titlul „Timp liber”: „Sâmbătă, 2 ianuarie”. */
internal fun fullDate(d: LocalDate, l: Locale): String = pattern(l, "EEEEdMMMM").format(d).replaceFirstChar { it.titlecase(l) }

/** `mlab`: luna cu majusculă, plus anul dacă diferă de cel curent. */
internal fun monthLabel(d: LocalDate, today: LocalDate, l: Locale): String {
    val m = pattern(l, "MMMM").format(d).replaceFirstChar { it.titlecase(l) }
    return if (d.year != today.year) "$m ${d.year}" else m
}

/** `mn` din `calView`: luna și anul, cu majusculă; numele lunii vine din `Locale`. */
internal fun monthYear(d: LocalDate, l: Locale): String = pattern(l, "yMMMM").format(d).replaceFirstChar { it.titlecase(l) }

private val MON_RO = listOf("ian", "feb", "mar", "apr", "mai", "iun", "iul", "aug", "sep", "oct", "nov", "dec")

/** Luna prescurtată de pe foaia de calendar: `MON` din q3a.html pentru ro, formatul limbii altfel. */
internal fun leafMonth(d: LocalDate, l: Locale): String =
    if (l.language == "ro") MON_RO[d.monthValue - 1] + "." else pattern(l, "MMM").format(d).lowercase(l)

/** `money`: număr întreg cu separatorul limbii. */
internal fun money(n: Double, l: Locale): String = NumberFormat.getIntegerInstance(l).apply { roundingMode = RoundingMode.HALF_UP }.format(n)

@Composable
internal fun units(n: Int): String = stringResource(if (n == 1) R.string.unit_day else R.string.unit_days)

/** `stat()` din q3c.html: rândul de status al cardului. */
@Composable
internal fun statusText(s: Agenda.Status): String = when (s.kind) {
    Agenda.Kind.PASSED -> stringResource(R.string.status_passed, s.n, units(s.n))
    Agenda.Kind.EXPIRED -> stringResource(R.string.status_expired, s.n, units(s.n))
    Agenda.Kind.OVERDUE -> stringResource(R.string.status_overdue, s.n, units(s.n))
    Agenda.Kind.SOON -> {
        val v = stringResource(when (s.verb!!) {
            Agenda.Verb.RENEWS -> R.string.verb_sub; Agenda.Verb.EXPIRES -> R.string.verb_auto; Agenda.Verb.DUE -> R.string.verb_due
            Agenda.Verb.TO_PAY -> R.string.verb_to_pay; Agenda.Verb.SCHEDULED -> R.string.verb_scheduled; Agenda.Verb.HAPPENS -> R.string.verb_other
        })
        stringResource(R.string.status_soon, v, whenText(s.n))
    }
    Agenda.Kind.LATER -> pluralStringResource(R.plurals.when_days, s.n, s.n)
}

@Composable
internal fun whenText(n: Int): String = when (n) {
    0 -> stringResource(R.string.when_today)
    1 -> stringResource(R.string.when_tomorrow)
    else -> pluralStringResource(R.plurals.when_days, n, n)
}

/** `MON[..].slice(0,3)` din `fcOpen` (q8a): `MON` propriu al site-ului în română („nov”, nu „noi”), formatul limbii altfel. */
internal fun monthAbbr(d: LocalDate, l: Locale): String =
    if (l.language == "ro") MON_RO[d.monthValue - 1] else pattern(l, "MMM").format(d).lowercase(l).take(3)

/** `MONL[luna]+" "+anul` din `fcOpen`: „februarie 2027”, fără majusculă în română. */
internal fun monthAndYear(d: LocalDate, l: Locale): String = pattern(l, "yMMMM").format(d)
