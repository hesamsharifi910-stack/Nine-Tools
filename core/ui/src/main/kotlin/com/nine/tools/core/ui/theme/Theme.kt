package com.nine.tools.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.ui.R

// Only regular font files are bundled. Declaring one real face lets Compose synthesize
// medium/bold weights instead of mapping several weights to identical regular files.
val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn, FontWeight.Normal)
)

val PlusJakartaFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal)
)

object NinePalette {
    val DeepBlueBlob = Color(0xFF0A3372)
    val DeepGreenBlob = Color(0xFF084B34)
    val DarkBase = Color(0xFF070C15)
    val DarkSurface = Color(0xCC101A2B)
    val DarkSurfaceElevated = Color(0xE615243A)
    val GlassBorderDark = Color(0x389AD9FF)

    val LightBase = Color(0xFFEEF4F9)
    val LightSurface = Color(0xD9FFFFFF)
    val LightSurfaceElevated = Color(0xF2F7FBFF)
    val GlassBorderLight = Color(0x4D0D5C75)

    val CyanAccent = Color(0xFF22D3EE)
    val EmeraldAccent = Color(0xFF10B981)
    val AmberAccent = Color(0xFFF59E0B)
    val RoseError = Color(0xFFF43F5E)
}

private val NineDarkColors = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042622),
    primaryContainer = Color(0xFF0E3D3A),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF06253A),
    secondaryContainer = Color(0xFF10334E),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF052E1E),
    background = NinePalette.DarkBase,
    onBackground = Color(0xFFF1F5F9),
    surface = NinePalette.DarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xB3162338),
    onSurfaceVariant = Color(0xFFB4C6DB),
    outline = NinePalette.GlassBorderDark,
    error = Color(0xFFFB7185),
    onError = Color(0xFF4C0519)
)

private val NineLightColors = lightColorScheme(
    primary = Color(0xFF0D9488),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF0284C7),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF059669),
    onTertiary = Color(0xFFFFFFFF),
    background = NinePalette.LightBase,
    onBackground = Color(0xFF0F172A),
    surface = NinePalette.LightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xCCE2ECF5),
    onSurfaceVariant = Color(0xFF475569),
    outline = NinePalette.GlassBorderLight,
    error = Color(0xFFE11D48),
    onError = Color(0xFFFFFFFF)
)

private val NineShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

fun buildNineTypography(language: AppLanguage): Typography {
    val bodyFamily = if (language == AppLanguage.FA) VazirmatnFontFamily else PlusJakartaFontFamily
    val displayFamily = if (language == AppLanguage.FA) VazirmatnFontFamily else PlusJakartaFontFamily
    return Typography(
        displaySmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 36.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 21.sp,
            lineHeight = 29.sp
        ),
        titleLarge = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 26.sp
        ),
        titleMedium = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 22.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 23.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.5.sp,
            lineHeight = 20.sp
        ),
        bodySmall = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 18.sp
        ),
        labelLarge = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            lineHeight = 16.sp
        )
    )
}

@Composable
fun NineToolsTheme(
    language: AppLanguage,
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) NineDarkColors else NineLightColors
    val typography = buildNineTypography(language)

    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalLayoutDirection provides language.layoutDirection
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography,
            shapes = NineShapes,
            content = content
        )
    }
}
