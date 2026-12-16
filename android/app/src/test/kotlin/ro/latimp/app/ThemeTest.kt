package ro.latimp.app

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ro.latimp.app.ui.LtDark
import ro.latimp.app.ui.Jakarta
import ro.latimp.app.ui.LtLight
import ro.latimp.app.ui.LtTypography

class ThemeTest {
    private fun slots(s: ColorScheme) = listOf(
        s.primary, s.onPrimary, s.primaryContainer, s.onPrimaryContainer, s.inversePrimary,
        s.secondary, s.onSecondary, s.secondaryContainer, s.onSecondaryContainer,
        s.tertiary, s.onTertiary, s.tertiaryContainer, s.onTertiaryContainer,
        s.background, s.onBackground, s.surface, s.onSurface, s.surfaceVariant, s.onSurfaceVariant,
        s.surfaceTint, s.inverseSurface, s.inverseOnSurface, s.error, s.onError, s.errorContainer, s.onErrorContainer,
        s.outline, s.outlineVariant, s.scrim, s.surfaceBright, s.surfaceDim,
        s.surfaceContainerLowest, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest,
    )

    @Test fun noSlotKeepsMaterialBaseline() {
        for ((mine, base) in listOf(LtLight to lightColorScheme(), LtDark to darkColorScheme())) {
            slots(mine).zip(slots(base)).forEachIndexed { i, (a, b) -> if (a != Color.White) assertNotEquals("slot $i", b, a) }  // alb pur = jetonul --on/--card al site-ului, identic cu baza Material
        }
    }

    @Test fun matchesSiteTokens() {
        assertEquals(Color(0xFFF4F2EA), LtLight.background)
        assertEquals(Color(0xFF17664A), LtLight.primary)
        assertEquals(Color(0xFF0E110B), LtDark.background)
        assertEquals(Color(0xFF74D3A3), LtDark.primary)
        assertEquals(Color(0xFF181C13), LtDark.surfaceContainer)
    }

    @Test fun typographyUsesJakarta() = with(LtTypography) {
        listOf(displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall, titleLarge, titleMedium, titleSmall,
            bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall).forEach { assertEquals(Jakarta, it.fontFamily) }
    }
}
