package ro.latimp.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import ro.latimp.app.edit.AddFab
import ro.latimp.app.edit.EditSheet
import ro.latimp.app.edit.addDraftArgs
import ro.latimp.core.ItemRules
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.AgendaScreen

private const val FADE_MS = 240
private const val UNDO_MS = 5000L

enum class Tab(val label: Int, val tag: String) {
    AGENDA(R.string.tab_agenda, "tab_agenda"),
    FREE(R.string.tab_free, "tab_free"),
    MORE(R.string.tab_more, "tab_more"),
}

@Composable
fun Shell(state: JsonObject, today: LocalDate, canWrite: Boolean = true, saveFailed: Int = 0, onCommit: (JsonObject) -> Unit = {}) {
    val snack = remember { SnackbarHostState() }
    val failMsg = stringResource(R.string.save_failed)
    // O scriere eșuată nu ascunde „Anulează”: mesajul apare după ce fereastra de anulare s-a închis.
    var undoOpen by remember { mutableIntStateOf(0) } // ferestre de anulare deschise (ștergeri suprapuse)
    var failShown by remember { mutableIntStateOf(0) }
    LaunchedEffect(saveFailed, undoOpen) { if (saveFailed > failShown && undoOpen == 0) { failShown = saveFailed; snack.currentSnackbarData?.dismiss(); snack.showSnackbar(failMsg) } }
    var tab by rememberSaveable { mutableStateOf(Tab.AGENDA) }
    // Foaia deschisă: ciorna (termenul nou sau copia celui editat) și dacă e editare. Doar cât se poate scrie.
    var sheet by remember { mutableStateOf<Pair<JsonObject, Boolean>?>(null) }
    var fabShown by remember { mutableStateOf(true) }
    // „+” alunecă afară la derulare în jos și revine la derulare în sus, ca pe site.
    val scroll = remember { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y < -1f) fabShown = false else if (available.y > 1f) fabShown = true; return Offset.Zero }
    } }
    // Ștergerea ca pe site (q8h): cardul se estompează, apoi se scoate și se scrie pe disc la loc; 5 s „Anulează” pune elementul (ținut în memorie) pe aceeași poziție și scrie iar.
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(state)
    val ctx = LocalContext.current
    val fadeMs = if (reduceMotion(latest, ctx)) 0 else FADE_MS
    var fadingId by remember { mutableStateOf<String?>(null) }
    val deletedMsg = stringResource(R.string.deleted); val undoLbl = stringResource(R.string.undo); val restoredMsg = stringResource(R.string.restored)
    fun delete(id: String) {
        sheet = null
        scope.launch {
            fadingId = id
            if (fadeMs > 0) delay(fadeMs.toLong())
            val (gone, removed) = ItemRules.remove(latest, id)
            fadingId = null
            if (removed == null) return@launch
            val r = try {
                undoOpen++
                onCommit(gone)
                snack.currentSnackbarData?.dismiss()
                withTimeoutOrNull(UNDO_MS) { snack.showSnackbar(deletedMsg, undoLbl, duration = SnackbarDuration.Indefinite) }
            } finally { undoOpen-- }
            if (r == SnackbarResult.ActionPerformed) {
                onCommit(ItemRules.restore(latest, removed.first, removed.second))
                snack.showSnackbar(restoredMsg)
            }
        }
    }
    // Doar în afara Agendei; la rădăcină înapoi rămâne al sistemului (închidere, predictive back).
    BackHandler(enabled = tab != Tab.AGENDA) { tab = Tab.AGENDA }
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().selectableGroup().padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tab.entries.forEach {
                            val on = tab == it
                            Box(
                                Modifier.weight(1f).height(48.dp).clip(CircleShape)
                                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .testTag(it.tag)
                                    .selectable(selected = on, role = Role.Tab, onClick = { tab = it }),
                                Alignment.Center,
                            ) {
                                Text(
                                    stringResource(it.label), style = MaterialTheme.typography.labelLarge,
                                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).nestedScroll(scroll), if (tab == Tab.AGENDA) Alignment.TopStart else Alignment.Center) {
            if (tab == Tab.AGENDA) AgendaScreen(state, today, canWrite, fadingId, fadeMs) { if (canWrite) sheet = it to true }
            else Text(stringResource(tab.label), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.testTag("tab_title"))
            if (tab == Tab.AGENDA) Row(Modifier.align(Alignment.BottomEnd).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // textul de așteptare rămâne la vedere; doar „+” alunecă afară la derulare
                if (!canWrite) Text(stringResource(R.string.loading), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AnimatedVisibility(fabShown, exit = slideOutVertically { it * 2 } + fadeOut()) {
                    AddFab(canWrite) { k -> val (g, t) = addDraftArgs(k); sheet = ItemRules.draftNew(g, t, today) to false }
                }
            }
        }
    }
    sheet?.takeIf { canWrite }?.let { (draft, editing) ->
        EditSheet(state, draft, editing, today, onSaved = onCommit, onDelete = { delete((draft["id"] as? JsonPrimitive)?.content.orEmpty()) }, onDismiss = { sheet = null })
    }
}
