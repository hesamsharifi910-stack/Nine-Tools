package com.nine.tools.feature.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.ThemeMode
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.storage.AppSettings
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SettingsRepository
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.ToolCardButton
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    storage: NineToolsStorage,
    onBack: () -> Unit,
    onOpenAiGuide: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var tempClearedNotice by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        ToolPageHeader(
            title = tr(lang, "تنظیمات", "Settings"),
            subtitle = tr(lang, "زبان، تم، کیفیت پیش‌فرض، مسیر خروجی و API", "Language, theme, quality presets, storage paths & API"),
            onBack = onBack
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Language
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Language, contentDescription = null, tint = NinePalette.CyanAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(tr(lang, "زبان برنامه (تغییر آنی)", "App Language (Instant)"), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.language == AppLanguage.FA,
                                onClick = { scope.launch { settingsRepository.setLanguage(AppLanguage.FA) } },
                                label = { Text("فارسی (RTL)") },
                                modifier = Modifier.testTag("settings_lang_fa")
                            )
                            FilterChip(
                                selected = settings.language == AppLanguage.EN,
                                onClick = { scope.launch { settingsRepository.setLanguage(AppLanguage.EN) } },
                                label = { Text("English (LTR)") },
                                modifier = Modifier.testTag("settings_lang_en")
                            )
                        }
                    }
                }

                // Theme
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Palette, contentDescription = null, tint = NinePalette.EmeraldAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(tr(lang, "ظاهر و تم", "Appearance & Theme"), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                val label = when (mode) {
                                    ThemeMode.DARK -> tr(lang, "تیره", "Dark")
                                    ThemeMode.LIGHT -> tr(lang, "روشن", "Light")
                                    ThemeMode.SYSTEM -> tr(lang, "سیستم", "System")
                                }
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { scope.launch { settingsRepository.setThemeMode(mode) } },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("settings_theme_${mode.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                // Quality Presets
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "کیفیت پیش‌فرض خروجی‌ها", "Default Export Quality Presets"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(tr(lang, "تصاویر:", "Images:"), style = MaterialTheme.typography.bodySmall)
                        QualityPresetRow(settings.imageQuality, lang) { q ->
                            scope.launch { settingsRepository.setImageQuality(q) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(tr(lang, "ویدئو:", "Videos:"), style = MaterialTheme.typography.bodySmall)
                        QualityPresetRow(settings.videoQuality, lang) { q ->
                            scope.launch { settingsRepository.setVideoQuality(q) }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(tr(lang, "موسیقی:", "Audio:"), style = MaterialTheme.typography.bodySmall)
                        QualityPresetRow(settings.audioQuality, lang) { q ->
                            scope.launch { settingsRepository.setAudioQuality(q) }
                        }
                    }
                }

                // Storage structure
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Folder, contentDescription = null, tint = NinePalette.AmberAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(tr(lang, "ساختار ذخیره‌سازی Nine Tools", "Nine Tools Storage Hierarchy"), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = """Pictures/Nine Tools/pictures/{convert, compress, resize, dimensions, collage, filters, text, metadata, ai_expand, ai_enhance, ai_remove, ocr}
Movies/Nine Tools/videos/{convert, extract_audio, trim, metadata, merge, subtitles}
Music/Nine Tools/music/{convert, metadata, cover, trim, remix, speed, transcription}
Documents/Nine Tools/apk/{apks_extracted, xapk_extracted, security_reports, extracted_apps}
Documents/Nine Tools/pdf/{edited, word, images_to_pdf, text, merged, split, compressed, images_extracted}""",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            storage.cleanTempFiles()
                            tempClearedNotice = true
                        }) {
                            Text(
                                if (tempClearedNotice) tr(lang, "فایل‌های موقت پاک شد", "Temp cache cleared")
                                else tr(lang, "پاک‌سازی فایل‌های موقت (Cache)", "Clean Temp Working Cache")
                            )
                        }
                    }
                }

                // Shortcuts
                item {
                    ToolCardButton(
                        title = tr(lang, "مدیریت کلید API هوش مصنوعی", "AI API Key Manager"),
                        subtitle = aiServiceManager.status.value.message(lang),
                        icon = Icons.Filled.AutoAwesome,
                        accent = NinePalette.CyanAccent,
                        testTag = "settings_ai_button",
                        onClick = onOpenAiGuide
                    )
                }
                item {
                    ToolCardButton(
                        title = tr(lang, "وضعیت مجوزها", "Permissions Status"),
                        subtitle = tr(lang, "مشاهده و مدیریت دسترسی‌های برنامه", "Inspect and manage app permissions"),
                        icon = Icons.Filled.Security,
                        accent = NinePalette.EmeraldAccent,
                        testTag = "settings_permissions_button",
                        onClick = onOpenPermissions
                    )
                }
                item {
                    ToolCardButton(
                        title = tr(lang, "درباره Nine Tools و نسخه", "About Nine Tools & Version"),
                        subtitle = "Nine Tools v1.0 • NINE",
                        icon = Icons.Filled.Info,
                        accent = NinePalette.AmberAccent,
                        testTag = "settings_about_button",
                        onClick = onOpenAbout
                    )
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { showClearHistoryConfirm = true },
                            modifier = Modifier.weight(1f).testTag("settings_clear_history_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = NinePalette.RoseError, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "پاک کردن تاریخچه", "Clear History"), color = NinePalette.RoseError)
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(tr(lang, "تنظیمات سیستم", "App Info"))
                        }
                    }
                }

                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text(tr(lang, "پاک کردن تاریخچه", "Clear History")) },
            text = { Text(tr(lang, "تمام رکوردهای تاریخچه پاک شوند؟", "Delete all processing history records?")) },
            confirmButton = {
                Button(onClick = {
                    scope.launch { historyRepository.clearAll() }
                    showClearHistoryConfirm = false
                }) { Text(tr(lang, "بله، پاک کن", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text(tr(lang, "انصراف", "Cancel")) }
            }
        )
    }
}

@Composable
private fun QualityPresetRow(
    selected: QualityPreset,
    lang: AppLanguage,
    onSelect: (QualityPreset) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        QualityPreset.entries.forEach { preset ->
            FilterChip(
                selected = selected == preset,
                onClick = { onSelect(preset) },
                label = { Text(if (lang == AppLanguage.FA) preset.labelFa else preset.labelEn) }
            )
        }
    }
}
