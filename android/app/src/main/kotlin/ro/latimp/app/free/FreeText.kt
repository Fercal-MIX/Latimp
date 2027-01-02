package ro.latimp.app.free

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import java.util.Locale
import kotlin.random.Random
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.edit.IC_GRID
import ro.latimp.app.edit.siteIcon
import ro.latimp.core.Ask
import ro.latimp.core.Idea
import ro.latimp.core.Leisure

private const val SHOWN_MAX = 300

/** Segmentele din Timp liber, în ordinea lor; aceeași și în meniul filei. */
enum class FreeSeg(@StringRes internal val label: Int, internal val icon: ImageVector) {
    IDEAS(R.string.free_ideas, IC_GRID),
    SAVED(R.string.free_saved, siteIcon("star", "M12 2.8l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 16.8l-5.5 2.9 1-6.1-4.4-4.3 6.1-.9z")),
}

@Composable
internal fun segName(s: FreeSeg, saved: Int): String = stringResource(s.label) + if (s == FreeSeg.SAVED && saved > 0) " $saved" else ""

/** Un text din [Leisure], în limba aplicației; în stare și în linkuri rămâne româna. */
@Composable
internal fun tr(ro: String): String = tr(ro, appLocale())
internal fun tr(ro: String, l: Locale): String = if (l.language == "en") Leisure.en(ro) else ro

/** „Timp liber”: ce e ales, scris și primit, în `ViewModel`: trece peste rotire, peste blocarea cu PIN și peste schimbarea filei, dar nu ajunge în starea salvată la sistem și nici pe disc. */
class FreeText {
    var seg by mutableStateOf(FreeSeg.IDEAS)
    var ask by mutableStateOf(Ask())
    /** „Ajustează” e deschis (`ADJ`). */
    var adjusting by mutableStateOf(false)
    var ideas by mutableStateOf<List<Idea>>(emptyList()); private set
    /** Întrebarea la care răspund [ideas]. */
    var answered by mutableStateOf(Ask()); private set
    /** A câta întrebare: caruselul pornește de la primul cartonaș, iar titlul se anunță din nou. */
    var asked by mutableIntStateOf(0); private set
    /** Cartonașul din față. */
    var page by mutableIntStateOf(0)
    /** Lista „de încercat” deschisă (`TLF`) și ce e scris în câmpul ei. */
    var list by mutableStateOf("film")
    var entry by mutableStateOf("")
    /** Ce e scris în foaia „Ce ai făcut nou?”; `null` = închisă. */
    var did by mutableStateOf<String?>(null)
    /** Foaia „Zile libere și minivacanțe” e deschisă. */
    var holidays by mutableStateOf(false)
    /** Titlurile arătate, oricare ar fi fost întrebarea: ce tocmai s-a refuzat nu revine cât mai sunt altele. */
    private var shown = emptyList<String>()

    /** `askIdeas`, fără inteligența artificială: nu pleacă nimic de pe telefon. */
    fun request(a: Ask, content: JsonObject?) {
        ask = a; ideas = Leisure.ideas(ask, content, shown, Random); answered = ask; page = 0; asked++
        shown = (shown + ideas.map { it.t }).takeLast(SHOWN_MAX)
    }
}

/** Valoarea filtrului [k] din [Leisure.filters]. */
internal fun Ask.filter(k: String): String? = when (k) { "who" -> who; "time" -> time; "wx" -> wx; else -> energy }
internal fun Ask.filter(k: String, v: String?): Ask = when (k) { "who" -> copy(who = v); "time" -> copy(time = v); "wx" -> copy(wx = v); else -> copy(energy = v) }
internal val Ask.filtered: Int get() = Leisure.filters.count { filter(it.k) != null }
