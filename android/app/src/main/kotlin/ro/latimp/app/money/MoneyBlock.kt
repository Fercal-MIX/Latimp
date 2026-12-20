package ro.latimp.app.money

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ro.latimp.app.R
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.money
import ro.latimp.core.Money

private val SPRING_OUT = CubicBezierEasing(.34f, 1.56f, .64f, 1f) // `--sp` din q1

@Composable
internal fun leiText(v: Double): String = stringResource(R.string.price_lei, money(v, appLocale()))

/** `.mny` (`moneyBlock`, q9v): totalul pe lună, abonamente / facturi / estimări și bara în trei culori; fără sume, doar îndemnul. [still]: bara apare fără creștere. */
@Composable
fun MoneyBlock(s: Money.Sum, onOpen: () -> Unit, still: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val title = stringResource(R.string.mny_title)
    val total = leiText(s.t)
    val desc = stringResource(R.string.mny_desc, money(s.t, appLocale()))
    Column(
        Modifier.padding(top = 6.dp, bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceVariant).border(1.dp, cs.outline, RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onOpen).then(if (s.t > 0) Modifier.semantics { contentDescription = desc } else Modifier).padding(16.dp).testTag("money_block"),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, androidx.compose.ui.Alignment.Bottom) {
            Text(title, fontWeight = FontWeight.W800, fontSize = 17.sp)
            Text(if (s.t > 0) stringResource(R.string.mny_month) + " ›" else "›", fontSize = 12.5.sp, fontWeight = FontWeight.W600, color = cs.onSurfaceVariant)
        }
        if (s.t <= 0) {
            Text(stringResource(R.string.mny_empty), Modifier.padding(top = 6.dp).testTag("money_block_empty"), color = cs.onSurfaceVariant)
            return@Column
        }
        Text(total, Modifier.padding(top = 6.dp).testTag("money_block_total"), fontSize = 30.sp, fontWeight = FontWeight.W800, letterSpacing = (-.5).sp)
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Cell(stringResource(R.string.money_subs), s.sub); Cell(stringResource(R.string.ab_cat_fac), s.fac); Cell(stringResource(R.string.ab_cat_est), s.est)
        }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), Arrangement.spacedBy(3.dp)) {
            // pe fila Mai mult `--ac` e `--tx` (q1: body[data-tab=more]), deci segmentele sunt închise la culoare
            Seg(s.sub, cs.onSurface, 0, still); Seg(s.fac, lerp(cs.surfaceVariant, cs.onSurface, .55f), 1, still); Seg(s.est, lerp(cs.surfaceVariant, cs.onSurface, .25f), 2, still)
        }
    }
}

@Composable
private fun RowScope.Cell(label: String, v: Double) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(cs.background).padding(10.dp)) {
        // fără `maxLines`: pe site căsuța își trece textul pe rândul următor, iar la fonturi mari nu taie nimic
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.W600, color = cs.onSurfaceVariant)
        Text(leiText(v), Modifier.testTag("money_cell"), fontSize = 15.sp, fontWeight = FontWeight.W700)
    }
}

/** Un segment al barei (`mnyIn`: crește din stânga, 0,7 s, cu 60 ms între segmente). Segmentele fără sumă lipsesc (o pondere 0 n-are voie). */
@Composable
private fun RowScope.Seg(v: Double, color: Color, i: Int, still: Boolean) {
    if (v <= 0) return
    val grow = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) { if (still) grow.snapTo(1f) else { delay(i * 60L); grow.animateTo(1f, tween(700, easing = SPRING_OUT)) } }
    Box(Modifier.weight(v.toFloat()).height(8.dp).graphicsLayer { scaleX = grow.value; transformOrigin = TransformOrigin(0f, .5f) }.background(color))
}
