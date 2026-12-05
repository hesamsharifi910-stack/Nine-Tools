package com.nine.tools.core.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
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

val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn, FontWeight.Normal),
    Font(R.font.vazirmatn, FontWeight.Medium),
    Font(R.font.vazirmatn, FontWeight.SemiBold),
    Font(R.font.vazirmatn, FontWeight.Bold)
)

val PlusJakartaFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

object NinePalette {
    val DeepBlueBlob = Color(0xFF0A3372)
    val DeepGreenBlob = Color(0xFF084B34)
    val DarkBase = Color(0xFF070C15)
    val DarkSurface = Color(0xCC101A2B)
    val DarkSurfaceElevated = Color(0xE615243A)
    val GlassBorderDark = Color(0x389AD9FF)

    // Soft cool slate gray Light Mode palette (no harsh pure-white glare)
    val LightBlueBlob = Color(0xFF9DB8D9)
    val LightGreenBlob = Color(0xFF8EC6B3)
    val LightBase = Color(0xFFDCE3EC)
    val LightSurface = Color(0xFFE6ECF3)
    val LightSurfaceElevated = Color(0xFFEDF2F8)
    val GlassBorderLight = Color(0x4764748B)

    val CyanAccent = Color(0xFF22D3EE)
    val EmeraldAccent = Color(0xFF10B981)
    val EmeraldLightMode = Color(0xFF059669)
    val AmberAccent = Color(0xFFF59E0B)
    val RoseError = Color(0xFFF43F5E)
    val RoseErrorLightMode = Color(0xFFE11D48)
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
    primary = Color(0xFF0F766E),
    onPrimary = Color(0xFFF8FAFC),
    primaryContainer = Color(0xFFC2E3DF),
    onPrimaryContainer = Color(0xFF063C38),
    secondary = Color(0xFF0369A1),
    onSecondary = Color(0xFFF8FAFC),
    secondaryContainer = Color(0xFFC9DFEE),
    onSecondaryContainer = Color(0xFF082F49),
    tertiary = Color(0xFF047857),
    onTertiary = Color(0xFFF8FAFC),
    background = NinePalette.LightBase,
    onBackground = Color(0xFF0F172A),
    surface = NinePalette.LightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFCFD9E5),
    onSurfaceVariant = Color(0xFF334155),
    outline = NinePalette.GlassBorderLight,
    error = Color(0xFFBE123C),
    onError = Color(0xFFF8FAFC)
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
private fun animateNineColor(target: Color, label: String): Color {
    val state by animateColorAsState(targetValue = target, animationSpec = tween(300), label = label)
    return state
}

@Composable
private fun rememberAnimatedColorScheme(target: ColorScheme): ColorScheme {
    return target.copy(
        primary = animateNineColor(target.primary, "primary"),
        onPrimary = animateNineColor(target.onPrimary, "onPrimary"),
        primaryContainer = animateNineColor(target.primaryContainer, "primaryContainer"),
        onPrimaryContainer = animateNineColor(target.onPrimaryContainer, "onPrimaryContainer"),
        secondary = animateNineColor(target.secondary, "secondary"),
        onSecondary = animateNineColor(target.onSecondary, "onSecondary"),
        secondaryContainer = animateNineColor(target.secondaryContainer, "secondaryContainer"),
        onSecondaryContainer = animateNineColor(target.onSecondaryContainer, "onSecondaryContainer"),
        tertiary = animateNineColor(target.tertiary, "tertiary"),
        onTertiary = animateNineColor(target.onTertiary, "onTertiary"),
        background = animateNineColor(target.background, "background"),
        onBackground = animateNineColor(target.onBackground, "onBackground"),
        surface = animateNineColor(target.surface, "surface"),
        onSurface = animateNineColor(target.onSurface, "onSurface"),
        surfaceVariant = animateNineColor(target.surfaceVariant, "surfaceVariant"),
        onSurfaceVariant = animateNineColor(target.onSurfaceVariant, "onSurfaceVariant"),
        outline = animateNineColor(target.outline, "outline"),
        error = animateNineColor(target.error, "error"),
        onError = animateNineColor(target.onError, "onError")
    )
}

@Composable
fun NineToolsTheme(
    language: AppLanguage,
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val targetColors = if (darkTheme) NineDarkColors else NineLightColors
    val animatedColors = rememberAnimatedColorScheme(targetColors)
    val typography = buildNineTypography(language)

    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalLayoutDirection provides language.layoutDirection
    ) {
        MaterialTheme(
            colorScheme = animatedColors,
            typography = typography,
            shapes = NineShapes,
            content = content
        )
    }
}
