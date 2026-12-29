package au.buzzmoody.overhead

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private val Yellow = Color(0xFFFFCC00)
private val Ink = Color(0xFF161616)
private val White = Color(0xFFFFFFFF)

/** Yellow means Overhead is watching, or marks a plane. Everything else is ink and plain greys. */
private val Light = lightColorScheme(
    primary = Ink,
    onPrimary = White,
    primaryContainer = Yellow,
    onPrimaryContainer = Ink,
    inversePrimary = Yellow,
    secondary = Color(0xFF54575C),
    onSecondary = White,
    secondaryContainer = Color(0xFFDADCE0),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFF54575C),
    onTertiary = White,
    tertiaryContainer = Color(0xFFDADCE0),
    onTertiaryContainer = Ink,
    background = Color(0xFFEFF0F2),
    onBackground = Ink,
    surface = Color(0xFFEFF0F2),
    onSurface = Ink,
    surfaceVariant = Color(0xFFE1E3E7),
    onSurfaceVariant = Color(0xFF54575C),
    inverseSurface = Color(0xFF2E3033),
    inverseOnSurface = Color(0xFFF0F1F3),
    outline = Color(0xFF74777C),
    outlineVariant = Color(0xFFC6C9CE),
    surfaceBright = White,
    surfaceDim = Color(0xFFD6D8DB),
    surfaceContainerLowest = White,
    surfaceContainerLow = Color(0xFFF6F7F8),
    surfaceContainer = Color(0xFFEFF0F2),
    surfaceContainerHigh = Color(0xFFE8EAED),
    surfaceContainerHighest = Color(0xFFE1E3E7),
)

private val Dark = darkColorScheme(
    primary = Yellow,
    onPrimary = Ink,
    primaryContainer = Yellow,
    onPrimaryContainer = Ink,
    inversePrimary = Ink,
    secondary = Color(0xFFB4B7BC),
    onSecondary = Ink,
    secondaryContainer = Color(0xFF43464A),
    onSecondaryContainer = Color(0xFFE8E9EB),
    tertiary = Color(0xFFB4B7BC),
    onTertiary = Ink,
    tertiaryContainer = Color(0xFF43464A),
    onTertiaryContainer = Color(0xFFE8E9EB),
    background = Color(0xFF101112),
    onBackground = Color(0xFFE8E9EB),
    surface = Color(0xFF101112),
    onSurface = Color(0xFFE8E9EB),
    surfaceVariant = Color(0xFF43464A),
    onSurfaceVariant = Color(0xFFB4B7BC),
    inverseSurface = Color(0xFFE8E9EB),
    inverseOnSurface = Color(0xFF2E3033),
    outline = Color(0xFF8E9196),
    outlineVariant = Color(0xFF43464A),
    surfaceBright = Color(0xFF1D1F21),
    surfaceDim = Color(0xFF101112),
    surfaceContainerLowest = Color(0xFF0B0C0D),
    surfaceContainerLow = Color(0xFF17191A),
    surfaceContainer = Color(0xFF1D1F21),
    surfaceContainerHigh = Color(0xFF26282A),
    surfaceContainerHighest = Color(0xFF303336),
)

/** Made for the screens in an Airbus cockpit. For titles and figures. */
private val B612 = FontFamily(Font(R.font.b612_bold, FontWeight.Bold))

private val GoogleSansFlex = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
)

private val Lettering = Typography().run {
    fun TextStyle.title() = copy(fontFamily = B612, fontWeight = FontWeight.Bold)
    fun TextStyle.text() = copy(fontFamily = GoogleSansFlex)
    copy(
        headlineLarge = headlineLarge.title(),
        titleLarge = titleLarge.title(),
        titleMedium = titleMedium.title(),
        bodyLarge = bodyLarge.text(),
        bodyMedium = bodyMedium.text(),
        labelLarge = labelLarge.text(),
    )
}

@Composable
fun OverheadTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, typography = Lettering, content = content)
}
