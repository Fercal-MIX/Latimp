package ro.latimp.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * `RL()` și `fxRate` din `src/parts/q8a.html`. Valorile implicite (`RULES0`, ghidurile din q9w) sunt generate din site
 * de `android/tools/web-fixtures.mjs` în `web/actions-defaults.json`, nu copiate de mână.
 * shortcut: nu se descarcă regulile sau cursul de pe server (legătura cu serverul vine la etapa 3); contează doar copia salvată.
 */
object Config {
    private val defaults: JsonObject by lazy {
        Json.parseToJsonElement(Config::class.java.getResource("/web/actions-defaults.json")!!.readText()) as JsonObject
    }
    private val rules0: JsonObject get() = defaults["rules"] as JsonObject

    /** Tipurile de termen care au ghid („Rezolvă”): `GUIDE0` din q9w. shortcut: ghidurile din `content.rules.guides` (server) vin la etapa 3. */
    val guideTypes: Set<String> by lazy { (defaults["guideTypes"] as JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }.toSet() }

    /** `RL()`: implicitele site-ului, cu [cached] (`rules` din copia salvată `latimp.cnt`) peste ele; obiectele se îmbină pe un nivel, restul se înlocuiește. */
    fun rl(cached: JsonObject?): JsonObject = JsonObject(rules0.mapValues { (k, a) ->
        val b = cached?.get(k)
        if (b is JsonObject && a is JsonObject) JsonObject(a + b) else b ?: a
    })

    /** `fxRate`: 1 pentru lei, altfel cursul din [fx] (copia `latimp.fx`), apoi `RL().fx`; 0 dacă nu există niciunul. */
    fun fxRate(cu: String?, fx: JsonObject?, rl: JsonObject): Double {
        if (cu.isNullOrEmpty() || cu == "RON") return 1.0
        val v = ItemRules.plus(fx?.get(cu)).takeIf { it > 0 } ?: ItemRules.plus((rl["fx"] as? JsonObject)?.get(cu))
        return if (v > 0) v else 0.0
    }
}
