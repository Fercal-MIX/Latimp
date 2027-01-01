package ro.latimp.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** Regulile de sincronizare din `q7s.html` (`sbUp`, `sbCmp`, `merge3`, `sbPull`, `realN`), fără rețea și fără disc. */
object Sync {
    // chei doar ale acestui telefon: nu contează ca schimbare
    private val LOCAL = setOf("at", "nl", "acct", "fam")

    /** Ultima versiune sincronizată: numărul ei de pe server și agenda de atunci. */
    data class Base(val rev: Long, val s: JsonObject?)
    data class Pulled(val state: JsonObject, val base: Base, val push: Boolean)

    /** Ce pleacă pe server: fără `fam` (codul familiei este cheia de criptare). */
    fun up(state: JsonObject): JsonObject = JsonObject(state - "fam")

    /** Exemplele nu contează: pe telefon ies la încărcare, dar baza salvată de o versiune veche și contul le pot avea încă. */
    fun same(a: JsonObject?, b: JsonObject?): Boolean = eq(compared(a), compared(b))

    private fun compared(o: JsonObject?) = LtState.withoutExamples(JsonObject(o.orEmpty() - LOCAL))

    /** Unire în trei: o cheie schimbată aici câștigă; listele cu `id` se unesc element cu element. */
    fun merge(base: JsonObject?, local: JsonObject, remote: JsonObject): JsonObject = JsonObject(buildMap {
        for (k in local.keys + remote.keys) {
            val l = local[k]
            val r = remote[k]
            val b = base?.get(k)
            val v = when {
                k in LOCAL -> l
                ided(l) && ided(r) -> {
                    val bm = if (ided(b)) byId(b) else emptyMap()
                    val lm = byId(l)
                    val rm = byId(r)
                    JsonArray((rm.keys + lm.keys).mapNotNull { if (eq(lm[it], bm[it])) rm[it] else if (eq(rm[it], bm[it])) lm[it] else withDocs(bm[it], lm[it], rm[it]) })
                }
                else -> if (!eq(l, b)) l else r
            }
            if (v != null) put(k, v)
        }
    })

    /** Abatere de la site, unde versiunea care câștigă îl ia pe `att` cu ea: un document atașat pe celălalt telefon ar dispărea din termen, iar fișierul ar rămâne pe server. */
    private fun withDocs(b: JsonElement?, l: JsonElement?, r: JsonElement?): JsonElement? {
        fun docs(x: JsonElement?) = ((x as? JsonObject)?.get("att") as? JsonArray).orEmpty()
        fun id(d: JsonElement) = (d as? JsonObject)?.get("id")
        if (l !is JsonObject || r !is JsonObject) return l
        val here = docs(l).map(::id); val there = docs(r).map(::id); val before = docs(b).map(::id)
        val att = docs(l).filter { id(it) == null || id(it) in there || id(it) !in before } + docs(r).filter { id(it) != null && id(it) !in here && id(it) !in before }
        return if (att == docs(l)) l else JsonObject(l + ("att" to JsonArray(att)))
    }

    /** Termenele reale, fără cele de exemplu (`ex`). */
    fun realCount(state: JsonObject?): Int =
        (state?.get("items") as? JsonArray)?.count { LtState.isFalsy((it as? JsonObject)?.get("ex")) } ?: 0

    /** Rândul din cont a ajuns pe telefon; `null` când are versiunea deja sincronizată. */
    fun pulled(local: JsonObject, base: Base, rev: Long, remote: JsonObject, now: Long): Pulled? {
        if (rev == base.rev) return null
        val theirs = keepReal(local, remote)
        val mine = theirs != remote || !same(local, base.s)
        val acct = local["acct"]
        // Exemplele ies din toate trei înainte de unire. Rămase în bază, lipsa lor de aici ar părea o ștergere, iar un exemplu devenit termen adevărat pe alt telefon (cu același id) s-ar pierde.
        val clean = LtState::withoutExamples
        val state = JsonObject(buildMap {
            putAll(LtState.migrate(if (mine) merge(base.s?.let(clean), clean(local), clean(theirs)) else remote))
            if (acct != null && !LtState.isFalsy(acct)) put("acct", acct)
            put("fam", local["fam"]?.takeUnless(LtState::isFalsy) ?: JsonNull)
            if (mine) put("at", JsonPrimitive(now))
        })
        // cu schimbări locale, baza e ce are serverul, ca ele să rămână „de trimis”
        val stored = if (!mine) state else LtState.migrate(remote).let { JsonObject(if (acct == null) it - "acct" else it + ("acct" to acct)) }
        return Pulled(state, Base(rev, stored), mine)
    }

    /** Un telefon rămas pe site-ul 1.41 poate trimite exemplul lui peste termenul adevărat făcut din el (același id): rămâne termenul de aici și pleacă înapoi în cont. */
    private fun keepReal(local: JsonObject, remote: JsonObject): JsonObject {
        val items = remote["items"] as? JsonArray ?: return remote
        val real = (LtState.withoutExamples(local)["items"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter { ItemRules.text(it["id"]) != null }.associateBy { it["id"] }
        return JsonObject(remote + ("items" to JsonArray(items.map { e -> if (e is JsonObject && Agenda.isEx(e)) real[e["id"]] ?: e else e })))
    }

    private fun ided(e: JsonElement?): Boolean =
        e is JsonArray && e.all { val id = (it as? JsonObject)?.get("id"); id != null && id !is JsonNull }

    private fun byId(e: JsonElement?): Map<JsonElement, JsonElement> =
        (e as JsonArray).associateBy { (it as JsonObject).getValue("id") }

    // Egalitate pe valori: ordinea cheilor nu contează (jsonb le reordonează), iar 12 și 12.0 sunt același număr.
    // O valoare lipsă e egală cu null doar la vârf, ca `JSON.stringify(x === undefined ? null : x)`.
    private fun eq(a: JsonElement?, b: JsonElement?): Boolean {
        val x = a ?: JsonNull
        val y = b ?: JsonNull
        return when {
            x is JsonObject && y is JsonObject -> x.keys == y.keys && x.keys.all { eq(x[it], y[it]) }
            x is JsonArray && y is JsonArray -> x.size == y.size && x.indices.all { eq(x[it], y[it]) }
            x is JsonPrimitive && y is JsonPrimitive && !x.isString && !y.isString ->
                x.doubleOrNull?.let { it == y.doubleOrNull } ?: (x == y)
            else -> x == y
        }
    }
}
