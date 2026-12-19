package ro.latimp.app.agenda

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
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
 {"id":"s1","g":"sub","t":"sub","n":"$LONG","p":40,"c":"m","d":"2026-12-22"},
 {"id":"a1","g":"auto","t":"ulei","n":"$LONG","d":"2027-05-01","rep":12},
 {"id":"f1","g":"fac","t":"cur","n":"$LONG","p":230,"d":"2027-05-02"},
 {"id":"c2","g":"per","t":"zi","n":"$LONG","d":"2026-12-17","rep":12,"auto":true}],"cars":[]}""")

/** „⋯” plutește peste card: la font mărit nu are voie să acopere text (titlu fără preț, titlu cu preț, etichete). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro-w360dp-h2400dp") // bara plutește peste conținut (performScrollTo duce cardul la marginea ecranului, sub bară): ecran destul de înalt ca nimic să nu aibă nevoie de derulare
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

    // Robolectric nu măsoară textul real (nodurile text sunt aproape fără lățime), deci verificarea de mai sus nu prinde lipsa rezervei. Aici se verifică containerele,
    // titlul fără preț ia toată lățimea coloanei și se oprește înaintea „⋯” (oricât s-ar rupe textul); fără MORE_RESERVE ajunge până la marginea coloanei (dovedit: cu MORE_RESERVE = 0 testul pică).
    @Test fun titleAndTagRowStopBeforeMore() {
        val fs = mutableStateOf(1f)
        rule.setContent { LtTheme { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fs.value)) { Shell(STATE, LocalDate.of(2026, 12, 16)) } } }
        for (scale in listOf(1f, 2f)) {
            rule.runOnIdle { fs.value = scale }
            for (id in listOf("p1", "s1")) {
                val more = rule.onNodeWithTag("more_$id").performScrollTo().fetchSemanticsNode().boundsInRoot
                val tagRow = rule.onNodeWithTag("meta_$id", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue("font $scale: rândul etichetelor cardului $id intră sub „⋯”: $tagRow vs $more", tagRow.right <= more.left)
            }
            val title = rule.onNodeWithTag("title_p1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("font $scale: titlul fără preț intră sub „⋯”", title.right <= rule.onNodeWithTag("more_p1").fetchSemanticsNode().boundsInRoot.left)
        }
    }

    // Butonul principal („Gata”, „Am reînnoit”, „Am plătit”) stă în același rând cu „⋯”: nu se ating, nu iese din card, nici la font mărit; ținta e de cel puțin 48 dp.
    // c2: „Am sărbătorit” / „Celebrated”, cel mai lung buton principal
    private fun primaryNeverTouchesMore() {
        val fs = mutableStateOf(1f)
        var dp = 1f
        rule.setContent { LtTheme { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fs.value)) { dp = LocalDensity.current.density; Shell(STATE, LocalDate.of(2026, 12, 16)) } } }
        for (scale in listOf(1f, 2f)) {
            rule.runOnIdle { fs.value = scale }
            for (id in listOf("p1", "s1", "a1", "f1", "c2")) {
                val more = rule.onNodeWithTag("more_$id").performScrollTo().fetchSemanticsNode().boundsInRoot
                val act = rule.onNodeWithTag("act_$id").fetchSemanticsNode().boundsInRoot
                val card = rule.onNodeWithTag("card_$id", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue("font $scale: butonul principal al cardului $id atinge „⋯”: $act vs $more", !act.overlaps(more) && act.right <= more.left)
                assertTrue("font $scale: butonul principal al cardului $id iese din card: $act vs $card", act.left >= card.left && act.right <= card.right && act.bottom <= card.bottom)
                assertTrue("font $scale: ținta butonului $id sub 48 dp: $act", act.width >= 48 * dp - 1 && act.height >= 48 * dp - 1)
            }
        }
    }

    @Test fun noOverlapWithPrimaryButton() = primaryNeverTouchesMore()

    @Test @Config(sdk = [35], qualifiers = "en-w360dp-h2400dp") fun noOverlapWithPrimaryButtonEnglish() = primaryNeverTouchesMore()
}
