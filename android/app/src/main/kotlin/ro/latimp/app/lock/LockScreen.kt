package ro.latimp.app.lock

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import ro.latimp.app.R
import ro.latimp.app.account.Texts
import ro.latimp.app.agenda.Seg
import ro.latimp.app.remind.Group
import ro.latimp.app.remind.Line
import ro.latimp.app.remind.Rows
import ro.latimp.app.remind.SwitchRow

/** Aplicația e blocată: ferestrele deschise nu desenează nimic, iar meniurile și dialogurile lor se închid. */
internal val LocalLocked = compositionLocalOf { false }

/** Nimic la vedere și nimic pentru TalkBack; ce e înăuntru rămâne așa cum era, cu tot cu ce s-a scris. */
internal fun Modifier.coveredWhen(locked: Boolean) = if (locked) clearAndSetSemantics { }.drawWithContent { } else this

internal enum class LockMode { UNLOCK, SET, OFF }

/**
 * Ecranul PIN-ului (`lockShow`, `lockDraw`, `lockKey`, q5c), în fereastra lui, pe tot ecranul: foile sunt și ele ferestre, iar ultima deschisă stă deasupra. [onClose]: Înapoi și „Renunță”; [onDone]: mesajul de după.
 * shortcut: fără „Am uitat PIN-ul” și fără amprentă sau față; vin cu următorul pas al etapei 3c.
 */
@Composable
internal fun LockScreen(lock: Lock, mode: LockMode, still: Boolean, onClose: () -> Unit, onDone: (Int) -> Unit) {
    val ctx = LocalContext.current; val parent = rememberCompositionContext(); val light = !isSystemInDarkTheme()
    val close by rememberUpdatedState(onClose); val done by rememberUpdatedState(onDone)
    val dialog = remember(ctx) { ComponentDialog(ctx, R.style.Theme_LaTimp) }
    DisposableEffect(dialog) {
        dialog.setCancelable(false) // altfel Esc de pe o tastatură fizică îl închide
        dialog.onBackPressedDispatcher.addCallback(dialog) { close() }
        dialog.setContentView(ComposeView(ctx).apply { setParentCompositionContext(parent); setContent { Pad(lock, mode, still, { close() }, { done(it) }) } })
        dialog.window!!.run {
            WindowCompat.setDecorFitsSystemWindows(this, false)
            setWindowAnimations(0) // de la început opac
            @Suppress("DEPRECATION") run { statusBarColor = 0; if (Build.VERSION.SDK_INT >= 26) navigationBarColor = 0 } // sub Android 15 tema pune o bară închisă; sub 8 pictogramele de jos sunt mereu albe
            if (Build.VERSION.SDK_INT >= 29) isNavigationBarContrastEnforced = false
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN) // tastatura formularului de dedesubt
        }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
    LaunchedEffect(dialog, light) { dialog.window!!.let { w -> WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } } }
}

@Composable
private fun Pad(lock: Lock, mode: LockMode, still: Boolean, onClose: () -> Unit, onDone: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme; val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    // cifrele stau doar aici: nici în starea salvată, nici în model
    var typed by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) } // `LKP`: PIN-ul nou, scris prima dată
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }

    fun refuse(text: String) {
        msg = text
        if (!still) scope.launch { shake.animateTo(0f, keyframes { durationMillis = 400; -8f at 80; 8f at 160; -8f at 240; 8f at 320 }) } // `shk`
    }
    suspend fun enter(pin: String) {
        if (mode == LockMode.SET) {
            if (first == null) first = pin
            else if (first == pin && runCatching { lock.set(pin) }.isSuccess) onDone(R.string.lock_is_on)
            else { msg = ctx.getString(if (first == pin) R.string.lock_not_saved else R.string.lock_mismatch); first = null }
        } else when (val r = lock.check(pin)) {
            Lock.Result.Ok -> if (mode == LockMode.OFF) { if (runCatching { lock.clear() }.isSuccess) onDone(R.string.lock_is_off) else msg = ctx.getString(R.string.lock_not_saved) }
            Lock.Result.Wrong -> refuse(ctx.getString(R.string.lock_wrong))
            is Lock.Result.Wait -> refuse(waitText(ctx, r.seconds))
            Lock.Result.Unreadable -> refuse(ctx.getString(R.string.lock_unreadable))
        }
    }
    fun press(d: Char?) {
        if (busy) return
        lock.waiting().let { if (it > 0) { msg = waitText(ctx, it); return } }
        msg = ""
        typed = if (d == null) typed.dropLast(1) else typed + d
        if (typed.length < 4) return
        busy = true
        scope.launch { try { enter(typed) } finally { typed = ""; busy = false } }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() } // pentru tastele fizice
    val title = stringResource(when { mode == LockMode.OFF -> R.string.lock_enter_off; mode == LockMode.UNLOCK -> R.string.lock_enter; first == null -> R.string.lock_choose; else -> R.string.lock_again })
    val pane = stringResource(if (mode == LockMode.UNLOCK) R.string.lock_pane else R.string.lock_pin)
    Box(
        Modifier.fillMaxSize().background(cs.background).testTag("lock").semantics { paneTitle = pane }
            .onPreviewKeyEvent { e ->
                val d = e.utf16CodePoint.toChar()
                if (e.type != KeyEventType.KeyDown || (d !in '0'..'9' && e.key != Key.Backspace)) false else { press(d.takeIf { it in '0'..'9' }); true }
            }.focusRequester(focus).focusable().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 24.dp),
        Alignment.Center,
    ) {
        Column(Modifier.widthIn(max = 320.dp).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo()
            Text(title, Modifier.padding(top = 10.dp).testTag("lock_title").semantics { heading() }, color = cs.onBackground, fontSize = 22.sp, fontWeight = FontWeight.W800, textAlign = TextAlign.Center)
            val dots = stringResource(R.string.lock_dots, typed.length)
            Row(Modifier.padding(top = 20.dp, bottom = 6.dp).graphicsLayer { translationX = shake.value.dp.toPx() }.testTag("lock_dots").clearAndSetSemantics { contentDescription = dots; liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(16.dp)) {
                repeat(4) { i -> Box(Modifier.size(16.dp).then(if (i < typed.length) Modifier.background(cs.onBackground, CircleShape) else Modifier.border(2.dp, cs.onBackground, CircleShape))) }
            }
            Text(msg, Modifier.padding(bottom = 8.dp).heightIn(min = 22.dp).testTag("lock_msg").semantics { liveRegion = LiveRegionMode.Assertive }, color = cs.error, fontSize = 14.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (row in listOf("123", "456", "789", " 0<")) Row(Modifier.fillMaxWidth()) {
                    for (k in row) Box(Modifier.weight(1f).height(72.dp), Alignment.Center) {
                        if (k == '<') {
                            val desc = stringResource(R.string.lock_delete)
                            Box(Modifier.size(72.dp).clip(CircleShape).clickable(role = Role.Button) { press(null) }.testTag("key_del").semantics { contentDescription = desc }, Alignment.Center) {
                                Text("⌫", Modifier.clearAndSetSemantics { }, color = cs.primary, fontSize = 18.sp, fontWeight = FontWeight.W700)
                            }
                        } else if (k != ' ') Box(Modifier.size(72.dp).clip(CircleShape).background(cs.surfaceVariant).border(1.dp, cs.outline, CircleShape).clickable(role = Role.Button) { press(k) }.testTag("key_$k"), Alignment.Center) {
                            Text("$k", color = cs.onBackground, fontSize = 26.sp, fontWeight = FontWeight.W700)
                        }
                    }
                }
            }
            if (mode != LockMode.UNLOCK) Box(Modifier.padding(top = 18.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClose).testTag("lock_cancel").padding(horizontal = 10.dp), Alignment.Center) {
                Text(stringResource(R.string.btn_cancel), color = cs.primary, fontWeight = FontWeight.W700)
            }
        }
    }
}

/** `lkfWait`; deviere: după numere sub 20 româna nu pune „de”. */
private fun waitText(ctx: Context, s: Long): String {
    val m = (s + 59) / 60
    return if (s > 90) ctx.resources.getQuantityString(R.plurals.lock_wait_min, m.toInt(), m) else ctx.resources.getQuantityString(R.plurals.lock_wait_sec, s.toInt(), s)
}

private val LETTER = PathParser().parsePathString("M203 180V332H309").toPath()

/** `LOGO`, cu `viewBox="84 84 344 344"`. */
@Composable
private fun Logo() {
    val ink = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(56.dp)) {
        val k = size.width / 344
        scale(k, k, Offset.Zero) { translate(-84f, -84f) {
            drawCircle(ink, 150f, Offset(256f, 256f), style = Stroke(28f))
            drawArc(Color(0xFFF29A6E), -90f, 90f, false, Offset(106f, 106f), Size(300f, 300f), style = Stroke(28f, cap = StrokeCap.Round))
            drawPath(LETTER, ink, style = Stroke(40f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } }
    }
}

/**
 * „Securitate” din Mai mult (`lockRows`, q5c). [onError]: opțiunea nu s-a putut salva.
 * shortcut: `pin_lock` e deschis tuturor de lansarea gratuită; `can()` vine la etapa 6. Rândul „Deblocare cu amprenta sau fața” vine cu verificarea ei.
 */
@Composable
internal fun SecurityBlock(lock: Lock, onOpen: (LockMode) -> Unit, onError: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme; val on by lock.on.collectAsState()
    Group(R.string.lock_group)
    MaterialTheme(cs.copy(primary = cs.onSurface, onPrimary = cs.surface), typography = MaterialTheme.typography) {
        Rows {
            SwitchRow("lock_on", R.string.lock_pin, if (on) R.string.lock_sub_on else R.string.lock_sub_off, on, true) { onOpen(if (on) LockMode.OFF else LockMode.SET) }
            if (on) {
                Line()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Texts(stringResource(R.string.lock_after), stringResource(R.string.lock_after_sub))
                    Row(Modifier.padding(top = 8.dp).height(48.dp).clip(CircleShape).background(cs.background).selectableGroup()) {
                        for ((m, label) in listOf(0 to R.string.lock_now, 1 to R.string.lock_1min, 5 to R.string.lock_5min))
                            Seg("lock_after_$m", label, lock.after == m) { if (runCatching { lock.after = m }.isFailure) onError(R.string.lock_not_saved) }
                    }
                }
                Line()
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(LockMode.SET) }.testTag("lock_change").heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.lock_change), fontSize = 15.sp, fontWeight = FontWeight.W700)
                    Text("›", color = cs.onSurfaceVariant)
                }
            }
            Line()
            Text(stringResource(R.string.lock_note), Modifier.padding(horizontal = 16.dp, vertical = 14.dp), color = cs.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}
