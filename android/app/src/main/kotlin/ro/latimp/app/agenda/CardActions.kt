package ro.latimp.app.agenda

import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ro.latimp.app.R
import ro.latimp.core.Actions
import ro.latimp.core.Agenda

/** Butoanele din `.acts` ale cardului (q3c, q8a, q8i, q9w); [quiet] = clasa „g” (nu poate fi butonul principal). */
enum class Btn(val tag: String, val label: Int, val quiet: Boolean) {
    SOLVE("solve", R.string.act_solve, false), SNOOZE("snooze", R.string.act_snooze, true), CELEBRATE("celebrate", R.string.act_celebrate, false),
    DONE("done", R.string.act_done, false), PAID("paid", R.string.act_paid, false), RENEWED("renewed", R.string.act_renewed, false), MADE("made", R.string.act_made, false),
    DETAILS("details", R.string.act_details, false), CANCEL_HOW("cancel", R.string.act_cancel_how, true), MARK("mark", R.string.act_mark, true), EDIT("edit", R.string.act_edit, true),
}

class CardButtons(val primary: Btn, val menu: List<Btn>)

/**
 * `card()` final: ordinea butoanelor e Rezolvă, Amână (q9w), Am sărbătorit (q8i), butonul grupului, Editează (sau Cum anulez, Marchează la abonamente);
 * primul fără „g” rămâne la vedere (q9y), restul intră în „⋯”.
 * shortcut: „Idei de cadou” și „Fișa” (Timp liber) lipsesc până la etapa 5; fără ele, un termen personal ajunge cu un singur buton și fără „⋯”.
 */
fun cardButtons(x: JsonObject, today: LocalDate, maxT: Int): CardButtons {
    val g = (x["g"] as? JsonPrimitive)?.content
    val ex = Agenda.isEx(x)
    val n = ((x["d"] as? JsonPrimitive)?.content)?.takeIf { Agenda.okDate(it) }?.let { Agenda.left(it, today) } ?: Int.MIN_VALUE
    val p = Actions.primaryAction(x, today, maxT) // SOLVE și CELEBRATE vin de aici, ca să nu se repete condițiile lor
    val l = buildList {
        if (p == Actions.Primary.SOLVE) add(Btn.SOLVE)
        if (!ex && g != "sub" && n in 0..maxT) add(Btn.SNOOZE)
        if (p == Actions.Primary.CELEBRATE) add(Btn.CELEBRATE)
        when {
            g == "sub" -> { add(Btn.DETAILS); if (!ex) add(Btn.CANCEL_HOW); add(Btn.MARK) }
            g == "fac" || g == "fis" -> add(Btn.PAID)
            g == "casa" || g == "san" -> add(Btn.MADE)
            g == "auto" || g == "doc" -> add(Btn.RENEWED)
            !truthy(x["auto"]) -> add(Btn.DONE)
        }
        if (g != "sub") add(Btn.EDIT)
    }
    val primary = l.firstOrNull { !it.quiet } ?: l.first()
    return CardButtons(primary, if (l.size < 2) emptyList() else l - primary)
}

internal fun truthy(e: JsonElement?): Boolean = when {
    e == null || e is kotlinx.serialization.json.JsonNull -> false
    e is JsonPrimitive && e.isString -> e.content.isNotEmpty()
    e is JsonPrimitive -> e.content == "true" || (e.content.toDoubleOrNull()?.let { it != 0.0 && !it.isNaN() } ?: false)
    else -> true
}

/** Cât ține o atingere dublă a sistemului. */
private const val DOUBLE_TAP_MS = 300L

/**
 * O a doua atingere pe același buton în [ms] se ignoră: acțiunea de pe card nu se aplică de două ori. Un [clock] dat înapoi nu ține butoanele blocate.
 * [row]: rândul unei liste în care, după atingere, altul ajunge sub deget; pe alt rând se oprește doar atingerea dublă, nu și bifarea repede a mai multora.
 */
class TapGuard(private val clock: () -> Long, private val ms: Long = 600) {
    private var key: String? = null
    private var last = ""
    private var at = 0L
    fun allow(k: String, row: String = ""): Boolean {
        val t = clock()
        if (k == key && t - at in 0 until if (row == last) ms else DOUBLE_TAP_MS) return false
        key = k; last = row; at = t
        return true
    }
}

/** Starea cu elementul [id] schimbat prin [f]; aceeași stare dacă nu există. */
internal fun JsonObject.mapItem(id: String, f: (JsonObject) -> JsonObject): JsonObject {
    val items = this["items"] as? JsonArray ?: return this
    return JsonObject(this + ("items" to JsonArray(items.map { e -> if (e is JsonObject && (e["id"] as? JsonPrimitive)?.content == id) f(e) else e })))
}

internal fun JsonObject.item(id: String): JsonObject? =
    (this["items"] as? JsonArray)?.firstOrNull { it is JsonObject && (it["id"] as? JsonPrimitive)?.content == id } as? JsonObject

internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.content

internal fun JsonObject.with(k: String, v: JsonElement) = JsonObject(this + (k to v))

/** `RL()` al site-ului: implicitele cu `content.rules` din panou deasupra; pusă de `Shell`. */
internal val LocalRl = androidx.compose.runtime.staticCompositionLocalOf { ro.latimp.core.Config.rl(null) }

/** Zilele generale ale primului memento (`maxT`), cât timp memento-urile rămân doar în aplicație; -1 = ajung pe telefon sau pe e-mail. După ele un card poartă „memento doar în aplicație” (q8b). */
internal val LocalInAppDays = androidx.compose.runtime.staticCompositionLocalOf { -1 }

/** Deschide un link; fără aplicație care să-l poată deschide (profil de serviciu, fără browser) nu face nimic, ca un link mort pe site, și întoarce `false`. */
internal fun openLink(uri: androidx.compose.ui.platform.UriHandler, url: String): Boolean = runCatching { uri.openUri(url) }.isSuccess

/** `RL().links[t]` filtrate ca `offLinks` (q8a): cel mult 3, doar https. */
internal fun officialLinks(x: JsonObject, rl: JsonObject = ro.latimp.core.Config.rl(null)): List<Pair<String, String>> {
    if (Agenda.isEx(x)) return emptyList()
    val l = ((rl["links"] as? JsonObject)?.get((x["t"] as? JsonPrimitive)?.content ?: "") as? JsonArray) ?: return emptyList()
    return l.mapNotNull { e -> (e as? JsonArray)?.takeIf { it.size >= 2 }?.let { (it[0] as? JsonPrimitive)?.content to (it[1] as? JsonPrimitive)?.content } }
        .filter { (a, u) -> a != null && u != null && Regex("""^https://\S+$""").matches(u) }.map { it.first!! to it.second!! }.take(3)
}

internal val LINK_LABELS = mapOf(
    "Verifică RCA pe AIDA" to R.string.lnk_aida, "Rovinietă pe etoll.ro (oficial)" to R.string.lnk_etoll, "RAR: stații ITP" to R.string.lnk_rar,
    "Plătește pe ghiseul.ro" to R.string.lnk_ghiseul, "Verifică PAD (PAID)" to R.string.lnk_pad, "ANAF: Spațiul Privat Virtual" to R.string.lnk_anaf,
    "Programare pe HUB MAI" to R.string.lnk_hub,
)
