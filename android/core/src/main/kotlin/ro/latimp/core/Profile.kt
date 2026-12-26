package ro.latimp.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Pornirea pe profil (q5f): ce are omul (`prof.sel`) și termenele propuse după asta. Verificat cu `profile-cases.json`, generat din codul site-ului. */
object Profile {
    /** `PROF`, în ordinea site-ului: car, apt, house, rent, kids, pet. */
    val KEYS: List<String> by lazy { Config.list("prof").map { ItemRules.text((it as JsonArray)[0])!! } }

    private fun prof(state: JsonObject) = (state["prof"] as? JsonObject).orEmpty()
    private fun list(e: JsonElement?) = (e as? JsonArray).orEmpty()
    private val NONE = JsonArray(emptyList())
    private fun saved(state: JsonObject, vararg kv: Pair<String, JsonElement>, base: Map<String, JsonElement>) = JsonObject(state + ("prof" to JsonObject(base + prof(state) + kv)))

    /** Ce a ales omul (`prof.sel`). */
    fun selected(state: JsonObject): List<String> = list(prof(state)["sel"]).mapNotNull(ItemRules::text)

    /** `prof.hide`: „Ascunde” de pe card. */
    fun hidden(state: JsonObject): Boolean = Agenda.truthy(prof(state)["hide"])

    /** `profSugs`: (grup, tip) fără cele refuzate („Nu”) și fără cele care au deja un termen. shortcut: grupurile Control sunt deschise; etapa 6. */
    fun suggestions(state: JsonObject): List<Pair<String, String>> {
        val p = prof(state); val skip = list(p["skip"]).map(ItemRules::text)
        val have = list(state["items"]).filterIsInstance<JsonObject>().filterNot(Agenda::isEx).map { ItemRules.text(it["g"]) to ItemRules.text(it["t"]) }.toSet()
        return list(p["sel"]).flatMap { list(Config.table("psug")[ItemRules.text(it) ?: ""]) }
            .map { ItemRules.text((it as JsonArray)[0])!! to ItemRules.text(it[1])!! }.distinct().filter { (g, t) -> "$g:$t" !in skip && (g to t) !in have }
    }

    /** `profSave`. */
    fun select(state: JsonObject, keys: List<String>): JsonObject =
        saved(state, "sel" to JsonArray(keys.map(::JsonPrimitive)), "hide" to JsonPrimitive(false), base = mapOf("skip" to NONE))

    /** `profSkip`: „Nu” la o propunere. */
    fun skip(state: JsonObject, g: String, t: String): JsonObject =
        saved(state, "skip" to JsonArray(list(prof(state)["skip"]) + JsonPrimitive("$g:$t")), base = emptyMap())

    /** `profHide`. */
    fun hide(state: JsonObject): JsonObject = saved(state, "hide" to JsonPrimitive(true), base = mapOf("sel" to NONE, "skip" to NONE))

    /** `profAdd`: ciorna cu care se deschide formularul; data o alege omul, iar mașina o alege formularul. */
    fun draft(g: String, t: String): JsonObject {
        val rep = (ItemRules.XT[g] ?: if (g == "auto") ItemRules.AT else ItemRules.PT).firstOrNull { it.first == t }?.second ?: 0
        return JsonObject(mapOf("g" to JsonPrimitive(g), "t" to JsonPrimitive(t), "n" to JsonPrimitive(""), "d" to JsonPrimitive(""), "rep" to JsonPrimitive(rep),
            "note" to JsonPrimitive(""), "p" to JsonPrimitive(""), "auto" to JsonPrimitive(g == "per" && rep > 0)))
    }
}
