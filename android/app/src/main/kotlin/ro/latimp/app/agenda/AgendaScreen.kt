package ro.latimp.app.agenda

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import ro.latimp.app.attach.IC_CLIP
import ro.latimp.app.edit.IC_MORE
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.family.LocalInFamily
import ro.latimp.app.first.FirstCard
import ro.latimp.app.first.Start
import ro.latimp.app.lock.LocalLocked
import ro.latimp.app.ui.BackdropEffect
import ro.latimp.app.ui.menuContainer
import ro.latimp.core.Actions
import ro.latimp.core.Agenda
import ro.latimp.core.Config
import ro.latimp.core.Money
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import kotlinx.coroutines.launch
import ro.latimp.app.edit.IC_CAR
import ro.latimp.app.edit.SheetButton
import ro.latimp.core.AgendaView
import ro.latimp.core.ItemRules
import ro.latimp.core.Recap
import ro.latimp.core.Steps

private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
private val JsonObject.date: String? get() = s("d")?.takeIf { Agenda.okDate(it) }

// --ha1 / --ha2 din q1.html (rândurile 6, 8)
internal val HeroLight = listOf(Color(0xFF11523A), Color(0xFF1C7752))
internal val HeroDark = listOf(Color(0xFF0D4A33), Color(0xFF17694A))
/** `--hc1/--hc2` pe fila Mai mult (q1:6,8): butoanele `.btn` de acolo sunt închise la culoare, nu verzi. */
internal val MoreLight = listOf(Color(0xFF29281C), Color(0xFF4A4830))
/** `.btn` pe fila Mai mult: culoare plină `--hc1` (q1 1.25: `--gr:var(--h1)`), fără degradeu. Deviere: noaptea, verdele Agendei; aproape negrul site-ului se pierde în foaie. */
@Composable
internal fun moreBtn(): Brush = SolidColor(if (isSystemInDarkTheme()) HeroDark.last() else MoreLight.first())

/** Pagina lungă a listei (`LIM`, q5i): atâtea carduri, apoi „Arată încă”. */
internal const val LEDGER_PAGE = 60

/**
 * Ce știe Agenda despre vedere și ce cere de la [ro.latimp.app.ui.Shell]: filtrul și vederea ([fil], [calv]), cât din listă se arată ([lim]) și atingerile barei de unelte și ale mașinilor.
 * Valorile implicite sunt „Toate”, „Listă” și nicio acțiune, ca ecranul să se poată desena singur (teste).
 */
class AgendaNav(
    val fil: String = "all", val calv: String = "list", val lim: Int = LEDGER_PAGE,
    val jumpId: String? = null, val jumpSeq: Int = 0, // `jumpTo` (q9w): cerere de „du-mă la card”; [jumpSeq] o face nouă și la același id
    val onFilters: () -> Unit = {}, val onSearch: () -> Unit = {}, val onCalv: (String) -> Unit = {}, val onMore: () -> Unit = {},
    val onJumpDone: () -> Unit = {}, // cererea s-a consumat: la reintrarea pe filă nu se repetă
    val cmo: Int = 0, val cday: String = "", // `CMO` (luni față de azi) și `CDAY` (ziua aleasă, "" = niciuna) din calendar
    val onMonth: (Int, String) -> Unit = { _, _ -> }, val onAddOn: (String) -> Unit = {}, // schimbă luna și ziua deodată; `calAdd`: foaia nouă cu data aleasă
    val onBudget: (String, String) -> Unit = { _, _ -> }, val onForecast: () -> Unit = {}, // „Bugetul lunii” (cheia și textul din câmp) și „Următoarele 12 luni”
    val onFlash: (String) -> Unit = {}, val onEditCar: (String?) -> Unit = {}, val onAddForCar: (String) -> Unit = {}, val onFisPack: () -> Unit = {},
    val onStart: (Start) -> Unit = {}, val onOther: () -> Unit = {}, val onUnsure: (() -> Unit)? = null, // ecranul gol: tutorialul, formularul și „Nu știi cu ce să începi?” (doar fără profil)
    val profile: @Composable () -> Unit = {}, // cardul profilului (`profCard`)
    val week: @Composable () -> Unit = {}, // „Săptămâna ta” (`wkCard`)
)

/** Pozițiile cardurilor desenate, ca „Ce urmează” să poată aduce un card în centru (`scrollIntoView({block:"center"})`). */
private class Places { val cards = HashMap<String, LayoutCoordinates>(); var content: LayoutCoordinates? = null; var viewport = 0 }

/** Agenda: eroul, „Ce urmează”, bara de unelte și lista (după filtrul din [nav]). [state] a trecut deja prin `Agenda.roll`. */
@Composable
fun AgendaScreen(state: JsonObject, today: LocalDate, canWrite: Boolean = true, fadingId: String? = null, fadeMs: Int = 240, flashId: String? = null, bottomInset: Dp = 0.dp, topInset: Dp = 0.dp, nav: AgendaNav = AgendaNav(), onAction: (Btn, JsonObject) -> Unit = { _, _ -> }) {
    val loc = appLocale()
    val names = typeNames()
    val maxT = Agenda.maxT(state)
    val raw = (state["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    // Elementele cu dată invalidă nu intră nicăieri (nici în inel, nici în listă).
    val items = raw.filter { it.date != null }
    val cars = (state["cars"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    val a = AgendaView.filtered(items, nav.fil, today) // `a` din `agenda()`: grupul ales, în ordinea zilelor
    val hero = a.firstOrNull()
    // „Ce urmează” (q8k `nxHtml`) e din toate termenele, nu doar din filtru. În listă primul termen e deja în cardul de sus, deci pornește de la următorul (q9v); în calendar rămâne întreg.
    val up = AgendaView.upcoming(items, today)
    val next = if (nav.calv == "month") up else if (up.size > 1 && Agenda.left(up[0].date!!, today) > 0) up.drop(1) else emptyList() // `navHarvest` (q9v): în listă, nimic când nu sunt 2 termene sau primul e azi
    // q9y fuzionează „Atenție”/„Azi” în cardul „De rezolvat curând” și q9i scoate cardul din pagină (e în insulă): eroul expirat sau de azi nu se mai desenează cât insula poartă alerta. Eroul poate fi un termen amânat (`a` îi păstrează), alerta nu (`alerts()`, q9w:95).
    val heroInIsland = hero != null && Agenda.left(hero.date!!, today) <= 0 && AgendaView.urgent(state, today, maxT, java.time.Instant.ofEpochMilli(LocalNowMs.current())).isNotEmpty()
    val saving = raw.filter { it.s("g") == "sub" && truthy(it["k"]) }.sumOf { Agenda.monthly(it) }

    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val places = remember { Places() }
    // `nxGo` din q9v: în listă, du-mă la card și fă-l să clipească; cardul care nu e în listă (alt filtru, dincolo de „Arată încă”) nu face nimic. În calendar, deschide luna și ziua termenului.
    fun centre(id: String): Boolean {
        val c = places.cards[id]?.takeIf { it.isAttached } ?: return false
        val ct = places.content?.takeIf { it.isAttached } ?: return false
        val target = (ct.localPositionOf(c, Offset.Zero).y - (places.viewport - c.size.height) / 2f).toInt().coerceIn(0, scroll.maxValue)
        nav.onFlash(id)
        scope.launch { if (fadeMs == 0) scroll.scrollTo(target) else scroll.animateScrollTo(target) }
        return true
    }
    fun jump(x: JsonObject) {
        if (nav.calv == "month") { val d = LocalDate.parse(x.date!!); nav.onMonth((d.year - today.year) * 12 + d.monthValue - today.monthValue, d.toString()); return } // `nxGo` (q8k): luna și ziua termenului
        centre((raw.firstOrNull { it.s("d") == x.s("d") && !truthy(it["ex"]) } ?: return).s("id") ?: return)
    }
    // `jumpTo` (q9w), după ce Shell a trecut pe „Toate” și „Listă”: așteaptă cardul să fie așezat (cel mult ~10 cadre), apoi `scrollIntoView({block:"center"})` + clipire.
    LaunchedEffect(nav.jumpSeq) {
        val id = nav.jumpId ?: return@LaunchedEffect
        try {
            withFrameNanos { }; withFrameNanos { }
            for (i in 0 until 10) { if (centre(id)) break; withFrameNanos { } }
        } finally { nav.onJumpDone() } // și când cardul nu e în listă sau efectul se oprește (filă părăsită): cererea nu rămâne agățată
    }

    // shortcut: coloană derulabilă simplă, nu LazyColumn; agenda are zeci de elemente (cu „Arată încă” după 60), nu mii, iar „Ce urmează” are nevoie de pozițiile cardurilor.
    Column(Modifier.onSizeChanged { places.viewport = it.height }.verticalScroll(scroll).onGloballyPositioned { places.content = it }.padding(top = 12.dp + topInset, bottom = 12.dp + bottomInset).testTag("agenda_scroll")) { // [bottomInset]: loc pentru bara plutitoare și „+”, ca ultimul card să nu stea sub ele
        // shortcut: pilula „Control” (`openPlan('agenda')`) e ascunsă pe planul gratuit (`accPost`, q7a:131); vine cu etapa 6
        Text(
            stringResource(R.string.tab_agenda), fontSize = 32.sp, fontWeight = FontWeight.W800, letterSpacing = (-0.96).sp, lineHeight = 35.sp, // `.hd h1` (q2:155)
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp).semantics { heading() }.testTag("agenda_title"),
        )
        Text(stringResource(R.string.agenda_sub), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 3.dp, bottom = 12.dp).testTag("agenda_subtitle"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        // Fără scriere nu se știe ce e în agendă (preluare eșuată), deci nu cere primul termen. În calendar rămâne vederea obișnuită: din meniul Agendei n-ar face altfel nimic.
        if (canWrite && raw.isEmpty() && nav.fil == "all" && nav.calv != "month") {
            FirstCard(false, nav.onStart, nav.onOther, nav.onUnsure)
            if (nav.onUnsure == null) nav.profile()
            return@Column
        }
        val noSubs = canWrite && nav.fil == "sub" && raw.none { it.s("g") == "sub" }
        if (noSubs) FirstCard(true, nav.onStart, nav.onOther, null)
        else if (nav.fil == "sub") {
            val subs = raw.filter { it.s("g") == "sub" } // `a` de pe site nu scoate datele invalide din totaluri
            SubHero(subs.sumOf { Agenda.monthly(it) }, subs.size, loc)
        } else if (!heroInIsland) Hero(hero, today, loc, names)
        if (next.isNotEmpty()) {
            Text(
                stringResource(R.string.up_next), fontSize = 13.sp, fontWeight = FontWeight.W700, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 8.dp),
            )
            // marginea de 16 dp e umplutura rândului, deci cartonașele se derulează până la marginea ecranului
            Row(Modifier.testTag("next_strip").horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                next.forEach { NextCard(it, today, loc, names, nav.calv == "month" && it.date == nav.cday) { jump(it) } }
            }
        }
        AgendaToolbar(nav.fil, nav.calv, nav.onSearch, nav.onCalv, nav.onFilters)
        if (canWrite) { nav.week(); nav.profile() }
        // `moneyCard()+budCard()` după bara de unelte, doar la Abonamente și Facturi (q3a:93)
        // shortcut: `useCard` („Mai folosești …?”) lipsește: pe server `still_using` e oprit din panou; vine la etapa 6
        if (nav.fil == "sub" || nav.fil == "fac") {
            Money.total(raw, today)?.let { MoneyCard(it, nav.onForecast) }
            BudgetCard(state["bud"] as? JsonObject, outgoing(raw), nav.onBudget, canWrite)
        }
        if (saving > 0 && (nav.fil == "all" || nav.fil == "sub")) SavingsCard(saving, loc)
        when {
            nav.calv == "month" -> MonthView(a, today, maxT, nav.cmo, nav.cday, canWrite, fadeMs == 0, nav.onMonth, nav.onAddOn) { day ->
                Ledger(day, today, maxT, loc, names, canWrite, fadingId, fadeMs, flashId, places, false, onAction)
            }
            nav.fil == "auto" && cars.isNotEmpty() -> AutoView(state, cars, a, today, maxT, loc, names, canWrite, fadingId, fadeMs, flashId, places, nav, onAction)
            a.isNotEmpty() -> {
                Ledger(a.take(nav.lim), today, maxT, loc, names, canWrite, fadingId, fadeMs, flashId, places, true, onAction)
                if (a.size > nav.lim) { // `ledgerPage` (q5i)
                    val rest = a.size - nav.lim
                    SheetButton(stringResource(R.string.ledger_more, minOf(LEDGER_PAGE, rest), rest), modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).testTag("ledger_more"), onClick = nav.onMore)
                }
            }
            !noSubs -> EmptyCard(nav.fil, canWrite, nav.onFisPack)
        }
        // după listă și înaintea cardului de sponsor, ca în `agenda()` (q3a); `toolsCard` ar sta chiar înaintea lui: `!S.pro` = invitația la Control; pentru `S.pro`, doar la „Toate”, grupul „Instrumente”, cu „Următoarele 12 luni” primul, mutat de q9v (`navHarvest`) în meniul Agendei
        // shortcut: cardul de sponsor/exemplu (`!S.pro && (all|sub)`, q3a, la urma paginii) vine cu etapa 6 (planul gratuit și parteneri)
        // shortcut: rândul „Următoarele 12 luni” (și restul Instrumentelor) din meniul Agendei vine la etapa 6; până atunci previziunea se deschide doar din cardul „Pe lună, în total”
    }
}

/** „Plătești acum” (`agenda()`, q3a, la filtrul Abonamente): totalul pe lună și pe an. */
@Composable
private fun SubHero(total: Double, count: Int, loc: java.util.Locale) {
    val colors = if (isSystemInDarkTheme()) HeroDark else HeroLight
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(colors)).padding(22.dp).testTag("hero").semantics(mergeDescendants = true) {},
    ) {
        val unit = " " + stringResource(R.string.unit_lei_month)
        HeroText(stringResource(R.string.pay_now), 14, FontWeight.W700, 0.86f)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontSize = 60.sp, fontWeight = FontWeight.W800, letterSpacing = (-2.7).sp)) { append(money(total, loc)) }
                withStyle(SpanStyle(fontSize = 18.sp, fontWeight = FontWeight.W600)) { append(unit) }
            },
            color = Color.White, lineHeight = 66.sp,
        )
        HeroText(stringResource(R.string.pay_year, money(total * 12, loc), count), 14, FontWeight.W400, 0.94f)
    }
}

/** „Economisești X lei pe lună” (q3a): abonamentele marcate de anulat, la „Toate” și „Abonamente”. */
@Composable
private fun SavingsCard(monthly: Double, loc: java.util.Locale) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant)
            .border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)).padding(16.dp).testTag("save_card").semantics(mergeDescendants = true) {},
    ) {
        Text(stringResource(R.string.save_title, money(monthly, loc)), color = cs.primary, fontWeight = FontWeight.W700)
        Text(stringResource(R.string.save_sub, money(monthly * 12, loc)), color = cs.onSurfaceVariant, fontSize = 14.sp)
    }
}

/** Cardul „Nimic aici încă” (`emptyX`, q3c, pentru grupurile plătite; altfel cel generic din `agenda()`). */
// shortcut: butonul lat „Adaugă” cât agenda n-are elemente reale (q9y) lipsește; „+” e mereu la îndemână, iar „Din poză” vine cu etapa 5
@Composable
private fun EmptyCard(fil: String, canWrite: Boolean, onFisPack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val hint = when (fil) { "fac" -> R.string.empty_fac; "casa" -> R.string.empty_casa; "san" -> R.string.empty_san; "doc" -> R.string.empty_doc; "fis" -> R.string.empty_fis; else -> null }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant).border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)).padding(16.dp)) {
        Column(Modifier.testTag("empty_card").semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.empty_title), fontSize = 17.sp, fontWeight = FontWeight.W700)
            Text(stringResource(hint ?: R.string.empty_generic), color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = if (hint != null) 4.dp else 0.dp))
        }
        // shortcut: ramura „<Grup> fac parte din Control” (`!can("cat_extra")`, q3c) vine cu etapa 6; până atunci `cat_extra` e deschis
        // `fisPack` pe site e la îndemâna oricui (`gate("cat_extra")` e deschis ca restul limitelor gratuite)
        if (fil == "fis") SheetButton(stringResource(R.string.fis_pack), modifier = Modifier.padding(top = 8.dp).testTag("fis_pack"), enabled = canWrite, onClick = onFisPack)
    }
}

/** Cardul termenului [x], doar de privit (tutorialul): nu se atinge, nu ia focusul tastaturii, iar TalkBack spune numele și data în locul butoanelor. */
@Composable
internal fun CardPreview(x: JsonObject, state: JsonObject, today: LocalDate, modifier: Modifier) {
    val loc = appLocale(); val names = typeNames(); val shape = RoundedCornerShape(18.dp)
    val said = Agenda.title(x, names) + ", " + shortDate(LocalDate.parse(x.date!!), loc)
    Box(modifier.clearAndSetSemantics { contentDescription = said }.focusProperties { canFocus = false }.clip(shape).border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), shape)) {
        ItemCard(x, 0, today, Agenda.maxT(state), loc, names, true, false, 0, false, remember { Places() }) { _, _ -> }
        Box(Modifier.matchParentSize().pointerInput(Unit) { }) // atingerile se opresc aici, dar foaia se poate derula
    }
}

/** `autoView` (q3a): termenele grupate pe mașini, fiecare cu titlul, „Editează” și „Adaugă un termen” când n-are niciunul; la urmă „Adaugă mașină”. */
@Composable
private fun AutoView(state: JsonObject, cars: List<JsonObject>, a: List<JsonObject>, today: LocalDate, maxT: Int, loc: java.util.Locale, names: Map<String, String>, canWrite: Boolean, fadingId: String?, fadeMs: Int, flashId: String?, places: Places, nav: AgendaNav, onAction: (Btn, JsonObject) -> Unit) {
    val cs = MaterialTheme.colorScheme
    cars.forEach { k ->
        val kid = k.s("id") ?: return@forEach
        val l = a.filter { it.s("car") == kid }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(IC_CAR, null, Modifier.size(18.dp), tint = cs.onSurface)
                Text(k.s("n").orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.W700, modifier = Modifier.testTag("car_head_$kid"))
            }
            // shortcut: „Kilometri” (`can("car_km")`) lipsește pe planul gratuit, ca pe site; etapa 6
            Text(
                stringResource(R.string.act_edit), color = if (canWrite) cs.primary else cs.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.W700,
                modifier = Modifier.testTag("car_edit_$kid").clickable(enabled = canWrite, role = Role.Button) { nav.onEditCar(kid) }.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).wrapContentHeight(Alignment.CenterVertically),
            )
        }
        // shortcut: `can("item_history")` vine la etapa 6; până atunci costul e deschis tuturor
        Recap.carYear(state, kid, today)?.let { (sum, n) ->
            Text(pluralStringResource(R.plurals.car_year, n, money(sum, loc), n), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp).testTag("car_cost_$kid"), color = cs.onSurfaceVariant, fontSize = 13.sp)
        }
        if (l.isNotEmpty()) Ledger(l, today, maxT, loc, names, canWrite, fadingId, fadeMs, flashId, places, false, onAction)
        else Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant).border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)).padding(16.dp)) {
            Text(stringResource(R.string.car_none), color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.testTag("car_empty_$kid"))
            SheetButton(stringResource(R.string.add_a_date), modifier = Modifier.padding(top = 8.dp).testTag("car_add_term_$kid"), enabled = canWrite) { nav.onAddForCar(kid) }
        }
    }
    SheetButton(stringResource(R.string.car_add), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("car_add"), enabled = canWrite) { nav.onEditCar(null) }
}

// shortcut: rândul „N din 20 locuri gratuite” (`lim`, q3a:84) din erou vine cu limitele planului gratuit, etapa 6
@Composable
private fun Hero(nx: JsonObject?, today: LocalDate, loc: java.util.Locale, names: Map<String, String>) {
    val colors = if (isSystemInDarkTheme()) HeroDark else HeroLight
    val n = nx?.let { Agenda.left(it.date!!, today) }
    val title = nx?.let { Agenda.title(it, names) }.orEmpty()
    Box(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(colors)).padding(22.dp).testTag("hero").semantics(mergeDescendants = true) {},
    ) {
        if (nx == null) Banner(R.string.your_agenda, stringResource(R.string.nothing_scheduled), stringResource(R.string.add_first))
        else if (n!! < 0) Banner(R.string.attention, stringResource(R.string.expired_something), stringResource(R.string.hero_ago, title, -n, units(-n)))
        else if (n == 0) Banner(R.string.today_lbl, title, stringResource(R.string.due_today))
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Ring(n)
            Column(Modifier.weight(1f)) {
                HeroText(stringResource(R.string.next_due), 14, FontWeight.W700, 0.86f)
                HeroText(title, 26, FontWeight.W800, 1f)
                HeroText(shortDate(LocalDate.parse(nx.date!!), loc), 14, FontWeight.W400, 0.94f)
            }
        }
    }
}

@Composable
private fun Banner(label: Int, headline: String, sub: String) = Column {
    HeroText(stringResource(label), 14, FontWeight.W700, 0.86f)
    HeroText(headline, 26, FontWeight.W800, 1f)
    HeroText(sub, 14, FontWeight.W400, 0.94f)
}

@Composable
private fun HeroText(t: String, size: Int, w: FontWeight, alpha: Float) =
    Text(t, color = Color.White.copy(alpha = alpha), fontSize = size.sp, fontWeight = w, lineHeight = (size * 1.25f).sp, modifier = Modifier.padding(top = if (size == 14) 2.dp else 0.dp))

@Composable
private fun Ring(n: Int) {
    val frac = maxOf(0.05f, 1f - minOf(n, 30) / 30f)
    Box(Modifier.size(112.dp), Alignment.Center) {
        Canvas(Modifier.size(112.dp)) {
            val w = 9.dp.toPx(); val inset = w / 2 + 112.dp.toPx() * (10f / 120f)
            val box = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(Color(0x24000000), 0f, 360f, false, Offset(inset, inset), box, style = Stroke(w))
            drawArc(Color.White, -90f, 360f * frac, false, Offset(inset, inset), box, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(n.toString(), color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.W800, lineHeight = 38.sp, letterSpacing = (-1.5).sp)
            Text(units(n), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.W700)
        }
    }
}

@Composable
private fun NextCard(x: JsonObject, today: LocalDate, loc: java.util.Locale, names: Map<String, String>, on: Boolean, onTap: () -> Unit) {
    val d = Agenda.left(x.date!!, today)
    val mu = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.width(132.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(if (on) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onTap).padding(12.dp)
            .testTag("next").semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(d.toString(), fontSize = 28.sp, fontWeight = FontWeight.W800, lineHeight = 28.sp)
            Text(" " + units(d), fontSize = 12.sp, color = mu)
        }
        Text(Agenda.title(x, names), fontSize = 14.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(shortDate(LocalDate.parse(x.date!!), loc), fontSize = 12.sp, color = mu)
    }
}

@Composable
private fun Ledger(items: List<JsonObject>, today: LocalDate, maxT: Int, loc: java.util.Locale, names: Map<String, String>, canWrite: Boolean, fadingId: String?, fadeMs: Int, flashId: String?, places: Places, months: Boolean, onAction: (Btn, JsonObject) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = if (months) 24.dp else 0.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant)
            .border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)),
    ) {
        var last = ""
        items.forEachIndexed { i, x ->
            val m = if (months) monthLabel(LocalDate.parse(x.date!!), today, loc) else ""
            if (months && m != last) {
                if (i > 0) HorizontalDivider(color = cs.outline)
                Text(
                    m, fontSize = 12.sp, fontWeight = FontWeight.W700, color = cs.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().background(lerp(cs.background, cs.surfaceVariant, 0.35f)).padding(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 8.dp),
                )
                last = m
            }
            if (months || i > 0) HorizontalDivider(color = cs.outline) // și între antet și primul card, ca `.lg>*+*`
            ItemCard(x, i, today, maxT, loc, names, canWrite, x.s("id") == fadingId, fadeMs, x.s("id") == flashId, places, onAction)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(x: JsonObject, index: Int, today: LocalDate, maxT: Int, loc: java.util.Locale, names: Map<String, String>, canWrite: Boolean, fading: Boolean, fadeMs: Int, flashing: Boolean, places: Places, onAction: (Btn, JsonObject) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val alpha by animateFloatAsState(if (fading) 0f else 1f, tween(fadeMs), label = "fade") // `fadeOut` la ștergere; instant când animațiile sunt oprite
    val g = x.s("g")
    val st = Agenda.status(x, today, maxT)
    val sev = Agenda.sev(Agenda.left(x.date!!, today), maxT)
    val d = LocalDate.parse(x.date!!)
    val statusColor = when (sev) { Agenda.Sev.D -> cs.error; Agenda.Sev.WA -> cs.tertiary; Agenda.Sev.NONE -> cs.onSurfaceVariant }
    // „⋯” plutește jos-dreapta peste card (ca pe site), fără să adauge un rând; ținta rămâne de 48 dp
    val flash by animateFloatAsState(if (flashing) 0.14f else 0f, tween(if (fadeMs == 0) 0 else 300), label = "flash") // `flashCard`; fără animații, doar evidențiere instantă
    val id = x.s("id")?.takeIf { it.isNotEmpty() } // fără `id`, „Editează” ar adăuga un duplicat și „Șterge” n-ar face nimic
    val btns = remember(x, today, maxT) { if (id == null) null else cardButtons(x, today, maxT) }
    Box(Modifier.alpha(alpha).fillMaxWidth().background(cs.primary.copy(alpha = flash)).then(if (id == null) Modifier else Modifier.onGloballyPositioned { places.cards[id] = it })) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp).testTag("card_" + (x.s("id") ?: index)).semantics(mergeDescendants = true) { cardFlash = flashing }, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Leaf(d, sev, loc, shortDate(d, loc))
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                // fără preț, titlul ar ajunge sub „⋯” (plutește jos-dreapta): lasă loc; cu preț, titlul se oprește înaintea lui
                val hasPrice = g == "sub" || (groupName(g) != null && Agenda.amount(x) > 0)
                // `sstar` (q8i): steaua după titlu când momentul special a fost sărbătorit pentru data curentă
                val starred = !Agenda.isEx(x) && Actions.spOn(x) && x.s("spd")?.isNotEmpty() == true && x.s("spd") == x.s("d")
                val celebrated = stringResource(R.string.star_done)
                Text(Agenda.title(x, names) + if (starred) " ★" else "", fontSize = 16.sp, fontWeight = FontWeight.W700, lineHeight = 21.sp,
                    modifier = Modifier.weight(1f).padding(end = if (hasPrice) 0.dp else MORE_RESERVE).testTag("title_" + (x.s("id") ?: index)).then(if (starred) Modifier.semantics { stateDescription = celebrated } else Modifier))
                // prețul: abonamentele pe lună/an, grupurile q3c „X lei” când prețul e pozitiv
                val price = if (g == "sub") stringResource(if (x.s("c") == "m") R.string.per_month else R.string.per_year, money(Agenda.amount(x), loc))
                    else if (groupName(g) != null && Agenda.amount(x) > 0) stringResource(R.string.price_lei, money(Agenda.amount(x), loc)) else null
                if (price != null) Text(price, fontSize = 15.sp, fontWeight = FontWeight.W700, softWrap = false)
            }
            FlowRow(Modifier.padding(top = 3.dp, end = MORE_RESERVE).testTag("meta_" + (x.s("id") ?: index)), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                CardTags(x, d, today, g)
                if (Agenda.isEx(x)) Tag(stringResource(R.string.tag_example), false)
                else if (g == "auto") Tag(stringResource(R.string.tag_auto), true)
                else if (g == "per") Tag(names[x.s("t")] ?: stringResource(R.string.tag_personal), true)
                else groupName(g)?.let { Tag(it, true) }
                if (truthy(x["k"])) Tag(stringResource(R.string.tag_to_cancel), false, cs.primary) // `x.k` → „de anulat” (q3c)
                priceChange(x, today)?.let { df -> Tag(stringResource(if (df > 0) R.string.det_up else R.string.det_down, money(Math.abs(df), loc)), false, if (df > 0) cs.tertiary else cs.primary) } // `phTag` (q3c): scumpire sau ieftinire din ultimele 60 de zile
                Steps.progress(x)?.let { (n, all) -> Tag(stringResource(R.string.steps_tag, n, all), false, if (n == all) cs.primary else null) } // `stepTag` (q5f)
                (x["att"] as? JsonArray)?.size?.let { if (it > 0) ClipTag(it) }
                if (LocalInFamily.current && g != "sub" && truthy(x["sh"])) Tag(stringResource(R.string.fam_tag), false)
                Text(
                    statusText(st), fontSize = 13.sp, color = statusColor,
                    fontWeight = if (st.kind == Agenda.Kind.LATER) FontWeight.W400 else FontWeight.W700,
                )
            }
            if (btns != null) {
                OfficialLinks(x) // shortcut: pe site, linkul unei mașini copiază și numărul (`offCopy`); vine cu etapa 5
                PrimaryButton(btns.primary, x, id!!, canWrite, onAction)
            }
        }
    }
    if (btns != null && btns.menu.isNotEmpty()) Box(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 12.dp)) { MoreMenu(id!!, x, btns.menu, canWrite, onAction) }
    }
}

/** Cardul clipește acum (`flashCard`); citit în teste, fiindcă fundalul animat nu se vede în semantică. */
internal val CardFlash = androidx.compose.ui.semantics.SemanticsPropertyKey<Boolean>("CardFlash")
private var SemanticsPropertyReceiver.cardFlash by CardFlash

/** Loc pentru „⋯” (48 dp, la 8 dp de margine) în dreapta ultimelor rânduri ale cardului. */
private val MORE_RESERVE = 40.dp

/** Etichetele q9w „Pregătește” și q8a (proba, valuta, buletin vechi, fără memento) și q8b (memento doar în aplicație), în ordinea site-ului: cele adăugate mai târziu stau în față. */
@Composable
private fun CardTags(x: JsonObject, d: LocalDate, today: LocalDate, g: String?) {
    val cs = MaterialTheme.colorScheme
    val rl = LocalRl.current
    val ex = Agenda.isEx(x)
    if (!ex) Config.guide(x.s("t"), rl)?.let { gd -> val n = Agenda.left(x.date!!, today); if (n in 0..gd.lead) Tag(stringResource(R.string.tag_get_ready), false, cs.tertiary) }
    val inApp = LocalInAppDays.current
    if (inApp >= 0 && !ex && !truthy(x["mu"]) && Agenda.left(x.date!!, today).let { it >= 0 && it <= maxOf(x.str("rd")?.toDoubleOrNull()?.takeIf(Double::isFinite) ?: inApp.toDouble(), 7.0) }) Tag(stringResource(R.string.tag_app_only), false, cs.tertiary)
    if (g == "sub") {
        x.s("tr")?.takeIf { Agenda.okDate(it) }?.let { tr ->
            val n = Agenda.left(tr, today)
            if (n >= 0) Tag(when (n) { 0 -> stringResource(R.string.trial_today); 1 -> stringResource(R.string.trial_tomorrow); else -> pluralStringResource(R.plurals.trial_days, n, n) }, false, cs.tertiary)
            else Tag(stringResource(R.string.trial_ended), false)
        }
        val cu = x.s("cu"); val pa = (x["pa"] as? JsonPrimitive)
        if (!cu.isNullOrEmpty() && cu != "RON" && (pa?.content?.toDoubleOrNull() ?: 0.0) > 0) Tag(pa!!.content.replace(".", ",") + " " + cu, false)
    }
    if (g == "doc" && x.s("t") == "ci" && truthy(x["old"])) Tag(stringResource(R.string.tag_old_id), false)
    if (truthy(x["mu"])) Tag(stringResource(R.string.tag_no_reminder), false)
}

@Composable
private fun Tag(t: String, accent: Boolean, tint: Color? = null) {
    val cs = MaterialTheme.colorScheme
    Text(
        t, fontSize = 12.sp, fontWeight = FontWeight.W700, lineHeight = 18.sp, color = tint ?: if (accent) cs.primary else cs.onSurfaceVariant, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(cs.background).padding(horizontal = 7.dp, vertical = 1.dp),
    )
}

/** Agrafa și numărul documentelor (`card`, q3c). */
@Composable
private fun ClipTag(n: Int) {
    val cs = MaterialTheme.colorScheme; val about = stringResource(R.string.att_count, n)
    Row(Modifier.clip(RoundedCornerShape(6.dp)).background(cs.background).padding(horizontal = 7.dp, vertical = 1.dp).clearAndSetSemantics { contentDescription = about }, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
        Icon(IC_CLIP, null, Modifier.size(12.dp), tint = cs.onSurfaceVariant)
        Text("$n", fontSize = 12.sp, fontWeight = FontWeight.W700, lineHeight = 18.sp, color = cs.onSurfaceVariant)
    }
}

/** `leaf` din q3a.html: foaia de calendar, colorată după severitate. */
@Composable
private fun Leaf(d: LocalDate, sev: Agenda.Sev, loc: java.util.Locale, desc: String) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (sev) {
        Agenda.Sev.D -> cs.error to cs.onError
        Agenda.Sev.WA -> lerp(cs.surfaceVariant, cs.tertiary, 0.13f) to lerp(cs.onSurface, cs.tertiary, 0.75f)
        Agenda.Sev.NONE -> cs.background to cs.onSurfaceVariant
    }
    Column(
        Modifier.size(width = 48.dp, height = 54.dp).clip(RoundedCornerShape(12.dp)).background(bg).semantics { contentDescription = desc },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text(leafMonth(d, loc), color = fg, fontSize = 11.sp, fontWeight = FontWeight.W700, lineHeight = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 4.dp))
        Text(d.dayOfMonth.toString(), color = fg, fontSize = 22.sp, fontWeight = FontWeight.W800, lineHeight = 22.sp)
    }
}

/** Butonul principal al cardului: text verde sub rândul de status, ca pe site; rezerva din dreapta lasă loc „⋯”. */
@Composable
private fun PrimaryButton(b: Btn, x: JsonObject, id: String, canWrite: Boolean, onAction: (Btn, JsonObject) -> Unit) {
    Text(
        btnLabel(b, x), fontSize = 16.sp, fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (canWrite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(end = MORE_RESERVE).testTag("act_$id").clickable(enabled = canWrite, role = Role.Button) { onAction(b, x) } // ținta atinsă = tot ce e dedesubt: 48x48 dp
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).wrapContentHeight(Alignment.CenterVertically),
    )
}

@Composable
private fun btnLabel(b: Btn, x: JsonObject): String = stringResource(when {
    b == Btn.SNOOZE && snoozed(x, LocalNowMs.current()) -> R.string.act_snoozed
    b == Btn.MARK && truthy(x["k"]) -> R.string.act_keep
    else -> b.label
})

/** Ceasul aplicației (injectat de `Shell`): „Amânat” se decide după el, nu după ceasul sistemului. */
internal val LocalNowMs = androidx.compose.runtime.staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

/** `snzOn`: amânat până la o clipă din viitor. */
private fun snoozed(x: JsonObject, nowMs: Long) = AgendaView.snoozed(x, java.time.Instant.ofEpochMilli(nowMs))

/** `offLinks` (q8a): linkurile oficiale ale tipului, deasupra butoanelor; se deschid în browser. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OfficialLinks(x: JsonObject, endPad: androidx.compose.ui.unit.Dp? = null, minHeight: androidx.compose.ui.unit.Dp = 36.dp) {
    val rl = LocalRl.current
    val links = remember(x, rl) { officialLinks(x, rl) }
    if (links.isEmpty()) return
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    FlowRow(Modifier.padding(top = 8.dp, end = endPad ?: MORE_RESERVE), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        links.forEach { (label, url) ->
            Text(
                LINK_LABELS[label]?.let { stringResource(it) } ?: label, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.W700,
                modifier = Modifier.clickable(role = Role.Button) { openLink(uri, url) }.minimumInteractiveComponentSize() // ținta de 48 dp, aspectul rămâne [minHeight]
                    .heightIn(min = minHeight).clip(RoundedCornerShape(99.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)).padding(horizontal = 12.dp).wrapContentHeight(Alignment.CenterVertically),
            )
        }
    }
}

/** „⋯” de pe card (`cardMore` din q9y.html): restul butoanelor, în ordinea site-ului. */
@Composable
private fun MoreMenu(id: String, x: JsonObject, menu: List<Btn>, canWrite: Boolean, onAction: (Btn, JsonObject) -> Unit) {
    val moreDesc = stringResource(R.string.more_actions)
    var open by remember(LocalLocked.current) { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = moreDesc }.clickable(role = Role.Button) { open = true }.testTag("more_$id"),
            Alignment.Center,
        ) { Icon(IC_MORE, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (open) BackdropEffect(menu = true)
        DropdownMenu(open, { open = false }, containerColor = menuContainer()) {
            menu.forEach { b -> DropdownMenuItem(text = { Text(btnLabel(b, x)) }, enabled = canWrite, onClick = { open = false; onAction(b, x) }, modifier = Modifier.testTag("more_" + b.tag)) }
        }
    }
}
