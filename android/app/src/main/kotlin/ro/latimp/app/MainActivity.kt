package ro.latimp.app

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import ro.latimp.app.remind.Notifier
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.Inbox
import ro.latimp.core.Reminders

class MainActivity : ComponentActivity() {
    private val core get() = (application as LatimpApp).core
    private val vm: MainViewModel by viewModels { viewModelFactory { initializer { MainViewModel(application, core) } } }

    override fun onStart() { super.onStart(); core.screens++; core.lock.back(); Snapshot.sendApplyNotifications() } // ferestrele află acum, nu după primul cadru, că trebuie acoperite

    // ecranul închis cu Înapoi se oprește uneori abia după ce s-a deschis următorul
    override fun onPause() { super.onPause(); if (isFinishing) core.lock.leave() }

    override fun onStop() { core.screens--; if (core.screens == 0 && !isChangingConfigurations) { core.lock.leave(); core.reset.disarm() }; core.scheduler.finishWaiting(); core.widget.finishWaiting(); super.onStop() }

    override fun onResume() { super.onResume(); vm.onResume() }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); openFrom(intent) }

    /**
     * Textul partajat sau notificarea atinsă: a noastră ([Notifier]) sau afișată de Android dintr-un mesaj de la server (`data.it`).
     * Ecranul e pornit și de alte aplicații: orice altceva decât un text sau un id se ignoră.
     */
    private fun openFrom(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND) { runCatching { sharedText(intent) }.getOrNull()?.let { vm.inbox.shared = it }; return }
        runCatching { intent.getStringExtra(Notifier.ITEM) ?: intent.getStringExtra("it") }.getOrNull()?.takeIf { Reminders.itemId("~$it") == it }?.let { vm.openItem.value = it }
    }

    /** `LtNative.handle`: subiectul și corpul, cel mult cât citește [ro.latimp.core.Inbox]; `CharSequence`, fiindcă unele aplicații trimit text formatat. */
    private fun sharedText(i: Intent): String? = if (i.type?.startsWith("text/") != true) null
        else listOfNotNull(i.getCharSequenceExtra(Intent.EXTRA_SUBJECT), i.getCharSequenceExtra(Intent.EXTRA_TEXT)).joinToString("\n").trim { it <= ' ' || it.isWhitespace() }.take(Inbox.MAX).ifEmpty { null }

    /** Pictogramele barelor sistemului, după temă. */
    private fun bars() {
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    }

    // Tema se schimbă fără ca ecranul să fie refăcut (`configChanges`): barele și fundalul ferestrei le punem noi, restul îl redesenează Compose.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bars()
        window.setBackgroundDrawableResource(R.color.lt_paper)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ecran refăcut de Android sau redeschis din Recente: vine cu intentul vechi, deja tratat
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) openFrom(intent)
        bars()
        // cu PIN (sau până se știe), lista de aplicații recente nu arată conținutul; sub Android 13 nu există decât oprirea oricărei capturi
        if (Build.VERSION.SDK_INT >= 33) lifecycleScope.launch { core.lock.on.collect { setRecentsScreenshotEnabled(!it) } }
        // Până se termină preluarea se vede doar fundalul ferestrei.
        setContent {
            LtTheme {
                val loaded by vm.loaded.collectAsState()
                if (loaded) {
                    val state by vm.app.state.collectAsState()
                    val today by vm.today.collectAsState()
                    val canWrite by vm.app.canWrite.collectAsState()
                    val failed by vm.app.saveFailed.collectAsState()
                    val rules by vm.config.rules.collectAsState()
                    val fx by vm.config.fx.collectAsState()
                    Shell(state, today, canWrite, failed, onUpdate = { vm.app.update(it) }, rules = rules, fx = fx, syncEvents = vm.sync.events, account = vm.account, unsaved = vm.app.unsaved,
                        clock = { AppCore.clock().toEpochMilli() }, tapClock = { AppCore.elapsed() }, notifier = core.notifier, push = core.push, onPlan = core.scheduler::refresh, mailRem = vm.config.mailRem.collectAsState().value,
                        openItem = vm.openItem.collectAsState().value, onItemOpened = { vm.openItem.value = null }, inbox = vm.inbox, lock = core.lock, reset = core.reset,
                        family = core.family.takeIf { vm.config.fam.collectAsState().value }, familyText = vm.familyText, firstText = vm.firstText, freeText = vm.freeText, content = vm.config.content.collectAsState().value, weather = core.weather, attach = core.attach)
                }
            }
        }
    }
}
