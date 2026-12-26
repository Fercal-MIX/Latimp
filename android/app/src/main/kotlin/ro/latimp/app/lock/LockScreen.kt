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
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ro.latimp.app.R
import ro.latimp.app.account.Texts
import ro.latimp.app.agenda.Seg
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.TextBox
import ro.latimp.app.remind.Group
import ro.latimp.app.remind.Line
import ro.latimp.app.remind.Rows
import ro.latimp.app.remind.SwitchRow

/** Aplicația e blocată: ferestrele deschise nu desenează nimic, iar meniurile și dialogurile lor se închid. */
internal val LocalLocked = compositionLocalOf { false }
/** [Lock.hidden], întrebat la desenare: la întoarcerea în aplicație ferestrele se desenează înainte să apuce să se recompună, iar un formular deschis s-ar vedea câteva cadre. */
internal val LocalCover = staticCompositionLocalOf { { false } }

/** Nimic la vedere și nimic pentru TalkBack; ce e înăuntru rămâne așa cum era, cu tot cu ce s-a scris. */
internal fun Modifier.coveredWhen(locked: Boolean, now: () -> Boolean) = (if (locked) clearAndSetSemantics { } else this).drawWithContent { if (!now()) drawContent() }

internal enum class LockMode { UNLOCK, SET, OFF }

/**
 * Ecranul PIN-ului (`lockShow`, `lockDraw`, `lockKey`, q5c), în fereastra lui, pe tot ecranul: foile sunt și ele ferestre, iar ultima deschisă stă deasupra. [onClose]: Înapoi și „Renunță”; [onDone]: mesajul de după.
 * [reset]: „Am uitat PIN-ul”, în aceeași fereastră, doar la deblocare.
 */
@Composable
internal fun LockScreen(lock: Lock, mode: LockMode, still: Boolean, reset: Reset?, onClose: () -> Unit, onDone: (Int) -> Unit) {
    val ctx = LocalContext.current; val parent = rememberCompositionContext(); val light = !isSystemInDarkTheme()
    val forgot by rememberUpdatedState(reset); val close by rememberUpdatedState(onClose); val done by rememberUpdatedState(onDone)
    val screen = LocalLifecycleOwner.current // al ecranului: fereastra are ciclul ei, care nu se oprește la ieșirea din aplicație
    val dialog = remember(ctx) { ComponentDialog(ctx, R.style.Theme_LaTimp) }
    DisposableEffect(dialog) {
        dialog.setCancelable(false) // altfel Esc de pe o tastatură fizică îl închide
        dialog.onBackPressedDispatcher.addCallback(dialog) { if (forgot?.step != null) forgot?.close() else close() }
        dialog.setContentView(ComposeView(ctx).apply { setParentCompositionContext(parent); setContent { forgot.let { r -> if (r?.step != null) Forgot(r) else Pad(lock, mode, still, r, screen, { close() }, { done(it) }) } } })
        dialog.window!!.run {
            WindowCompat.setDecorFitsSystemWindows(this, false)
            setWindowAnimations(0) // de la început opac
            @Suppress("DEPRECATION") run { statusBarColor = 0; if (Build.VERSION.SDK_INT >= 26) navigationBarColor = 0 } // sub Android 15 tema pune o bară închisă; sub 8 pictogramele de jos sunt mereu albe
            if (Build.VERSION.SDK_INT >= 29) isNavigationBarContrastEnforced = false
            // ascunsă: tastatura formularului de dedesubt; `RESIZE`: sub Android 11, altfel câmpul codului ar sta sub ea
            @Suppress("DEPRECATION") setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
    LaunchedEffect(dialog, light) { dialog.window!!.let { w -> WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } } }
}

@Composable
private fun Pad(lock: Lock, mode: LockMode, still: Boolean, reset: Reset?, screen: LifecycleOwner, onClose: () -> Unit, onDone: (Int) -> Unit) {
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
    // `lockBio`: o cifră apăsată închide fereastra sistemului, deci PIN-ul merge și cu un senzor care nu mai răspunde
    val bio = mode == LockMode.UNLOCK && lock.bio && remember { bioAvailable(ctx) }
    var asking by remember { mutableStateOf<Job?>(null) }
    fun ask() { asking?.cancel(); msg = ""; asking = scope.launch { if (bioCheck(ctx)) lock.unlock() else msg = ctx.getString(R.string.lock_bio_failed) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP, screen) { asking?.cancel(); msg = "" } // ieșirea din aplicație închide fereastra cu același răspuns ca renunțarea; la întoarcere nu e nicio eroare de arătat
    if (bio) LaunchedEffect(Unit) { delay(350); if (typed.isEmpty() && !busy) ask() } // o dată la apariția tastaturii, nu la fiecare revenire în aplicație
    fun press(d: Char?) {
        if (busy) return
        asking?.cancel()
        lock.waiting().let { if (it > 0) { msg = waitText(ctx, it); return } }
        msg = ""
        typed = if (d == null) typed.dropLast(1) else typed + d
        if (typed.length < 4) return
        busy = true
        scope.launch { try { enter(typed) } finally { busy = false; typed = "" } }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() } // pentru tastele fizice
    val title = stringResource(when { mode == LockMode.OFF -> R.string.lock_enter_off; mode == LockMode.UNLOCK -> R.string.lock_enter; first == null -> R.string.lock_choose; else -> R.string.lock_again })
    val pane = stringResource(if (mode == LockMode.UNLOCK) R.string.lock_pane else R.string.lock_pin)
    Page(
        pane, title,
        Modifier.onPreviewKeyEvent { e ->
            val d = e.utf16CodePoint.toChar()
            if (e.type != KeyEventType.KeyDown || (d !in '0'..'9' && e.key != Key.Backspace)) false else { press(d.takeIf { it in '0'..'9' }); true }
        }.focusRequester(focus).focusable(),
    ) {
        val dots = stringResource(R.string.lock_dots, typed.length)
        Row(Modifier.padding(top = 20.dp, bottom = 6.dp).graphicsLayer { translationX = shake.value.dp.toPx() }.testTag("lock_dots").clearAndSetSemantics { contentDescription = dots; liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(16.dp)) {
            repeat(4) { i -> Box(Modifier.size(16.dp).then(if (i < typed.length) Modifier.background(cs.onBackground, CircleShape) else Modifier.border(2.dp, cs.onBackground, CircleShape))) }
        }
        Text(msg, Modifier.padding(bottom = 8.dp).heightIn(min = 22.dp).testTag("lock_msg").semantics { liveRegion = LiveRegionMode.Assertive }, color = cs.error, fontSize = 14.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (row in listOf("123", "456", "789", " 0<")) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (k in row) Box(Modifier.weight(1f).heightIn(min = 72.dp), Alignment.Center) {
                    if (k == '<') {
                        val desc = stringResource(R.string.lock_delete)
                        Box(Modifier.size(72.dp).clip(CircleShape).clickable(role = Role.Button) { press(null) }.testTag("key_del").semantics { contentDescription = desc }, Alignment.Center) {
                            Text("⌫", Modifier.clearAndSetSemantics { }, color = cs.primary, fontSize = 18.sp, fontWeight = FontWeight.W700)
                        }
                    } else if (k == ' ') {
                        if (bio) Box(Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { ask() }.testTag("key_bio"), Alignment.Center) { // pe toată căsuța: „Fingerprint” nu încape în cerc
                            Text(stringResource(R.string.lock_bio_key), color = cs.primary, fontSize = 14.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center)
                        }
                    } else Box(Modifier.size(72.dp).clip(CircleShape).background(cs.surfaceVariant).border(1.dp, cs.outline, CircleShape).clickable(role = Role.Button) { press(k) }.testTag("key_$k"), Alignment.Center) {
                        Text("$k", color = cs.onBackground, fontSize = 26.sp, fontWeight = FontWeight.W700)
                    }
                }
            }
        }
        if (mode != LockMode.UNLOCK) Under("lock_cancel", R.string.btn_cancel, onClose) else if (reset != null) Under("lock_forgot", R.string.lock_forgot, reset::open)
    }
}

/** `.lkf` */
@Composable
private fun Under(tag: String, label: Int, onClick: () -> Unit) =
    Box(Modifier.padding(top = 18.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).testTag(tag).padding(horizontal = 10.dp), Alignment.Center) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.W700)
    }

/** `#lk .lkw`: semnul aplicației, titlul și restul dedesubt. */
@Composable
private fun Page(pane: String, title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(cs.background).testTag("lock").semantics { paneTitle = pane }.then(modifier).safeDrawingPadding().padding(horizontal = 16.dp, vertical = 24.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 320.dp).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo()
            Text(title, Modifier.padding(top = 10.dp).testTag("lock_title").semantics { heading() }, color = cs.onBackground, fontSize = 22.sp, fontWeight = FontWeight.W800, textAlign = TextAlign.Center)
            content()
        }
    }
}

/** `lkMask`: cine ține telefonul în mână nu află de aici adresa contului. */
private fun masked(mail: String): String = mail.substringBefore('@').let { it.take(if (it.length < 3) 1 else 2) } + "•••@" + mail.substringAfter('@', "")

/**
 * „Ai uitat PIN-ul?” (`lockForgot`, cu câmpul din `lockSend`). Devieri: și cu cont se pot șterge datele, altfel cine nu mai ajunge la e-mail sau la server rămâne pe dinafară pentru totdeauna;
 * butonul de ștergere e roșu pe card (pe site, roșu pe verde); linkul din e-mail deschide site-ul, deci nu e o cale de aici.
 */
@Composable
private fun Forgot(reset: Reset) {
    val cs = MaterialTheme.colorScheme; val title = stringResource(R.string.lock_forgot_title); val mail = reset.mail; val gap = Modifier.padding(top = 10.dp)
    @Composable fun Body(text: String) = Text(text, Modifier.padding(top = 8.dp), color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
    Page(title, title) {
        if (mail != null) {
            Body(stringResource(R.string.lock_reset_mail, masked(mail)))
            if (reset.step == Reset.Step.CODE) {
                val label = stringResource(R.string.acc_code); val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Body(stringResource(R.string.lock_code_body))
                TextBox("lock_code", reset.code, reset::write, "123456", enabled = !reset.busy, keyboard = KeyboardType.Number, onDone = reset::verify,
                    modifier = Modifier.padding(top = 8.dp).focusRequester(focus).semantics { contentDescription = label; contentType = ContentType.SmsOtpCode })
                SheetButton(stringResource(R.string.lock_code_clear), primary = true, enabled = !reset.busy, modifier = gap.testTag("lock_code_clear"), onClick = reset::verify)
                SheetButton(stringResource(R.string.lock_code_resend), card = true, enabled = !reset.busy, modifier = gap.testTag("lock_resend"), onClick = reset::send)
            } else SheetButton(stringResource(R.string.lock_code_send), primary = true, enabled = !reset.busy, modifier = gap.testTag("lock_send"), onClick = reset::send)
        }
        val line = reset.line
        Text(
            if (line == null) "" else if (line.n > 0) pluralStringResource(R.plurals.lock_code_wait, line.n, line.n) else stringResource(line.id),
            Modifier.padding(top = 8.dp).heightIn(min = 22.dp).testTag("lock_msg").semantics { liveRegion = LiveRegionMode.Assertive }, color = if (line?.bad == false) cs.onBackground else cs.error, fontSize = 14.sp, fontWeight = FontWeight.W700, textAlign = TextAlign.Center,
        )
        Body(stringResource(if (mail == null) R.string.lock_wipe_body else R.string.lock_wipe_account))
        if (mail != null && reset.family) Body(stringResource(R.string.lock_wipe_family))
        SheetButton(stringResource(if (reset.sure) R.string.lock_wipe_again else R.string.lock_wipe), danger = true, card = true, enabled = !reset.busy, modifier = gap.testTag("lock_wipe"), onClick = reset::wipe)
        SheetButton(stringResource(R.string.lock_back), card = true, modifier = gap.testTag("lock_back"), onClick = reset::close)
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
 * „Securitate” din Mai mult (`lockRows`, q5c, cu amprenta din q7y). [onNote]: ce s-a schimbat sau de ce nu.
 * shortcut: `pin_lock` e deschis tuturor de lansarea gratuită; `can()` vine la etapa 6.
 */
@Composable
internal fun SecurityBlock(lock: Lock, onOpen: (LockMode) -> Unit, onNote: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme; val on by lock.on.collectAsState()
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var sensor by remember { mutableStateOf(bioAvailable(ctx)) }
    LifecycleResumeEffect(Unit) { sensor = bioAvailable(ctx); onPauseOrDispose { } } // la întoarcerea din setările telefonului
    fun bio(v: Boolean) = onNote(if (runCatching { lock.bio = v }.isFailure) R.string.lock_not_saved else if (v) R.string.lock_bio_on else R.string.lock_bio_off)
    Group(R.string.lock_group)
    MaterialTheme(cs.copy(primary = cs.onSurface, onPrimary = cs.surface), typography = MaterialTheme.typography) {
        Rows {
            SwitchRow("lock_on", R.string.lock_pin, if (on) R.string.lock_sub_on else R.string.lock_sub_off, on, true) { onOpen(if (on) LockMode.OFF else LockMode.SET) }
            if (on) {
                Line()
                // fără senzor se poate doar opri
                SwitchRow("lock_bio", R.string.lock_bio, if (sensor) R.string.lock_bio_sub else R.string.lock_bio_none, lock.bio, sensor || lock.bio) {
                    if (lock.bio) bio(false) else scope.launch { if (bioCheck(ctx)) bio(true) else onNote(R.string.lock_bio_not_on) }
                }
                Line()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Texts(stringResource(R.string.lock_after), stringResource(R.string.lock_after_sub))
                    Row(Modifier.padding(top = 8.dp).height(48.dp).clip(CircleShape).background(cs.background).selectableGroup()) {
                        for ((m, label) in listOf(0 to R.string.lock_now, 1 to R.string.lock_1min, 5 to R.string.lock_5min))
                            Seg("lock_after_$m", label, lock.after == m) { if (runCatching { lock.after = m }.isFailure) onNote(R.string.lock_not_saved) }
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
