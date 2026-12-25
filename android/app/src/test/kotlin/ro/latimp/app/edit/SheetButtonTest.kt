package ro.latimp.app.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        rule.setContent { LtTheme { Column(Modifier.background(Color.White)) {
            SheetButton("Pornit", primary = true, modifier = Modifier.testTag("on")) {}
            SheetButton("Oprit", primary = true, enabled = false, modifier = Modifier.testTag("off")) {}
        } } }
        val shot = rule.runOnIdle { rule.activity.window.decorView.let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } } }
        fun fill(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.let { shot.getColor(it.center.x.toInt(), it.top.toInt() + 4) }.let { listOf(it.red(), it.green(), it.blue()) }
        val on = fill("on")
        assertTrue("butonul pornit e plin: $on", on[0] < 0.5f)
        on.zip(fill("off")).forEach { (a, b) -> assertEquals(0.6f * a + 0.4f, b, 0.02f) } // pe alb
    }
}
