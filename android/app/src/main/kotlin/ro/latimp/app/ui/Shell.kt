package ro.latimp.app.ui

import androidx.activity.compose.BackHandler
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

enum class Tab(val label: Int, val tag: String) {
    AGENDA(R.string.tab_agenda, "tab_agenda"),
    FREE(R.string.tab_free, "tab_free"),
    MORE(R.string.tab_more, "tab_more"),
}

@Composable
fun Shell(state: JsonObject, today: LocalDate) {
    var tab by rememberSaveable { mutableStateOf(Tab.AGENDA) }
    // Doar în afara Agendei; la rădăcină înapoi rămâne al sistemului (închidere, predictive back).
    BackHandler(enabled = tab != Tab.AGENDA) { tab = Tab.AGENDA }
    Scaffold(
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
        Box(Modifier.fillMaxSize().padding(pad), if (tab == Tab.AGENDA) Alignment.TopStart else Alignment.Center) {
            if (tab == Tab.AGENDA) AgendaScreen(state, today)
            else Text(stringResource(tab.label), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.testTag("tab_title"))
        }
    }
}
