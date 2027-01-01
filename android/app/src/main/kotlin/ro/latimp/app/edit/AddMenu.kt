package ro.latimp.app.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ro.latimp.app.R
import ro.latimp.app.lock.LocalLocked
import ro.latimp.app.ui.BackdropEffect
import ro.latimp.app.ui.menuContainer

/** Pictogramă din căile SVG ale site-ului (`AIC` din q8i.html): contur de 2, capete rotunde, sau umplută (punctele din „⋯”). */
fun siteIcon(name: String, vararg paths: String, filled: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach {
            addPath(
                PathParser().parsePathString(it).toNodes(),
                fill = if (filled) SolidColor(Color.Black) else null,
                stroke = if (filled) null else SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

private val PLUS = "M12 5v14M5 12h14"
private val IC_PLUS = siteIcon("plus", PLUS)
internal val IC_CLOSE = siteIcon("close", "M6 6l12 12M18 6L6 18")
val IC_CAR = siteIcon("car", "M5 16v-5l2-5h10l2 5v5M5 16h14M7.5 16v2M16.5 16v2M5 11h14")
internal val IC_REPEAT = siteIcon("repeat", "M4 12a8 8 0 0 1 14-5.3M20 12a8 8 0 0 1-14 5.3", "M18 3v4h-4M6 21v-4h4")
internal val IC_RECEIPT = siteIcon("receipt", "M6 3h12v18l-2-1.5-2 1.5-2-1.5-2 1.5-2-1.5L6 21z", "M9 8h6M9 12h6M9 16h3")
internal val IC_GRID = siteIcon("grid", *listOf(4 to 4, 13 to 4, 4 to 13, 13 to 13).map { (x, y) -> "M${x + 2} ${y}h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2h-3a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z" }.toTypedArray())
internal val IC_CAKE = siteIcon("cake", "M4 20h16M5 20v-7h14v7M5 16c2 1.5 4.5 1.5 7 0s5-1.5 7 0M12 13V9M12 6v.5")
val IC_MORE = siteIcon("more", "M3 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0z", "M10 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0z", "M17 12a2 2 0 1 0 4 0a2 2 0 1 0-4 0z", filled = true)

/** `ADDM` din q8i.html, „Eveniment de viață” (q9w) și „Din mesaj sau e-mail” (q9x). Cheia, textul, pictograma. */
private class AddOption(val key: String, val label: Int, val icon: ImageVector)
private val OPTIONS = listOf(
    AddOption("sub", R.string.add_sub, IC_REPEAT),
    AddOption("fac", R.string.add_fac, IC_RECEIPT),
    AddOption("auto", R.string.add_auto, IC_CAR),
    AddOption("zi", R.string.add_zi, IC_CAKE),
    AddOption("life", R.string.add_life, IC_GRID),
    AddOption("inbox", R.string.add_inbox, siteIcon("msg", "M4 6.5A2.5 2.5 0 0 1 6.5 4h11A2.5 2.5 0 0 1 20 6.5v8a2.5 2.5 0 0 1-2.5 2.5H10l-4.5 3.5V17H6.5A2.5 2.5 0 0 1 4 14.5z", "M8.5 9h7M8.5 12.5h4")),
    AddOption("alt", R.string.add_alt, IC_PLUS),
)

/** Cum `ADDM` alege ce se deschide: `alt` = `editItem()` cu `FIL` „all” (adică abonament), `zi` = personal/zi, restul grupul cu cheia lor. */
fun addDraftArgs(key: String): Pair<String, String?> = when (key) { "alt" -> "all" to null; "zi" -> "per" to "zi"; else -> key to null }

/** Butonul rotund „+” cu meniul lui; dezactivat cât timp nu se poate scrie. [onPick] primește cheia din `ADDM`. */
@Composable
fun AddFab(enabled: Boolean, onPick: (String) -> Unit) {
    var open by remember(LocalLocked.current) { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val desc = stringResource(R.string.add_a_date)
    Box {
        Box(
            Modifier.size(56.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(if (enabled) cs.primary else cs.primary.copy(alpha = 0.4f))
                .semantics { contentDescription = desc }.clickable(enabled = enabled, role = Role.Button) { open = !open },
            Alignment.Center,
        ) { Icon(if (open) IC_CLOSE else IC_PLUS, null, tint = cs.onPrimary) }
        if (open) BackdropEffect(menu = true)
        DropdownMenu(open, { open = false }, containerColor = menuContainer()) {
            OPTIONS.forEach { o ->
                DropdownMenuItem(
                    text = { Text(stringResource(o.label)) }, leadingIcon = { Icon(o.icon, null, tint = cs.primary) },
                    onClick = { open = false; onPick(o.key) }, modifier = Modifier.testTag("add_" + o.key),
                )
            }
        }
    }
}
