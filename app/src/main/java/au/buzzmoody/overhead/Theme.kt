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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

val Yellow = Color(0xFFFFCC00)
val Ink = Color(0xFF161616)
private val White = Color(0xFFFFFFFF)

/** Yellow means Overhead is watching, or marks a plane. In dark mode, the heading over the map is dark instead of yellow. Everything else is ink and plain greys. */
private val Light = lightColorScheme(
    primary = Ink,
    onPrimary = White,
    primaryContainer = Yellow,
    onPrimaryContainer = Ink,
    inversePrimary = Yellow,
    secondary = Color(0xFF54575C),
    onSecondary = White,
    secondaryContainer = Color(0xFFD5D8DE),
    onSecondaryContainer = Ink,
    tertiary = Color(0xFF54575C),
    onTertiary = White,
    tertiaryContainer = Color(0xFFD5D8DE),
    onTertiaryContainer = Ink,
    background = Color(0xFFECEEF1),
    onBackground = Ink,
    surface = Color(0xFFECEEF1),
    onSurface = Ink,
    surfaceVariant = Color(0xFFE3E5E9),
    onSurfaceVariant = Color(0xFF54575C),
    inverseSurface = Color(0xFF2E3033),
    inverseOnSurface = Color(0xFFF0F1F3),
    outline = Color(0xFF8B8F96),
    outlineVariant = Color(0xFFC8CCD2),
    surfaceBright = White,
    surfaceDim = Color(0xFFD6D8DB),
    surfaceContainerLowest = White,
    surfaceContainerLow = White,
    surfaceContainer = Color(0xFFECEEF1),
    surfaceContainerHigh = Color(0xFFE3E5E9),
    surfaceContainerHighest = Color(0xFFD8DBE0),
)

private val Dark = darkColorScheme(
    primary = Yellow,
    onPrimary = Ink,
    primaryContainer = Color(0xFF1D2022),
    onPrimaryContainer = Color(0xFFE8E9EB),
    inversePrimary = Ink,
    secondary = Color(0xFFA7ABB1),
    onSecondary = Ink,
    secondaryContainer = Color(0xFF33363B),
    onSecondaryContainer = Color(0xFFE8E9EB),
    tertiary = Color(0xFFA7ABB1),
    onTertiary = Ink,
    tertiaryContainer = Color(0xFF33363B),
    onTertiaryContainer = Color(0xFFE8E9EB),
    background = Color(0xFF101112),
    onBackground = Color(0xFFE8E9EB),
    surface = Color(0xFF101112),
    onSurface = Color(0xFFE8E9EB),
    surfaceVariant = Color(0xFF25282B),
    onSurfaceVariant = Color(0xFFA7ABB1),
    inverseSurface = Color(0xFFE8E9EB),
    inverseOnSurface = Color(0xFF2E3033),
    outline = Color(0xFF686C73),
    outlineVariant = Color(0xFF3A3E43),
    surfaceBright = Color(0xFF1B1D1F),
    surfaceDim = Color(0xFF101112),
    surfaceContainerLowest = Color(0xFF0B0C0D),
    surfaceContainerLow = Color(0xFF17191A),
    surfaceContainer = Color(0xFF1B1D1F),
    surfaceContainerHigh = Color(0xFF25282B),
    surfaceContainerHighest = Color(0xFF2F3337),
)

/** Made for the screens in an Airbus cockpit. For titles and figures. */
private val B612 = FontFamily(Font(R.font.b612_bold, FontWeight.Bold))

private val GoogleSansFlex = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
    Font(R.font.google_sans_flex_semibold, FontWeight.SemiBold),
)

private val Lettering = Typography().run {
    copy(
        headlineLarge = title(24),
        titleLarge = title(18),
        titleMedium = title(16),
        bodyLarge = text(14.5),
        bodyMedium = text(13.5),
        bodySmall = text(11.5),
        labelLarge = text(13, FontWeight.Medium),
    )
}

/** For the app's name, headings and figures. */
fun title(size: Number) = style(B612, size, FontWeight.Bold).copy(letterSpacing = (-0.02).em)

/** For everything else. */
fun text(size: Number, weight: FontWeight = FontWeight.Normal) = style(GoogleSansFlex, size, weight)

private fun style(family: FontFamily, size: Number, weight: FontWeight) =
    TextStyle(fontFamily = family, fontSize = size.toFloat().sp, fontWeight = weight, lineHeight = 1.25.em)

@Composable
fun OverheadTheme(content: @Composable () -> Unit) {
    MaterialTheme(if (isSystemInDarkTheme()) Dark else Light, typography = Lettering, content = content)
}
