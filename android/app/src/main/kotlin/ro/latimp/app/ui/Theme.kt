package ro.latimp.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ro.latimp.app.R

// Jetoanele CSS din src/parts/q1.html (rândurile 5-9): --bg --card --tx --mu --ln --a1 --a2 --on --bd --wn --ok.
private class Tokens(
    val bg: Long, val card: Long, val tx: Long, val mu: Long, val ln: Long,
    val a1: Long, val a2: Long, val on: Long, val bd: Long, val wn: Long,
)

private val LightTokens = Tokens(0xFFF4F2EA, 0xFFFFFFFF, 0xFF1B1F16, 0xFF646A58, 0xFFE4E0D1, 0xFF17664A, 0xFFB03D0B, 0xFFFFFFFF, 0xFFC8261F, 0xFFA35400)
private val DarkTokens = Tokens(0xFF0E110B, 0xFF181C13, 0xFFF0F1E8, 0xFFA4A995, 0xFF272B1F, 0xFF74D3A3, 0xFFF29A6E, 0xFF0E110B, 0xFFFF7B72, 0xFFF2A950)

private fun c(v: Long) = Color(v)
// Fundalul pastilei/containerului: accentul peste card, ca stratul translucid de pe site.
private fun tint(card: Long, accent: Long) = lerp(c(card), c(accent), 0.16f)

internal val LtLight: ColorScheme = LightTokens.run {
    lightColorScheme(
        primary = c(a1), onPrimary = c(on), primaryContainer = tint(card, a1), onPrimaryContainer = c(a1),
        inversePrimary = c(DarkTokens.a1),
        secondary = c(a2), onSecondary = c(on), secondaryContainer = tint(card, a2), onSecondaryContainer = c(a2),
        tertiary = c(wn), onTertiary = c(on), tertiaryContainer = tint(card, wn), onTertiaryContainer = c(wn),
        background = c(bg), onBackground = c(tx),
        surface = c(bg), onSurface = c(tx), surfaceVariant = c(card), onSurfaceVariant = c(mu),
        surfaceTint = c(a1), inverseSurface = c(tx), inverseOnSurface = c(bg),
        error = c(bd), onError = c(on), errorContainer = tint(card, bd), onErrorContainer = c(bd),
        outline = c(ln), outlineVariant = c(ln), scrim = c(tx),
        surfaceBright = c(card), surfaceDim = c(bg),
        surfaceContainerLowest = c(bg), surfaceContainerLow = c(bg), surfaceContainer = c(card),
        surfaceContainerHigh = c(card), surfaceContainerHighest = c(card),
    )
}

internal val LtDark: ColorScheme = DarkTokens.run {
    darkColorScheme(
        primary = c(a1), onPrimary = c(on), primaryContainer = tint(card, a1), onPrimaryContainer = c(a1),
        inversePrimary = c(LightTokens.a1),
        secondary = c(a2), onSecondary = c(on), secondaryContainer = tint(card, a2), onSecondaryContainer = c(a2),
        tertiary = c(wn), onTertiary = c(on), tertiaryContainer = tint(card, wn), onTertiaryContainer = c(wn),
        background = c(bg), onBackground = c(tx),
        surface = c(bg), onSurface = c(tx), surfaceVariant = c(card), onSurfaceVariant = c(mu),
        surfaceTint = c(a1), inverseSurface = c(tx), inverseOnSurface = c(bg),
        error = c(bd), onError = c(on), errorContainer = tint(card, bd), onErrorContainer = c(bd),
        outline = c(ln), outlineVariant = c(ln), scrim = c(bg),
        surfaceBright = c(card), surfaceDim = c(bg),
        surfaceContainerLowest = c(bg), surfaceContainerLow = c(bg), surfaceContainer = c(card),
        surfaceContainerHigh = c(card), surfaceContainerHighest = c(card),
    )
}

// 800 titluri mari și cifre, 700 titluri de rând, butoane și etichete, 400 text; restul vine din Material
val Jakarta = FontFamily(
    Font(R.font.jakarta_400, FontWeight.W400), Font(R.font.jakarta_700, FontWeight.W700), Font(R.font.jakarta_800, FontWeight.W800),
)
private val Base = Typography()
// Site-ul n-are spațiere între litere (Material adaugă); titlurile mari o pun singure, pe `Text`.
private fun TextStyle.lt() = copy(fontFamily = Jakarta, letterSpacing = 0.sp)
internal val LtTypography = Base.copy(
    displayLarge = Base.displayLarge.copy(fontWeight = FontWeight.W800),
    displayMedium = Base.displayMedium.copy(fontWeight = FontWeight.W800),
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.W800),
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.W800),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.W800),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.W800),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.W700),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.W700),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.W700),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.W700),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.W700),
    labelSmall = Base.labelSmall.copy(fontWeight = FontWeight.W700),
    bodyLarge = Base.bodyLarge.copy(fontWeight = FontWeight.W400),
    bodyMedium = Base.bodyMedium.copy(fontWeight = FontWeight.W400),
).run {
    copy(
        displayLarge = displayLarge.lt(), displayMedium = displayMedium.lt(), displaySmall = displaySmall.lt(),
        headlineLarge = headlineLarge.lt(), headlineMedium = headlineMedium.lt(), headlineSmall = headlineSmall.lt(),
        titleLarge = titleLarge.lt(), titleMedium = titleMedium.lt(), titleSmall = titleSmall.lt(),
        bodyLarge = bodyLarge.lt(), bodyMedium = bodyMedium.lt(), bodySmall = bodySmall.lt(),
        labelLarge = labelLarge.lt(), labelMedium = labelMedium.lt(), labelSmall = labelSmall.lt(),
    )
}

@Composable
fun LtTheme(content: @Composable () -> Unit) {
    val cs = if (isSystemInDarkTheme()) LtDark else LtLight
    MaterialTheme(colorScheme = cs, typography = LtTypography) {
        // Fără asta, textul fără culoare proprie din afara foilor și a meniurilor e negru și pe tema întunecată.
        CompositionLocalProvider(LocalContentColor provides cs.onBackground, content = content)
    }
}
