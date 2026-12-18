package ro.latimp.app.edit

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.core.Actions
import ro.latimp.core.ItemRules
import ro.latimp.core.LtState
import ro.latimp.core.Saved

private val TODAY = LocalDate.of(2026, 12, 16)

/** Task 6 (2b2): „Calculează data ITP”, rovinieta, norma Euro, onomastici, buletinul vechi, notele TIP și linkurile oficiale din foaia de editare. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class EditSheetAutoTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class Out { var saved: JsonObject? = null; val car = mutableListOf<Triple<String, String, String>>(); val opened = mutableListOf<String>() }

    private fun s(v: String) = JsonPrimitive(v)
    private fun state(items: String = "[]", cars: String = """[{"id":"k1","n":"B 123 ABC"}]""") = LtState.parse("""{"items":$items,"cars":$cars}""")
    private fun with(d: JsonObject, vararg kv: Pair<String, JsonElement>) = JsonObject(d + kv)
    private fun autoDraft(t: String, vararg kv: Pair<String, JsonElement>) = with(ItemRules.draftNew("auto", t, TODAY), "car" to s("k1"), "n" to s("B 123 ABC"), "d" to s("2027-03-01"), *kv)

    private fun show(draft: JsonObject, st: JsonObject = state(), editing: Boolean = false): Out {
        val o = Out(); var n = 0
        val uri = object : UriHandler { override fun openUri(uri: String) { o.opened += uri } }
        rule.setContent {
            LtTheme { CompositionLocalProvider(LocalUriHandler provides uri) {
                EditSheet(st, draft, editing, TODAY, { o.saved = it }, null, {}, newId = { "u${++n}" }, onCarField = { ref, k, v -> o.car += Triple((ref as? JsonPrimitive)?.content ?: "", k, v) })
            } }
        }
        return o
    }

    private fun tap(text: String) { rule.onNodeWithText(text).performScrollTo().performClick() }
    private fun tapTag(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick() }
    private fun pick(text: String) { rule.onNodeWithText(text).performClick() }
    private fun afterToast() { rule.mainClock.advanceTimeBy(5_000) }
    private fun items(o: Out) = o.saved!!["items"]!!.jsonArray
    private fun item(o: Out) = items(o).single().jsonObject

    // ---- ITP ----

    @Test fun itpCalcFillsDateAndRep() {
        val o = show(autoDraft("itp", "fr" to s("2014-06-15")))
        rule.onNodeWithText("Prima înmatriculare (opțional)").assertExists()
        rule.onNodeWithTag("f_fr").performScrollTo().assertTextContains("2014-06-15")
        tap("Calculează data ITP")
        assertEquals("2027-06-15", Actions.itpCalc("2014-06-15", TODAY, ro.latimp.core.Config.rl(null)))
        rule.onNodeWithTag("f_d").performScrollTo().assertTextContains("2027-06-15")
        rule.onNodeWithTag("f_rep").performScrollTo().assertTextContains("12 luni")
        rule.onNodeWithText("Data calculată: 15 iun.. Verific-o pe ultima fișă ITP.").assertExists()  // două puncte, ca pe site: nice() are punct, iar propoziția are încă unul
        afterToast(); tap("Salvează")
        val x = item(o)
        assertEquals(s("2027-06-15"), x["d"]); assertEquals(JsonPrimitive(12), x["rep"]); assertEquals(s("2014-06-15"), x["fr"])
    }

    @Test fun youngCarRepeatsEvery24Months() {
        val o = show(autoDraft("itp", "fr" to s("2023-12-20"), "rep" to JsonPrimitive(0)))
        tap("Calculează data ITP")
        rule.onNodeWithTag("f_d").performScrollTo().assertTextContains("2026-12-20")
        afterToast(); tap("Salvează")
        assertEquals(JsonPrimitive(24), item(o)["rep"])
    }

    @Test fun itpWithoutDateShowsSiteMessage() {
        val o = show(autoDraft("itp"))
        tap("Calculează data ITP")
        rule.onNodeWithText("Alege data primei înmatriculări").assertExists()
        rule.onNodeWithTag("f_d").performScrollTo().assertTextContains("2027-03-01")
        assertTrue(o.car.isEmpty())
    }

    @Test fun firstRegSavedOnCar() {
        val o = show(autoDraft("itp", "fr" to s("2014-06-15")))
        tap("Calculează data ITP")
        assertEquals(listOf(Triple("k1", "fr", "2014-06-15")), o.car)  // `k.fr=v;save()` pe site: scris pe mașină imediat
        afterToast(); tap("Salvează")
        assertEquals(s("2014-06-15"), o.saved!!["cars"]!!.jsonArray.single().jsonObject["fr"])  // și la salvare, ca `saveItem` din q8a
    }

    @Test fun firstRegOfNewCarOnlyOnItem() {
        val o = show(with(autoDraft("itp", "fr" to s("2014-06-15")), "car" to s("new"), "n" to s("Logan")))
        tap("Calculează data ITP")
        assertTrue(o.car.isEmpty())  // `carOf(cur)` nu găsește nicio mașină
        afterToast(); tap("Salvează")
        assertEquals(s("2014-06-15"), o.saved!!["cars"]!!.jsonArray.last().jsonObject["fr"])
    }

    @Test fun firstRegShownFromCarButNotCopiedToItem() {
        val o = show(autoDraft("itp"), state(cars = """[{"id":"k1","n":"B 123 ABC","fr":"2014-06-15"}]"""))
        rule.onNodeWithTag("f_fr").performScrollTo().assertTextContains("2014-06-15")
        tap("Salvează")
        assertNull(item(o)["fr"])  // opțiune deliberată: o salvare fără atingeri nu schimbă elementul (site-ul ar scrie fr pe element)
    }

    @Test fun frHiddenOutsideItp() {
        show(autoDraft("rca"))
        rule.onNodeWithTag("f_fr").assertDoesNotExist()
        rule.onNodeWithTag("f_dur").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "en") fun itpStringsInEnglish() {
        show(autoDraft("itp", "fr" to s("2014-06-15")))
        rule.onNodeWithText("First registration (optional)").assertExists()
        rule.onNodeWithText("This follows the general rule. The date on your inspection sheet comes first: you can correct it any time.").assertExists()
        tap("Work out the inspection date")
        rule.onNodeWithText("Worked-out date: Jun 15. Check it against your last inspection sheet.").assertExists()
    }

    @Test @Config(qualifiers = "en") fun itpWithoutDateMessageInEnglish() {
        show(autoDraft("itp"))
        tap("Work out the inspection date")
        rule.onNodeWithText("Pick the first registration date").assertExists()
    }

    // ---- rovinieta și norma Euro ----

    @Test fun rovinietaDurationSetsDateAndRepeat() {
        val o = show(autoDraft("rov", "rep" to JsonPrimitive(12)))
        rule.onNodeWithText("Durata rovinietei").assertExists()
        rule.onNodeWithTag("f_dur").performScrollTo().assertTextContains("Aleg eu data").assertHeightIsAtLeast(48.dp)
        tapTag("f_dur"); pick("30 de zile")
        rule.onNodeWithTag("f_d").performScrollTo().assertTextContains("2027-01-15")  // azi + 30 de zile, pentru un termen nou
        rule.onNodeWithTag("f_rep").performScrollTo().assertTextContains("Nu se repetă")
        tap("Salvează")
        val x = item(o)
        assertEquals(JsonPrimitive(30), x["dur"]); assertEquals(JsonPrimitive(0), x["rep"]); assertEquals(s("2027-01-15"), x["d"])
    }

    @Test fun rovinietaYearlyKeepsDateAndRepeatsYearly() {
        val o = show(autoDraft("rov", "rep" to JsonPrimitive(0)))
        tapTag("f_dur"); pick("12 luni")
        rule.onNodeWithTag("f_d").performScrollTo().assertTextContains("2027-03-01")
        tap("Salvează")
        assertEquals(JsonPrimitive(12), item(o)["rep"]); assertEquals(JsonPrimitive(365), item(o)["dur"])
    }

    @Test fun euroPickSavedOnCarAndPriceNoteShown() {
        val o = show(autoDraft("rov"))
        rule.onNodeWithText("Norma Euro a mașinii").assertExists()
        rule.onNodeWithTag("f_eu").performScrollTo().assertTextContains("Nu știu").assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText("Pentru 12 luni", substring = true).assertDoesNotExist()
        tapTag("f_eu"); pick("Euro 6")
        assertEquals(listOf(Triple("k1", "eu", "e6")), o.car)  // `euSet`: scris pe mașină imediat
        rule.onNodeWithTag("f_eu").assertTextContains("Euro 6")
        rule.onNodeWithText("Pentru 12 luni: 254 lei (tariful din 1 octombrie 2026). Site-urile neoficiale cer mai mult.", substring = true).assertExists()
        rule.onNodeWithText("Din 1 octombrie 2026 prețul rovinietei depinde de norma Euro.", substring = true).assertExists()
    }

    @Test fun euroAndPriceForShortDuration() {
        show(autoDraft("rov", "dur" to JsonPrimitive(30)), state(cars = """[{"id":"k1","n":"B 123 ABC","eu":"e45"}]"""))
        rule.onNodeWithTag("f_eu").performScrollTo().assertTextContains("Euro 4 sau 5")
        rule.onNodeWithTag("f_dur").assertTextContains("30 de zile")
        rule.onNodeWithText("Pentru 30 de zile: 55 lei (tariful din 1 octombrie 2026).", substring = true).assertExists()
    }

    @Test fun euroNormListIsTheSites() {
        show(autoDraft("rov"))
        tapTag("f_eu")
        listOf("Electrică", "Euro 6", "Euro 4 sau 5", "Euro 3 sau mai veche").forEach { rule.onNodeWithText(it).assertExists() }
    }

    @Test @Config(qualifiers = "en") fun rovinietaStringsInEnglish() {
        show(autoDraft("rov"), state(cars = """[{"id":"k1","n":"B 123 ABC","eu":"e6"}]"""))
        rule.onNodeWithText("Vignette duration").assertExists()
        rule.onNodeWithText("Car's Euro standard").assertExists()
        rule.onNodeWithTag("f_dur").performScrollTo().assertTextContains("I'll pick the date")
        rule.onNodeWithText("Since 1 October 2026 the vignette price depends on the Euro standard.", substring = true).assertExists()
        rule.onNodeWithText("For 12 months: 254 lei (tariff from 1 October 2026). Unofficial sites charge more.", substring = true).assertExists()
        tapTag("f_eu"); listOf("I don't know", "Electric", "Euro 4 or 5", "Euro 3 or older").forEach { rule.onNodeWithText(it).assertExists() }
    }

    // ---- onomastici ----

    @Test fun saintPickFillsDateRepeatAndName() {
        val o = show(ItemRules.draftNew("per", "onom", TODAY))
        rule.onNodeWithText("Sfântul (opțional)").assertExists()
        rule.onNodeWithText("Doar sărbătorile cu dată fixă. Pentru celelalte, alege data de mai jos.").assertExists()
        rule.onNodeWithTag("f_on").performScrollTo().assertTextContains("Aleg eu data").assertHeightIsAtLeast(48.dp)
        tapTag("f_on"); pick("Ștefan, 27 dec.")
        rule.onNodeWithTag("f_d").performScrollTo().assertTextContains("2026-12-27")
        rule.onNodeWithTag("f_n").performScrollTo().assertTextContains("Ștefan")
        tap("Salvează")
        val x = item(o)
        assertEquals(s("2026-12-27"), x["d"]); assertEquals(JsonPrimitive(12), x["rep"]); assertEquals(JsonPrimitive(true), x["auto"]); assertEquals(s("Ștefan"), x["n"])
    }

    @Test fun saintAlreadyPassedMovesToNextYear() {
        val o = show(with(ItemRules.draftNew("per", "onom", TODAY), "n" to s("Ionel")))
        tapTag("f_on"); pick("Vasile, 1 ian.")
        rule.onNodeWithTag("f_d").performScrollTo().assertTextContains("2027-01-01")
        tap("Salvează")
        assertEquals(s("Ionel"), item(o)["n"])  // numele scris nu se schimbă
    }

    @Test fun saintListHasAllSixteen() {
        show(ItemRules.draftNew("per", "onom", TODAY))
        tapTag("f_on")
        assertEquals(16, ro.latimp.core.Config.onom.size)
        listOf("Ion, Ioan, Ioana, 7 ian.", "Gheorghe, Georgiana, 23 apr.", "Nicolae, 6 dec.").forEach { rule.onNodeWithText(it).assertExists() }
    }

    @Test fun saintHiddenForOtherPersonalTypes() {
        show(ItemRules.draftNew("per", "zi", TODAY))
        rule.onNodeWithTag("f_on").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "en") fun saintStringsInEnglish() {
        show(ItemRules.draftNew("per", "onom", TODAY))
        rule.onNodeWithText("Saint (optional)").assertExists()
        rule.onNodeWithText("Only fixed-date feasts. For others, pick the date below.").assertExists()
        rule.onNodeWithTag("f_on").performScrollTo().assertTextContains("I'll pick the date")
    }

    // ---- buletin vechi ----

    @Test fun oldIdCheckboxShowsNoteAndSaves() {
        val o = show(with(ItemRules.draftNew("doc", "ci", TODAY), "d" to s("2027-05-01")))
        rule.onNodeWithTag("f_old").performScrollTo().assertHeightIsAtLeast(48.dp).assertIsOff()
        rule.onNodeWithText("Rămâne valabil până la data de pe el, dar cel mult până la 3 august 2031. Îți amintim din timp.").assertDoesNotExist()
        tapTag("f_old")
        rule.onNodeWithTag("f_old").assertIsOn()
        rule.onNodeWithText("Rămâne valabil până la data de pe el, dar cel mult până la 3 august 2031. Îți amintim din timp.").assertExists()
        tap("Salvează")
        assertEquals(JsonPrimitive(true), item(o)["old"])
    }

    @Test fun oldIdUntickRemovesFlag() {
        val st = (ItemRules.save(state(), with(ItemRules.draftNew("doc", "ci", TODAY), "d" to s("2027-05-01"), "old" to JsonPrimitive(true)), TODAY) { "i1" } as Saved.Ok).state
        val o = show(ItemRules.draftEdit(st, "i1")!!, st, editing = true)
        rule.onNodeWithTag("f_old").performScrollTo().assertIsOn()
        tapTag("f_old")
        tap("Salvează")
        assertNull(item(o)["old"])
    }

    @Test fun oldIdOnlyForIdentityCard() {
        show(with(ItemRules.draftNew("doc", "pas", TODAY), "d" to s("2027-05-01")))
        rule.onNodeWithTag("f_old").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "en") fun oldIdStringsInEnglish() {
        show(with(ItemRules.draftNew("doc", "ci", TODAY), "d" to s("2027-05-01"), "old" to JsonPrimitive(true)))
        rule.onNodeWithText("I have an old ID card without a chip").assertExists()
        rule.onNodeWithText("It stays valid until the date on it, but no later than 3 August 2031. We'll remind you in time.").assertExists()
    }

    // ---- notele TIP ----

    @Test fun tipNotesUnderTheFields() {
        show(with(ItemRules.draftNew("casa", "cen", TODAY), "d" to s("2027-05-01")))
        rule.onNodeWithText("De obicei, verificarea centralei se face la 2 ani, de o firmă autorizată. Intervalul exact e în contractul de service.").assertExists()
    }

    @Test fun tipFromRulesOverridesForTaxes() {
        show(with(ItemRules.draftNew("fis", "imp", TODAY), "d" to s("2027-03-31")))
        rule.onNodeWithText("Impozitul local se plătește în două rate: 31 martie și 30 septembrie. Plătit integral până la 31 martie, primăria poate da o reducere de până la 10%.").assertExists()
    }

    @Test fun noTipForTypesWithoutOne() {
        show(with(ItemRules.draftNew("casa", "xc", TODAY), "d" to s("2027-05-01")))
        rule.onAllNodesWithText("verificarea", substring = true).assertCountEquals(0)
    }

    @Test fun tipNotShownOnAutoOrPersonal() {
        show(autoDraft("itp"))
        rule.onNodeWithText("Când ITP-ul expiră", substring = true).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "en") fun tipNotesInEnglish() {
        show(with(ItemRules.draftNew("casa", "cen", TODAY), "d" to s("2027-05-01")))
        rule.onNodeWithText("The boiler is usually checked every 2 years by an authorised company. The exact interval is in the service contract.").assertExists()
    }

    @Test @Config(qualifiers = "en") fun passportTipInEnglish() {
        show(with(ItemRules.draftNew("doc", "pas", TODAY), "d" to s("2027-05-01")))
        rule.onNodeWithText("For a passport, set a reminder 1–2 months ahead: booking an appointment can take a while.").assertExists()
    }

    // ---- linkuri oficiale ----

    @Test fun officialLinkInSheetOpensInBrowser() {
        val o = show(autoDraft("rca"))
        rule.onNodeWithText("Verifică RCA pe AIDA").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("https://www.aida.info.ro"), o.opened)
    }

    @Test fun officialLinkForTaxes() {
        val o = show(with(ItemRules.draftNew("fis", "imp", TODAY), "d" to s("2027-03-31")))
        rule.onNodeWithText("Plătește pe ghiseul.ro").performScrollTo().performClick()
        assertEquals(listOf("https://www.ghiseul.ro"), o.opened)
    }

    @Test fun noOfficialLinkOnExamples() {
        show(with(autoDraft("rca"), "ex" to JsonPrimitive(true)))
        rule.onNodeWithText("Verifică RCA pe AIDA").assertDoesNotExist()
    }

    @Test fun noOfficialLinkForTypesWithoutOne() {
        show(with(ItemRules.draftNew("per", "zi", TODAY), "n" to s("Ana"), "d" to s("2027-05-01")))
        rule.onNodeWithText("Verifică RCA pe AIDA").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "en") fun officialLinkInEnglish() {
        show(autoDraft("rca"))
        rule.onNodeWithText("Check car insurance on AIDA").assertExists()
    }

    // ---- o salvare fără atingeri nu schimbă nimic ----

    private fun untouched(st: JsonObject, id: String) {
        val o = show(ItemRules.draftEdit(st, id)!!, st, editing = true)
        tap("Salvează")
        assertEquals(st["items"], o.saved!!["items"]); assertEquals(st["cars"], o.saved!!["cars"])
    }

    private fun built(vararg drafts: JsonObject, cars: String = """[{"id":"k1","n":"B 123 ABC","fr":"2014-06-15","eu":"e6"}]"""): JsonObject {
        var st = state(cars = cars); var n = 0
        drafts.forEach { st = (ItemRules.save(st, it, TODAY) { "i${++n}" } as Saved.Ok).state }
        return st
    }

    @Test fun untouchedItpWithFirstRegKeepsItem() = untouched(built(autoDraft("itp", "fr" to s("2014-06-15"), "rep" to JsonPrimitive(12))), "i1")
    @Test fun untouchedItpWithoutFirstRegKeepsItem() = untouched(built(autoDraft("itp", "rep" to JsonPrimitive(24))), "i1")
    @Test fun untouchedRovinietaKeepsItem() = untouched(built(autoDraft("rov", "dur" to JsonPrimitive(30), "rep" to JsonPrimitive(0))), "i1")
    @Test fun untouchedYearlyRovinietaKeepsItem() = untouched(built(autoDraft("rov", "rep" to JsonPrimitive(12))), "i1")
    @Test fun untouchedIdCardKeepsItem() = untouched(built(with(ItemRules.draftNew("doc", "ci", TODAY), "d" to s("2027-05-01"), "old" to JsonPrimitive(true))), "i1")
    @Test fun untouchedIdCardWithoutFlagKeepsItem() = untouched(built(with(ItemRules.draftNew("doc", "ci", TODAY), "d" to s("2027-05-01"))), "i1")
    @Test fun untouchedSaintKeepsItem() = untouched(built(with(ItemRules.draftNew("per", "onom", TODAY), "n" to s("Ștefan"), "d" to s("2026-12-27"), "rep" to JsonPrimitive(12))), "i1")
    @Test fun untouchedBoilerKeepsItem() = untouched(built(with(ItemRules.draftNew("casa", "cen", TODAY), "d" to s("2027-05-01"))), "i1")
}
