package ro.latimp.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import ro.latimp.app.R

enum class Tab(val label: Int, val tag: String) {
    AGENDA(R.string.tab_agenda, "tab_agenda"),
    FREE(R.string.tab_free, "tab_free"),
    MORE(R.string.tab_more, "tab_more"),
}

@Composable
fun Shell(onExit: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.AGENDA) }
    BackHandler { if (tab == Tab.AGENDA) onExit() else tab = Tab.AGENDA }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = {},
                        label = { Text(stringResource(it.label)) },
                        alwaysShowLabel = true,
                        modifier = Modifier.testTag(it.tag),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) {
            Text(stringResource(tab.label), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.testTag("tab_title"))
        }
    }
}
