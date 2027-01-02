package ro.latimp.app.free

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.Seg
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.lock.LocalLocked
import ro.latimp.core.Ask
import ro.latimp.core.Idea
import ro.latimp.core.Leisure

/** Ce cere ecranul de la [ro.latimp.app.ui.Shell], unde se scrie starea și se opresc atingerile duble. */
internal class FreeActs(
    val ask: (Ask, wx: String?) -> Unit, val save: (Idea) -> Unit, val unsave: (Idea) -> Unit, val toAgenda: (Idea) -> Unit, // idei după o întrebare nouă, cu vremea automată; o idee se salvează sau se scoate; cea atinsă se șterge; formularul completat
    val search: () -> Unit, val tip: (Int) -> Unit, // „Caută”; un mesaj în insulă
    val add: (k: String, name: String, offer: Boolean) -> Boolean, val tick: (id: String, done: Boolean) -> Unit, val remove: (id: String) -> Unit, // listele; `true` = s-a adăugat
    val challenge: (on: Boolean) -> Unit, val did: (String?) -> Unit, // provocarea; ce s-a făcut luna asta, `null` = scoate bifa
)

/** Marginea paginii; rândurile de pastile și caruselul merg până la marginea ecranului, deci nu stau în ea. */
@Composable
internal fun Inset(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), content = content)

/** Fila „Timp liber” (`free`, q4a1, cu segmentele din q9v), cu accentul ei portocaliu. [content] = `content` din panou. */
// shortcut: lipsesc „Lângă mine” (etapa 5b), „Cadouri” (5c) și pilula cu scântei (ascunsă și pe site, etapa 6)
@Composable
internal fun FreeScreen(state: JsonObject, today: LocalDate, content: JsonObject?, text: FreeText, weather: WeatherStore?, clock: () -> Long, act: FreeActs, top: Dp, bottom: Dp) {
    fun time() = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock()), ZoneId.systemDefault())
    var now by remember { mutableStateOf(time()) }
    LifecycleResumeEffect(Unit) { now = time(); onPauseOrDispose { } } // „dimineața asta” nu rămâne și seara
    val saved = Leisure.saved(state)
    MaterialTheme(MaterialTheme.colorScheme.run { copy(primary = secondary, onPrimary = onSecondary) }) {
        val cs = MaterialTheme.colorScheme; val scroll = key(text.seg) { rememberScrollState() }; val scope = rememberCoroutineScope(); val resultsAt = remember { intArrayOf(0) }; val en = appLocale().language == "en"; val focus = LocalFocusManager.current
        // diferență voită: ideile apar mai jos de buton sau deasupra lui, deci pagina vine la ele, după ce sunt așezate; tastatura le-ar acoperi
        val ask: (Ask, String?) -> Unit = { a, wx -> focus.clearFocus(); act.ask(a, wx); scope.launch { withFrameNanos { }; withFrameNanos { }; scroll.scrollTo(resultsAt[0]) } }
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(top = 12.dp + top, bottom = 12.dp + bottom)) {
            Inset {
                Text(stringResource(R.string.tab_free), Modifier.padding(top = 22.dp).semantics { heading() }.testTag("tab_title"), fontSize = 32.sp, lineHeight = 35.sp, letterSpacing = (-0.96).sp, fontWeight = FontWeight.W800)
                Text(stringResource(R.string.free_sub), Modifier.padding(top = 3.dp, bottom = 12.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
                val round = RoundedCornerShape(24.dp)
                Row(Modifier.padding(top = 4.dp, bottom = 14.dp).fillMaxWidth().heightIn(min = 48.dp).height(IntrinsicSize.Min).clip(round).background(cs.surfaceVariant).border(1.dp, cs.outline, round).selectableGroup()) {
                    FreeSeg.entries.forEach { s -> Seg("free_seg_" + s.name.lowercase(), segName(s, saved.size), text.seg == s, Modifier.weight(1f), lines = 2) { text.seg = s } }
                }
            }
            when (text.seg) {
                FreeSeg.IDEAS -> IdeasView(state, today, content, text, weather, saved, now, act, Modifier.onPlaced { resultsAt[0] = it.positionInParent().y.toInt() }, ask)
                FreeSeg.SAVED -> {
                    SavedView(saved, act)
                    ListsCard(state, content, text, act) { // `tlIdeas`
                        text.ask = text.ask.copy(det = Leisure.listAsk(state, text.list, en)); text.day = null; text.adjusting = true; text.seg = FreeSeg.IDEAS; act.tip(R.string.tl_ideas_set)
                    }
                }
            }
        }
        if (!LocalLocked.current) {
            ChallengeSheet(state, today, text, act)
            if (text.holidays) HolidaySheet(today) { text.holidays = false }
        }
    }
}
