package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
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
}
