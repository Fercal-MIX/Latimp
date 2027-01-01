package ro.latimp.app.remind

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.app.account.LinkRow
import ro.latimp.app.account.Texts
import ro.latimp.app.agenda.LocalRl
import ro.latimp.app.agenda.appLocale
import ro.latimp.app.agenda.shortDate
import ro.latimp.app.agenda.str
import ro.latimp.app.agenda.truthy
import ro.latimp.app.agenda.weekDate
import ro.latimp.app.agenda.with
import ro.latimp.app.edit.DateBox
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.Pill
import ro.latimp.app.edit.Pills
import ro.latimp.app.edit.Select
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.TextBox
import ro.latimp.core.Reminders

private val EMPTY = JsonObject(emptyMap())
private val CARD = RoundedCornerShape(24.dp)

internal val JsonObject.nt: JsonObject get() = this["nt"] as? JsonObject ?: EMPTY
/** `x!==false` din JS: pornit și când lipsește. */
private fun JsonObject.notOff(k: String) = this[k] != JsonPrimitive(false)

// ---------------------------------------------------------------- textele

/** `dayW`. */
@Composable
internal fun dayWords(k: Int): String = when (k) {
    0 -> stringResource(R.string.rem_on_day); 1 -> stringResource(R.string.rem_day_before); 7 -> stringResource(R.string.rem_week_before); else -> pluralStringResource(R.plurals.rem_days_before, k, k)
}

/** `remSum`: rândul din Mai mult și din insulă. */
@Composable
internal fun reminderSummary(state: JsonObject, today: LocalDate): String {
    if (Reminders.paused(state, today)) return stringResource(R.string.rem_sum_pause, shortDate(LocalDate.parse(state.str("np")!!), appLocale()))
    val days = Reminders.days(state, null, LocalRl.current).first; val h = Reminders.hour(state).toString()
    return if (days.size > 1) stringResource(R.string.rem_sum_many, days.size, dayWords(days[0]), h) else stringResource(R.string.rem_sum_one, dayWords(days[0]), h)
}

/** `nhAgo`. */
@Composable
private fun ago(ts: Long, now: Long): String {
    val m = ((now - ts) / 60_000.0).roundToLong()
    return if (m < 1) stringResource(R.string.ago_now) else if (m < 60) stringResource(R.string.ago_min, m) else if (m < 1440) stringResource(R.string.ago_h, (m / 60.0).roundToLong())
        else shortDate(Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate(), appLocale())
}

private fun clockTime(t: Instant): String = t.atZone(ZoneId.systemDefault()).toLocalTime().truncatedTo(ChronoUnit.MINUTES).toString()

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
 * „Notificări” (`notifView` final: q5c, q5f, q7p, q7y, q8b, q8c, q9n). Setările se scriu în `nt`, prin [onUpdate]; telefonul se pornește prin [phone] ([rememberPhoneSwitch]).
 * shortcut: `reminders_extra`, `weekly_summary` și `custom_reminder` sunt deschise tuturor de lansarea gratuită; `can()` și `fHid()` vin la etapa 6.
 */
@Composable
internal fun NotifScreen(
    state: JsonObject, today: LocalDate, phone: PhoneSwitch, mailRem: Boolean, enabled: Boolean, clock: () -> Long,
    onUpdate: ((JsonObject) -> JsonObject?) -> Unit, onMail: () -> Unit, note: (Int, String?) -> Unit, onWeek: () -> Unit, onClose: () -> Unit, top: Dp, bottom: Dp,
) {
    val cs = MaterialTheme.colorScheme; val loc = appLocale(); val ctx = LocalContext.current; val focus = LocalFocusManager.current
    val ok = cs.primary // `--ok`; pe fila Mai mult accentul e culoarea textului, ca în foaia contului
    val nt = state.nt
    fun put(k: String, v: String) { onUpdate { cur -> Reminders.set(cur.nt, k, v)?.takeIf { it != cur.nt }?.let { cur.with("nt", it) } } }
    // ce s-a scris în câmpurile de zile și nu s-a salvat; `null` = valoarea din stare
    val typed = mapOf("d" to rememberSaveable { mutableStateOf<String?>(null) }, "i" to rememberSaveable { mutableStateOf<String?>(null) })
    // alegerea câștigă în fața câmpului ei (după rotire el nu mai are focus); celălalt câmp în care se scria se salvează întâi
    fun pick(k: String, v: String = "") { typed[k]?.value = null; focus.clearFocus(); put(k, v) }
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
                DaysField("d", typed.getValue("d"), first, stringResource(R.string.ntf_days_label), enabled) { put("d", it) }
                Pills { for (v in listOf(1, 3, 7, 14, 30)) Pill(if (v == 1) stringResource(R.string.ntf_day_one) else pluralStringResource(R.plurals.ntf_days, v, v), first == v, "nt_d_$v", 48.dp) { pick("d", "$v") } }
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
                        DaysField("i", typed.getValue("i"), i, stringResource(R.string.ntf_interval), enabled) { put("i", it) }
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
                SwitchRow("nt_wk", R.string.ntf_week, R.string.ntf_week_sub, truthy(nt["wk"]), enabled) { pick("wk") }
                if (truthy(nt["wk"])) { Line(); LinkRow("ntf_week_look", R.string.wk_look, onWeek) }
            }

            Group(R.string.ntf_where)
            Rows {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Texts(stringResource(R.string.ntf_app), stringResource(R.string.ntf_app_sub), Modifier.weight(1f)); Active(ok)
                }
                Line()
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
                    Texts(stringResource(R.string.ntf_phone), stringResource(when (phone.push) { PushState.On -> if (phone.server) R.string.ntf_phone_server else R.string.ntf_phone_on; PushState.Off -> R.string.ntf_phone_off; PushState.Denied -> R.string.ntf_blocked }))
                    // `fcmWhy` (q9n)
                    if (phone.push == PushState.On && !phone.server && phone.why != null) {
                        Text(stringResource(if (phone.why == NO_GOOGLE) R.string.ntf_link_google else R.string.ntf_link_not), Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant)
                        if (phone.why != NO_GOOGLE) {
                            Text(phone.why, color = cs.onSurfaceVariant, fontSize = 12.sp)
                            Action("ntf_link_retry", R.string.ntf_link_retry, onClick = phone.retry)
                        }
                    }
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
                    Pills { for ((n, l) in listOf(3 to pluralStringResource(R.plurals.ntf_days, 3, 3), 7 to stringResource(R.string.ntf_pause_week), 14 to stringResource(R.string.ntf_pause_2weeks))) Pill(l, false, "ntf_pause_$n", 48.dp) { pause(today.plusDays(n.toLong())) } }
                    FieldLabel(stringResource(R.string.ntf_until))
                    DateBox("ntf_until", "", stringResource(R.string.ntf_until), from = today.plusDays(1)) { d -> pause(LocalDate.parse(d)) }
                }
            }

            Group(R.string.ntf_history)
            // titlul, textul și clipa, traduse o dată, nu la fiecare redesenare
            val past = remember(state["nh"], ctx) { (state["nh"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().take(15).map { h ->
                Triple(historyTitle(ctx, h.str("t").orEmpty()), historyBody(ctx, h.str("b").orEmpty(), loc.language != "ro"), h.str("ts")?.toDoubleOrNull()?.toLong() ?: 0)
            } }
            if (past.isEmpty()) Card { Text(stringResource(R.string.ntf_history_none), color = cs.onSurfaceVariant) }
            else {
                Rows {
                    past.forEachIndexed { i, (title, body, ts) ->
                        if (i > 0) Line()
                        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Texts(title, body)
                            Text(ago(ts, clock()), color = cs.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
                Action("ntf_clear", R.string.ntf_history_clear, enabled) { onUpdate { it.with("nh", JsonArray(emptyList())) } }
            }

            Group(R.string.ntf_check)
            Rows {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
                    val reach = phone.push == PushState.On || truthy(nt["mail"]) // `chOn`
                    val at = nt.str("test")?.let { runCatching { Instant.parse(it) }.getOrNull() }?.takeIf { reach && it.toEpochMilli() > clock() } // deviere: cu memento-urile oprite, cel programat nu mai vine și nu se mai promite
                    val late = if (phone.push == PushState.On && !phone.server && Build.VERSION.SDK_INT >= 31) " " + stringResource(R.string.ntf_hour_test_late) else "" // alarma inexactă ([Scheduler])
                    Texts(stringResource(R.string.ntf_hour_test), if (at != null) stringResource(R.string.ntf_hour_test_at, clockTime(at)) + late else if (reach) stringResource(R.string.ntf_hour_test_sub) + late else stringResource(R.string.ntf_hour_test_off))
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
internal fun Group(@StringRes title: Int) =
    Text(stringResource(title), Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp).semantics { heading() }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.W700)

/** `.grp` */
@Composable
internal fun Rows(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(CARD).background(MaterialTheme.colorScheme.surfaceVariant).border(1.dp, MaterialTheme.colorScheme.outline, CARD), content = content)

/** `.card` */
@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = Rows { Column(Modifier.fillMaxWidth().padding(16.dp), content = content) }

@Composable
internal fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outline)

@Composable
internal fun SwitchRow(tag: String, @StringRes title: Int, @StringRes sub: Int, on: Boolean, enabled: Boolean, onChange: () -> Unit) = SwitchRow(tag, stringResource(title), stringResource(sub), on, enabled, onChange)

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
internal fun Action(tag: String, @StringRes label: Int, enabled: Boolean = true, quiet: Boolean = false, onClick: () -> Unit) =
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

/** Câmpul de zile (`onchange`): scrie la „Gata”, la pierderea focusului și la ieșirea din ecran, cu valoarea adusă în limite de `ntSet`. Rotirea nu e o confirmare: textul neterminat trece în ecranul nou. */
@Composable
private fun DaysField(key: String, unsaved: MutableState<String?>, value: Int, label: String, enabled: Boolean, onSet: (String) -> Unit) {
    var typed by unsaved
    var had by remember { mutableStateOf(false) }
    val activity = LocalActivity.current
    val commit = {
        val t = typed
        if (t != null && activity?.isChangingConfigurations != true) {
            typed = null
            val v = (Reminders.set(EMPTY, key, t)!!.getValue(key) as JsonPrimitive).content
            if (v != "$value") onSet(v)
        }
    }
    val last by rememberUpdatedState(commit)
    DisposableEffect(Unit) { onDispose { last() } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextBox("nt_$key", typed ?: "$value", { t -> typed = t.filter { it in '0'..'9' }.take(3) }, enabled = enabled, keyboard = KeyboardType.Number, onDone = commit,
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
