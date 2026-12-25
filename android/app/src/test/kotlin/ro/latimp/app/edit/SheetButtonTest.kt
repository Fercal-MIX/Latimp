package ro.latimp.app.edit

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ro.latimp.app.ui.LtTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ro")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetButtonTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // `.btn:disabled{opacity:.6}`: tot butonul pălește, nu doar textul; altfel cel verde pare că merge.
    @Test fun disabledButtonFadesWhole() {
        rule.setContent { LtTheme { Column {
            SheetButton("Pornit", primary = true, modifier = Modifier.testTag("on")) {}
            SheetButton("Oprit", primary = true, enabled = false, modifier = Modifier.testTag("off")) {}
        } } }
        fun fill(tag: String) = rule.onNodeWithTag(tag).captureToImage().toPixelMap().let { it[it.width / 2, 4] }
        assertNotEquals(fill("on"), fill("off"))
    }
}
