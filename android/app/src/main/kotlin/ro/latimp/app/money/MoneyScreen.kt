package ro.latimp.app.money

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.floor
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.agenda.MoreDark
import ro.latimp.app.agenda.MoreLight
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.money
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.edit.SheetButton
import ro.latimp.core.Agenda
import ro.latimp.core.Money

private fun pct(v: Double, t: Double) = floor(v / t * 100 + .5).toInt() // `Math.round`

/**
 * „Banii mei” (`abView` din q8j, cu titlul și nota din q9v): totalul cu numărătoare, bulele pe categorii și lista de sub ele.
 * [open] = categoria împărțită ([onOpenCat] null = toate); una care nu mai există (ultima plată ștearsă sau mutată) întoarce ecranul la toate, ca `ABOPEN=null`.
 * shortcut: rândul „Banii mei” din meniul Mai mult al barei vine la etapa 7; până atunci ecranul se deschide doar din bloc.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoneyScreen(
    state: JsonObject, open: String?, onOpenCat: (String?) -> Unit, onEdit: (id: String) -> Unit, onAdd: () -> Unit, still: Boolean,
    onClose: () -> Unit = {}, top: Dp = 0.dp, bottom: Dp = 0.dp,
) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale(); val names = typeNames(); val d = LocalDensity.current.density
    val items = (state["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    val cats = remember(items, names) { Money.cats(items, names) }
    val total = cats.sumOf { it.v }
    val c = cats.firstOrNull { it.k == open }
    LaunchedEffect(open, c == null) { if (open != null && c == null) onOpenCat(null) }
    val goal = (c?.v ?: total)
    // subtitlul de la `abView` (cu „Cât te costă” din q9v) rămâne doar până la prima deschidere a unei categorii; `abText` îl pune apoi înapoi pe cel din q8j
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(c != null) { if (c != null) opened = true }
    // lista se schimbă după o estompare de 200 ms
    var listKey by remember { mutableStateOf(c?.k) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(c?.k, still) {
        if (listKey != c?.k) { if (still) listKey = c?.k else { fade.animateTo(0f, tween(200)); listKey = c?.k; fade.animateTo(1f, tween(220)) } }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = top, bottom = bottom).fillMaxWidth()) {
        Text(
            "‹ " + stringResource(R.string.tab_more), Modifier.testTag("ab_close").clickable(role = Role.Button, onClick = onClose).defaultMinSize(minHeight = 48.dp).wrapContentHeight(Alignment.CenterVertically),
            color = cs.onSurface, fontWeight = FontWeight.W700, // `.back` = --ac, care pe fila Mai mult e --tx
        )
        Text(if (c != null) catName(c.k) else stringResource(R.string.mny_title), Modifier.testTag("ab_title").semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        Text(
            if (c == null) stringResource(if (cats.isEmpty() || opened) R.string.ab_sub_pay else R.string.ab_sub_all) else if (c.pays.size == 1) stringResource(R.string.ab_sub_cat_one, pct(c.v, total)) else stringResource(R.string.ab_sub_cat_many, c.pays.size, pct(c.v, total)),
            Modifier.testTag("ab_subtitle").padding(bottom = 12.dp), color = cs.onSurfaceVariant,
        )
        if (cats.isEmpty()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant).border(1.dp, cs.outline, RoundedCornerShape(20.dp)).padding(16.dp).testTag("ab_empty")) {
                Text(stringResource(R.string.ab_empty_title), fontSize = 17.sp, fontWeight = FontWeight.W700)
                Text(stringResource(R.string.ab_empty_body), Modifier.padding(top = 4.dp), color = cs.onSurfaceVariant)
                SheetButton(stringResource(R.string.ab_empty_add), primary = true, brush = Brush.linearGradient(if (isSystemInDarkTheme()) MoreDark else MoreLight), modifier = Modifier.padding(top = 12.dp).testTag("ab_empty_add"), onClick = onAdd)
            }
            return@Column
        }
        // `.abtot`: flex-wrap + baseline; sub-titlul trece pe rândul următor când nu mai încape
        FlowRow(Modifier.padding(top = 4.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            if (c != null) {
                val back = stringResource(R.string.ab_all_desc)
                Text(
                    stringResource(R.string.ab_all), Modifier.alignByBaseline().testTag("ab_back").semantics { contentDescription = back }.clip(RoundedCornerShape(99.dp)).background(cs.surfaceVariant)
                        .border(1.dp, cs.outline, RoundedCornerShape(99.dp)).clickable(role = Role.Button) { onOpenCat(null) }.defaultMinSize(minHeight = 48.dp).wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 14.dp),
                    fontWeight = FontWeight.W700,
                )
            }
            CountUp(goal, still, Modifier.alignByBaseline().testTag("ab_total"))
            Text(stringResource(R.string.ab_tot_sub, money(goal * 12, loc)), Modifier.alignByBaseline().testTag("ab_total_sub"), color = cs.onSurfaceVariant)
        }
        BubbleFigure(cats, c?.k, still, onOpenCat = { onOpenCat(it) }, onEdit = onEdit)
        val sc = cats.firstOrNull { it.k == listKey }
        Column(
            Modifier.padding(top = 8.dp).fillMaxWidth().graphicsLayer { alpha = fade.value; translationY = (1 - fade.value) * 10 * d }
                .clip(RoundedCornerShape(24.dp)).background(cs.surfaceVariant).border(1.dp, cs.outline, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp).testTag("ab_list"),
        ) {
            if (sc == null) cats.forEachIndexed { i, x ->
                val n = x.pays.size
                Row5(
                    "ab_row_${x.k}", cs, ABCOL.getValue(x.k).first, catName(x.k), if (n == 1) stringResource(R.string.ab_n_one) else stringResource(R.string.ab_n_many, n),
                    leiText(x.v), "${pct(x.v, total)}%", i < cats.lastIndex,
                ) { onOpenCat(x.k) }
            } else sc.pays.forEachIndexed { i, p ->
                val next = stringResource(R.string.ab_row_next, if (Agenda.okDate(p.d)) shortDate(LocalDate.parse(p.d), loc) else "")
                Row5(
                    "ab_pay_${p.id}", cs, ABCOL.getValue(sc.k).first, p.name, if (p.yearly) stringResource(R.string.ab_row_yearly, next) else next,
                    leiText(p.v), stringResource(R.string.ab_row_year, money(p.v * 12, loc)), i < sc.pays.lastIndex,
                ) { onEdit(p.id) }
            }
        }
        Text(stringResource(R.string.ab_note), Modifier.padding(top = 10.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
        Text(stringResource(R.string.ab_note2), Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant, fontSize = 14.sp)
    }
}

/**
 * Numărătoarea de 600 ms, ease-out cubic (`abText`): fracția 0→1 se citește doar aici, deci doar acest text se recompune la fiecare cadru.
 * Valoarea se calculează în Double, ca în JS, iar la sfârșit se arată chiar [goal].
 */
@Composable
private fun CountUp(goal: Double, still: Boolean, modifier: Modifier) {
    val last = remember { doubleArrayOf(goal) }
    val from = remember(goal) { last[0].also { last[0] = goal } }
    val frac = remember(goal, still) { Animatable(if (still || from == goal) 1f else 0f) }
    LaunchedEffect(frac) { if (frac.value < 1f) frac.animateTo(1f, tween(600, easing = EaseOutCubic)) }
    val p = frac.value
    Text(leiText(if (p >= 1f) goal else from + (goal - from) * p), modifier, fontSize = 36.sp, fontWeight = FontWeight.W800, letterSpacing = (-.7).sp)
}

/** `.abr`: punct de culoare, nume + a doua linie, suma + a doua linie; tot rândul e un buton. */
@Composable
private fun Row5(tag: String, cs: androidx.compose.material3.ColorScheme, dot: androidx.compose.ui.graphics.Color, name: String, small: String, v: String, vSmall: String, divider: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().testTag(tag).clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 48.dp).padding(vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(14.dp).background(dot, CircleShape))
        Column(Modifier.weight(1f)) { Text(name, fontWeight = FontWeight.W700); Text(small, color = cs.onSurfaceVariant, fontSize = 13.sp) }
        Column(horizontalAlignment = Alignment.End) { Text(v, fontWeight = FontWeight.W700, maxLines = 1); Text(vSmall, color = cs.onSurfaceVariant, fontSize = 13.sp, maxLines = 1) }
    }
    if (divider) HorizontalDivider(color = cs.outline)
}
