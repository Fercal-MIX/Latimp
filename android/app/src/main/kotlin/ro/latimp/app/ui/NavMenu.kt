package ro.latimp.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import ro.latimp.app.R
import ro.latimp.app.edit.siteIcon
import ro.latimp.app.free.FreeSeg
import ro.latimp.app.free.segName

/** Înălțimea pastilei: 4 dp umplutură + 48 dp filă + 4 dp (`.pn`, q1). */
internal val BAR_HEIGHT = 56.dp
/** Distanța dintre pastilă și marginea de jos (sau bara sistemului), `calc(12px + safe-area)` din `.nav`. */
internal val BAR_GAP = 12.dp
/** Loc sub ultimul card: bara (56 + 12) și „+” (16 + 56) cu aer, ca `padding-bottom` al site-ului. */
internal val BAR_RESERVE = 140.dp

private val BAR_MAX = 420.dp
private val MENU_RADIUS = 26.dp

// Pictogramele filelor din q2.html; dreptunghiul și cercurile sunt scrise ca trasee.
private val TAB_ICONS = mapOf(
    Tab.AGENDA to siteIcon("agenda", "M7 5h10a3.5 3.5 0 0 1 3.5 3.5v8a3.5 3.5 0 0 1-3.5 3.5H7a3.5 3.5 0 0 1-3.5-3.5v-8A3.5 3.5 0 0 1 7 5z", "M8 3v4M16 3v4M3.5 10h17"),
    Tab.FREE to siteIcon("free", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0z", "M15.5 8.5l-2 5-5 2 2-5z"),
    Tab.MORE to siteIcon("more", "M4 8h9M19 8h1M4 16h1M11 16h9", "M13.8 8a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0z", "M5.8 16a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0z"),
)

// `.nch`: săgeata mică de sus (14 x 6).
private val CARET: ImageVector = ImageVector.Builder("caret", 14.dp, 6.dp, 14f, 6f).addPath(
    PathParser().parsePathString("M2 5l5-3 5 3").toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
).build()

/** `--h1` pe filă (q1, rândurile 6, 8, 12, 13): culoarea pastilei alese. */
internal fun tabAccent(t: Tab, dark: Boolean): Color = when (t) {
    Tab.AGENDA -> if (dark) Color(0xFF0D4A33) else Color(0xFF11523A)
    Tab.FREE -> if (dark) Color(0xFF8F3108) else Color(0xFFA13808)
    Tab.MORE -> if (dark) Color(0xFF1E1D12) else Color(0xFF29281C)
}

/**
 * Bara de jos (`.nav` + `.pn` din q1 și q8l): pastilă plutitoare de cel mult 420 dp, cu pastila verde care alunecă între file.
 * [open]: meniul filei e deschis; pastila își lasă fundalul meniului (`.nav.mx .pn`) și săgeata filei active se întoarce.
 * [badge]: insigna de pe Agendă (`b-agenda`, q2 `setB`): câte termene cer atenție, ascunsă la 0.
 * shortcut: fundalul e cardul la 86% fără `backdrop-filter` (ar cere Haze sau captură).
 */
@Composable
fun NavBar(tab: Tab, open: Boolean, instant: Boolean, onTap: (Tab) -> Unit, modifier: Modifier = Modifier, badge: Int = 0) {
    val cs = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val accent by animateColorAsState(tabAccent(tab, dark), if (instant) snap() else tween(400), label = "pill")
    val chrome = if (open) Modifier else Modifier
        .shadow(12.dp, CircleShape, ambientColor = shadowTint().copy(alpha = .16f), spotColor = shadowTint().copy(alpha = .34f))
        .background(cs.surfaceContainer.copy(alpha = 0.86f), CircleShape).border(1.dp, cs.outlineVariant, CircleShape)
    BoxWithConstraints(modifier.widthIn(max = BAR_MAX).fillMaxWidth().then(chrome).testTag("navbar").padding(4.dp)) {
        val slot = maxWidth / Tab.entries.size
        val x by animateDpAsState(slot * Tab.entries.indexOf(tab), if (instant) snap() else spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), label = "slide")
        Box(Modifier.offset(x = x).size(slot, 48.dp).clip(CircleShape).background(accent).testTag("tab_pill"))
        val narrow = maxWidth < 320.dp // `@media (max-width:360px)`: 13 px, hueală mai mică
        Row(Modifier.selectableGroup()) {
            Tab.entries.forEach { t ->
                val on = tab == t
                Box(
                    Modifier.weight(1f).height(48.dp).clip(CircleShape).testTag(t.tag).selectable(selected = on, role = Role.Tab, onClick = { onTap(t) }),
                    Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 6.dp)) {
                        Icon(TAB_ICONS.getValue(t), null, Modifier.size(if (narrow) 17.dp else 19.dp), tint = if (on) Color.White else cs.onSurfaceVariant)
                        Text(stringResource(t.label), fontSize = if (narrow) 13.sp else 14.sp, fontWeight = FontWeight.W700, maxLines = 1, color = if (on) Color.White else cs.onSurfaceVariant)
                    }
                    Icon(CARET, null, Modifier.align(Alignment.TopCenter).padding(top = 2.dp).alpha(if (on) 0.9f else 0f).rotate(if (on && open) 180f else 0f), tint = Color.White)
                    if (t == Tab.AGENDA && badge > 0) { // `.bg`: pastila roșie din colțul filei
                        val todo = stringResource(R.string.badge_todo, badge)
                        Box(Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = if (narrow) 4.dp else 8.dp).height(19.dp).widthIn(min = 19.dp).background(cs.error, CircleShape).padding(horizontal = 5.dp), Alignment.Center) {
                            Text(badge.toString(), Modifier.testTag("badge_agenda").semantics { contentDescription = todo }, fontSize = 11.sp, fontWeight = FontWeight.W700, color = cs.onError)
                        }
                    }
                }
            }
        }
    }
}

/** Decupajul care arată doar locul barei: de aici crește meniul și aici se strânge la loc (`barClip`, q8l). */
private class BarClip(val p: Float, val bar: Float, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val top = maxOf(0f, size.height - bar) * (1 - p)
        return Outline.Rounded(RoundRect(0f, top, size.width, size.height, CornerRadius(lerp(bar / 2, radius, p))))
    }
}

private val OPEN_EASE = CubicBezierEasing(.2f, .9f, .25f, 1f)
private val CLOSE_EASE = CubicBezierEasing(.32f, 0f, .15f, 1f)

/** Numele grupului pe chip: `GN` din site, în limba aplicației. */
@Composable
internal fun groupLabel(g: String): String = stringResource(when (g) {
    "all" -> R.string.fil_all; "sub" -> R.string.gn_sub; "fac" -> R.string.gn_fac; "auto" -> R.string.gn_auto; "casa" -> R.string.gn_casa
    "san" -> R.string.gn_san; "doc" -> R.string.gn_doc; "fis" -> R.string.gn_fis; else -> R.string.gn_per
})

/**
 * Meniul filei active, care crește din bară (`.nmenu`, q8l). Pentru Agendă: titlul cu filtrul activ, „Ce vezi” (filtrele cu numărătoarea lor)
 * și „Cum arată” (Listă / Calendar). Pentru Timp liber: segmentele, în ordinea lor ([seg], cu [saved] idei salvate). [open] = filă cu meniu deschis, sau null; cât se strânge, rămâne conținutul ultimei file.
 * shortcut: „Statistici pe categorii” și instrumentele (`A.t`) vin cu 2d și etapele următoare; meniul Mai mult, cu etapa 7 (Shell nu îl deschide).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NavMenu(
    open: Tab?, instant: Boolean, fil: String, calv: String, chips: List<Pair<String, Int>>, seg: FreeSeg, saved: Int,
    onFil: (String) -> Unit, onCalv: (String) -> Unit, onSeg: (FreeSeg) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier,
) {
    var shown by remember { mutableStateOf(open) }
    if (open != null) shown = open
    val p by animateFloatAsState(
        if (open != null) 1f else 0f,
        if (instant) snap() else if (open != null) tween(430, easing = OPEN_EASE) else tween(300, 40, CLOSE_EASE), label = "grow",
    )
    val tab = shown
    if (tab == null || (open == null && p == 0f)) return
    val cs = MaterialTheme.colorScheme
    val density = androidx.compose.ui.platform.LocalDensity.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } } // ca Escape să închidă și fără atingere
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.68f).dp - BAR_HEIGHT - 8.dp
    Box(
        modifier.widthIn(max = BAR_MAX).fillMaxWidth()
            .graphicsLayer { shape = BarClip(p, with(density) { BAR_HEIGHT.toPx() }, with(density) { MENU_RADIUS.toPx() }); clip = true }
            .background(menuContainer()).border(BorderStroke(1.dp, cs.outlineVariant), RoundedCornerShape(MENU_RADIUS))
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) { onClose(); true } else false }
            .focusRequester(focus).focusTarget()
            .testTag("nav_menu"),
    ) {
        Column(
            Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = BAR_HEIGHT + 8.dp)
                .graphicsLayer { alpha = p; translationY = (1 - p) * 22.dp.toPx() },
        ) {
            Column(Modifier.heightIn(max = maxH.coerceAtMost(500.dp)).verticalScroll(rememberScrollState())) {
                val name = if (tab == Tab.FREE) segName(seg, saved) else groupLabel(fil)
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
                    Text(stringResource(tab.label), fontSize = 17.sp, fontWeight = FontWeight.W800)
                    Text(name, Modifier.testTag("nav_menu_filter"), fontSize = 13.sp, fontWeight = FontWeight.W600, color = cs.onSurfaceVariant)
                }
                if (tab == Tab.FREE) {
                    Column(Modifier.selectableGroup()) { FreeSeg.entries.forEach { s -> SegRow(s, segName(s, saved), s == seg) { onSeg(s) } } }
                    return@Column
                }
                SectionLabel(R.string.nav_show)
                // „Ce vezi”: un chip pentru „Toate” și pentru fiecare grup; numărătoarea apare doar când nu e 0
                FlowRow(Modifier.padding(horizontal = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.forEach { (g, n) -> Chip("nav_f_$g", groupLabel(g), n.takeIf { it > 0 }?.toString(), g == fil) { onFil(g) } }
                }
                HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), color = cs.outlineVariant)
                SectionLabel(R.string.nav_view)
                FlowRow(Modifier.padding(horizontal = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("nav_v_list", stringResource(R.string.view_list), null, calv == "list") { onCalv("list") }
                    Chip("nav_v_month", stringResource(R.string.view_calendar), null, calv == "month") { onCalv("month") }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(label: Int) =
    Text(stringResource(label), Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.W700, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** `.nr`: rândul unui segment, cu „✓” la cel de acum. */
@Composable
private fun SegRow(s: FreeSeg, name: String, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(if (on) cs.secondaryContainer else Color.Transparent).testTag("nav_s_" + s.name.lowercase())
            .selectable(on, role = Role.RadioButton, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(s.icon, null, Modifier.size(20.dp), tint = cs.secondary)
        Text(name, Modifier.weight(1f), fontWeight = FontWeight.W600)
        if (on) Text("✓", Modifier.clearAndSetSemantics { }, color = cs.secondary, fontWeight = FontWeight.W800)
    }
}

/** `.nc`: pastila de 36 dp vizibilă într-o țintă de atingere de 48 dp. */
@Composable
private fun Chip(tag: String, label: String, count: String?, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // shortcut: pe site textul chipului ales e alb (și în tema întunecată, pe verdele deschis); aici `onPrimary`, ca să rămână lizibil.
    val fg = if (on) cs.onPrimary else cs.onSurface
    Box(Modifier.height(48.dp).widthIn(min = 48.dp).testTag(tag).selectable(on, role = Role.RadioButton, onClick = onClick), Alignment.Center) {
        Row(Modifier.clip(CircleShape).background(if (on) cs.primary else cs.background).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.W700)
            if (count != null) Text(count, Modifier.padding(start = 4.dp).alpha(0.7f), color = fg, fontSize = 14.sp, fontWeight = FontWeight.W700)
        }
    }
}
