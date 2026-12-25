package ro.latimp.app

import android.content.pm.ActivityInfo
import android.graphics.drawable.ColorDrawable
import android.view.Window
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import ro.latimp.app.data.StateStore

private class FlakyStore(dir: File) : StateStore(dir) {
    var fail = true
    var saved: JsonObject? = null
    override fun save(s: JsonObject) { if (fail) throw IOException("disc plin"); saved = s; super.save(s) }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityTest {
    private val store by lazy { FlakyStore(RuntimeEnvironment.getApplication().filesDir) }
    @get:Rule val rule = run { AppCore.storeFor = { _ -> store }; AppCore.supaUrl = "http://127.0.0.1:1"; createAndroidComposeRule<MainActivity>() }
    @After fun reset() { AppCore.storeFor = { StateStore(it) }; AppCore.supaUrl = BuildConfig.SB_URL }

    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]

    // Două copii ale ecranului ar însemna două conectări în lucru peste aceeași sesiune.
    @Test fun onlyOneMainScreen() {
        val a = rule.activity
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, a.packageManager.getActivityInfo(a.componentName, 0).launchMode)
    }

    // O scriere eșuată trăiește doar în memorie + marcajul „dirty”: ecranul refăcut (limba, mărimea textului) nu are voie să le piardă.
    @Test fun failedWriteSurvivesActivityRecreate() {
        rule.waitUntil(5000) { vm().loaded.value }
        val s = vm().app.state.value
        vm().app.update { JsonObject(s + ("items" to JsonArray(listOf(JsonObject(mapOf("id" to JsonPrimitive("n1"), "n" to JsonPrimitive("Netflix"))))))) }
        assertEquals(1, vm().app.saveFailed.value)
        rule.activityRule.scenario.recreate()
        val items = vm().app.state.value["items"] as JsonArray
        assertEquals(1, items.size)
        store.fail = false
        vm().app.onResume(LocalDate.now())
        assertTrue(store.saved!!["items"].toString().contains("Netflix"))
    }

    // Formularul deschis ține ce s-a scris doar în ecran: rotirea, ecranul împărțit și tema nu îl refac.
    @Test fun rotationKeepsTypedForm() {
        rule.waitUntil(5000) { vm().loaded.value }
        val a = rule.activity
        rule.onNodeWithContentDescription(a.getString(R.string.add_a_date)).performClick()
        rule.onNodeWithTag("add_sub").performClick()
        rule.onNodeWithTag("f_n").performTextReplacement("Cinema")
        val sheet = ShadowDialog.getLatestDialog().window!!
        fun lightBars(w: Window) = WindowCompat.getInsetsController(w, w.decorView).run { listOf(isAppearanceLightStatusBars, isAppearanceLightNavigationBars) }.distinct().single()
        fun look(light: Boolean, paper: Long) {
            assertEquals("barele ecranului", light, lightBars(a.window)); assertEquals("barele foii", light, lightBars(sheet))
            assertEquals("fundalul ferestrei", paper.toInt(), (a.window.decorView.background as ColorDrawable).color)
        }
        look(light = true, 0xFFF4F2EA)
        for (change in listOf("+land", "+w500dp-h400dp", "+night", "+keysexposed-qwerty", "+notnight")) {
            RuntimeEnvironment.setQualifiers(change); rule.waitForIdle()
            assertSame(change, a, rule.activity)
            rule.onNodeWithTag("f_n").assertTextContains("Cinema")
            if (change.endsWith("night")) look(light = change == "+notnight", if (change == "+notnight") 0xFFF4F2EA else 0xFF0E110B)
        }
    }

    private fun failure() = rule.onNode(hasText(rule.activity.getString(R.string.save_failed)) and hasAnyAncestor(hasTestTag("island")), useUnmergedTree = true)
    private fun failOnce() {
        rule.waitUntil(5000) { vm().loaded.value }
        vm().app.update { JsonObject(it + ("items" to JsonArray(emptyList()))) }
        rule.waitForIdle(); failure().assertExists()
    }

    // Numărul eșecurilor trăiește cât procesul: ecranul redeschis nu anunță din nou ce s-a salvat între timp.
    @Test fun resolvedFailureIsNotAnnouncedOnReopen() {
        failOnce()
        store.fail = false; vm().app.onResume(LocalDate.now())
        rule.activityRule.scenario.recreate()
        rule.waitForIdle(); failure().assertDoesNotExist()
    }

    @Test fun unresolvedFailureIsAnnouncedOnReopen() {
        failOnce()
        rule.activityRule.scenario.recreate()
        rule.waitForIdle(); failure().assertExists()
    }
}
