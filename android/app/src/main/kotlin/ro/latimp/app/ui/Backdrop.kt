package ro.latimp.app.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import ro.latimp.app.lock.LocalCover
import ro.latimp.app.lock.LocalLocked
import ro.latimp.app.lock.coveredWhen

/** Estomparea de sub foi (`.ov`, q1) și de sub meniuri (`.ascrim`, q8l), în dp. */
private const val SHEET_BLUR = 6
private const val MENU_BLUR = 18
private const val BLUR_MS = 250

/** Cât de estompat e fundalul acum (0, 6 sau 18 dp); citit în teste, fiindcă `Modifier.blur` nu se poate observa din semantică. */
internal val BackdropLevel = SemanticsPropertyKey<Int>("BackdropLevel")
private var SemanticsPropertyReceiver.backdropLevel by BackdropLevel

/** Câte foi și câte meniuri sunt deschise acum; foile și meniurile se anunță cât stau deschise ([BackdropEffect]). */
class Backdrop {
    internal var sheets by mutableIntStateOf(0)
    internal var menus by mutableIntStateOf(0)
    internal val level get() = if (menus > 0) MENU_BLUR else if (sheets > 0) SHEET_BLUR else 0
    internal val menuOpen get() = menus > 0
}

internal val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Ce trebuie să știe cine are o foaie deschisă: foile înalte acoperă insula, deci mesajul ei nu s-ar vedea. */
internal val LocalSheetNote = compositionLocalOf<String?> { null }

@Composable
fun rememberBackdrop() = remember { Backdrop() }

/** Anunță fundalul cât timp compoziția asta există: [menu] = meniu (18 dp), altfel foaie (6 dp). Fără [LocalBackdrop] (ecrane de sine stătătoare, teste) nu face nimic. */
@Composable
fun BackdropEffect(menu: Boolean) {
    val b = LocalBackdrop.current ?: return
    DisposableEffect(b, menu) {
        if (menu) b.menus++ else b.sheets++
        onDispose { if (menu) b.menus-- else b.sheets-- }
    }
}

/**
 * Estompează conținutul cât timp o foaie sau un meniu e deschis; intrarea durează 250 ms, instant cu [instant] (`reduceMotion`).
 * [exempt]: bara de jos cu meniul deschis rămâne limpede, deasupra voalului.
 * shortcut: `Modifier.blur` există doar de la Android 12 (API 31); mai jos rămâne doar voalul colorat, fără eroare. Haze sau captură bitmap, dacă vreodată contează.
 */
@Composable
fun Modifier.backdropBlur(b: Backdrop, instant: Boolean = false, exempt: Boolean = false): Modifier {
    val target = if (exempt) 0 else b.level
    val r by animateDpAsState(target.dp, if (instant) snap() else tween(BLUR_MS), label = "blur")
    val m = semantics { backdropLevel = target }
    return if (Build.VERSION.SDK_INT >= 31 && r > 0.dp) m.blur(r) else m
}

/** `--sd` al site-ului pentru contul gratuit (`html[data-plan=free]`): umbra și voalul meniurilor. */
@Composable
internal fun shadowTint(): Color = if (isSystemInDarkTheme()) Color.Black else Color(0xFF1A1E24)

/** Voalul de sub meniul barei și meniurile „+” și „⋯”: `rgb(var(--sd)/.18)`. */
@Composable
internal fun menuVeil(): Color = shadowTint().copy(alpha = 0.18f)

/** Fundalul meniurilor: cardul la 92%. */
@Composable
internal fun menuContainer(): Color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)

/** Voalul de sub foi: ultima regulă `.ov` din q1 (`#0b0f0899`, în ambele teme). */
@Composable
private fun sheetScrim(): Color = Color(0x990B0F08)

/** Foaia de jos a aplicației: același înveliș pentru editare și pentru acțiunile cardului, cu voalul și estomparea site-ului. [onBack]: ce face Înapoi în loc să închidă foaia. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LtSheet(onDismiss: () -> Unit, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val light = !isSystemInDarkTheme()
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.coveredWhen(LocalLocked.current, LocalCover.current), containerColor = c.surfaceContainer, contentColor = c.onSurface, scrimColor = sheetScrim(),
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = onBack == null), // pornit, foaia prinde Înapoi înaintea lui [BackHandler]
    ) {
        BackdropEffect(menu = false)
        if (onBack != null) BackHandler(onBack = onBack)
        // foaia are fereastra ei, care alege pictogramele barelor doar la deschidere; tema se poate schimba cu foaia deschisă
        (LocalView.current.parent as? DialogWindowProvider)?.window?.let { w ->
            LaunchedEffect(light) { WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } }
        }
        LocalSheetNote.current?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp).testTag("sheet_note").semantics { liveRegion = LiveRegionMode.Polite }, color = c.primary, fontWeight = FontWeight.W700) }
        content()
    }
}
