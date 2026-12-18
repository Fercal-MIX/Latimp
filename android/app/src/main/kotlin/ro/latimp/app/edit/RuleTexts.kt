package ro.latimp.app.edit

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.util.Locale
import ro.latimp.app.R

/** Textele din regulile site-ului (`RL()`: notele TIP, nota și duratele rovinietei, data tarifului) care au traducere în aplicație. */
private val RULE_TEXTS = listOf(
    R.string.tip_cen, R.string.tip_igz, R.string.tip_pad, R.string.tip_imp, R.string.tip_imp2, R.string.tip_du, R.string.tip_pas, R.string.tip_ci, R.string.tip_cb, R.string.tip_rgz, R.string.tip_idx,
    R.string.rov_note, R.string.rov_d1, R.string.rov_d10, R.string.rov_d30, R.string.rov_d60, R.string.rov_d365, R.string.rov_pv,
)

/**
 * [text] (în română, cum vine din `RL()`) în limba aplicației, dacă îl știm; altfel neschimbat, ca textele venite de pe server.
 * Textele sunt cele din resursele în română, deci un text schimbat de server rămâne în română până îl traducem.
 */
@Composable
internal fun ruleText(text: String): String {
    val ctx = LocalContext.current
    val byRo = remember(ctx) {
        val ro = ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply { setLocale(Locale("ro")) })
        RULE_TEXTS.associateBy { ro.getString(it) }
    }
    return byRo[text]?.let { ctx.getString(it) } ?: text
}

/** Numele normei Euro (`EUN`, q8a) după valoare. */
@Composable
internal fun euroName(k: String): String = stringResource(when (k) {
    "ev" -> R.string.eu_ev; "e6" -> R.string.eu_e6; "e45" -> R.string.eu_e45; "e03" -> R.string.eu_e03; else -> R.string.eu_none
})
