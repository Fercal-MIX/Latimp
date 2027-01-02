package ro.latimp.core

import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Prognoza din serverul nostru (`wx_start`, `wx_poll`), de la MET Norway, și filtrul pe care îl dă ideilor (q8f). Verificat cu `weather-cases.json`, generat din codul site-ului. */
object Weather {
    /** [mn] și [mx] în grade, [pr] = milimetri între 8 și 21, [wet] = ore cu precipitații, [sy] = simbolul MET Norway. */
    class Day(val d: LocalDate, val mn: Int, val mx: Int, val pr: Double, val wet: Double, val sy: String)
    /** [now] = gradele de la ora prognozei. */
    class Forecast(val now: Int?, val days: List<Day>) { fun day(d: LocalDate): Day? = days.find { it.d == d } }

    private fun num(e: JsonElement?): Double? = ItemRules.text(e)?.toDoubleOrNull()?.takeIf { it in -99.0..999.0 } // și NaN iese aici

    /** `data` din răspuns sau copia de pe telefon. Diferență voită: o zi fără dată sau fără grade se sare; site-ul ar scrie „0°” sau „NaN°”. */
    fun read(data: JsonElement?): Forecast? = (data as? JsonObject)?.let { o ->
        Forecast(num((o["now"] as? JsonObject)?.get("tp"))?.roundToInt(), (o["days"] as? JsonArray).orEmpty().take(4).mapNotNull { e ->
            val x = e as? JsonObject
            Day(ItemRules.text(x?.get("d"))?.takeIf(Agenda::okDate)?.let(LocalDate::parse) ?: return@mapNotNull null, num(x?.get("mn"))?.roundToInt() ?: return@mapNotNull null, num(x?.get("mx"))?.roundToInt() ?: return@mapNotNull null,
                num(x?.get("pr")) ?: 0.0, num(x?.get("wet")) ?: 0.0, ItemRules.text(x?.get("sy")).orEmpty())
        })
    }

    private val WORDS = listOf("thunder" to ("storm" to "furtună"), "sleet" to ("snow" to "lapoviță"), "snow" to ("snow" to "ninsoare"), "heavyrain" to ("rain" to "ploaie puternică"), "rainshowers" to ("rain" to "averse"), "rain" to ("rain" to "ploaie"),
        "fog" to ("fog" to "ceață"), "partlycloudy" to ("partly" to "parțial noros"), "cloudy" to ("cloud" to "înnorat"), "fair" to ("partly" to "mai mult senin"), "clearsky" to ("sun" to "senin"))

    /** `wxWord`: pictograma și cuvântul, în română; un simbol necunoscut nu are cuvânt. */
    fun word(d: Day): Pair<String, String> = WORDS.firstOrNull { it.first in d.sy }?.second ?: ("temp" to "")

    /** `wxKind`: valoarea filtrului „Vremea” din [Leisure.filters]; `null` = vreme obișnuită, fără filtru. */
    fun kind(d: Day): String? = when {
        "snow" in d.sy || (d.mx < 8 && d.wet < 2) -> "Frig"
        d.wet >= 2 || d.pr >= 1 || listOf("rain", "sleet", "thunder").any { it in d.sy } -> "Ploaie"
        d.mx >= 27 -> "Cald"
        listOf("clearsky", "fair", "partlycloudy").any { it in d.sy } -> "Senin"
        else -> null
    }
}
