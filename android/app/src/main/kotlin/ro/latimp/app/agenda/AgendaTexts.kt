package ro.latimp.app.agenda

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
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

/** `TYN` din q3a.html. */
@Composable
internal fun typeNames(): Map<String, String> = mapOf(
    "sub" to stringResource(R.string.tyn_sub), "itp" to stringResource(R.string.tyn_itp), "rca" to stringResource(R.string.tyn_rca),
    "rov" to stringResource(R.string.tyn_rov), "ulei" to stringResource(R.string.tyn_ulei), "rev" to stringResource(R.string.tyn_rev),
    "zi" to stringResource(R.string.tyn_zi), "prog" to stringResource(R.string.tyn_prog), "ev" to stringResource(R.string.tyn_ev),
    "alt" to stringResource(R.string.tyn_alt),
)

private fun pattern(l: Locale, skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(l, skeleton), l)

/** `nice`: ziua și luna scurtă, ca „17 dec.”. */
internal fun shortDate(d: LocalDate, l: Locale): String = pattern(l, "dMMM").format(d)

/** `mlab`: luna cu majusculă, plus anul dacă diferă de cel curent. */
internal fun monthLabel(d: LocalDate, today: LocalDate, l: Locale): String {
    val m = pattern(l, "MMMM").format(d).replaceFirstChar { it.titlecase(l) }
    return if (d.year != today.year) "$m ${d.year}" else m
}

private val MON_RO = listOf("ian", "feb", "mar", "apr", "mai", "iun", "iul", "aug", "sep", "oct", "nov", "dec")

/** Luna prescurtată de pe foaia de calendar: `MON` din q3a.html pentru ro, formatul limbii altfel. */
internal fun leafMonth(d: LocalDate, l: Locale): String =
    if (l.language == "ro") MON_RO[d.monthValue - 1] + "." else pattern(l, "MMM").format(d).lowercase(l)

/** `money`: număr întreg cu separatorul limbii. */
internal fun money(n: Double, l: Locale): String = NumberFormat.getIntegerInstance(l).apply { roundingMode = RoundingMode.HALF_UP }.format(n)

@Composable
internal fun units(n: Int): String = stringResource(if (n == 1) R.string.unit_day else R.string.unit_days)

/** `stat()`: rândul de status al cardului. */
@Composable
internal fun statusText(s: Agenda.Status, g: String?): String = when (s.kind) {
    Agenda.Kind.PASSED -> stringResource(R.string.status_passed, s.n, units(s.n))
    Agenda.Kind.EXPIRED -> stringResource(R.string.status_expired, s.n, units(s.n))
    Agenda.Kind.SOON -> {
        val v = stringResource(when (g) { "sub" -> R.string.verb_sub; "auto" -> R.string.verb_auto; else -> R.string.verb_other })
        stringResource(R.string.status_soon, v, whenText(s.n))
    }
    Agenda.Kind.LATER -> stringResource(R.string.when_days, s.n)
}

@Composable
private fun whenText(n: Int): String = when (n) {
    0 -> stringResource(R.string.when_today)
    1 -> stringResource(R.string.when_tomorrow)
    else -> stringResource(R.string.when_days, n)
}
