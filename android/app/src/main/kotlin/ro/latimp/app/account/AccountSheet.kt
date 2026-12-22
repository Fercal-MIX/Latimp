package ro.latimp.app.account

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ro.latimp.app.R
import ro.latimp.app.agenda.MoreDark
import ro.latimp.app.agenda.MoreLight
import ro.latimp.app.agenda.openLink
import ro.latimp.app.edit.CheckRow
import ro.latimp.app.edit.FieldLabel
import ro.latimp.app.edit.NoteText
import ro.latimp.app.edit.SheetButton
import ro.latimp.app.edit.SheetScaffold
import ro.latimp.app.edit.TextBox

/** Foaia contului (`drawAcct` și „Ai deja o agendă în cont”, q7s). Pe fila Mai mult accentul site-ului e culoarea textului, nu verdele. */
@Composable
fun AccountSheet(flow: AccountFlow) {
    val step = flow.step ?: return
    val cs = MaterialTheme.colorScheme
    MaterialTheme(cs.copy(primary = cs.onSurface, onPrimary = cs.surface), typography = MaterialTheme.typography) {
        SheetScaffold(flow::close) {
            when (step) {
                Step.Start -> Start(flow)
                Step.Code -> Code(flow)
                Step.Me -> Me(flow)
                Step.Resume -> Resume(flow)
                is Step.Choose -> Choose(flow, step)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Start(flow: AccountFlow) {
    val uri = LocalUriHandler.current
    val label = stringResource(R.string.acc_email)
    Head(R.string.acc_title, stringResource(R.string.acc_why))
    // shortcut: fără „Continuă cu Google” (q7x:82-85), ascuns azi și pe site: `auth.google` e oprit în app_config; se adaugă înainte de a-l porni
    FieldLabel(label)
    TextBox("acc_email", flow.email, { flow.email = it }, max = 254, enabled = flow.busy == null, keyboard = KeyboardType.Email, onDone = { flow.send() },
        modifier = Modifier.semantics { contentDescription = label; contentType = ContentType.EmailAddress })
    CheckRow("acc_age", stringResource(R.string.acc_age), flow.age) { flow.age = it }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for ((text, url) in listOf(R.string.acc_terms to R.string.acc_terms_url, R.string.acc_privacy to R.string.acc_privacy_url)) {
            val link = stringResource(url)
            Text(stringResource(text), Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { openLink(uri, link) }.wrapContentHeight(Alignment.CenterVertically),
                fontSize = 13.sp, fontWeight = FontWeight.W700, textDecoration = TextDecoration.Underline)
        }
    }
    Line(flow)
    Primary(flow, "acc_send", R.string.acc_send) { flow.send() }
    Alt(stringResource(R.string.btn_cancel), "acc_cancel", onClick = flow::close)
    if (flow.expired) SignOut(flow)
    NoteText(stringResource(R.string.acc_no_password))
}

/** deviation from site: întâi codul, pentru că linkul din e-mail deschide browserul și conectează site-ul, nu aplicația. */
@Composable
private fun Code(flow: AccountFlow) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val label = stringResource(R.string.acc_code)
    Head(R.string.acc_code_title, stringResource(R.string.acc_code_body, flow.email))
    FieldLabel(label)
    TextBox("acc_code", flow.code, { t -> flow.code = t.filter { it in '0'..'9' }.take(10) }, "123456", enabled = flow.busy == null, keyboard = KeyboardType.Number, onDone = flow::verify,
        modifier = Modifier.focusRequester(focus).semantics { contentDescription = label; contentType = ContentType.SmsOtpCode })
    Line(flow)
    Primary(flow, "acc_verify", R.string.acc_sign_in, flow::verify)
    Alt(stringResource(R.string.acc_resend), "acc_resend", flow.busy == null) { flow.send(again = true) }
    Alt(stringResource(R.string.acc_other), "acc_other", flow.busy == null, onClick = flow::back)
}

@Composable
private fun Me(flow: AccountFlow) {
    val free = flow.busy == null
    Head(R.string.acc_me_title, null)
    Texts(stringResource(R.string.acc_me_with), flow.email, Modifier.padding(top = 12.dp).fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 14.dp))
    NoteText(stringResource(R.string.acc_me_body))
    Line(flow)
    Alt(stringResource(R.string.cx_close), "acc_close", onClick = flow::close)
    SignOut(flow)
    Alt(stringResource(if (flow.confirm == AccountFlow.Confirm.Delete) R.string.acc_del_again else R.string.acc_del), "acc_del", free, danger = true, onClick = flow::delete)
    NoteText(stringResource(R.string.acc_del_note))
}

/** Nu există pe site: acolo conectarea oprită la mijloc se încheie singură la pornire. */
@Composable
private fun Resume(flow: AccountFlow) {
    Head(R.string.acc_resume_title, stringResource(R.string.acc_resume_body, flow.email))
    Line(flow)
    Primary(flow, "acc_resume", R.string.acc_sign_in, onClick = { flow.resume() })
    Alt(stringResource(R.string.btn_cancel), "acc_cancel", onClick = flow::close)
}

@Composable
private fun Choose(flow: AccountFlow, n: Step.Choose) {
    @Composable fun terms(k: Int) = if (k == 1) stringResource(R.string.acc_terms_one, k) else stringResource(R.string.acc_terms_many, k)
    Head(R.string.acc_both_title, stringResource(R.string.acc_both_body, terms(n.cloud), terms(n.phone)))
    Primary(flow, "acc_use_cloud", R.string.acc_use_cloud) { flow.pick(true) }
    Alt(stringResource(R.string.acc_use_phone), "acc_use_phone") { flow.pick(false) }
    // shortcut: site-ul trimite la „Copie într-un fișier”, care nu există încă aici; textul site-ului revine când copia în fișier ajunge în aplicație (etapele 6 și 7)
    NoteText(stringResource(R.string.acc_both_note))
}

@Composable
private fun Head(title: Int, body: String?) {
    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    if (body != null) Text(body, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SignOut(flow: AccountFlow) =
    Alt(stringResource(if (flow.confirm == AccountFlow.Confirm.Out) R.string.acc_out_again else R.string.acc_out), "acc_out", flow.busy == null, danger = true, onClick = flow::signOut)

/** `#ac_err`, și pentru mesajele care nu sunt erori. */
@Composable
private fun Line(flow: AccountFlow) {
    val e = flow.line ?: return
    Text(stringResource(e.id, e.n), Modifier.padding(start = 2.dp, top = 10.dp).semantics { liveRegion = if (e.bad) LiveRegionMode.Assertive else LiveRegionMode.Polite }.testTag("acc_line"), color = if (e.bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.W700)
}

@Composable
private fun Primary(flow: AccountFlow, tag: String, label: Int, onClick: () -> Unit) =
    SheetButton(stringResource(flow.busy ?: label), primary = true, enabled = flow.busy == null, brush = Brush.linearGradient(if (isSystemInDarkTheme()) MoreDark else MoreLight), modifier = Modifier.padding(top = 14.dp).testTag(tag), onClick = onClick)

@Composable
private fun Alt(label: String, tag: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) =
    SheetButton(label, card = true, danger = danger, enabled = enabled, modifier = Modifier.padding(top = 8.dp).testTag(tag), onClick = onClick)
