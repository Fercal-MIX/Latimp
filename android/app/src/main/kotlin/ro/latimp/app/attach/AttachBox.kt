package ro.latimp.app.attach

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import ro.latimp.app.R
import ro.latimp.app.account.Msg
import ro.latimp.app.agenda.TapGuard
import ro.latimp.app.agenda.openLink
import ro.latimp.app.agenda.str
import ro.latimp.app.cloud.SupaError
import ro.latimp.app.cloud.SyncStatus
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.siteIcon
import ro.latimp.app.first.TextLink
import ro.latimp.app.lock.LocalCover

internal val IC_CLIP = siteIcon("clip", "M15.5 7.5l-6.4 6.4a1.8 1.8 0 0 0 2.5 2.5l6.9-6.9a3.5 3.5 0 0 0-5-5l-7 7a5.2 5.2 0 0 0 7.4 7.4l6-6")

/** `attBox` (q3c, q7x). [x]: termenul salvat; `null` = termen nou. Se scrie pe loc în termen, fără ciorna formularului; `ItemRules.save` nu atinge `att`. */
@Composable
internal fun AttachBox(x: JsonObject?, files: Attachments, guard: TapGuard, onSignIn: () -> Unit) {
    val id = x?.str("id").orEmpty()
    val info by files.info.collectAsState(); val max by files.limit.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) files.add(id, uri) }
    val scope = rememberCoroutineScope(); val browser = LocalUriHandler.current; val cover = LocalCover.current
    LaunchedEffect(id) { files.hush() }

    FieldLabel(stringResource(R.string.att_title))
    if (x == null) return NoteText(stringResource(R.string.att_later))
    if (info.status == SyncStatus.None || info.status == SyncStatus.Expired) {
        NoteText(stringResource(if ((x["att"] as? JsonArray).isNullOrEmpty()) R.string.att_no_account else R.string.att_sign_in_to_see))
        return SheetButton(stringResource(R.string.acc_sign_in), card = true, modifier = Modifier.padding(top = 8.dp).testTag("att_sign_in"), onClick = onSignIn)
    }
    fun open(doc: Doc) {
        if (!guard.allow("att_open")) return
        files.hush()
        scope.launch {
            try { files.address(doc.id).let { if (!cover() && !openLink(browser, it)) files.say(id, Msg(R.string.att_no_app)) } } // blocată între timp: nu se deschide nimic peste ecranul PIN-ului
            catch (e: SupaError) { files.say(id, Msg(if (e.status == 0) R.string.att_open_offline else R.string.att_open_failed)) }
        }
    }
    val docs = x.docs()
    docs.forEachIndexed { i, doc ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button) { open(doc) }.testTag("att_$i"), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(IC_CLIP, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(doc.name, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.W700, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            TextLink("att_del_$i", R.string.att_remove, quiet = true, about = doc.name) { if (guard.allow("att_del")) files.remove(id, doc.id) } // rândurile urcă: a doua atingere ar scoate documentul următor
        }
    }
    val busy = files.sending != null
    if (docs.size < max) SheetButton(stringResource(R.string.att_add), card = true, modifier = Modifier.padding(top = 8.dp).testTag("att_add"), enabled = !busy) {
        // fără aplicația de fișiere a sistemului nu e de unde alege
        runCatching { pick.launch(arrayOf(PDF, "image/*")) }.onFailure { files.say(id, Msg(R.string.att_failed)) }
    }
    val line = if (files.sending == id) Msg(R.string.att_sending, bad = false) else files.line?.takeIf { it.first == id }?.second
    if (line != null) Text(stringResource(line.id, line.n), Modifier.padding(start = 2.dp, top = 10.dp).semantics { liveRegion = if (line.bad) LiveRegionMode.Assertive else LiveRegionMode.Polite }.testTag("att_line"),
        color = if (line.bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.W700)
    NoteText(stringResource(R.string.att_note, max))
}
