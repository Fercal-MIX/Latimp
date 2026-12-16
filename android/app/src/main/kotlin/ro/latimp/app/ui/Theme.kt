package ro.latimp.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

private val Green = Color(0xFF11523A)
private val GreenLight = Color(0xFF1C7752)
private val Terracotta = Color(0xFFB03D0B)
private val TerracottaLight = Color(0xFFF29A6E)
private val PaperLight = Color(0xFFF4F2EA)
private val PaperDark = Color(0xFF1B1F16)

private val Light = lightColorScheme(
    primary = Green, onPrimary = Color.White,
    secondary = Terracotta, onSecondary = Color.White,
    background = PaperLight, onBackground = Color(0xFF1B1F16),
    surface = PaperLight, onSurface = Color(0xFF1B1F16),
    secondaryContainer = Color(0xFFCFE8DB), onSecondaryContainer = Green,
    surfaceContainer = PaperLight, surfaceContainerLow = PaperLight, surfaceContainerHigh = PaperLight,
)

private val Dark = darkColorScheme(
    primary = GreenLight, onPrimary = Color.White,
    secondary = TerracottaLight, onSecondary = Color(0xFF1B1F16),
    background = PaperDark, onBackground = PaperLight,
    surface = PaperDark, onSurface = PaperLight,
    secondaryContainer = Green, onSecondaryContainer = PaperLight,
    surfaceContainer = PaperDark, surfaceContainerLow = PaperDark, surfaceContainerHigh = PaperDark,
)

// 800 titluri mari și cifre, 700 titluri de rând, butoane și etichete, 400 text; restul vine din Material
private val Base = Typography()
private val Type = Base.copy(
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.W800),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.W800),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.W700),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.W700),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.W700),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.W700),
    bodyLarge = Base.bodyLarge.copy(fontWeight = FontWeight.W400),
    bodyMedium = Base.bodyMedium.copy(fontWeight = FontWeight.W400),
)

@Composable
fun LtTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Type,
        content = content,
    )
}
