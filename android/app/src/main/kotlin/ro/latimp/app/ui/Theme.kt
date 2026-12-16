package ro.latimp.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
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
)

private val Dark = darkColorScheme(
    primary = GreenLight, onPrimary = Color.White,
    secondary = TerracottaLight, onSecondary = Color(0xFF1B1F16),
    background = PaperDark, onBackground = PaperLight,
    surface = PaperDark, onSurface = PaperLight,
    secondaryContainer = Green, onSecondaryContainer = PaperLight,
)

// 800 titluri mari și cifre, 700 titluri de rând și butoane, 400 text
private val Type = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.W800),
    headlineMedium = TextStyle(fontWeight = FontWeight.W800),
    titleLarge = TextStyle(fontWeight = FontWeight.W700),
    titleMedium = TextStyle(fontWeight = FontWeight.W700),
    labelLarge = TextStyle(fontWeight = FontWeight.W700),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400),
)

@Composable
fun LtTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Type,
        content = content,
    )
}
