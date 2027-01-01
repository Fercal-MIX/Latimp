package ro.latimp.app.free

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.Seg
import ro.latimp.app.remind.Rows
import ro.latimp.core.Ask
import ro.latimp.core.Idea
import ro.latimp.core.Leisure

/** Ce face o idee în afara ecranului ei: cere altele, după o întrebare nouă, o salvează sau o scoate, deschide formularul completat. */
internal class FreeActs(val ask: (Ask) -> Unit, val save: (Idea) -> Unit, val toAgenda: (Idea) -> Unit)

/** Marginea paginii; rândurile de pastile și caruselul merg până la marginea ecranului, deci nu stau în ea. */
@Composable
internal fun Inset(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), content = content)

/** Fila „Timp liber” (`free`, q4a1, cu segmentele din q9v), cu accentul ei portocaliu. [content] = `content` din panou. */
// shortcut: lipsesc „Lângă mine” (etapa 5b), „Cadouri” (5c) și pilula cu scântei (ascunsă și pe site, etapa 6)
@Composable
internal fun FreeScreen(state: JsonObject, content: JsonObject?, text: FreeText, clock: () -> Long, act: FreeActs, top: Dp, bottom: Dp) {
    fun time() = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock()), ZoneId.systemDefault())
    var now by remember { mutableStateOf(time()) }
    LifecycleResumeEffect(Unit) { now = time(); onPauseOrDispose { } } // „dimineața asta” nu rămâne și seara
    val saved = Leisure.saved(state)
    MaterialTheme(MaterialTheme.colorScheme.run { copy(primary = secondary, onPrimary = onSecondary) }) {
        val cs = MaterialTheme.colorScheme
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(top = 12.dp + top, bottom = 12.dp + bottom)) {
            Inset {
                Text(stringResource(R.string.tab_free), Modifier.padding(top = 22.dp).semantics { heading() }.testTag("tab_title"), fontSize = 32.sp, lineHeight = 35.sp, letterSpacing = (-0.96).sp, fontWeight = FontWeight.W800)
                Text(stringResource(R.string.free_sub), Modifier.padding(top = 3.dp, bottom = 12.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
                val round = RoundedCornerShape(24.dp)
                Row(Modifier.padding(top = 4.dp, bottom = 14.dp).fillMaxWidth().heightIn(min = 48.dp).height(IntrinsicSize.Min).clip(round).background(cs.surfaceVariant).border(1.dp, cs.outline, round).selectableGroup()) {
                    FreeSeg.entries.forEach { s -> Seg("free_seg_" + s.name.lowercase(), segName(s, saved.size), text.seg == s, Modifier.weight(1f), lines = 2) { text.seg = s } }
                }
            }
            when (text.seg) {
                FreeSeg.IDEAS -> IdeasView(content, text, saved, now, act)
                FreeSeg.SAVED -> Inset { SavedIdeas(saved, act) }
            }
        }
    }
}

/** Ideile salvate; „Salvată” o scoate. shortcut: căutarea, titlul colecției și listele „de încercat” vin în `SavedView` (sarcina 3 din 5a) */
@Composable
private fun SavedIdeas(saved: List<Idea>, act: FreeActs) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (saved.isEmpty()) Rows { Text(stringResource(R.string.idea_none), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    saved.forEachIndexed { n, i -> Rows { IdeaCard(n, i, null, true, act) } }
}
