package ro.latimp.app

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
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

    // O scriere eșuată trăiește doar în memorie + marcajul „dirty”: rotirea/schimbarea temei recreează activitatea și nu are voie să le piardă.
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
