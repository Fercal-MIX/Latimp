package ro.latimp.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalView
import java.time.Instant
import ro.latimp.core.Agenda
import ro.latimp.core.Ask
import ro.latimp.app.agenda.doneButton
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import kotlinx.serialization.json.JsonArray
import ro.latimp.core.AgendaView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import ro.latimp.app.edit.AddFab
import ro.latimp.app.edit.EditSheet
import ro.latimp.app.edit.LifeSheet
import ro.latimp.app.edit.lifeLabel
import ro.latimp.app.edit.SAVE_ERRORS
import ro.latimp.app.edit.saveDraft
import ro.latimp.app.edit.addDraftArgs
import ro.latimp.core.ItemRules
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.account.AccountBlock
import ro.latimp.app.account.AccountFlow
import ro.latimp.app.account.AccountSheet
import ro.latimp.app.cloud.CloudSync
import ro.latimp.app.agenda.AgendaScreen
import ro.latimp.app.agenda.Btn
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.item
import ro.latimp.app.agenda.mapItem
import ro.latimp.app.agenda.monthLabel
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.str
import ro.latimp.app.family.FamilyCard
import ro.latimp.app.family.FamilySheet
import ro.latimp.app.family.FamilySync
import ro.latimp.app.family.FamilyText
import ro.latimp.app.family.LocalInFamily
import ro.latimp.app.family.familyCode
import ro.latimp.app.first.FirstText
import ro.latimp.app.first.ProfileActs
import ro.latimp.app.first.ProfileCard
import ro.latimp.app.first.ProfileList
import ro.latimp.app.first.ProfileSheet
import ro.latimp.app.first.Tutorial
import ro.latimp.app.free.BreakCard
import ro.latimp.app.free.FreeActs
import ro.latimp.app.free.FreeScreen
import ro.latimp.app.free.FreeSeg
import ro.latimp.app.free.FreeText
import ro.latimp.app.free.WeatherStore
import ro.latimp.app.free.breakNote
import ro.latimp.app.free.tr
import ro.latimp.app.inbox.InboxSheet
import ro.latimp.app.inbox.InboxText
import ro.latimp.app.lock.LocalCover
import ro.latimp.app.lock.LocalLocked
import ro.latimp.app.lock.Lock
import ro.latimp.app.lock.LockMode
import ro.latimp.app.lock.LockScreen
import ro.latimp.app.lock.Reset
import ro.latimp.app.lock.SecurityBlock
import ro.latimp.app.lock.coveredWhen
import androidx.activity.compose.LocalActivity
import ro.latimp.core.Inbox
import ro.latimp.app.agenda.truthy
import ro.latimp.app.agenda.with
import java.time.LocalDateTime
import kotlinx.serialization.json.JsonNull
import ro.latimp.core.Actions
import androidx.compose.runtime.CompositionLocalProvider
import ro.latimp.app.agenda.CancelSheet
import ro.latimp.app.agenda.AgendaNav
import ro.latimp.app.agenda.CarSheet
import ro.latimp.app.agenda.LEDGER_PAGE
import ro.latimp.app.agenda.LocalNowMs
import ro.latimp.app.agenda.LocalRl
import ro.latimp.core.Breaks
import ro.latimp.core.Config
import ro.latimp.core.Idea
import ro.latimp.core.Leisure
import ro.latimp.core.LifeEvents
import ro.latimp.core.Money
import ro.latimp.core.Profile
import ro.latimp.core.Recap
import ro.latimp.core.Saved
import ro.latimp.app.money.ForecastSheet
import ro.latimp.app.money.MoneyBlock
import ro.latimp.app.money.MoneyScreen
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.ZoneId
import ro.latimp.app.agenda.LocalInAppDays
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.remind.NotifBlock
import ro.latimp.app.remind.NotifScreen
import ro.latimp.app.remind.PrimeSheet
import ro.latimp.app.remind.PushLink
import ro.latimp.app.remind.PushState
import ro.latimp.app.remind.ReminderBanner
import ro.latimp.app.remind.ReminderLine
import ro.latimp.app.remind.ShownBanner
import ro.latimp.app.remind.nt
import ro.latimp.app.remind.reminderSummary
import ro.latimp.app.remind.rememberPhoneSwitch
import ro.latimp.core.Reminders
import ro.latimp.core.Sync
import ro.latimp.app.remind.Notifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import ro.latimp.app.agenda.SearchSheet
import ro.latimp.app.agenda.SnoozeSheet
import ro.latimp.app.agenda.SolveSheet
import ro.latimp.app.agenda.WeekCard
import ro.latimp.app.agenda.WeekSheet
import ro.latimp.app.agenda.solves
import ro.latimp.app.agenda.toggleCheck
import ro.latimp.app.attach.AttachBox
import ro.latimp.app.attach.Attachments

private const val FADE_MS = 240
internal const val UNDO_MS = 5000L
private val SIGNED_IN = setOf(R.string.acc_in_saved, R.string.acc_in_phone, R.string.acc_in_cloud)
private val OPENERS = setOf(Btn.EDIT, Btn.DETAILS, Btn.SNOOZE, Btn.SOLVE, Btn.CANCEL_HOW) // deschid o foaie, nu scriu: fără gardă de atingere dublă

/** Foile acțiunilor de pe card; [String] = id-ul termenului. */
private enum class Panel { SNOOZE, SOLVE, CANCEL }

enum class Tab(val label: Int, val tag: String) {
    AGENDA(R.string.tab_agenda, "tab_agenda"),
    FREE(R.string.tab_free, "tab_free"),
    MORE(R.string.tab_more, "tab_more"),
}

@Composable
fun Shell(
    state: JsonObject, today: LocalDate, canWrite: Boolean = true, saveFailed: Int = 0,
    onUpdate: ((JsonObject) -> JsonObject?) -> JsonObject? = { null }, // `AppState.update`: orice scriere pleacă de la starea curentă din memorie, nu de la cea desenată
    clock: () -> Long = System::currentTimeMillis, // ceasul foilor și al etichetei „Amânat” (injectabil în teste)
    tapClock: () -> Long = clock, // ceasul gărzii de atingere dublă: în aplicație, cel care nu se poate da înapoi
    rules: JsonObject? = null, // `content.rules` din panou, peste implicitele site-ului
    fx: JsonObject? = null, // cursul valutar din panou, pentru linia valutară din foaia de editare
    syncEvents: Flow<CloudSync.Event> = emptyFlow(), // mesajele sincronizării, în insulă
    account: AccountFlow? = null, // contul din Mai mult; lipsește doar în testele care nu îl privesc
    openItem: String? = null, onItemOpened: () -> Unit = {}, // termenul din notificarea atinsă
    notifier: Notifier? = null, push: PushLink? = null, onPlan: () -> Unit = {}, // notificările telefonului, legătura cu serverul și refacerea programului lor; lipsesc doar în testele care nu le privesc
    mailRem: Boolean = false, // `app.mail_rem.on` din panou: memento-urile pe e-mail
    inbox: InboxText = remember { InboxText() }, // foaia „Trimite către LaTimp” și textul primit din „Partajează”
    lock: Lock? = null, reset: Reset? = null, // blocarea cu PIN și „Am uitat PIN-ul”; lipsesc doar în testele care nu le privesc
    family: FamilySync? = null, familyText: FamilyText = remember { FamilyText() }, // Familia și ce e scris în foaia ei; `null` = oprită din panou sau nu se poate scrie
    firstText: FirstText = remember { FirstText() }, // tutorialul primului termen, profilul și „Eveniment de viață”: ce e scris și ales în foile lor
    freeText: FreeText = remember { FreeText() }, content: JsonObject? = null, // „Timp liber”: ce e ales, scris și primit; `content` din panou, cu ideile lui
    weather: WeatherStore? = null, // vremea automată; lipsește doar în testele care nu o privesc
    attach: Attachments? = null, // documentele atașate; `null` = nu se poate scrie
    unsaved: Boolean = true, // ultima scriere a eșuat; la deschiderea ecranului, eșecurile rezolvate nu se mai anunță
) {
    val snack = remember { SnackbarHostState() } // doar „Anulează” de la ștergere: pe site `undoToast` nu trece prin `toast`, deci nici aici prin insulă
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val view = LocalView.current
    // Mesajele simple (`toast` pe site) trec prin insulă; textul se arată în limba aplicației, dar felul (verde, roșu, teracotă) se alege după textul românesc, ca `kind()`.
    val island = remember { IslandMessages(scope) { hapticFor(view, it) } }
    fun note(@StringRes id: Int, vararg a: Any) = island.show(ctx.getString(id, *a), kind(roText(ctx, id, *a)))
    fun noteCount(@PluralsRes id: Int, n: Int, vararg a: Any) = island.show(ctx.resources.getQuantityString(id, n, n, *a), kind(roContext(ctx).resources.getQuantityString(id, n, n, *a)))
    // Cu preluarea eșuată nu se știe niciun PIN, dar nici agenda nu e încărcată: rămâne mesajul ei, nu un ecran de care nu se poate trece.
    val locked = canWrite && lock?.locked == true
    val writes = rememberUpdatedState(canWrite); val cover = remember(lock) { { writes.value && lock?.hidden == true } }
    LaunchedEffect(locked) { island.held = locked }
    // O scriere eșuată nu ascunde „Anulează”: mesajul apare după ce fereastra de anulare s-a închis.
    var undoOpen by remember { mutableIntStateOf(0) } // ferestre de anulare deschise (ștergeri suprapuse)
    var failShown by remember { mutableIntStateOf(if (unsaved) 0 else saveFailed) }
    LaunchedEffect(saveFailed, undoOpen) { if (saveFailed > failShown && undoOpen == 0) { failShown = saveFailed; note(R.string.save_failed) } }
    LaunchedEffect(syncEvents) {
        syncEvents.collect { e ->
            when (e) {
                CloudSync.Event.Saving -> island.show(ctx.getString(R.string.sync_saving), Kind.BUSY, 0)
                CloudSync.Event.Saved -> island.done(ctx.getString(R.string.item_saved))
                CloudSync.Event.Ended -> island.done(null)
                CloudSync.Event.Busy -> island.show(ctx.getString(R.string.sync_busy), Kind.WAIT)
            }
        }
    }
    var tab by rememberSaveable { mutableStateOf(Tab.AGENDA) }
    // Starea vederii (`FIL`, `CALV`, `LIM` din site): a ecranului, nu a datelor; se păstrează la rotire, nu se scrie în `buzunar.v2`.
    var fil by rememberSaveable { mutableStateOf("all") }
    var calv by rememberSaveable { mutableStateOf("list") }
    var lim by rememberSaveable { mutableStateOf(LEDGER_PAGE) }
    var cmo by rememberSaveable { mutableIntStateOf(0) } // `CMO`: luna calendarului, în luni față de azi
    var cday by rememberSaveable { mutableStateOf("") } // `CDAY`: ziua aleasă în calendar, "" = niciuna
    var searchOpen by remember { mutableStateOf(false) }
    var jumpId by remember { mutableStateOf<String?>(null) } // `jumpTo`: cererea de „du-mă la card”; [jumpSeq] o repetă și pentru același id
    var jumpSeq by remember { mutableIntStateOf(0) } // nu se salvează: la rotire n-are voie să repete saltul
    var forecastOpen by remember { mutableStateOf(false) } // „Următoarele 12 luni”
    var weekOpen by remember { mutableStateOf(false) } // „Săptămâna ta”, din Notificări
    var yearOpen by remember { mutableStateOf(false) } // „Anul tău în LaTimp”
    var moneyOpen by rememberSaveable { mutableStateOf(false) } // ecranul Banii mei, în fila Mai mult (`VIEW=="abst"`); stare de ecran, nu se scrie în `buzunar.v2`
    var moneyCat by rememberSaveable { mutableStateOf("") } // `ABOPEN`: categoria împărțită, "" = toate
    var notifOpen by rememberSaveable { mutableStateOf(false) } // ecranul Notificări (`VIEW=="notif"`)
    LaunchedEffect(tab) { if (tab != Tab.MORE) { moneyOpen = false; moneyCat = ""; notifOpen = false } } // `tab()` (q2): la plecarea din Mai mult vederea revine la principală
    var carSheet by remember { mutableStateOf<String?>(null) } // foaia mașinii: "" = mașină nouă, altfel id-ul ei
    var navOpen by remember { mutableStateOf(false) } // meniul filei active, deschis
    // Foaia deschisă: ciorna (termenul nou sau copia celui editat) și dacă e editare. Doar cât se poate scrie.
    var sheet by remember { mutableStateOf<Pair<JsonObject, Boolean>?>(null) }
    var panel by remember { mutableStateOf<Pair<Panel, String>?>(null) }
    var fabShown by remember { mutableStateOf(true) }
    // „+” alunecă afară la derulare în jos și revine la derulare în sus, ca pe site.
    val scroll = remember { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y < -1f) fabShown = false else if (available.y > 1f) fabShown = true; return Offset.Zero }
    } }
    // Ștergerea ca pe site (q8h): cardul se estompează, apoi se scoate și se scrie pe disc la loc; 5 s „Anulează” pune elementul (ținut în memorie) pe aceeași poziție și scrie iar.
    val latest by rememberUpdatedState(state)
    val fadeMs = if (reduceMotion(latest, ctx)) 0 else FADE_MS
    var fadingId by remember { mutableStateOf<String?>(null) }
    /** Bara „Anulează”, cinci secunde; apăsată, [back] pune la loc ce s-a șters și [done] o spune. */
    suspend fun offerUndo(@StringRes msg: Int, @StringRes done: Int, back: (JsonObject) -> JsonObject) {
        val r = try {
            undoOpen++
            snack.currentSnackbarData?.dismiss()
            withTimeoutOrNull(UNDO_MS) { snack.showSnackbar(ctx.getString(msg), ctx.getString(R.string.undo), duration = SnackbarDuration.Indefinite) }
        } finally { undoOpen-- }
        if (r == SnackbarResult.ActionPerformed) { if (onUpdate { cur -> back(cur).takeIf { it !== cur } } != null) note(done) }
    }
    fun delete(id: String) {
        sheet = null
        fadingId = id // înainte de `launch`: între foaia închisă și ștergere nu are voie să se strecoare un text partajat
        scope.launch {
            if (fadeMs > 0) delay(fadeMs.toLong())
            var out: Pair<Int, JsonObject>? = null
            onUpdate { cur -> val (gone, r) = ItemRules.remove(cur, id); out = r; gone.takeIf { r != null } }
            fadingId = null
            val removed = out ?: return@launch
            note(R.string.item_deleted) // `delItem` (q3b:68) întâi „Șters”, apoi bara „Anulează” (q8h)
            offerUndo(R.string.deleted, R.string.restored) { ItemRules.restore(it, removed.first, removed.second) }
        }
    }
    // Acțiunile cardului (q3c `renew`, q8i `spDone`, q3a `mark`): scriu prin `update`; o a doua atingere în 600 ms pe același buton se ignoră.
    val guard = remember(tapClock) { TapGuard(tapClock) }
    var flashId by remember { mutableStateOf<String?>(null) }
    val loc = appLocale()
    fun flash(id: String) { if (!reduceMotion(latest, ctx)) scope.launch { flashId = id; delay(900); if (flashId == id) flashId = null } }
    fun act(b: Btn, x: JsonObject) {
        val id = (x["id"] as? JsonPrimitive)?.content ?: return
        if (!canWrite || (b !in OPENERS && !guard.allow(id + b.tag))) return
        when (b) {
            Btn.DONE, Btn.PAID, Btn.RENEWED, Btn.MADE -> {
                var r: Actions.Renewed? = null
                val s = onUpdate { cur -> Actions.renew(cur, id, today, LocalDateTime.now()).also { r = it }.let { k -> when (k) { is Actions.Renewed.Moved -> k.state; is Actions.Renewed.Removed -> k.state; is Actions.Renewed.OpenEdit -> k.state; is Actions.Renewed.NoOp -> k.state } } } // `.state` se scrie și la OpenEdit/NoOp (hab, peakM)
                when (val k = r) {
                    is Actions.Renewed.Moved -> { flash(id); note(R.string.msg_next_due, shortDate(LocalDate.parse(k.d), loc)) }
                    is Actions.Renewed.Removed -> note(R.string.msg_removed)
                    is Actions.Renewed.OpenEdit -> s?.item(id)?.let { sheet = it to true }
                    else -> {}
                }
            }
            Btn.CELEBRATE -> {
                onUpdate { cur -> cur.mapItem(id) { it.with("spd", it["d"] ?: JsonNull) } }
                note(if ((x["t"] as? JsonPrimitive)?.content == "zi") R.string.msg_birthday else R.string.msg_checked)
            }
            Btn.MARK -> { onUpdate { cur -> cur.mapItem(id) { it.with("k", JsonPrimitive(!truthy(it["k"]))) } }?.item(id)?.let { if (truthy(it["k"])) flash(id) } } // `fxCard` doar la marcare (q8h)
            Btn.EDIT, Btn.DETAILS -> sheet = x to true // pe site „Detalii” al abonamentului cheamă tot `editItem`
            Btn.SNOOZE -> panel = Panel.SNOOZE to id
            Btn.SOLVE -> panel = Panel.SOLVE to id
            Btn.CANCEL_HOW -> panel = Panel.CANCEL to id
        }
    }
    // `addForCar` (q3a): foaia de termen nou, cu mașina aleasă.
    fun addForCar(carId: String) {
        val k = (state["cars"] as? JsonArray)?.firstOrNull { (it as? JsonObject)?.get("id").let { v -> v is JsonPrimitive && v.content == carId } } as? JsonObject ?: return
        sheet = JsonObject(linkedMapOf("g" to JsonPrimitive("auto"), "t" to JsonPrimitive("itp"), "n" to (k["n"] ?: JsonPrimitive("")), "car" to JsonPrimitive(carId), "d" to JsonPrimitive(""), "rep" to JsonPrimitive(24), "note" to JsonPrimitive(""))) to false
    }
    // `jumpTo` (q9w): filtrul pe „Toate”, vederea pe „Listă”, apoi cardul în centru și clipește (AgendaScreen așteaptă să fie așezat).
    fun setCalv(v: String) { calv = v; cday = "" } // `viewSeg` (q5e): `CALV=…;CDAY=''`
    fun jumpTo(id: String) { fil = "all"; setCalv("list"); tab = Tab.AGENDA; jumpId = id; jumpSeq++ }
    // `ltiGo` (q9i:137), „Deschide” din insulă: doar trece pe Agendă și duce la card, fără să schimbe filtrul sau vederea; cardul care nu e desenat nu face nimic.
    fun openFromIsland(id: String) { tab = Tab.AGENDA; jumpId = id; jumpSeq++ }
    // Notificările (3b): telefonul, bannerul cu ce s-a ratat și întrebarea de după primul termen
    val phone = rememberPhoneSwitch(notifier, push, state, canWrite, { f -> if (canWrite) onUpdate { cur -> f(cur.nt).takeIf { it != cur.nt }?.let { cur.with("nt", it) } } }, onPlan) { note(it) }
    val reached = phone.push == PushState.On || truthy(state.nt["mail"]) // `chOn`: memento-urile ajung și în afara aplicației
    val rl = remember(rules) { Config.rl(rules) }
    var banner by rememberSaveable(stateSaver = ShownBanner.Saver) { mutableStateOf<ShownBanner?>(null) }
    var prime by rememberSaveable { mutableStateOf(false) } // întrebarea e datorată; trece peste rotire
    var primeJoined by rememberSaveable { mutableStateOf(false) } // datorată conectării, nu primului termen
    var primeShown by rememberSaveable { mutableStateOf(false) } // deschisă o dată, după rotire revine pe loc
    LaunchedEffect(prime) { if (prime) delay(500); primeShown = prime }
    LaunchedEffect(account) { account?.messages?.collect {
        note(it)
        if (it == R.string.acc_signed_out || it == R.string.acc_deleted) snack.currentSnackbarData?.dismiss() // „Anulează” ar aduce înapoi un termen cu documentele șterse
        // telefon nou, cont care vrea memento-uri: altfel ar tăcea fără să știe nimeni
        if (it in SIGNED_IN && notifier?.unasked == true) {
            notifier.chosen = true; primeJoined = true; prime = true
            if (writes.value) onUpdate { cur -> cur.takeIf { !truthy(it.nt["ask"]) }?.with("nt", cur.nt.with("ask", JsonPrimitive(today.toString()))) } // nu vine din nou după primul termen
        }
        if (it in SIGNED_IN && account.why == R.string.fam_why) familyText.isOpen = true
    } }
    LaunchedEffect(attach) { attach?.messages?.collect { (id, m) -> if (sheet?.first?.str("id") != id) note(m.id, m.n) } } // în formularul lui, mesajul e lângă documente
    LaunchedEffect(reset) { reset?.messages?.collect { note(it) } }
    // Pe site `onb` îl scriu întrebările de pornire, care aici lipsesc; fără el nu există nici banner, nici istoric. Se scrie la primul termen, nu la revenire, altfel memento-ul de până atunci s-ar pierde; `nl` = acum, ca să nu sune ce a fost înainte.
    fun unstarted(s: JsonObject) = !truthy(s["onb"]) && Sync.realCount(s) > 0
    val starts = notifier != null && canWrite && unstarted(state)
    LaunchedEffect(starts) { if (starts) onUpdate { cur -> cur.takeIf(::unstarted)?.with("onb", JsonPrimitive(true))?.with("nl", JsonPrimitive(clock())) } }
    if (notifier != null) LifecycleResumeEffect(canWrite, rl, locked) { // `remCheck` (q5b, q5c): la pornire, la fiecare revenire și după deblocare; mută `nl`, deci nu sub ecranul blocat
        val job = if (locked) null else scope.launch {
            delay(700)
            if (canWrite) onUpdate { cur -> Reminders.banner(cur, Instant.ofEpochMilli(clock()), ZoneId.systemDefault(), rl, typeNames(roContext(ctx))).let { (next, b) -> if (b != null) banner = ShownBanner(b.title, b.body, clock()); next.takeIf { it !== cur } } }
        }
        onPauseOrDispose { job?.cancel() }
    }
    fun openNotif() { tab = Tab.MORE; moneyOpen = false; notifOpen = true } // `notifGo`
    // `famOpen` (q7f): codul deja făcut se vede și fără cont
    fun openFamily() { if (latest.familyCode() == null && (latest["acct"] !is JsonObject || account?.expired == true)) account?.open(R.string.fam_why) else familyText.isOpen = true }
    // `mailTog` (q7y): alegerea pleacă la server cu programul ([PushLink]), care se reface la orice schimbare a stării
    fun mailTog() {
        if (latest["acct"] !is JsonObject) { account?.open(R.string.ntf_mail_why); return }
        if (!canWrite) return
        val on = truthy(onUpdate { cur -> cur.with("nt", cur.nt.with("mail", JsonPrimitive(!truthy(cur.nt["mail"])))) }?.nt?.get("mail"))
        note(if (on) R.string.ntf_mail_on else R.string.ntf_mail_off)
    }
    // Atingerea unei notificări (`localNotificationActionPerformed`, q9n): termenul în editare, peste Agendă; dacă nu mai există, doar Agenda.
    // O foaie în care se poate scrie rămâne deschisă, cu ce e în ea; cererea așteaptă închiderea ei.
    val didOpen by remember(freeText) { derivedStateOf { freeText.did != null } } // altfel fiecare literă din foaia ei ar redesena toată aplicația
    val form = sheet != null || carSheet != null || account?.step != null || (family != null && familyText.isOpen) || firstText.isOpen || didOpen
    val writing = form || inbox.isOpen
    LaunchedEffect(family == null, familyText.isOpen) { if (family == null) familyText.close() } // oprită din panou, foaia nu revine singură la repornire
    var pinMode by remember { mutableStateOf<LockMode?>(null) } // alegerea sau oprirea PIN-ului, din „Securitate”
    var proposals by remember { mutableStateOf(false) } // „De completat”, ca listă
    fun closeViews() { navOpen = false; searchOpen = false; forecastOpen = false; weekOpen = false; yearOpen = false; panel = null; pinMode = null; proposals = false }
    fun closeOthers() { closeViews(); prime = false; freeText.holidays = false }
    LaunchedEffect(locked) { if (locked) closeViews() } // formularul și întrebarea despre notificări rămân și revin
    LaunchedEffect(openItem, writing, locked) {
        if (openItem == null || locked) return@LaunchedEffect
        val open = (sheet?.first?.get("id") as? JsonPrimitive)?.content == openItem // chiar termenul cerut
        if (writing && !open) return@LaunchedEffect
        if (!open) {
            tab = Tab.AGENDA; closeOthers()
            if (canWrite) latest.item(openItem)?.let { sheet = it to true }
        }
        onItemOpened()
    }
    // Textul partajat (`ltShare`, q9x) așteaptă aici: preluarea datelor vechi, deblocarea, termenul din notificarea atinsă, orice foaie în care s-a scris, bara „Anulează” (ar sta sub foaie) și întrebarea despre notificări (nu mai revine).
    // Peste un mesaj neatins se pune cel nou, ca pe site.
    val busy = form || inbox.typed || fadingId != null || undoOpen > 0 || prime
    LaunchedEffect(inbox.shared, busy, openItem, canWrite, locked) {
        val text = inbox.shared
        if (text == null || locked) return@LaunchedEffect
        if (!canWrite) { note(R.string.inb_no_agenda); return@LaunchedEffect } // ecranul apare abia după preluare: fără scriere înseamnă că ea a eșuat
        if (busy) { note(R.string.inb_wait); return@LaunchedEffect }
        if (openItem != null && !inbox.isOpen) return@LaunchedEffect
        closeOthers(); inbox.shared = null; inbox.open(text)
    }
    // `primeOpen`, o singură dată, după primele termene adevărate, oricâte vin odată: semnul se pune acum, nu după cele 500 ms, ca o rotire între ele să nu piardă întrebarea
    fun askAfterFirst() {
        if (notifier != null && !reached && !truthy(latest.nt["ask"])) { notifier.chosen = true; primeJoined = false; prime = onUpdate { cur -> cur.with("nt", cur.nt.with("ask", JsonPrimitive(today.toString()))) } != null }
    }
    // `fisPack` (q3c): termenele fiscale obișnuite care lipsesc
    fun fisPack() {
        if (!canWrite) return
        var n = 0; val none = Sync.realCount(latest) == 0
        onUpdate { cur -> val (s, k) = ItemRules.fisPack(cur, today); n = k; s.takeIf { k > 0 } }
        fil = "fis"
        if (none && n > 0) askAfterFirst()
        if (n == 0) note(R.string.fis_have) else note(if (n == 1) R.string.fis_added_one else R.string.fis_added_many, n)
    }
    // `inboxSave`
    fun saveInbox(o: JsonObject) {
        if (!canWrite || !inbox.isOpen) return // foaia s-a închis: a doua atingere
        val id = ItemRules.uid(); val none = Sync.realCount(latest) == 0
        val x = onUpdate { cur -> Inbox.add(cur, o, id, today) }?.item(id) ?: return
        inbox.close(); jumpTo(id); note(R.string.inb_added, Agenda.title(x, typeNames(ctx))); if (none) askAfterFirst()
    }
    // „Salvează în agendă” din tutorial, pe drumul formularului; întoarce de ce nu s-a salvat
    fun saveFirst(): Int? {
        if (!canWrite || firstText.start == null) return null // foaia s-a închis: a doua atingere
        val d = firstText.draft; val none = Sync.realCount(latest) == 0; var refused: Saved.Err? = null
        onUpdate { cur -> saveDraft(cur, d, today, ItemRules::uid).also { refused = it as? Saved.Err }.let { (it as? Saved.Ok)?.state } }
        refused?.let { return SAVE_ERRORS[it.message] ?: R.string.save_failed }
        firstText.end(); note(R.string.item_added); if (none) askAfterFirst()
        return null
    }
    val profile = ProfileActs(
        open = { proposals = false; firstText.profile = Profile.selected(latest) }, list = { proposals = true },
        hide = { proposals = false; if (canWrite) onUpdate { cur -> Profile.hide(cur) } },
        add = { g, t -> proposals = false; if (canWrite) sheet = Profile.draft(g, t) to false },
        skip = { g, t -> if (canWrite && guard.allow("prof_skip")) onUpdate { cur -> Profile.skip(cur, g, t) }?.let { if (Profile.suggestions(it).isEmpty()) proposals = false } }, // rândurile urcă: a doua atingere ar cădea pe următorul
    )
    fun saveProfile() {
        val keys = firstText.profile ?: return
        if (!canWrite) return
        val s = onUpdate { cur -> Profile.select(cur, keys) } ?: return
        firstText.profile = null; fil = "all"
        if (keys.isNotEmpty()) Profile.suggestions(s).size.let { n -> if (n > 0) noteCount(R.plurals.prof_ready, n) else note(R.string.prof_all) }
    }
    // `lifeAdd`
    fun addLife(rows: List<LifeEvents.Row>) {
        val kind = firstText.life?.kind ?: return // foaia s-a închis: a doua atingere
        if (!canWrite) return
        var n = 0; val none = Sync.realCount(latest) == 0
        onUpdate { cur -> LifeEvents.add(cur, kind, rows, LocalDateTime.now(), ItemRules::uid).takeIf { it !== cur }?.also { n = Sync.realCount(it) - Sync.realCount(cur) } }
        firstText.life = null
        if (n > 0) { fil = "all"; tab = Tab.AGENDA; noteCount(R.plurals.life_added, n, ctx.getString(lifeLabel(kind))); if (none) askAfterFirst() }
    }
    fun askIdeas(a: Ask, wx: String?) {
        if (!guard.allow("ideas")) return // primul set ar trece nevăzut
        freeText.request(a, content, wx)
        // `fsMark("idea")` (q7z): pasul din „Primii pași”, în starea comună cu site-ul
        if (canWrite) onUpdate { cur -> (cur["fs"] as? JsonObject)?.takeIf { !truthy(it["idea"]) }?.let { cur.with("fs", it.with("idea", JsonPrimitive(1))) } }
    }
    /** Scoate ceva din lista [k] a stării, cu [f]; pe site dispare pe loc, aici se poate pune înapoi, ca un termen șters. */
    fun take(k: String, @StringRes msg: Int, f: (JsonObject) -> JsonObject) {
        var was: JsonObject? = null
        val left = onUpdate { cur -> was = cur; f(cur).takeIf { it !== cur } } ?: return
        val before = was ?: return
        scope.launch { offerUndo(msg, R.string.free_back) { Leisure.putBack(k, before, left, it) } }
    }
    // `saveIdea`: comutator după titlu
    fun saveIdea(i: Idea) {
        if (!canWrite || !guard.allow("idea_save")) return // în „Salvate” cardurile urcă: a doua atingere ar cădea pe următorul
        val save = { cur: JsonObject -> Leisure.save(cur, i, clock()) }
        if (Leisure.saved(latest).any { it.t == i.t }) take("saved", R.string.idea_removed, save)
        else if (onUpdate { cur -> save(cur).takeIf { it !== cur } } == null) island.show(ctx.getString(R.string.idea_full), Kind.INF) // „salvate” din text l-ar face reușită
        else note(R.string.idea_saved)
    }
    // `unsave`: chiar ideea atinsă, nu prima cu titlul ei
    fun unsaveIdea(i: Idea) { if (canWrite && guard.allow("idea_save")) take("saved", R.string.idea_gone) { Leisure.unsave(it, i) } }
    // `tlAdd` și, cu [offer], `tlPick`: propunerea aleasă se spune, fiindcă lista e mai sus
    fun listAdd(k: String, name: String, offer: Boolean): Boolean {
        if (!canWrite || !guard.allow("tl_add", if (offer) name else "")) return false
        if (name.isBlank()) { note(R.string.tl_empty); return false }
        if (onUpdate { cur -> Leisure.listAdd(cur, k, name).takeIf { it !== cur } } == null) { note(R.string.tl_full); return false }
        if (offer) note(R.string.tl_added, tr(Leisure.lists.first { it.first == k }.second, loc).lowercase(loc))
        return true
    }
    // Rândul bifat coboară, cel șters lasă locul următorului: o singură cheie pentru toate, ca atingerea dublă să nu cadă pe vecin
    fun listTick(id: String, done: Boolean) {
        if (!canWrite || !guard.allow("tl_row", id)) return
        var also = false
        onUpdate { cur -> Leisure.listDone(cur, id, done, today).takeIf { it !== cur }?.also { also = it["ch"] !== cur["ch"] } }
        if (also) note(R.string.tl_also)
    }
    fun listRemove(id: String) { if (canWrite && guard.allow("tl_row", id)) take("tl", R.string.tl_gone) { Leisure.listDelete(it, id) } }
    fun challenge(on: Boolean) {
        if (!canWrite || !guard.allow("ch_set")) return
        onUpdate { cur -> Leisure.challengeSet(cur, on).takeIf { it !== cur } }; note(if (on) R.string.ch_started else R.string.ch_stopped)
    }
    // `chSave`; [t] `null` = scoate bifa
    fun challengeDid(t: String?) {
        if (!canWrite || freeText.did == null) return // foaia s-a închis: a doua atingere
        freeText.did = null
        val s = onUpdate { cur -> Leisure.challengeDone(cur, t, today).takeIf { it !== cur } }
        if (s == null || t == null) return
        val n = Leisure.streak(s, YearMonth.from(today))
        if (n > 1) noteCount(R.plurals.ch_bravo, n) else note(R.string.ch_ticked, monthLabel(today, today, loc).let { if (loc.language == "ro") it.lowercase(loc) else it })
    }
    val maxT = Agenda.maxT(state)
    val urgent = remember(state, today) { AgendaView.urgent(state, today, maxT, Instant.ofEpochMilli(clock())) } // `urg()` (q9i); amânările după ceasul injectat
    val breakSoon = remember(state, today) { Breaks.warn(state, today) }
    fun weekGo(x: JsonObject) { weekOpen = false; if (solves(x)) act(Btn.SOLVE, x) else x.str("id")?.let(::jumpTo) }
    val nav = AgendaNav(
        fil, calv, lim, jumpId, jumpSeq, onFilters = { navOpen = true }, onSearch = { searchOpen = true }, onJumpDone = { jumpId = null },
        onCalv = ::setCalv, cmo = cmo, cday = cday, onMonth = { m, d -> cmo = m; cday = d },
        // `calAdd` (q5e): `editItem()` (grupul filtrului activ; `draftNew` cade pe abonament la „Toate”) cu data zilei alese
        onAddOn = { d -> if (canWrite) sheet = ItemRules.draftNew(fil, null, today).with("d", JsonPrimitive(d)) to false },
        onMore = { lim += LEDGER_PAGE }, onFlash = ::flash, onEditCar = { carSheet = it ?: "" }, onAddForCar = ::addForCar, onFisPack = ::fisPack,
        onStart = { if (canWrite) firstText.begin(it, latest, today) }, onOther = { if (canWrite) sheet = ItemRules.draftNew("all", null, today) to false },
        onUnsure = profile.open.takeIf { Profile.selected(state).isEmpty() }, profile = { ProfileCard(state, profile) },
        // `wkCard()+alertsPlus()` (q5h): minivacanța stă în insulă cât are ceva urgent, altfel aici
        week = { if (Recap.showWeek(state, today)) WeekCard(state, today, onClose = { onUpdate { cur -> cur.with("wkd", JsonPrimitive(Recap.weekKey(today))) } }, onGo = ::weekGo); breakSoon?.takeIf { urgent.isEmpty() }?.let { BreakCard(it) } },
        // `budSet` (q5e): scrie `bud` o singură dată, cu valoarea normalizată; câmpul cheamă doar la confirmare
        onBudget = { k, raw -> if (canWrite) onUpdate { cur -> cur.with("bud", Money.budSet(cur["bud"] as? JsonObject, k, raw)) } },
        onForecast = { forecastOpen = true },
    )
    val backdrop = rememberBackdrop()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val badge = remember(state, today) { AgendaView.urgentCount(state, today, maxT) } // `urgent()` (q3a): insigna filei Agendă
    val ui = state["ui"] as? JsonObject
    var pointer by remember { mutableStateOf<Offset?>(null) } // unde e degetul, ca fața să se uite spre el (`pointermove`)
    val still = fadeMs == 0 // `reduceMotion`: estomparea, bara și meniurile apar instant
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val chipsData = remember(state) { AgendaView.chips((state["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()) }
    // Atingerea filei (q8l): cu meniul deschis îl închide și, dacă e altă filă, o alege; pe cea activă din Agendă îl deschide.
    fun tapTab(t: Tab) {
        if (navOpen) { navOpen = false; if (t != tab) tab = t }
        else if (t != tab) tab = t
        else if (t == Tab.MORE) { moneyOpen = false; moneyCat = ""; notifOpen = false } // `tab()` (q2): atingerea filei Mai mult te întoarce la vederea principală
        else navOpen = true // shortcut: meniul Mai mult vine la etapa 7
    }
    CompositionLocalProvider(LocalInFamily provides (family != null && state.familyCode() != null), LocalRl provides rl, LocalLocked provides locked, LocalCover provides cover, LocalBackdrop provides backdrop, LocalInAppDays provides if (reached) -1 else maxT, LocalSheetNote provides if (inbox.shared != null && busy) stringResource(R.string.inb_wait) else null) {
    // Doar în afara Agendei; la rădăcină înapoi rămâne al sistemului (închidere, predictive back).
    BackHandler(enabled = tab != Tab.AGENDA) { tab = Tab.AGENDA }
    BackHandler(enabled = navOpen) { navOpen = false }
    // Banii mei: întâi iese din categorie, apoi din ecran, apoi (handlerul de mai sus) la Agendă, ca `Escape` din q8j
    BackHandler(enabled = tab == Tab.MORE && moneyOpen) { if (moneyCat.isNotEmpty()) moneyCat = "" else moneyOpen = false }
    BackHandler(enabled = tab == Tab.MORE && notifOpen) { notifOpen = false }
    BackHandler(enabled = sheet != null) { sheet = null } // foaia de editare întâi (`!ov.on` din q8j); pe dispozitiv o închide și fereastra ei, aici doar asigură ordinea
    if (navOpen) BackdropEffect(menu = true)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).coveredWhen(locked, cover).pointerInput(still) {
        if (still) return@pointerInput
        awaitPointerEventScope { while (true) { pointer = awaitPointerEvent(PointerEventPass.Initial).changes.lastOrNull()?.position } }
    }) {
        // Pagina se estompează sub foi și meniuri; „+”, bara cu meniul deschis și mesajele rămân limpezi, deasupra voalului.
        Box(Modifier.fillMaxSize().testTag("page").backdropBlur(backdrop, still).nestedScroll(scroll)) {
            if (tab == Tab.AGENDA) CompositionLocalProvider(LocalNowMs provides clock) { AgendaScreen(state, today, canWrite, fadingId, fadeMs, flashId, navInset + BAR_RESERVE, statusTop + ISLAND_RESERVE, nav, ::act) }
            else if (tab == Tab.MORE && moneyOpen) MoneyScreen(
                state, moneyCat.ifEmpty { null }, { moneyCat = it.orEmpty() }, onEdit = { id -> if (canWrite) state.item(id)?.let { sheet = it to true } },
                onAdd = { if (canWrite) { tab = Tab.AGENDA; sheet = ItemRules.draftNew("sub", null, today) to false } }, still = still,
                onClose = { moneyOpen = false; moneyCat = "" }, top = statusTop + ISLAND_RESERVE, bottom = navInset + BAR_RESERVE,
            )
            else if (tab == Tab.MORE && notifOpen) NotifScreen(
                state, today, phone, mailRem, canWrite, clock, { f -> if (canWrite) onUpdate(f) }, ::mailTog, { id, a -> if (a == null) note(id) else note(id, a) },
                onWeek = { weekOpen = true }, onClose = { notifOpen = false }, top = statusTop + ISLAND_RESERVE, bottom = navInset + BAR_RESERVE,
            )
            else if (tab == Tab.MORE) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = statusTop + ISLAND_RESERVE, bottom = navInset + BAR_RESERVE)) {
                // shortcut: din Mai mult sunt aici doar blocurile Banii mei, Familie și contul, rândul Notificări și Securitate; grupurile (Cont și date, Setări, Ajutor) și rândul „Banii mei” din meniul barei vin la etapa 7
                MoneyBlock(Money.sum((state["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()), { moneyOpen = true }, still)
                if (family != null) FamilyCard(family, state.familyCode() != null, today, ::openFamily)
                if (account != null) AccountBlock(state["acct"] as? JsonObject, account.info.collectAsState().value, clock, canWrite, onYear = { yearOpen = true }) { account.open() }
                NotifBlock(reminderSummary(state, today)) { notifOpen = true }
                if (lock != null && canWrite) SecurityBlock(lock, { pinMode = it }) { note(it) }
                Text(stringResource(tab.label), Modifier.fillMaxWidth().padding(top = 48.dp).testTag("tab_title"), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            }
            else FreeScreen(state, today, content, freeText, weather, clock, FreeActs(
                ask = ::askIdeas, save = ::saveIdea, unsave = ::unsaveIdea, toAgenda = { if (canWrite) sheet = Leisure.toDraft(it, today) to false }, search = { searchOpen = true }, tip = { note(it) },
                add = ::listAdd, tick = ::listTick, remove = ::listRemove, challenge = ::challenge, did = ::challengeDid,
            ), top = statusTop + ISLAND_RESERVE, bottom = navInset + BAR_RESERVE)
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(statusTop).background(MaterialTheme.colorScheme.background)) // `body::before` (q1): pagina derulată nu trece pe sub ceas
        }
        val veil by animateFloatAsState(if (backdrop.menuOpen) 1f else 0f, if (still) snap() else tween(250), label = "veil")
        if (veil > 0f) Box(Modifier.fillMaxSize().background(menuVeil().let { it.copy(alpha = it.alpha * veil) }).then(if (navOpen) Modifier.pointerInput(Unit) { detectTapGestures { navOpen = false } } else Modifier))
        // „+” stă între voal și bară: meniul Agendei deschis îl acoperă, ca pe site (`.afab` și `.nmenu` au z-index 12, meniul vine mai târziu)
        if (tab == Tab.AGENDA) Row(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = navInset + BAR_GAP + BAR_HEIGHT + 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // textul de așteptare rămâne la vedere; doar „+” alunecă afară la derulare
            if (!canWrite) Text(stringResource(R.string.loading), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AnimatedVisibility(fabShown, exit = slideOutVertically { it * 2 } + fadeOut()) {
                AddFab(canWrite) { k ->
                    if (k == "inbox") { inbox.open(""); return@AddFab }
                    if (k == "life") { firstText.life = FirstText.Life(LifeEvents.Kind.car, LifeEvents.defaultDate(LifeEvents.Kind.car, today)); return@AddFab }
                    val (g, t) = addDraftArgs(k); sheet = ItemRules.draftNew(g, t, today) to false
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().backdropBlur(backdrop, still, exempt = navOpen), Alignment.BottomCenter) {
            if (!navOpen) Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.65f to MaterialTheme.colorScheme.background))) // `.nav:before`
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = navInset + BAR_GAP), Alignment.BottomCenter) {
                NavMenu(if (navOpen) tab else null, still, fil, calv, chipsData, freeText.seg, Leisure.saved(state).size, onFil = { fil = it; navOpen = false }, onCalv = { setCalv(it); navOpen = false },
                    onSeg = { freeText.seg = it; navOpen = false }, onClose = { navOpen = false })
                NavBar(tab, navOpen, still, ::tapTab, badge = badge)
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = navInset + BAR_GAP + BAR_HEIGHT + 8.dp))
        Island(
            island, urgent, today, statusTop + 8.dp, truthy(ui?.get("simple")), still, (ui?.get("fs") as? JsonPrimitive)?.content.let { it == "l" || it == "xl" }, islandCompact(backdrop), canWrite,
            clock, { pointer }, { hapticFor(view, it) }, onDone = { x -> act(doneButton((x["g"] as? JsonPrimitive)?.content), x) }, onOpen = ::openFromIsland,
            reminder = reminderSummary(state, today), onReminder = ::openNotif, breakNote = breakSoon?.let { breakNote(it) },
        )
        banner?.let { ReminderBanner(it, clock, still, statusTop, Modifier.align(Alignment.TopCenter), onOpen = { banner = null; tab = Tab.AGENDA }, onGone = { banner = null }) }
    }
    sheet?.takeIf { canWrite }?.let { (draft, editing) ->
        val first = remember { booleanArrayOf(false) } // salvarea a adus primul termen adevărat (`saveItem`, q8b)
        EditSheet(state, draft, editing, today, { f -> onUpdate(f).also { s -> first[0] = !editing && s != null && Sync.realCount(state) == 0 } }, onSaved = {
            note(if (editing) R.string.item_saved else R.string.item_added)
            if (first[0]) askAfterFirst()
        }, onDelete = { delete((draft["id"] as? JsonPrimitive)?.content.orEmpty()) }, onDismiss = { sheet = null }, fx = fx,
            reminder = { d -> if (notifier != null) ReminderLine(state, d, phone) }, guard = guard,
            onCarField = { ref, k, v -> onUpdate { cur -> ItemRules.setCarField(cur, ref, k, v).takeIf { it !== cur } } },
            documents = { x -> if (attach != null) AttachBox(x, attach, guard) { account?.open(R.string.att_why) } }) // contul se deschide peste formular: la închidere, ce era scris e tot acolo
    }
    if (canWrite && !locked) {
        Tutorial(state, firstText, guard, today, Instant.ofEpochMilli(clock()), ::saveFirst)
        ProfileSheet(firstText, ::saveProfile)
        LifeSheet(state, firstText, today, ::addLife)
        if (proposals) ProfileList(state, profile) { proposals = false }
    }
    // `inboxEdit`: formularul nou al grupului, cu ce s-a citit peste el
    if (inbox.isOpen && !locked) InboxSheet(inbox, today, onSave = ::saveInbox, onEdit = { o -> inbox.close(); sheet = JsonObject(ItemRules.draftNew(o.str("g").orEmpty(), null, today) + o) to false })
    if (account != null) {
        // Foaia deschisă se redeschide după ce Android a oprit aplicația (de exemplu cât utilizatorul citește codul în e-mail).
        var accountOpen by rememberSaveable { mutableStateOf(false) }
        var forFamily by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(account) {
            if (accountOpen && account.step == null) account.open(if (forFamily) R.string.fam_why else R.string.acc_why)
            snapshotFlow { (account.step != null) to (account.why == R.string.fam_why) }.collect { (open, why) -> accountOpen = open; forFamily = why }
        }
        if (!locked) AccountSheet(account)
    }
    // `rotate` și `leave` schimbă totul pe loc și apoi așteaptă serverul: foaia nu îl așteaptă
    if (family != null && familyText.isOpen && !locked) FamilySheet(state, family, familyText, guard,
        onRotate = { scope.launch(start = CoroutineStart.UNDISPATCHED) { family.rotate() } },
        onLeave = { scope.launch(start = CoroutineStart.UNDISPATCHED) { family.leave() }; familyText.close(); island.show(ctx.getString(R.string.fam_left), Kind.INF, 6_000) }) // două propoziții: 3,2 s nu ajung de citit
    if (prime && primeShown && !locked && sheet == null && !(family != null && familyText.isOpen)) {
        val now = Instant.ofEpochMilli(clock())
        if (primeJoined || Sync.realCount(state) > 0) PrimeSheet(state, if (primeJoined) null else remember(state) { Reminders.example(state, now, ZoneId.systemDefault(), rl) }, primeJoined, today, now, phone, still, if (mailRem && !truthy(state.nt["mail"])) ::mailTog else null) { prime = false }
        else LaunchedEffect(Unit) { prime = false } // termenul a dispărut între timp: întrebarea nearătată ar ține pe loc textul partajat
    }
    if (forecastOpen) ForecastSheet(state, today) { forecastOpen = false }
    if (weekOpen) WeekSheet(state, today, ::weekGo) { weekOpen = false }
    if (yearOpen) YearSheet(state, today) { yearOpen = false }
    if (searchOpen) SearchSheet(state, today, onGo = { searchOpen = false; jumpTo(it) }, onSaved = { k -> searchOpen = false; freeText.seg = FreeSeg.SAVED; if (Leisure.lists.any { it.first == k }) freeText.list = k!!; tab = Tab.FREE }, onDismiss = { searchOpen = false })
    carSheet?.takeIf { canWrite }?.let { cid -> CarSheet(state, cid.takeIf { it.isNotEmpty() }, onUpdate, onDone = { note(it) }, onDismiss = { carSheet = null }) }
    panel?.takeIf { canWrite }?.let { (p, id) ->
        val item = state.item(id)
        when (p) {
            Panel.SNOOZE -> SnoozeSheet(state, id, clock(), onPick = { opt, label ->
                panel = null
                if (guard.allow(id + "snooze_pick")) { onUpdate { cur -> Actions.snooze(cur, id, opt) }; note(R.string.snz_done, if (loc.language == "ro") label.lowercase(loc) else label) }
            }, onDismiss = { panel = null })
            Panel.SOLVE -> SolveSheet(state, id, today, onToggle = { i -> onUpdate { cur -> cur.mapItem(id) { toggleCheck(it, i) } } },
                onDone = { b -> panel = null; item?.let { act(b, it) } }, onSnooze = { panel = Panel.SNOOZE to id }, onDismiss = { panel = null })
            Panel.CANCEL -> item?.let { CancelSheet(it, onMark = { panel = null; act(Btn.MARK, it) }, onDismiss = { panel = null }) }
        }
    }
    // Ultima din compunere, deci ultima fereastră deschisă. Cât e blocat, foile al căror text stă în afara ecranului nu se compun, iar formularele rămân dedesubt, acoperite ([LtSheet]).
    val activity = LocalActivity.current
    val pad = if (locked) LockMode.UNLOCK else pinMode
    if (lock != null && pad != null) key(pad) {
        // Înapoi trimite aplicația în fundal, nu o închide: ce era scris rămâne
        LockScreen(lock, pad, still, reset.takeIf { locked }, onClose = { if (locked) activity?.moveTaskToBack(true) else pinMode = null }, onDone = { pinMode = null; note(it) })
    }
    }
}
