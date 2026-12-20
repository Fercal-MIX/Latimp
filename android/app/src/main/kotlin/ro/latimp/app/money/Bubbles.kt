package ro.latimp.app.money

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.launch
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.money
import ro.latimp.core.Money

/** `ABCOL` din q8j (+ `est` din q9v): fundalul și culoarea textului bulei. */
internal val ABCOL: Map<String, Pair<Color, Color>> = mapOf(
    "str" to (Color(0xFF11523A) to Color(0xFFF4F2EA)), "spo" to (Color(0xFFB03D0B) to Color(0xFFF4F2EA)), "tel" to (Color(0xFF1C7752) to Color(0xFFF4F2EA)),
    "muz" to (Color(0xFFF29A6E) to Color(0xFF1B1F16)), "clo" to (Color(0xFF8FAE9A) to Color(0xFF1B1F16)), "pre" to (Color(0xFFC96F4A) to Color(0xFFF4F2EA)),
    "joc" to (Color(0xFF4F6B5C) to Color(0xFFF4F2EA)), "fac" to (Color(0xFFA8865A) to Color(0xFF1B1F16)), "alt" to (Color(0xFF7D8378) to Color(0xFFF4F2EA)),
    "est" to (Color(0xFF6F7D8C) to Color(0xFFF4F2EA)),
)

/** Unde trebuie să ajungă o bulă: centrul, raza (în dp), dacă se vede și dacă are etichetă. */
internal data class Target(val x: Double, val y: Double, val r: Double, val show: Boolean, val label: Boolean)

/** [nodes]: id-ul categoriei, sau „categorie:plată” pentru plățile ei; [mem]: cercul „membrană” (x, y, r). */
internal class Layout(val nodes: LinkedHashMap<String, Target>, val mem: Triple<Double, Double, Double>)

/** `abLayout` (q8j): așezarea țintă a bulelor pentru o figură de lățime [w]; [open] = categoria împărțită (necunoscută = toate). */
internal fun abLayout(cats: List<Money.Cat>, open: String?, w: Double): Layout {
    val nodes = LinkedHashMap<String, Target>()
    val cx = w / 2; val cy = w / 2
    val total = cats.sumOf { it.v }
    val c = cats.firstOrNull { it.k == open }
    if (cats.isEmpty()) return Layout(nodes, Triple(cx, cy, 0.0))
    if (c == null) {
        val p = Money.pack(cats.map { max(24.0, w * .46 * sqrt(it.v / total) * 1.05) }, cx, cy, cx * .86)
        cats.forEachIndexed { i, k -> nodes[k.k] = Target(p[i].x, p[i].y, p[i].r, true, p[i].r > 34) }
        return Layout(nodes, Triple(cx, cy, p.maxOf { hypot(it.x - cx, it.y - cy) + it.r } + 12))
    }
    val cy2 = cy * .96
    // o singură plată: factorul 0,8 o ține în figură
    val p = Money.pack(c.pays.map { max(28.0, w * .36 * sqrt(it.v / c.v) * (if (c.pays.size > 1) 1.0 else .8)) }, cx, cy2, cx * .62)
    c.pays.forEachIndexed { i, s -> nodes[c.k + ":" + s.id] = Target(p[i].x, p[i].y, p[i].r, true, p[i].r > 30) }
    val pr = min(w * .4, p.maxOf { hypot(it.x - cx, it.y - cy2) + it.r } + 12)
    val ot = cats.filter { it.k != c.k }
    ot.forEachIndexed { i, o ->
        val a = PI * (.62 + i * (1.76 / max(1, ot.size - 1))) + PI * .5
        val d = min(w * .47, pr + 30)
        nodes[o.k] = Target(cx + cos(a) * d, cy2 + sin(a) * d, 17.0, true, false)
    }
    nodes[c.k] = Target(cx, cy2, pr * .6, false, false) // categoria deschisă se strânge în membrană
    return Layout(nodes, Triple(cx, cy2, pr))
}

// Arcurile din `abStep` (q8j): masă 1, deci dampingRatio = c / (2·√k).
private val POS_SPRING = spring<Float>(dampingRatio = (19 / (2 * sqrt(170.0))).toFloat(), stiffness = 170f, visibilityThreshold = .05f)
private val RAD_SPRING = spring<Float>(dampingRatio = (16 / (2 * sqrt(190.0))).toFloat(), stiffness = 190f, visibilityThreshold = .05f)

private class Node(x: Float, y: Float, r: Float, o: Float = 0f, lab: Float = 0f) {
    val x = Animatable(x); val y = Animatable(y); val r = Animatable(r)
    val o = Animatable(o); val lab = Animatable(lab)
}

private suspend fun Animatable<Float, AnimationVector1D>.go(v: Double, still: Boolean, spec: AnimationSpec<Float>) { if (still) snapTo(v.toFloat()) else animateTo(v.toFloat(), spec) }

@Composable
internal fun catName(k: String): String = stringResource(
    when (k) {
        "str" -> R.string.ab_cat_str; "muz" -> R.string.ab_cat_muz; "clo" -> R.string.ab_cat_clo; "tel" -> R.string.ab_cat_tel; "spo" -> R.string.ab_cat_spo
        "joc" -> R.string.ab_cat_joc; "pre" -> R.string.ab_cat_pre; "fac" -> R.string.ab_cat_fac; "est" -> R.string.ab_cat_est; else -> R.string.ab_cat_alt
    },
)

/**
 * Figura cu bulele (`abMount`/`abLayout`/`abStep`, q8j): fiecare bulă are arcuri proprii pentru poziție și rază; [still] le face salt direct.
 * shortcut: bulele plăților unei categorii închise rămân în memorie, ascunse în bula părinte; sunt puține și nu se redau, deci nu costă la desen.
 */
@Composable
internal fun BubbleFigure(cats: List<Money.Cat>, open: String?, still: Boolean, onOpenCat: (String) -> Unit, onEdit: (String) -> Unit) {
    val loc = appLocale(); val names = cats.associate { it.k to catName(it.k) }
    val d = LocalDensity.current.density
    val figDesc = stringResource(R.string.ab_fig)
    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
        BoxWithConstraints(Modifier.widthIn(max = 440.dp).fillMaxWidth().aspectRatio(1f).testTag("ab_fig").semantics { contentDescription = figDesc }) {
            val w = maxWidth.value.toDouble()
            val lay = remember(cats, open, w) { abLayout(cats, open, w) }
            val nodes = remember { LinkedHashMap<String, Node>() }
            val mem = remember { if (still) Node(lay.mem.first.toFloat(), lay.mem.second.toFloat(), lay.mem.third.toFloat()) else Node(w.toFloat() / 2, w.toFloat() / 2, 0f) }
            // bulele noi: categoriile cresc din locul lor, plățile din bula categoriei
            lay.nodes.forEach { (id, t) ->
                if (id !in nodes) {
                    val pe = nodes[id.substringBefore(':')].takeIf { ':' in id }
                    nodes[id] = if (still) Node(t.x.toFloat(), t.y.toFloat(), t.r.toFloat(), 1f, if (t.label) 1f else 0f)
                    else Node(pe?.x?.value ?: t.x.toFloat(), pe?.y?.value ?: t.y.toFloat(), if (pe != null) 4f else 0f)
                }
            }
            LaunchedEffect(lay, still) {
                launch { mem.x.go(lay.mem.first, still, POS_SPRING) }; launch { mem.y.go(lay.mem.second, still, POS_SPRING) }; launch { mem.r.go(lay.mem.third, still, RAD_SPRING) }
            }
            val cs = MaterialTheme.colorScheme
            Box(Modifier.size(200.dp).graphicsLayer {
                translationX = (mem.x.value - 100f) * d; translationY = (mem.y.value - 100f) * d
                val s = max(0f, mem.r.value / 100f); scaleX = s; scaleY = s
            }.background(cs.onSurface.copy(alpha = .07f), CircleShape))
            nodes.keys.toList().forEach { id ->
                key(id) {
                    val node = nodes.getValue(id)
                    val k = id.substringBefore(':')
                    // ce nu mai e în așezare: plata se strânge în categoria ei, categoria dispare
                    val parent = lay.nodes[k]
                    val t = lay.nodes[id] ?: Target(parent?.x ?: node.x.value.toDouble(), parent?.y ?: node.y.value.toDouble(), if (':' in id && parent != null) 4.0 else 0.0, false, false)
                    LaunchedEffect(t, still) {
                        launch { node.x.go(t.x, still, POS_SPRING) }; launch { node.y.go(t.y, still, POS_SPRING) }; launch { node.r.go(t.r, still, RAD_SPRING) }
                        launch { node.o.go(if (t.show) 1.0 else 0.0, still, tween(180)) }
                        launch { node.lab.go(if (t.label) 1.0 else 0.0, still, tween(180)) }
                    }
                    val present by remember(t) { derivedStateOf { t.show || node.o.value > .01f } }
                    if (present) {
                        val live by remember(t) { derivedStateOf { t.show && node.r.value > 14f && node.o.value > .5f } }
                        val cat = cats.firstOrNull { it.k == k }
                        val pay = if (':' in id) cat?.pays?.firstOrNull { k + ":" + it.id == id } else null
                        val label = if (':' in id) pay?.name.orEmpty() else names[k].orEmpty()
                        val v = if (':' in id) pay?.v ?: 0.0 else cat?.v ?: 0.0
                        val (bg, fg) = ABCOL[k] ?: ABCOL.getValue("alt")
                        val lei = stringResource(R.string.price_lei, money(v, loc))
                        val d2 = stringResource(R.string.ab_bubble_desc, label, money(v, loc))
                        val tap = { if (':' in id) onEdit(pay?.id.orEmpty()) else onOpenCat(k) }
                        Box(
                            Modifier.size(100.dp).graphicsLayer {
                                translationX = (node.x.value - 50f) * d; translationY = (node.y.value - 50f) * d
                                val s = max(0f, node.r.value / 50f); scaleX = s; scaleY = s
                                alpha = node.o.value * min(1f, max(0f, node.r.value) / 12f)
                            }.clip(CircleShape).background(bg).then(
                                if (live) Modifier.testTag("bubble_$id").clickable(onClickLabel = null, role = Role.Button, onClick = tap).semantics(mergeDescendants = true) { contentDescription = d2 }
                                else Modifier.clearAndSetSemantics { },
                            ),
                            Alignment.Center,
                        ) {
                            Column(Modifier.graphicsLayer { alpha = node.lab.value }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label, Modifier.widthIn(max = 84.dp), color = fg, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(lei, color = fg.copy(alpha = .85f), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
