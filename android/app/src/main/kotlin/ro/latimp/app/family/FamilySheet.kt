package ro.latimp.app.family

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.security.SecureRandom
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.agenda.moreBtn
import ro.latimp.app.agenda.str
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.TextBox
import ro.latimp.app.family.FamilySync.Status
import ro.latimp.core.Family
import ro.latimp.core.FamilyCrypto

/** Telefonul e într-o familie, iar funcția e pornită: apar căsuța din formular și eticheta „distribuit”. */
internal val LocalInFamily = compositionLocalOf { false }

internal fun JsonObject.familyCode(): String? = (this["fam"] as? JsonObject)?.str("code")?.ifEmpty { null }

/** Ce e scris în foaie, în `ViewModel`: trece peste rotire și peste blocarea cu PIN, dar nu ajunge în starea salvată la sistem și nici pe disc. */
class FamilyText {
    var isOpen by mutableStateOf(false)
    /** `null` = neatins. */
    var who by mutableStateOf<String?>(null)
    var code by mutableStateOf("")

    /** Din invitația lipită întreagă rămâne doar codul. */
    fun writeCode(t: String) { code = INVITED.find(t)?.value ?: t.take(40) }
    fun close() { isOpen = false; who = null; code = "" }

    private companion object { val INVITED = Regex("(?<![A-Za-z0-9])[A-Za-z0-9]{5}-[A-Za-z0-9]{5}(?![A-Za-z0-9])") }
}

/** De ce nu se știe cine mai e în familie; `null` = se știe. */
@Composable
internal fun familyTrouble(status: Status): String? = when (status) {
    Status.Working -> R.string.fam_working
    Status.Failed -> R.string.fam_failed
    Status.NoAccount -> R.string.fam_no_account
    Status.Elsewhere -> R.string.fam_elsewhere
    Status.Ready, Status.Off -> null
}?.let { stringResource(it) }

/** Foaia „Familie” (`drawFam`, q4b). Pe fila Mai mult accentul site-ului e culoarea textului, ca la foaia contului. [onRotate] și [onLeave] vin după a doua apăsare. */
@Composable
internal fun FamilySheet(state: JsonObject, family: FamilySync, text: FamilyText, guard: TapGuard, onRotate: () -> Unit, onLeave: () -> Unit) {
    val cs = MaterialTheme.colorScheme; val code = state.familyCode()
    /** `famWho`: numele se salvează la sfârșitul scrierii, nu la fiecare literă. */
    fun saveName() { text.who?.let { text.who = null; family.rename(it) } }
    fun close() { if (code != null) saveName(); text.close() }
    val sure = remember(text.who, text.code) { mutableStateOf<String?>(null) } // butonul apăsat o dată; altă apăsare, scrisul sau ieșirea din aplicație îl uită
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { sure.value = null } // aici, nu în foaie: fereastra ei poate avea alt ciclu
    MaterialTheme(cs.copy(primary = cs.onSurface, onPrimary = cs.surface), typography = MaterialTheme.typography) {
        SheetScaffold(::close) {
            Text(stringResource(R.string.fam_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            if (code == null) Join(state, family, text) else Joined(state, code, family, text, guard, sure, ::saveName, onRotate, onLeave)
            Alt("fam_close", R.string.cx_close, onClick = ::close)
        }
    }
}

@Composable
private fun Join(state: JsonObject, family: FamilySync, text: FamilyText) {
    fun start(code: String) { val who = text.who.orEmpty(); text.who = null; text.code = ""; family.start(code, who) }
    Intro(R.string.fam_intro)
    if (remember(state) { Family.ticked(state) }) NoteText(stringResource(R.string.fam_ticked)) // bifele stau în agendă, deci pot rămâne de la o familie dinainte
    Name(text.who.orEmpty(), { text.who = it })
    SheetButton(stringResource(R.string.fam_create), primary = true, brush = moreBtn(), modifier = Modifier.padding(top = 14.dp).testTag("fam_create")) { start(Family.newCode(SecureRandom())) }
    EnterCode(text, ::start)
}

@Composable
private fun EnterCode(text: FamilyText, onCode: (String) -> Unit) {
    var short by remember { mutableIntStateOf(0) } // de câte ori s-a apăsat cu codul scris acum, prea scurt sau prea lung
    fun join() { if (FamilyCrypto.normCode(text.code).length == 10) onCode(text.code) else short++ }
    val label = stringResource(R.string.fam_have_code)
    FieldLabel(label)
    TextBox("fam_code", text.code, { text.writeCode(it); short = 0 }, "XXXXX-XXXXX", code = true, onDone = ::join, modifier = Modifier.semantics { contentDescription = label })
    Alt("fam_join", R.string.fam_join, onClick = ::join)
    if (short > 0) key(short) { Said(R.string.fam_bad_code, bad = true) } // nod nou la fiecare apăsare, altfel TalkBack tace
}

@Composable
private fun Joined(state: JsonObject, code: String, family: FamilySync, text: FamilyText, guard: TapGuard, armed: MutableState<String?>, saveName: () -> Unit, onRotate: () -> Unit, onLeave: () -> Unit) {
    val cs = MaterialTheme.colorScheme; val ctx = LocalContext.current
    val status by family.status.collectAsState(); val members by family.members.collectAsState()
    var sure by armed
    var said by remember { mutableStateOf<Int?>(null) }
    fun twice(tag: String, act: () -> Unit) { if (!guard.allow(tag)) return; said = null; if (sure == tag) { sure = null; act() } else sure = tag }
    val shape = RoundedCornerShape(14.dp); val shown = Family.format(code)
    if (status != Status.Elsewhere && !family.lost) { // codul vechi ar chema oameni în familia părăsită
        Intro(R.string.fam_yours)
        Text(shown, Modifier.padding(vertical = 12.dp).fillMaxWidth().background(cs.background, shape).padding(14.dp).semantics { contentDescription = shown.toList().joinToString(" ") }.testTag("fam_code_box"),
            fontSize = 26.sp, fontWeight = FontWeight.W800, letterSpacing = .06.em, textAlign = TextAlign.Center)
        Alt("fam_copy", R.string.fam_copy) { sure = null; copy(ctx, ctx.getString(R.string.fam_invite, shown)); said = R.string.fam_copied }
        if (said == R.string.fam_copied) Said(R.string.fam_copied)
    }
    Name(text.who ?: (state["fam"] as JsonObject).str("who").orEmpty(), { text.who = it }, saveName)
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        if (members.isNotEmpty()) NoteText(pluralStringResource(R.plurals.fam_others, members.size, members.size))
        familyTrouble(status)?.let { NoteText(it) }
        if (status == Status.Ready && members.isEmpty()) {
            NoteText(stringResource(R.string.fam_alone))
            // serverul nu știe care coduri există, deci unul greșit arată la fel ca o familie nouă
            NoteText(stringResource(R.string.fam_alone_check) + if (code.any { it in "IO01" }) " " + stringResource(R.string.fam_alone_chars) else "")
        }
    }
    if (status == Status.Elsewhere) EnterCode(text) { c -> val who = text.who ?: (state["fam"] as JsonObject).str("who").orEmpty(); text.who = null; text.code = ""; family.start(c, who) }
    NoteText(stringResource(R.string.fam_how))
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().background(cs.background, shape).padding(12.dp)) {
        Text(stringResource(R.string.fam_safe), fontSize = 14.sp, fontWeight = FontWeight.W700)
        Text(stringResource(R.string.fam_safe_body), fontSize = 14.sp)
        Text(stringResource(R.string.fam_sign_out), Modifier.padding(top = 6.dp), fontSize = 14.sp)
    }
    Alt("fam_rotate", if (sure == "fam_rotate") R.string.fam_rotate_again else R.string.fam_rotate) { twice("fam_rotate") { onRotate(); said = R.string.fam_rotated } }
    if (said == R.string.fam_rotated) Said(R.string.fam_rotated)
    Alt("fam_leave", if (sure == "fam_leave") R.string.fam_leave_again else R.string.fam_leave, danger = true) { twice("fam_leave", onLeave) }
}

@Composable
private fun Intro(@StringRes id: Int) = Text(stringResource(id), Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Name(value: String, onChange: (String) -> Unit, onDone: () -> Unit = { }) {
    val label = stringResource(R.string.fam_who)
    FieldLabel(label)
    TextBox("fam_who", value, onChange, stringResource(R.string.fam_who_ph), max = 30, onDone = onDone, modifier = Modifier.onFocusChanged { if (!it.isFocused) onDone() }.semantics { contentDescription = label })
}

@Composable
private fun Alt(tag: String, @StringRes label: Int, danger: Boolean = false, onClick: () -> Unit) =
    SheetButton(stringResource(label), card = true, danger = danger, modifier = Modifier.padding(top = 8.dp).testTag(tag), onClick = onClick)

/** Răspunsul la o apăsare, lângă ea: foaia acoperă insula. Se aduce la vedere: pe un ecran mic ar rămâne dedesubt. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Said(@StringRes id: Int, bad: Boolean = false) {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(view) { withFrameNanos { }; view.bringIntoView() } // după ce și-a primit locul
    Text(stringResource(id), Modifier.bringIntoViewRequester(view).padding(start = 2.dp, top = 10.dp).semantics { liveRegion = if (bad) LiveRegionMode.Assertive else LiveRegionMode.Polite }, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.W700)
}

/** `famCopy`. Codul e o cheie: pe Android 13 și mai nou previzualizarea din clipboard nu îl arată. */
private fun copy(ctx: Context, invite: String) {
    val clip = ClipData.newPlainText(ctx.getString(R.string.fam_title), invite)
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
