package com.nine.tools.core.common

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.serialization.Serializable

enum class AppLanguage(val code: String, val displayLabel: String) {
    FA("fa", "فارسی"),
    EN("en", "English");

    val layoutDirection: LayoutDirection
        get() = if (this == FA) LayoutDirection.Rtl else LayoutDirection.Ltr
}

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class QualityPreset(val jpegQuality: Int, val labelFa: String, val labelEn: String) {
    LOW(60, "اقتصادی (۶۰٪)", "Eco (60%)"),
    MEDIUM(80, "متعادل (۸۰٪)", "Balanced (80%)"),
    HIGH(92, "بالا (۹۲٪)", "High (92%)"),
    ORIGINAL(100, "حداکثر (۱۰۰٪)", "Max (100%)")
}

enum class ToolCategory(
    val id: String,
    val titleFa: String,
    val titleEn: String
) {
    IMAGES("images", "عکس", "Photos"),
    VIDEOS("videos", "ویدئو", "Videos"),
    MUSIC("music", "موزیک", "Music"),
    APK("apk", "APK", "APK"),
    PDF("pdf", "PDF", "PDF")
}

@Serializable
data class BiText(val fa: String, val en: String) {
    fun get(language: AppLanguage): String = if (language == AppLanguage.FA) fa else en
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.FA }

fun tr(language: AppLanguage, fa: String, en: String): String =
    if (language == AppLanguage.FA) fa else en
