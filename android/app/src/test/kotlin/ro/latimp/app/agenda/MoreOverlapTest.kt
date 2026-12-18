package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ro.latimp.app.ui.LtTheme
import ro.latimp.app.ui.Shell
import ro.latimp.core.LtState

private val LONG = "Abonament foarte lung la serviciul de televiziune prin cablu și internet"
private val STATE = LtState.parse("""{"items":[
 {"id":"p1","g":"per","t":"prog","n":"$LONG","d":"2026-12-21"},
 {"id":"s1","g":"sub","t":"sub","n":"$LONG","p":40,"c":"m","d":"2026-12-22"}],"cars":[]}""")

/** „⋯” plutește peste card: la font mărit nu are voie să acopere text (titlu fără preț, titlu cu preț, etichete). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
class MoreOverlapTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun moreDoesNotCoverTextAtLargeFont() {
        rule.setContent { LtTheme { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { Shell(STATE, LocalDate.of(2026, 12, 16)) } } }
        for (id in listOf("p1", "s1")) {
            val more = rule.onNodeWithTag("more_$id").performScrollTo().fetchSemanticsNode().boundsInRoot
            val texts = rule.onAllNodes(SemanticsMatcher("text") { it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true).fetchSemanticsNodes()
            val hit = texts.filter { it.boundsInRoot.overlaps(more) }.map { it.config[SemanticsProperties.Text].joinToString() + it.boundsInRoot }
            assertTrue("„⋯” al cardului $id acoperă: $hit", hit.isEmpty())
        }
    }

    // Titlu scurt, fără preț: doar rândul cu eticheta și starea se poate lăsa sub „⋯”. Pentru orice lățime a rândului între (coloană − MORE_RESERVE) și coloană,
    // rândul ar încăpea pe o singură linie sub „⋯” fără rezervă; lățimea ecranului și fontul se parcurg ca fereastra aceea de 40 dp să fie nimerită.
    @Test fun moreDoesNotCoverTagRowOfShortTitle() {
        val short = LtState.parse("""{"items":[{"id":"p1","g":"per","t":"prog","n":"Dentist","d":"2026-12-21"}],"cars":[]}""")
        val w = mutableStateOf(232); val fs = mutableStateOf(1f)
        rule.setContent { LtTheme { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fs.value)) { Box(Modifier.width(w.value.dp)) { Shell(short, LocalDate.of(2026, 12, 16)) } } } }
        for (scale in listOf(0.8f, 0.9f, 1f)) for (width in 232..320 step 8) {
            rule.runOnIdle { fs.value = scale; w.value = width }
            val more = rule.onNodeWithTag("more_p1").performScrollTo().fetchSemanticsNode().boundsInRoot
            val texts = rule.onAllNodes(SemanticsMatcher("text") { it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true).fetchSemanticsNodes()
            val hit = texts.filter { it.boundsInRoot.overlaps(more) }.map { it.config[SemanticsProperties.Text].joinToString() + it.boundsInRoot }
            assertTrue("font $scale, lățime $width dp: „⋯” acoperă: $hit", hit.isEmpty())
        }
    }

    @Test fun zzDiag() {
        val short = LtState.parse("""{"items":[{"id":"p1","g":"per","t":"prog","n":"Dentist","d":"2026-12-21"}],"cars":[]}""")
        val out = StringBuilder()
        rule.setContent { LtTheme { Box(Modifier.width(320.dp)) { Shell(short, LocalDate.of(2026, 12, 16)) } } }
        val more = rule.onNodeWithTag("more_p1").performScrollTo().fetchSemanticsNode().boundsInRoot
        out.append("MORE $more\n")
        rule.onAllNodes(SemanticsMatcher("text") { it.config.contains(SemanticsProperties.Text) }, useUnmergedTree = true).fetchSemanticsNodes().forEach { out.append(it.config[SemanticsProperties.Text].joinToString() + " " + it.boundsInRoot + "\n") }
        throw AssertionError("DIAG\n$out")
    }
}
