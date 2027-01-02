package ro.latimp.app.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.agenda.doneButton
import ro.latimp.app.agenda.itemTitle
import ro.latimp.app.agenda.truthy
import ro.latimp.app.agenda.units
import ro.latimp.core.Agenda

/** Cât stă la vedere un mesaj obișnuit și unul de eroare (`ltiMsg`, q9i). */
private const val MSG_MS = 3200L
private const val ERR_MS = 5200L
private const val DONE_MS = 2200L // `ltiDone`

/** Cât de sus începe conținutul: pastila (`body{padding-top: 46px + bara de stare}`, q9i). */
internal val ISLAND_RESERVE = 46.dp

/** Felul unui mesaj: culoarea semnului și expresia feței (`kind`, q9i). */
internal enum class Kind { OK, ER, INF, BUSY, WAIT }

// `kind` din q9i, pe textul românesc: roșu pentru erori, verde pentru ce a reușit, teracotă pentru restul. Prima alternativă e ancorată la început, ca în JS.
private val ER_RE = Regex("^(Nu am putut|Nu s-a putut|Nu pot|Nu se poate|Eroare|A apărut)|eșuat|nu a mers|n-a mers|nu (mai )?(este|e) disponibil|blocat|invalid|greșit|nu există|refuzat|lipsește", RegexOption.IGNORE_CASE)
private val OK_RE = Regex("(salvat|șters|adăugat|activat|copiat|trimis|gata|actualizat|restaurat|schimbat|reînnoit|plătit|mutat|exportat|importat|la zi|pornit|oprit|adusă|marcat|anulat)", RegexOption.IGNORE_CASE)

internal fun kind(m: String): Kind = if (ER_RE.containsMatchIn(m)) Kind.ER else if (OK_RE.containsMatchIn(m)) Kind.OK else Kind.INF

/** Textul resursei în română: `kind` cunoaște doar formulările site-ului, deci și aplicația în engleză clasifică după textul românesc. */
internal fun roText(ctx: Context, @StringRes id: Int, vararg args: Any): String = roContext(ctx).getString(id, *args)

/** Resursele în română, oricare ar fi limba telefonului. */
internal fun roContext(ctx: Context): Context = ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply { setLocale(Locale("ro")) })

internal data class IslandMsg(val kind: Kind, val text: String)

/**
 * Mesajele aplicației în pastilă (`msg`/`next`, q9i): unul odată, cu rând de așteptare.
 * O eroare nu e acoperită de un mesaj obișnuit (acela așteaptă la rând); același text reînnoiește doar timpul.
 * Atingerea fixează mesajul (rămâne până la a doua atingere), glisarea în sus îl închide.
 * shortcut: „Sunt multe cereri acum…” e un mesaj obișnuit, fără numărătoarea inversă din `ltiWait`; se adaugă dacă utilizatorii întreabă cât mai durează.
 */
internal class IslandMessages(private val scope: CoroutineScope, private val haptic: (String) -> Unit = {}) {
    var cur by mutableStateOf<IslandMsg?>(null); private set
    var pinned by mutableStateOf(false); private set
    var pulse by mutableIntStateOf(0); private set
    private val queue = ArrayDeque<Triple<Kind, String, Long>>()
    private var timer: Job? = null
    /** Cu aplicația blocată mesajele așteaptă la rând: sub ecranul blocat ar trece nevăzute. */
    var held = false
        set(v) { field = v; if (!v && cur == null) next() }

    fun show(text: String, k: Kind = kind(text), ms: Long = if (k == Kind.ER) ERR_MS else MSG_MS) {
        if (cur?.text == text) { arm(ms); pulse++; return }
        if (held || cur?.kind == Kind.ER && k != Kind.ER) { if (queue.none { it.second == text }) queue.addLast(Triple(k, text, ms)); return }
        cur = IslandMsg(k, text)
        pinned = false // pe site un mesaj nou rămâne „fixat” fără semn, deci nu mai dispare niciodată; aici fixarea ține doar de mesajul pe care s-a atins
        if (k == Kind.OK) haptic("ok") else if (k == Kind.ER) haptic("er") // `hap` doar la reușită și la eroare
        arm(ms)
    }

    /** `ltiDone`: încheie „Se salvează…” (arătat cu `ms` 0, deci fără sfârșit propriu), cu [text] sau fără mesaj. */
    fun done(text: String?) {
        queue.removeAll { it.first == Kind.BUSY }
        if (cur?.kind == Kind.BUSY && (held || text == null)) dismiss()
        if (text != null) show(text, Kind.OK, DONE_MS)
    }

    private fun arm(ms: Long) { timer?.cancel(); timer = if (ms > 0) scope.launch { delay(ms); next() } else null }

    private fun next() {
        if (pinned) return
        val q = if (held) null else queue.removeFirstOrNull()
        cur = null
        if (q != null) show(q.second, q.first, q.third)
    }

    /** Glisarea în sus (`idle(true)`): mesajul se închide; rândul rămâne, ca pe site, și iese la următorul mesaj. */
    fun dismiss() { timer?.cancel(); pinned = false; cur = null }

    fun tap() {
        if (cur == null) return
        if (pinned) { pinned = false; next() } else { pinned = true; timer?.cancel() }
    }
}

internal val IslandShape = SemanticsPropertyKey<String>("IslandShape")
internal val IslandMood = SemanticsPropertyKey<String>("IslandMood")
internal val IslandBlink = SemanticsPropertyKey<Boolean>("IslandBlink")
internal val IslandAnimated = SemanticsPropertyKey<Boolean>("IslandAnimated")
private var SemanticsPropertyReceiver.islandShape by IslandShape
private var SemanticsPropertyReceiver.islandMood by IslandMood
private var SemanticsPropertyReceiver.islandBlink by IslandBlink
private var SemanticsPropertyReceiver.islandAnimated by IslandAnimated
/** Cârligul de test `IslandBlink` se pune doar cât e cerut: pe nodul cu `liveRegion` o schimbare la fiecare 3,6 s ar trimite evenimente la TalkBack. */
internal val LocalIslandBlinkHook = androidx.compose.runtime.staticCompositionLocalOf { false }

private enum class Form(val key: String) { IDLE("idle"), ALERT("alert"), CMP("cmp"), NOTE("note"), BIG("big") }
private enum class Mood { IDLE, OK, ER, INF, BUSY, WAIT, RED, YEL, JOY, SLEEP }

private val CREAM = Color(0xFFF4F2EA)
private val MUTED = Color(0xFFB9BDB0)
private val CORAL = Color(0xFFFF8F86)
private val AMBER = Color(0xFFF2A950)
private val TERRA = Color(0xFFF29A6E)
private val GREEN = Color(0xFF1C7752)
private val PILL = Brush.verticalGradient(0f to Color(0xFF232A1F), 0.45f to Color(0xFF11160F), 1f to Color(0xFF090C07))
private const val POP_DAMPING = 0.5f // `POP` din q9i (rigiditate 260); arcul scalat al site-ului, aici arcul layoutului

private fun path(d: String): Path = PathParser().parsePathString(d).toPath()
private val EYES_HAPPY = path("M10 11.5q3-4.5 6 0M24 11.5q3-4.5 6 0")
private val EYES_SHUT = path("M10 10.5h6M24 10.5h6")
private val BROWS_WORRIED = path("M9.5 4.5l6 2.2M30.5 4.5l-6 2.2")
private val BROWS_UP = path("M9.5 3.6q3.5-2 7 0M23.5 3.6q3.5-2 7 0")
private val BROW_CURIOUS = path("M23.5 4q3.5-2.4 7 .2")
private val MOUTH_SMILE = path("M15 18.5q5 4 10 0")
private val MOUTH_BIG = path("M13.5 17.5q6.5 6.5 13 0z")
private val MOUTH_FROWN = path("M15 21.5q5-4 10 0")
private val MOUTH_LINE = path("M16 20h8")
private val ICON_OK = path("M6 12.5l4 4 8-9")
private val ICON_ER = path("M12 6.5v7M12 17.5v.01")
private val ICON_INF = path("M12 11v6M12 7.5v.01")

/** Fața din SVG-ul `FACE` (40 x 26): aceeași mereu, doar expresia se schimbă. [look]: unde privesc ochii; [busyX] și [zz] sunt fazele animațiilor `llook` și `lzz`. */
private fun DrawScope.drawFace(mood: Mood, blink: Boolean, look: Offset, busyX: Float, zz: Float, animated: Boolean) {
    val k = size.width / 40f
    val st = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val thin = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    scale(k, k, Offset.Zero) {
        translate(look.x + busyX, look.y) {
            when (mood) {
                Mood.OK, Mood.JOY -> drawPath(EYES_HAPPY, CREAM, style = st)
                Mood.WAIT, Mood.SLEEP -> drawPath(EYES_SHUT, CREAM, style = st)
                else -> scale(1f, if (blink) 0.12f else 1f, Offset(20f, 10f)) {
                    if (mood == Mood.RED) { drawCircle(CREAM, 4.2f, Offset(13f, 10f)); drawCircle(CREAM, 4.2f, Offset(27f, 10f)) }
                    else { drawOval(CREAM, Offset(10.2f, 6.2f), Size(5.6f, 7.6f)); drawOval(CREAM, Offset(24.2f, 6.2f), Size(5.6f, 7.6f)) }
                }
            }
            when (mood) {
                Mood.ER -> drawPath(BROWS_WORRIED, CREAM, style = thin)
                Mood.RED -> drawPath(BROWS_UP, CREAM, style = thin)
                Mood.INF, Mood.YEL -> drawPath(BROW_CURIOUS, CREAM, style = thin)
                else -> {}
            }
        }
        when (mood) {
            Mood.IDLE, Mood.INF, Mood.SLEEP -> drawPath(MOUTH_SMILE, CREAM, style = st)
            Mood.OK, Mood.JOY -> { drawPath(MOUTH_BIG, CREAM, style = Fill); drawPath(MOUTH_BIG, CREAM, style = st) }
            Mood.ER -> drawPath(MOUTH_FROWN, CREAM, style = st)
            Mood.BUSY, Mood.WAIT, Mood.YEL -> drawPath(MOUTH_LINE, CREAM, style = st)
            Mood.RED -> drawOval(CREAM, Offset(17.4f, 17f), Size(5.2f, 6f), style = st)
        }
        if (mood == Mood.SLEEP) {
            val a = if (animated) (if (zz < 0.3f) zz / 0.3f else (1f - zz) / 0.7f) else 1f // `lzz`: 0 → 1 la 30% → 0
            val dx = if (animated) 3f * zz else 0f; val dy = if (animated) 2f - 6f * zz else 0f
            translate(dx, dy) {
                val z = Path().apply { moveTo(33f, 1.4f); lineTo(37f, 1.4f); lineTo(33f, 6f); lineTo(37f, 6f) }
                drawPath(z, TERRA.copy(alpha = a), style = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
private fun Face(mood: Mood, blink: Boolean, animated: Boolean, pointer: () -> Offset?, modifier: Modifier = Modifier) {
    val busy = animated && mood == Mood.BUSY
    val sleeping = mood == Mood.SLEEP
    var busyX = 0f; var zz = 0f
    if (busy || (animated && sleeping)) {
        val tr = rememberInfiniteTransition(label = "face")
        val bx by tr.animateFloat(-2.5f, 2.5f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "look")
        val z by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "zz")
        if (busy) busyX = bx
        zz = z
    }
    val center = remember { floatArrayOf(0f, 0f) }
    val density = LocalDensity.current.density
    Canvas(modifier.size(40.dp, 26.dp).onGloballyPositioned { val p = it.positionInRoot(); center[0] = p.x + it.size.width / 2f; center[1] = p.y + it.size.height / 2f }) {
        // `pointermove`: ochii se uită spre deget, cel mult 2,6 x 1,8 unități; citit aici, în desen, ca mișcarea să nu recompună nimic
        val p = if (animated && !busy && !sleeping) pointer() else null
        val look = if (p == null) Offset.Zero else {
            val dx = (p.x - center[0]) / density; val dy = (p.y - center[1]) / density; val d = hypot(dx, dy).coerceAtLeast(1f)
            Offset(dx / d * min(1f, d / 160f) * 2.6f, dy / d * min(1f, d / 160f) * 1.8f)
        }
        drawFace(mood, blink, look, busyX, zz, animated)
    }
}

/** Semnul rotund al unui mesaj: bifă, „!”, „i” sau cercul care se învârte. */
@Composable
private fun KindIcon(kind: Kind, still: Boolean) {
    val spin = kind == Kind.BUSY || kind == Kind.WAIT
    val rot = if (spin) rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(if (still) 2400 else 800, easing = LinearEasing)), label = "rot").value else 0f
    val bg = when (kind) { Kind.OK -> GREEN; Kind.ER -> Color(0xFFC8261F); Kind.INF -> Color(0xFFB03D0B); else -> Color.Transparent }
    Canvas(Modifier.size(24.dp)) {
        drawCircle(bg)
        if (spin) {
            val w = 2.5.dp.toPx(); val r = (20.dp.toPx() - w) / 2
            drawCircle(CREAM.copy(alpha = .25f), r, style = Stroke(w))
            drawArc(CREAM, rot - 90f, 90f, false, Offset(size.width / 2 - r, size.height / 2 - r), Size(2 * r, 2 * r), style = Stroke(w))
        } else { // glifa din viewBox-ul de 24 de unități, la 14 dp, în mijlocul cercului
            val g = 14.dp.toPx(); val o = (size.width - g) / 2
            translate(o, o) { scale(g / 24f, g / 24f, Offset.Zero) { drawPath(when (kind) { Kind.OK -> ICON_OK; Kind.ER -> ICON_ER; else -> ICON_INF }, Color.White, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
        }
    }
}

/** „!” roșu (ceva a expirat) sau galben (curând). */
@Composable
private fun Bang(red: Boolean) {
    val bg = if (red) Color(0xFFD7332B) else Color(0xFFE0A21C)
    Box(Modifier.size(24.dp).shadow(5.dp, CircleShape, ambientColor = bg, spotColor = bg).background(bg, CircleShape), Alignment.Center) {
        Text("!", color = if (red) Color.White else Color(0xFF2A1D00), fontSize = 16.sp, fontWeight = FontWeight.W800)
    }
}

private fun night(ms: Long): Boolean = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).hour.let { it >= 23 || it < 7 }

/**
 * Insula vie de sus (q9i): pastila neagră, mereu deasupra, cu fața, alertele și mesajele aplicației.
 * Liniștită: doar fața (clipește, privește spre deget, doarme între 23 și 7 după [clock]). Cu termene urgente: „!” roșu sau galben; atingerea desface panoul cu lista lor.
 * [compact]: o foaie e deschisă sau tastatura e sus (pastila rămâne un punct). [simple]: modul simplu ascunde fața și pastila liniștită. [still]: `reduceMotion`.
 * [reminder]: `remSum`, în rândul „Memento: … Schimbă” al panoului (`alerts`, q3a); [onReminder] duce la Notificări.
 * [breakNote]: `brLine`, ce ai de rezolvat în minivacanța care se apropie.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Island(
    msgs: IslandMessages, urgent: List<JsonObject>, today: LocalDate, top: Dp, simple: Boolean, still: Boolean, large: Boolean, compact: Boolean, canWrite: Boolean,
    clock: () -> Long, pointer: () -> Offset?, haptic: (String) -> Unit, onDone: (JsonObject) -> Unit, onOpen: (String) -> Unit, reminder: String, onReminder: () -> Unit, breakNote: String? = null,
) {
    val scope = rememberCoroutineScope()
    var bigOpen by remember { mutableStateOf(false) }
    val msg = msgs.cur
    val big = bigOpen && msg == null && urgent.isNotEmpty()
    LaunchedEffect(msg != null) { if (msg != null) bigOpen = false } // un mesaj înlocuiește panoul
    LaunchedEffect(urgent.isEmpty()) { if (urgent.isEmpty()) bigOpen = false } // `ltiSync`: panoul se strânge singur și nu revine când apare iar ceva urgent
    BackHandler(enabled = big) { bigOpen = false }

    // fața: ora se citește din 20 în 20 de secunde (`setInterval`), iar „treaz” ține 20 s după o atingere
    var nowMs by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); nowMs = clock() } }
    var awake by remember { mutableLongStateOf(0L) }
    var joy by remember { mutableStateOf(false) }
    var joyTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(joyTick) { if (joyTick > 0) { delay(1200); joy = false } }
    val red = urgent.any { x -> (x["d"] as? JsonPrimitive)?.content?.let { Agenda.left(it, today) < 0 } == true }

    val shape = when { msg != null -> Form.NOTE; big -> Form.BIG; urgent.isNotEmpty() -> if (compact) Form.CMP else Form.ALERT; else -> Form.IDLE }
    val mood = when {
        msg != null -> when (msg.kind) { Kind.OK -> Mood.OK; Kind.ER -> Mood.ER; Kind.INF -> Mood.INF; Kind.BUSY -> Mood.BUSY; Kind.WAIT -> Mood.WAIT }
        shape != Form.IDLE -> if (red) Mood.RED else Mood.YEL
        joy -> Mood.JOY
        night(nowMs) && nowMs > awake -> Mood.SLEEP
        else -> Mood.IDLE
    }
    val animated = !still
    val faceOn = !simple
    val moodNow by rememberUpdatedState(mood)
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(animated) {
        if (!animated) return@LaunchedEffect
        delay(3600)
        while (true) { // `setInterval(…, 3600)`: clipește 130 ms, dar nu cât doarme sau așteaptă
            if (moodNow != Mood.SLEEP && moodNow != Mood.WAIT) { blink = true; delay(130); blink = false; delay(3470) } else delay(3600)
        }
    }

    val ctxLabel = stringResource(R.string.isl_idle)
    val blinkHook = LocalIslandBlinkHook.current
    val labelRed = stringResource(R.string.isl_expired_tap); val labelYel = stringResource(R.string.isl_soon_tap)
    val bigRed = stringResource(R.string.expired_something); val bigYel = stringResource(R.string.isl_soon_h)
    val label = when { msg != null -> msg.text; big -> if (red) bigRed else bigYel; shape == Form.IDLE -> ctxLabel; red -> labelRed; else -> labelYel }

    if (simple && shape == Form.IDLE) return // `html[data-simple]`: pastila liniștită n-are ce arăta fără față

    val pulse = remember { Animatable(1f) }
    fun tap() {
        when {
            msg != null -> msgs.tap()
            big -> bigOpen = false
            urgent.isNotEmpty() -> { bigOpen = true; haptic("tap") }
            else -> { // fața doarme: o atingere o trezește pentru 20 s
                nowMs = clock(); if (mood == Mood.SLEEP) awake = nowMs + 20_000
                joy = true; joyTick++; haptic("tap")
                if (animated) scope.launch { pulse.animateTo(1.08f, tween(210)); pulse.animateTo(1f, tween(210)) }
            }
        }
    }
    fun close() { bigOpen = false }

    LaunchedEffect(msgs.pulse) { if (msgs.pulse > 0 && animated) { pulse.animateTo(1.05f, tween(150)); pulse.animateTo(1f, tween(230)) } }
    val enter = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (enter.value < 1f) enter.animateTo(1f, spring(POP_DAMPING, 260f)) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val dragState = rememberDraggableState { dy -> if (dragY + dy < -6f * density.density || dragY < 0f) dragY = (dragY + dy).coerceIn(-40f * density.density, 0f) }

    Box(Modifier.fillMaxSize()) {
        if (big) Box(Modifier.fillMaxSize().background(Color(0x40000000)).testTag("island_scrim").pointerInput(Unit) { detectTapGestures { close() } })
        val radius by animateDpAsState(when (shape) { Form.BIG -> 30.dp; Form.NOTE -> 22.dp; else -> 19.dp }, if (still) snap() else spring(POP_DAMPING, 260f), label = "radius")
        val form = RoundedCornerShape(radius)
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = top).heightIn(min = 48.dp).widthIn(min = 48.dp).testTag("island")
                .onPreviewKeyEvent { if (big && it.type == KeyEventType.KeyDown && it.key == Key.Escape) { close(); true } else false }
                .semantics {
                    contentDescription = label; role = Role.Button; liveRegion = LiveRegionMode.Polite
                    islandShape = shape.key; islandMood = if (faceOn) mood.name.lowercase() else "none"; islandAnimated = animated
                    if (blinkHook) islandBlink = blink
                }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = ::tap) // fără val de atingere/focus: pe site `.lti` n-are, iar sub voal dreptunghiul se vedea
                .draggable(dragState, Orientation.Vertical, onDragStopped = {
                    val dy = dragY; dragY = 0f
                    if (dy < -24f * density.density && shape != Form.IDLE && shape != Form.ALERT && shape != Form.CMP) { msgs.dismiss(); bigOpen = false }
                }),
            Alignment.TopCenter,
        ) {
            val key = shape.key + (msg?.text ?: "") + mood.name
            val show = remember(key) { Animatable(if (still) 1f else 0f) }
            LaunchedEffect(key) { if (show.value < 1f) { delay(60); show.animateTo(1f, tween(280)) } } // `inn`: 6 px mai jos, apare în 280 ms
            Box(
                Modifier.graphicsLayer {
                    translationY = dragY - (1f - enter.value) * 70.dp.toPx(); val s = (0.5f + 0.5f * enter.value) * pulse.value; scaleX = s; scaleY = s
                    alpha = enter.value.coerceIn(0f, 1f); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                }
                    .shadow(if (shape == Form.CMP) 0.dp else 14.dp, form, ambientColor = Color.Black, spotColor = Color.Black) // fără umbră în forma compactă: sub voalul foii (fereastră separată) umbra se taie în dreptunghi; pe site insula e deasupra voalului (z 35 > 30)
                    .clip(form).background(PILL).border(1.dp, Color(0x0FFFFFFF), form)
                    .animateContentSize(if (still) snap() else spring(POP_DAMPING, 260f)),
            ) {
                Box(Modifier.graphicsLayer { alpha = show.value; translationY = (1f - show.value) * 6.dp.toPx() }) {
                    when (shape) {
                        Form.BIG -> BigPanel(urgent, today, red, large, canWrite, faceOn, mood, blink, animated, pointer, onDone = { close(); onDone(it) }, onOpen = { close(); onOpen(it) }, reminder, onReminder = { close(); onReminder() }, breakNote)
                        else -> Pill(shape, msg, red, large, faceOn, mood, blink, animated, still, pointer)
                    }
                }
                if (shape == Form.CMP) Box(Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 10.dp).size(8.dp).background(if (red) Color(0xFFD7332B) else Color(0xFFE0A21C), CircleShape))
                if (shape == Form.NOTE && msgs.pinned) Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 9.dp).size(6.dp).background(TERRA, CircleShape))
            }
        }
    }
}

@Composable
private fun Pill(shape: Form, msg: IslandMsg?, red: Boolean, large: Boolean, faceOn: Boolean, mood: Mood, blink: Boolean, animated: Boolean, still: Boolean, pointer: () -> Offset?) {
    val maxW = (LocalConfiguration.current.screenWidthDp - 128).coerceAtMost(262).dp
    val roomy = shape == Form.IDLE || shape == Form.CMP
    Row(
        Modifier.heightIn(min = 38.dp).padding(start = if (roomy) 18.dp else 10.dp, end = if (roomy) 18.dp else 12.dp, top = 6.dp, bottom = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        when {
            msg != null -> {
                KindIcon(msg.kind, still)
                Text(msg.text, Modifier.widthIn(max = maxW), color = CREAM, fontSize = if (large) 16.5.sp else 14.sp, lineHeight = if (large) 22.sp else 19.sp, fontWeight = FontWeight.W700)
            }
            shape == Form.ALERT -> Bang(red)
        }
        if (faceOn) Face(mood, blink, animated, pointer)
    }
}

@Composable
private fun BigPanel(
    urgent: List<JsonObject>, today: LocalDate, red: Boolean, large: Boolean, canWrite: Boolean, faceOn: Boolean, mood: Mood, blink: Boolean, animated: Boolean, pointer: () -> Offset?,
    onDone: (JsonObject) -> Unit, onOpen: (String) -> Unit, reminder: String, onReminder: () -> Unit, breakNote: String?,
) {
    val w = min(278, LocalConfiguration.current.screenWidthDp - 118).dp
    val first = urgent.first()
    val id = (first["id"] as? JsonPrimitive)?.content.orEmpty()
    val g = (first["g"] as? JsonPrimitive)?.content
    val fs = if (large) 16.5.sp else 14.sp
    // „Gata” doar pentru primul termen expirat care nu e automat și nu e abonament; eticheta e cea a cardului grupului
    val canDone = Agenda.left((first["d"] as? JsonPrimitive)?.content ?: "9999-01-01", today) < 0 && !truthy(first["auto"]) && g != "sub"
    Row(Modifier.padding(start = 18.dp, top = 14.dp, end = 14.dp, bottom = 14.dp), Arrangement.spacedBy(8.dp), Alignment.Top) {
        Column(Modifier.width(w).testTag("island_big")) {
            Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Bang(red)
                Column {
                    Text(stringResource(if (red) R.string.attention else R.string.isl_soon), color = if (red) CORAL else AMBER, fontSize = 13.sp, fontWeight = FontWeight.W700)
                    Text(stringResource(if (red) R.string.expired_something else R.string.isl_soon_h), color = Color.White, fontSize = 20.sp, lineHeight = 23.sp, letterSpacing = (-.4).sp, fontWeight = FontWeight.W800)
                }
            }
            urgent.take(4).forEach { x ->
                val n = Agenda.left((x["d"] as? JsonPrimitive)?.content.orEmpty(), today)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("island_row_" + (x["id"] as? JsonPrimitive)?.content).semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween) {
                    Text(itemTitle(x), Modifier.weight(1f), color = CREAM, fontSize = fs, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(10.dp))
                    Text(alertStatus(n), color = if (n <= 1) CORAL else AMBER, fontSize = fs, fontWeight = FontWeight.W700)
                }
            }
            if (urgent.size > 4) Text(stringResource(R.string.isl_more, urgent.size - 4), Modifier.padding(top = 8.dp), color = MUTED, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(stringResource(R.string.rem_line) + " " + reminder.removeSuffix(".") + ".", Modifier.weight(1f), color = MUTED, fontSize = 13.sp, lineHeight = 18.sp)
                Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(role = Role.Button, onClick = onReminder).testTag("island_reminder"), Alignment.Center) {
                    Text(stringResource(R.string.rem_change), color = CREAM, fontSize = 13.sp, fontWeight = FontWeight.W700, textDecoration = TextDecoration.Underline)
                }
            }
            if (breakNote != null) Text(breakNote, Modifier.padding(vertical = 4.dp), color = CREAM, fontSize = 13.sp, lineHeight = 18.sp)
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                if (canDone) IslandButton("island_done", stringResource(doneButton(g).label), true, canWrite, Modifier.weight(1f)) { onDone(first) }
                IslandButton("island_open", stringResource(R.string.isl_open), false, true, Modifier.weight(1f)) { onOpen(id) }
            }
        }
        if (faceOn) Face(mood, blink, animated, pointer, Modifier.padding(top = 2.dp))
    }
}

/** `.lacts button`: 48 dp (44 pe site; ținta minimă de atingere a aplicației). */
@Composable
private fun IslandButton(tag: String, label: String, primary: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 48.dp).testTag(tag).clip(RoundedCornerShape(14.dp)).background(if (primary) GREEN else CREAM.copy(alpha = .12f))
            .alpha(if (enabled) 1f else .5f).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) { Text(label, color = if (primary) Color.White else CREAM, fontSize = 15.sp, fontWeight = FontWeight.W700) }
}

/** Rândul de status din `alerts()` (q3a): „expirat de N zile”, azi, mâine, în N zile. */
@Composable
private fun alertStatus(n: Int): String = when {
    n < 0 -> stringResource(R.string.status_expired, -n, units(-n))
    n == 0 -> stringResource(R.string.when_today)
    n == 1 -> stringResource(R.string.when_tomorrow)
    else -> pluralStringResource(R.plurals.when_days, n, n)
}

/** Semnalul „o foaie e deschisă sau o tastatură e sus” (`compact()`, q9i): foile se anunță la [Backdrop], tastatura se vede din inserții. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun islandCompact(backdrop: Backdrop): Boolean = backdrop.sheets > 0 || WindowInsets.isImeVisible

/** Vibrația scurtă a site-ului (`hap`): atingere ușoară, confirmare, respingere; sistemul o oprește dacă utilizatorul a dezactivat-o. */
internal fun hapticFor(view: View, k: String) {
    val c = when (k) {
        "ok" -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        "er" -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        else -> HapticFeedbackConstants.VIRTUAL_KEY
    }
    view.performHapticFeedback(c)
}
