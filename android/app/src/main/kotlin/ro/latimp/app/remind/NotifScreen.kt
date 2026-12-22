package ro.latimp.app.remind

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.account.Texts
import ro.latimp.app.agenda.LocalRl
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.itemTitle
import ro.latimp.app.agenda.moreBtn
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.truthy
import ro.latimp.app.agenda.typeNames
import ro.latimp.app.agenda.weekDate
import ro.latimp.app.agenda.with
import ro.latimp.app.edit.DateBox
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.Select
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.TextBox
import ro.latimp.app.edit.siteIcon
import ro.latimp.app.ui.roContext
import ro.latimp.core.Agenda
import ro.latimp.core.Reminders

private val EMPTY = JsonObject(emptyMap())
private val IC_BELL = siteIcon("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0")
private val CARD = RoundedCornerShape(24.dp)

internal val JsonObject.nt: JsonObject get() = this["nt"] as? JsonObject ?: EMPTY
/** `x!==false` din JS: pornit și când lipsește. */
private fun JsonObject.notOff(k: String) = this[k] != JsonPrimitive(false)

// ---------------------------------------------------------------- textele

/** `dayW`. */
@Composable
private fun dayWords(k: Int): String = when (k) {
    0 -> stringResource(R.string.rem_on_day); 1 -> stringResource(R.string.rem_day_before); 7 -> stringResource(R.string.rem_week_before); else -> stringResource(R.string.rem_days_before, k)
}

/** `remSum`: rândul din Mai mult și din insulă. */
@Composable
internal fun reminderSummary(state: JsonObject, today: LocalDate): String {
    if (Reminders.paused(state, today)) return stringResource(R.string.rem_sum_pause, shortDate(LocalDate.parse(state.str("np")!!), appLocale()))
    val days = Reminders.days(state, null, LocalRl.current).first; val h = Reminders.hour(state).toString()
    return if (days.size > 1) stringResource(R.string.rem_sum_many, days.size, dayWords(days[0]), h) else stringResource(R.string.rem_sum_one, dayWords(days[0]), h)
}

private val DUE = Regex("""^(A expirat|Termenul e azi|Termenul e mâine|Termenul e în (\d+) zile)(?:,? pe (\d{1,2}) (\p{L}{3})\p{L}*)?\.(?: Și încă (\d+) termene?\.)?$""")
private val MONTHS = listOf("ian jan", "feb", "mar", "apr", "mai may", "iun jun", "iul jul", "aug", "sep", "oct", "noi nov", "dec")

/** Istoricul se păstrează în română (ajunge și pe site): aici textul trece în limba ecranului. Ce nu e scris de `remCheck` rămâne cum e. */
internal fun historyBody(ctx: Context, s: String, en: Boolean): String {
    if (s == roContext(ctx).getString(R.string.ntf_test_body)) return ctx.getString(R.string.ntf_test_body)
    val (what, n, day, month, more) = DUE.find(s)?.destructured ?: return s
    val m = MONTHS.indexOfFirst { month.isNotEmpty() && month.lowercase() in it.split(' ') } + 1
    val date = if (day.isEmpty()) LocalDate.of(2000, 1, 1) else runCatching { LocalDate.of(2000, m, day.toInt()) }.getOrNull() ?: return s // an bisect: 29 februarie există; anul nu apare în text
    return Reminders.dueText(if (what == "A expirat") -1 else if (what.endsWith("azi")) 0 else if (what.endsWith("mâine")) 1 else n.toInt(), date, more.toIntOrNull() ?: 0, en)
}

/** Titlul din istoric: numele tipului trece și el în limba ecranului. */
internal fun historyTitle(ctx: Context, s: String): String {
    val (k, ro) = typeNames(roContext(ctx)).entries.firstOrNull { s == it.value || s.startsWith(it.value + " · ") } ?: return s
    return typeNames(ctx).getValue(k) + s.removePrefix(ro)
}

/** `nhAgo`. */
@Composable
private fun ago(ts: Long, now: Long): String {
    val m = ((now - ts) / 60_000.0).roundToLong()
    return if (m < 1) stringResource(R.string.ago_now) else if (m < 60) stringResource(R.string.ago_min, m) else if (m < 1440) stringResource(R.string.ago_h, (m / 60.0).roundToLong())
        else shortDate(Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate(), appLocale())
}

private fun clockTime(t: Instant): String = t.atZone(ZoneId.systemDefault()).toLocalTime().truncatedTo(ChronoUnit.MINUTES).toString()

// ---------------------------------------------------------------- comutatorul telefonului

/** `pushState`, `pushOn`, `pushOff` și `pushTest` din aplicația de acum (q9n), pentru rândul „Pe telefon”, prima întrebare și linia din formular. */
internal class PhoneSwitch(val push: PushState, val turnOn: () -> Unit, val turnOff: () -> Unit, val openSettings: () -> Unit, val test: () -> Unit)

/**
 * Permisiunea se cere doar la [PhoneSwitch.turnOn]. Refuzată, rândul duce la setările telefonului; la revenire starea se citește din nou, iar dacă între timp e permisă, pornirea cerută se încheie singură.
 * O cerere închisă fără răspuns arată la fel ca una refuzată definitiv (Android nu le deosebește); setările merg în ambele cazuri.
 */
@Composable
internal fun rememberPhoneSwitch(notifier: Notifier?, state: JsonObject, enabled: Boolean, onNt: ((JsonObject) -> JsonObject) -> Unit, onPlan: () -> Unit, note: (Int) -> Unit): PhoneSwitch {
    if (notifier == null) return remember { PhoneSwitch(PushState.On, {}, {}, {}, {}) }
    val ctx = LocalContext.current; val activity = LocalActivity.current
    var refused by rememberSaveable { mutableStateOf(false) }
    var read by remember { mutableIntStateOf(0) } // preferința și setările telefonului nu se pot urmări: se citesc din nou după fiecare schimbare și revenire
    val push = remember(state, read, refused) { notifier.state().let { if (it == PushState.Off && refused) PushState.Denied else it } }
    val set: (Boolean) -> Unit = { on ->
        refused = false
        notifier.here = on
        onNt { it.with("push", JsonPrimitive(on)) }
        onPlan(); read++ // `nt.push` putea fi deja pornit din cont: atunci starea nu se schimbă și programul trebuie cerut
        note(if (on) R.string.ntf_on else R.string.ntf_off)
    }
    val setNow by rememberUpdatedState(set)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok && notifier.allowed) setNow(true)
        else {
            refused = ok || activity == null || !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            note(if (refused) R.string.ntf_blocked else R.string.ntf_not_on)
        }
    }
    LifecycleResumeEffect(notifier) {
        read++
        if (refused && notifier.granted && notifier.allowed) setNow(true)
        onPauseOrDispose { }
    }
    return PhoneSwitch(push,
        turnOn = {
            if (enabled) when {
                !notifier.granted -> ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                notifier.allowed -> set(true)
                else -> { refused = true; note(R.string.ntf_blocked) }
            }
        },
        turnOff = { if (enabled) set(false) },
        openSettings = {
            val i = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            runCatching { ctx.startActivity(i) }
        },
        test = { note(if (push != PushState.On) R.string.ntf_test_off else if (runCatching { notifier.test() }.isSuccess) R.string.ntf_test_sent else R.string.ntf_test_failed) },
    )
}

// ---------------------------------------------------------------- ecranul

/** Rândul „Notificări” din Mai mult (q5a). shortcut: pe site e în grupul „Setări”, cu temă, limbă și PIN; restul grupului vine la etapa 7. */
@Composable
fun NotifBlock(summary: String, onOpen: () -> Unit) {
    Group(R.string.ntf_group)
    Row(
        Modifier.fillMaxWidth().clip(CARD).background(MaterialTheme.colorScheme.surfaceVariant).border(1.dp, MaterialTheme.colorScheme.outline, CARD).clickable(role = Role.Button, onClick = onOpen).testTag("ntf_open").padding(horizontal = 16.dp, vertical = 14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Texts(stringResource(R.string.ntf_title), summary, Modifier.weight(1f))
        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * „Notificări” (`notifView` final: q5c, q5f, q7p, q7y, q8b, q8c, q9n). Setările se scriu în `nt`, prin [onUpdate]; telefonul se pornește prin [phone].
 * shortcut: `reminders_extra`, `weekly_summary` și `custom_reminder` sunt deschise tuturor de lansarea gratuită; `can()` și `fHid()` vin la etapa 6.
 */
@Composable
internal fun NotifScreen(
    state: JsonObject, today: LocalDate, phone: PhoneSwitch, mailRem: Boolean, enabled: Boolean, clock: () -> Long,
    onUpdate: ((JsonObject) -> JsonObject?) -> Unit, onMail: () -> Unit, note: (Int, String?) -> Unit, onClose: () -> Unit, top: Dp, bottom: Dp,
) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale(); val ctx = LocalContext.current; val focus = LocalFocusManager.current
    val ok = cs.primary // `--ok`; pe fila Mai mult accentul e culoarea textului, ca în foaia contului
    val nt = state.nt
    fun put(k: String, v: String) { onUpdate { cur -> Reminders.set(cur.nt, k, v)?.takeIf { it != cur.nt }?.let { cur.with("nt", it) } } }
    fun pick(k: String, v: String = "") { focus.clearFocus(); put(k, v) } // întâi câmpul în care se scria, apoi alegerea
    fun flip(k: String) { focus.clearFocus(); onUpdate { cur -> cur.with("nt", cur.nt.with(k, JsonPrimitive(!cur.nt.notOff(k)))) } }
    fun num(k: String) = (Reminders.set(EMPTY, k, nt.str(k).orEmpty())!!.getValue(k) as JsonPrimitive).content.toInt()

    MaterialTheme(cs.copy(primary = cs.onSurface, onPrimary = cs.surface), typography = MaterialTheme.typography) {
        Column(Modifier.testTag("ntf_screen").verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = top, bottom = bottom).fillMaxWidth()) {
            Text(
                "‹ " + stringResource(R.string.tab_more), Modifier.testTag("ntf_back").clickable(role = Role.Button, onClick = onClose).defaultMinSize(minHeight = 48.dp).wrapContentHeight(Alignment.CenterVertically),
                color = cs.onSurface, fontWeight = FontWeight.W700,
            )
            Text(stringResource(R.string.ntf_title), Modifier.testTag("ntf_title").semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.ntf_sub), color = cs.onSurfaceVariant)

            Group(R.string.ntf_first)
            Card {
                val first = num("d")
                Text(stringResource(R.string.ntf_days_label), Modifier.padding(bottom = 6.dp), color = cs.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700)
                DaysField("d", first, stringResource(R.string.ntf_days_label), enabled) { put("d", it) }
                Pills { for (v in listOf(1, 3, 7, 14, 30)) Pill(if (v == 1) stringResource(R.string.ntf_day_one) else stringResource(R.string.ntf_days, v), first == v, "nt_d_$v", 48.dp) { pick("d", "$v") } }
                FieldLabel(stringResource(R.string.ntf_time))
                TimePick(Reminders.hour(state).toString()) { pick("h", it) }
                NoteText(stringResource(R.string.ntf_first_note))
            }

            Group(R.string.ntf_repeat)
            val rep = truthy(nt["rep"])
            Rows {
                SwitchRow("nt_rep", R.string.ntf_rep, R.string.ntf_rep_sub, rep, enabled) { pick("rep") }
                if (rep) {
                    Line()
                    val n = num("n"); val i = num("i")
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Texts(stringResource(R.string.ntf_times), stringResource(R.string.ntf_times_sub), Modifier.weight(1f))
                        Row(Modifier.clip(RoundedCornerShape(50)).background(cs.background), verticalAlignment = Alignment.CenterVertically) {
                            Step("nt_n_less", "−", R.string.ntf_less, enabled && n > 2) { pick("n", "${n - 1}") }
                            Text("$n", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.W700)
                            Step("nt_n_more", "+", R.string.ntf_more, enabled && n < 10) { pick("n", "${n + 1}") }
                        }
                    }
                    Line()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(stringResource(R.string.ntf_every), Modifier.padding(bottom = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.W700)
                        DaysField("i", i, stringResource(R.string.ntf_interval), enabled) { put("i", it) }
                        Pills { for (v in listOf(1, 2, 3, 7)) Pill(when (v) { 1 -> stringResource(R.string.ntf_every_1); 7 -> stringResource(R.string.ntf_every_7); else -> stringResource(R.string.ntf_every_n, v) }, i == v, "nt_i_$v", 48.dp) { pick("i", "$v") } }
                    }
                }
                Line()
                SwitchRow("nt_day", R.string.ntf_day, R.string.ntf_day_sub, truthy(nt["day"]), enabled) { pick("day") }
            }

            Group(R.string.ntf_docs)
            Rows { SwitchRow("nt_smart", R.string.ntf_smart, R.string.ntf_smart_sub, nt.notOff("smart"), enabled) { flip("smart") } }

            Group(R.string.ntf_look)
            Card {
                val (days, cut) = Reminders.days(state, null, LocalRl.current)
                val due = today.plusDays(maxOf(num("d"), 1) + 10L)
                Text(stringResource(R.string.ntf_look_for, shortDate(due, loc)), color = cs.onSurfaceVariant)
                for (k in days) Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(vertical = 5.dp), Arrangement.spacedBy(12.dp)) {
                    Text(dayWords(k), Modifier.weight(1f))
                    Text(weekDate(due.minusDays(k.toLong()), loc) + ", " + Reminders.hour(state), color = cs.onSurfaceVariant)
                }
                if (cut) NoteText(stringResource(R.string.ntf_cut, days.count { it > 0 || !truthy(nt["day"]) }))
                SheetButton(stringResource(R.string.ntf_test_send), card = true, modifier = Modifier.padding(top = 10.dp).testTag("ntf_test"), onClick = phone.test)
            }

            Group(R.string.ntf_other)
            Rows {
                SwitchRow("nt_mr", R.string.ntf_month, R.string.ntf_month_sub, nt.notOff("mr"), enabled) { flip("mr") }
                Line()
                // shortcut: comutatorul scrie doar `nt.news`; cardul cu anunțuri din Agendă vine într-o etapă următoare
                SwitchRow("nt_news", R.string.ntf_news, R.string.ntf_news_sub, nt.notOff("news"), enabled) { flip("news") }
                Line()
                // shortcut: aici pornește doar notificarea de luni; cardul „Săptămâna ta” din Agendă și „Vezi cum arată”, care îl arată pe el, vin la etapa 4
                SwitchRow("nt_wk", R.string.ntf_week, R.string.ntf_week_sub, truthy(nt["wk"]), enabled) { pick("wk") }
            }

            Group(R.string.ntf_where)
            Rows {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Texts(stringResource(R.string.ntf_app), stringResource(R.string.ntf_app_sub), Modifier.weight(1f)); Active(ok)
                }
                Line()
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
                    // Aici intră la Task 5 textul „de la server”, motivul pentru care telefonul nu s-a legat și „Încearcă din nou” (q9n); acum memento-urile sunt doar cele de pe telefon.
                    Texts(stringResource(R.string.ntf_phone), stringResource(when (phone.push) { PushState.On -> R.string.ntf_phone_on; PushState.Off -> R.string.ntf_phone_off; PushState.Denied -> R.string.ntf_blocked }))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (phone.push) {
                            PushState.On -> { Active(ok, Modifier.testTag("ntf_phone_state")); Action("ntf_phone_off", R.string.ntf_turn_off, enabled, quiet = true, onClick = phone.turnOff) }
                            PushState.Off -> Action("ntf_phone_on", R.string.ntf_turn_on, enabled, onClick = phone.turnOn)
                            PushState.Denied -> Action("ntf_phone_settings", R.string.ntf_open_settings, onClick = phone.openSettings)
                        }
                    }
                }
                if (mailRem) {
                    Line()
                    val e = (state["acct"] as? JsonObject)?.str("e")
                    SwitchRow("nt_mail", stringResource(R.string.ntf_mail), if (state["acct"] is JsonObject) stringResource(R.string.ntf_mail_to, e.orEmpty()) else stringResource(R.string.ntf_mail_need), truthy(nt["mail"]), enabled, onMail)
                }
            }

            Group(R.string.ntf_pause)
            Card {
                fun pause(until: LocalDate?) {
                    var done = false
                    onUpdate { cur -> Reminders.pause(cur, until, today).also { done = it != null } }
                    if (!enabled) return
                    if (!done) note(R.string.ntf_bad_date, null) else if (until == null) note(R.string.ntf_resumed, null) else note(R.string.ntf_pause_set, shortDate(until, loc))
                }
                if (Reminders.paused(state, today)) {
                    Texts(stringResource(R.string.ntf_paused), stringResource(R.string.ntf_paused_until, shortDate(LocalDate.parse(state.str("np")!!), loc).removeSuffix(".")),
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.background).padding(12.dp))
                    SheetButton(stringResource(R.string.ntf_resume), card = true, enabled = enabled, modifier = Modifier.padding(top = 8.dp).testTag("ntf_resume")) { pause(null) }
                } else {
                    Text(stringResource(R.string.ntf_pause_ask), color = cs.onSurfaceVariant)
                    Pills { for ((n, l) in listOf(3 to stringResource(R.string.ntf_days, 3), 7 to stringResource(R.string.ntf_pause_week), 14 to stringResource(R.string.ntf_pause_2weeks))) Pill(l, false, "ntf_pause_$n", 48.dp) { pause(today.plusDays(n.toLong())) } }
                    FieldLabel(stringResource(R.string.ntf_until))
                    DateBox("ntf_until", "", stringResource(R.string.ntf_until)) { d -> pause(LocalDate.parse(d)) }
                }
            }

            Group(R.string.ntf_history)
            val past = (state["nh"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().take(15)
            if (past.isEmpty()) Card { Text(stringResource(R.string.ntf_history_none), color = cs.onSurfaceVariant) }
            else {
                Rows {
                    past.forEachIndexed { i, h ->
                        if (i > 0) Line()
                        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Texts(historyTitle(ctx, h.str("t").orEmpty()), historyBody(ctx, h.str("b").orEmpty(), loc.language != "ro"))
                            Text(ago(h.str("ts")?.toDoubleOrNull()?.toLong() ?: 0, clock()), color = cs.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
                Action("ntf_clear", R.string.ntf_history_clear, enabled) { onUpdate { it.with("nh", JsonArray(emptyList())) } }
            }

            Group(R.string.ntf_check)
            Rows {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
                    val at = nt.str("test")?.let { runCatching { Instant.parse(it) }.getOrNull() }?.takeIf { it.toEpochMilli() > clock() }
                    val reach = phone.push == PushState.On || truthy(nt["mail"]) // `chOn`
                    Texts(stringResource(R.string.ntf_hour_test), if (at != null) stringResource(R.string.ntf_hour_test_at, clockTime(at)) else stringResource(if (reach) R.string.ntf_hour_test_sub else R.string.ntf_hour_test_off))
                    if (at != null) Action("ntf_hour_cancel", R.string.ntf_cancel, enabled, quiet = true) { onUpdate { cur -> cur.with("nt", JsonObject(cur.nt - "test")) } }
                    else Action("ntf_hour_set", R.string.ntf_schedule, enabled && reach) {
                        val t = Instant.ofEpochMilli(clock()).plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES)
                        onUpdate { cur -> cur.with("nt", cur.nt.with("test", JsonPrimitive(t.toString()))) } // `nt.test` intră în programul adevărat: proba trece prin tot lanțul
                        note(R.string.ntf_hour_test_set, clockTime(t))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- piese

/** `.gt` */
@Composable
private fun Group(@StringRes title: Int) =
    Text(stringResource(title), Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp).semantics { heading() }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700)

/** `.grp` */
@Composable
private fun Rows(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(CARD).background(MaterialTheme.colorScheme.surfaceVariant).border(1.dp, MaterialTheme.colorScheme.outline, CARD), content = content)

/** `.card` */
@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = Rows { Column(Modifier.fillMaxWidth().padding(16.dp), content = content) }

@Composable
private fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outline)

@Composable
private fun SwitchRow(tag: String, @StringRes title: Int, @StringRes sub: Int, on: Boolean, enabled: Boolean, onChange: () -> Unit) = SwitchRow(tag, stringResource(title), stringResource(sub), on, enabled, onChange)

/** Rândul `.it` cu `.sw`: tot rândul comută. */
@Composable
private fun SwitchRow(tag: String, title: String, sub: String, on: Boolean, enabled: Boolean, onChange: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = { onChange() }).testTag(tag).padding(horizontal = 16.dp, vertical = 14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Texts(title, sub, Modifier.weight(1f))
        Switch(on, null, enabled = enabled, colors = SwitchDefaults.colors(uncheckedThumbColor = cs.onSurfaceVariant, uncheckedBorderColor = cs.onSurfaceVariant)) // cel oprit, implicit, abia se vede pe card
    }
}

/** `.acts button`; [quiet]: `.g`, acțiunea secundară. */
@Composable
private fun Action(tag: String, @StringRes label: Int, enabled: Boolean = true, quiet: Boolean = false, onClick: () -> Unit) =
    Box(Modifier.defaultMinSize(48.dp, 48.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled, role = Role.Button, onClick = onClick).testTag(tag).padding(horizontal = 4.dp), Alignment.CenterStart) {
        Text(stringResource(label), Modifier.alpha(if (enabled) 1f else .5f), color = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.W700)
    }

/** `.tag.ok` */
@Composable
private fun Active(color: Color, modifier: Modifier = Modifier) =
    Text(stringResource(R.string.ntf_active), modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.background).padding(horizontal = 7.dp, vertical = 1.dp), color = color, fontSize = 12.sp, fontWeight = FontWeight.W700)

/** Un buton din `.stp`. */
@Composable
private fun Step(tag: String, sign: String, @StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
    val desc = stringResource(label)
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(50)).clickable(enabled, role = Role.Button, onClick = onClick).testTag(tag).semantics { contentDescription = desc }, Alignment.Center) {
        Text(sign, Modifier.clearAndSetSemantics { }.alpha(if (enabled) 1f else .4f), fontSize = 20.sp, fontWeight = FontWeight.W700)
    }
}

/** Câmpul de zile (`onchange`): scrie la „Gata”, la pierderea focusului și la ieșirea din ecran, cu valoarea adusă în limite de `ntSet`. */
@Composable
private fun DaysField(key: String, value: Int, label: String, enabled: Boolean, onSet: (String) -> Unit) {
    var text by remember(value) { mutableStateOf("$value") }
    var had by remember { mutableStateOf(false) }
    val commit = {
        text = (Reminders.set(EMPTY, key, text)!!.getValue(key) as JsonPrimitive).content
        if (text != "$value") onSet(text)
    }
    val last by rememberUpdatedState(commit)
    DisposableEffect(Unit) { onDispose { last() } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextBox("nt_$key", text, { t -> text = t.filter { it in '0'..'9' }.take(3) }, enabled = enabled, keyboard = KeyboardType.Number, onDone = commit,
            modifier = Modifier.width(128.dp).semantics { contentDescription = label }.onFocusChanged { if (had && !it.isFocused) last(); had = it.isFocused })
        Text(stringResource(R.string.unit_days), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** `tSel` (q5c): ora din două liste, nu din ceasul telefonului; un minut din afara listei rămâne în ea. */
@Composable
private fun TimePick(value: String, onPick: (String) -> Unit) {
    val (h, m) = value.split(":")
    fun two(l: Iterable<Int>) = l.map { "%02d".format(Locale.ROOT, it) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(96.dp)) { Select("nt_hh", two(0..23).map { it to it }, h, stringResource(R.string.ntf_hour)) { onPick("$it:$m") } }
        Text(":", Modifier.clearAndSetSemantics { }, fontWeight = FontWeight.W700)
        Box(Modifier.width(96.dp)) { Select("nt_mm", (two(0..55 step 5) + m).distinct().sorted().map { it to it }, m, stringResource(R.string.ntf_minute)) { onPick("$h:$it") } }
    }
}

// ---------------------------------------------------------------- bannerul, prima întrebare, linia din formular

/** O notificare desenată: `#pb` și `.npv`. */
@Composable
private fun Notice(title: String, body: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme; val shape = RoundedCornerShape(20.dp)
    Row(modifier.fillMaxWidth().background(cs.surfaceVariant, shape).border(1.dp, cs.outline, shape).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).background(Color(0xFF1C7752), RoundedCornerShape(10.dp)), Alignment.Center) { Icon(painterResource(R.drawable.ic_notif), null, Modifier.size(24.dp), tint = Color.White) }
        Column {
            Text(stringResource(R.string.ntf_now), color = cs.onSurfaceVariant, fontSize = 12.sp)
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.W700)
            Text(body, fontSize = 14.sp)
        }
    }
}

/** Bannerul din aplicație (`pushBanner`, q5c, cu intrarea din q8i): stă 6,5 s, mai mult dacă telefonul cere timp în plus pentru citit; atingerea duce la Agendă. */
@Composable
internal fun ReminderBanner(b: Reminders.Banner, still: Boolean, top: Dp, modifier: Modifier, onOpen: () -> Unit, onGone: () -> Unit) {
    val ctx = LocalContext.current; val en = appLocale().language != "ro"
    val a11y = LocalAccessibilityManager.current
    val gone by rememberUpdatedState(onGone)
    val p = remember(b) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(b) {
        launch { p.animateTo(1f, spring(.55f, 260f)) }
        delay(a11y?.calculateRecommendedTimeoutMillis(6500, containsIcons = false, containsText = true, containsControls = true) ?: 6500)
        if (!still) p.animateTo(0f, tween(300))
        gone()
    }
    val shape = RoundedCornerShape(20.dp)
    Notice(historyTitle(ctx, b.title), historyBody(ctx, b.body, en), modifier.padding(start = 12.dp, end = 12.dp, top = top + 10.dp).widthIn(max = 440.dp)
        .graphicsLayer { translationY = -30.dp.toPx() * (1 - p.value); scaleX = .86f + .14f * p.value; scaleY = scaleX; alpha = p.value.coerceIn(0f, 1f) }
        .shadow(18.dp, shape).clip(shape).clickable(role = Role.Button, onClick = onOpen).semantics { liveRegion = LiveRegionMode.Polite }.testTag("banner"))
}

/** „Vrei să-ți amintim la timp?” (`primeOpen`, q8b, cu previzualizarea din q8i), o singură dată, după primul termen. [onMail]: doar cât serverul trimite e-mailuri. */
@Composable
internal fun PrimeSheet(state: JsonObject, x: JsonObject, today: LocalDate, phone: PhoneSwitch, still: Boolean, onMail: (() -> Unit)?, onDismiss: () -> Unit) = SheetScaffold(onDismiss) {
    val title = itemTitle(x); val h = Reminders.hour(state).toString()
    x.str("d")?.takeIf { Agenda.okDate(it) }?.let { LocalDate.parse(it) }?.let { due ->
        val p = remember { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(Unit) { if (!still) { delay(160); p.animateTo(1f, spring(.55f, 220f)) } }
        Notice(title, Reminders.dueText(ChronoUnit.DAYS.between(today, due).toInt(), due, 0, appLocale().language != "ro"),
            Modifier.clearAndSetSemantics { }.graphicsLayer { translationY = -26.dp.toPx() * (1 - p.value); scaleX = .82f + .18f * p.value; scaleY = scaleX; alpha = p.value.coerceIn(0f, 1f) })
    }
    Text(stringResource(R.string.prm_title), Modifier.padding(top = 16.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    val d = Reminders.days(state, x, LocalRl.current).first.max()
    Text(when (d) { 0 -> stringResource(R.string.prm_what_0, title, h); 1 -> stringResource(R.string.prm_what_1, title, h); else -> stringResource(R.string.prm_what_n, title, h, d) }, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gap = Modifier.padding(top = 8.dp)
    if (phone.push == PushState.Denied) {
        NoteText(stringResource(R.string.ntf_blocked))
        SheetButton(stringResource(R.string.ntf_open_settings), primary = true, modifier = gap.testTag("prm_settings")) { onDismiss(); phone.openSettings() }
    } else SheetButton(stringResource(R.string.prm_yes), primary = true, modifier = gap.testTag("prm_yes")) { onDismiss(); phone.turnOn() }
    if (onMail != null) SheetButton(stringResource(R.string.prm_mail), card = true, modifier = gap.testTag("prm_mail")) { onDismiss(); onMail() }
    SheetButton(stringResource(R.string.prm_later), card = true, modifier = gap.testTag("prm_later"), onClick = onDismiss)
    NoteText(stringResource(R.string.prm_note))
}

/** `chLine` (q8b): pe unde și când vine memento-ul termenului [x], în formular. Deviere: „Pornește” cere permisiunea pe loc; pe site închide foaia și pierde ce ai scris. */
@Composable
internal fun ReminderLine(state: JsonObject, x: JsonObject, phone: PhoneSwitch) {
    val cs = MaterialTheme.colorScheme
    val on = phone.push == PushState.On; val mail = truthy(state.nt["mail"])
    val how = stringResource(if (on && mail) R.string.rem_by_both else if (on) R.string.rem_by_phone else if (mail) R.string.rem_by_mail else R.string.rem_by_app)
    val days = Reminders.days(state, x, LocalRl.current).first.sortedDescending().map { if (it < 2) dayWords(it) else stringResource(R.string.rem_n_before, it) }
    val whole = stringResource(R.string.rem_sum_one, (listOf(how) + days).joinToString(", "), Reminders.hour(state).toString()) + "."
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(if (on || mail) cs.primaryContainer else cs.tertiaryContainer).padding(horizontal = 12.dp, vertical = 10.dp).testTag("rem_line")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(IC_BELL, null, Modifier.size(20.dp))
            Text(buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight.W700)) { append(stringResource(R.string.rem_line)) }; append(" $whole") }, Modifier.weight(1f), fontSize = 14.sp)
        }
        if (!on && !mail) Box(Modifier.align(Alignment.End)) {
            if (phone.push == PushState.Denied) Action("rem_line_settings", R.string.ntf_open_settings, onClick = phone.openSettings) else Action("rem_line_on", R.string.ntf_turn_on, onClick = phone.turnOn)
        }
    }
}
