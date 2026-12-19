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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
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
import ro.latimp.app.ui.BackdropEffect
import ro.latimp.app.ui.menuContainer
import ro.latimp.core.Actions
import ro.latimp.core.Agenda
import ro.latimp.core.Config

private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
private val JsonObject.date: String? get() = s("d")?.takeIf { Agenda.okDate(it) }

// --ha1 / --ha2 din q1.html (rândurile 6, 8)
private val HeroLight = listOf(Color(0xFF11523A), Color(0xFF1C7752))
private val HeroDark = listOf(Color(0xFF0D4A33), Color(0xFF17694A))

/** Agenda în citire: inelul, „Ce urmează” și lista pe luni. [state] a trecut deja prin `Agenda.roll`. */
@Composable
fun AgendaScreen(state: JsonObject, today: LocalDate, canWrite: Boolean = true, fadingId: String? = null, fadeMs: Int = 240, flashId: String? = null, bottomInset: Dp = 0.dp, onAction: (Btn, JsonObject) -> Unit = { _, _ -> }) {
    val loc = appLocale()
    val names = typeNames()
    val maxT = Agenda.maxT(state)
    // Elementele cu dată invalidă nu intră nicăieri (nici în inel, nici în listă).
    val all = Agenda.sorted((state["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>(), today).filter { it.date != null }
    val hero = all.firstOrNull()
    // În listă primul termen e deja în inel, deci „Ce urmează” pornește de la următorul (ca în q9v.html).
    val upcoming = all.filter { !Agenda.isEx(it) && Agenda.left(it.date!!, today) >= 0 }.take(10)
    val next = if (upcoming.size > 1 && Agenda.left(upcoming[0].date!!, today) > 0) upcoming.drop(1) else upcoming

    // shortcut: coloană derulabilă simplă, nu LazyColumn; agenda are zeci de elemente, nu mii. Trece la LazyColumn la 2c.
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 12.dp + bottomInset).testTag("agenda_scroll")) { // [bottomInset]: loc pentru bara plutitoare și „+”, ca ultimul card să nu stea sub ele
        Text(stringResource(R.string.agenda_sub), modifier = Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Hero(hero, today, loc, names)
        if (next.isNotEmpty()) {
            Text(
                stringResource(R.string.up_next), fontSize = 13.sp, fontWeight = FontWeight.W700, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 8.dp),
            )
            // marginea de 16 dp e umplutura rândului, deci cartonașele se derulează până la marginea ecranului
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                next.forEach { NextCard(it, today, loc, names) }
            }
        }
        if (all.isNotEmpty()) Ledger(all, today, maxT, loc, names, canWrite, fadingId, fadeMs, flashId, onAction)
    }
}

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
private fun NextCard(x: JsonObject, today: LocalDate, loc: java.util.Locale, names: Map<String, String>) {
    val d = Agenda.left(x.date!!, today)
    val mu = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.width(132.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(20.dp)).padding(12.dp)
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
private fun Ledger(items: List<JsonObject>, today: LocalDate, maxT: Int, loc: java.util.Locale, names: Map<String, String>, canWrite: Boolean, fadingId: String?, fadeMs: Int, flashId: String?, onAction: (Btn, JsonObject) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant)
            .border(BorderStroke(1.dp, cs.outline), RoundedCornerShape(20.dp)),
    ) {
        var last = ""
        items.forEachIndexed { i, x ->
            val m = monthLabel(LocalDate.parse(x.date!!), today, loc)
            if (m != last) {
                if (i > 0) HorizontalDivider(color = cs.outline)
                Text(
                    m, fontSize = 12.sp, fontWeight = FontWeight.W700, color = cs.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().background(lerp(cs.background, cs.surfaceVariant, 0.35f)).padding(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 8.dp),
                )
                last = m
            }
            HorizontalDivider(color = cs.outline) // și între antet și primul card, ca `.lg>*+*`
            ItemCard(x, i, today, maxT, loc, names, canWrite, x.s("id") == fadingId, fadeMs, x.s("id") == flashId, onAction)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(x: JsonObject, index: Int, today: LocalDate, maxT: Int, loc: java.util.Locale, names: Map<String, String>, canWrite: Boolean, fading: Boolean, fadeMs: Int, flashing: Boolean, onAction: (Btn, JsonObject) -> Unit) {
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
    Box(Modifier.alpha(alpha).fillMaxWidth().background(cs.primary.copy(alpha = flash))) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp).testTag("card_" + (x.s("id") ?: index)).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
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

/** Loc pentru „⋯” (48 dp, la 8 dp de margine) în dreapta ultimelor rânduri ale cardului. */
private val MORE_RESERVE = 40.dp

/** Etichetele q9w „Pregătește” și q8a (proba, valuta, buletin vechi, fără memento), în ordinea site-ului: cele adăugate mai târziu stau în față. */
@Composable
private fun CardTags(x: JsonObject, d: LocalDate, today: LocalDate, g: String?) {
    val cs = MaterialTheme.colorScheme
    val rl = LocalRl.current
    val ex = Agenda.isEx(x)
    if (!ex) Config.guide(x.s("t"), rl)?.let { gd -> val n = Agenda.left(x.date!!, today); if (n in 0..gd.lead) Tag(stringResource(R.string.tag_get_ready), false, cs.tertiary) }
    if (g == "sub") {
        x.s("tr")?.takeIf { Agenda.okDate(it) }?.let { tr ->
            val n = Agenda.left(tr, today)
            if (n >= 0) Tag(when (n) { 0 -> stringResource(R.string.trial_today); 1 -> stringResource(R.string.trial_tomorrow); else -> stringResource(R.string.trial_days, n) }, false, cs.tertiary)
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
private fun snoozed(x: JsonObject, nowMs: Long) = x.s("snz")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() > nowMs }.getOrNull() } == true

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
    var open by remember { mutableStateOf(false) }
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
