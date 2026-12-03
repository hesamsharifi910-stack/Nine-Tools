package com.nine.tools.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nineToolsDataStore: DataStore<Preferences> by preferencesDataStore(name = "nine_tools_settings")

data class AppSettings(
    val language: AppLanguage = AppLanguage.FA,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val imageQuality: QualityPreset = QualityPreset.HIGH,
    val videoQuality: QualityPreset = QualityPreset.HIGH,
    val audioQuality: QualityPreset = QualityPreset.HIGH,
    val permissionsOnboardingSeen: Boolean = false,
    val customStoragePathLabel: String = "Nine Tools/"
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IMAGE_QUALITY = stringPreferencesKey("image_quality")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val PERMISSIONS_SEEN = booleanPreferencesKey("permissions_seen")
        val STORAGE_LABEL = stringPreferencesKey("storage_label")
    }

    val settingsFlow: Flow<AppSettings> = context.nineToolsDataStore.data.map { prefs ->
        AppSettings(
            language = prefs[Keys.LANGUAGE]?.let { code ->
                AppLanguage.entries.firstOrNull { it.code == code }
            } ?: AppLanguage.FA,
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                runCatching { ThemeMode.valueOf(name) }.getOrNull()
            } ?: ThemeMode.DARK,
            imageQuality = prefs[Keys.IMAGE_QUALITY]?.let { name ->
                runCatching { QualityPreset.valueOf(name) }.getOrNull()
            } ?: QualityPreset.HIGH,
            videoQuality = prefs[Keys.VIDEO_QUALITY]?.let { name ->
                runCatching { QualityPreset.valueOf(name) }.getOrNull()
            } ?: QualityPreset.HIGH,
            audioQuality = prefs[Keys.AUDIO_QUALITY]?.let { name ->
                runCatching { QualityPreset.valueOf(name) }.getOrNull()
            } ?: QualityPreset.HIGH,
            permissionsOnboardingSeen = prefs[Keys.PERMISSIONS_SEEN] ?: false,
            customStoragePathLabel = prefs[Keys.STORAGE_LABEL] ?: "Nine Tools/"
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.nineToolsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.nineToolsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setImageQuality(preset: QualityPreset) {
        context.nineToolsDataStore.edit { it[Keys.IMAGE_QUALITY] = preset.name }
    }

    suspend fun setVideoQuality(preset: QualityPreset) {
        context.nineToolsDataStore.edit { it[Keys.VIDEO_QUALITY] = preset.name }
    }

    suspend fun setAudioQuality(preset: QualityPreset) {
        context.nineToolsDataStore.edit { it[Keys.AUDIO_QUALITY] = preset.name }
    }

    suspend fun markPermissionsOnboardingSeen() {
        context.nineToolsDataStore.edit { it[Keys.PERMISSIONS_SEEN] = true }
    }

    suspend fun setCustomStorageLabel(label: String) {
        context.nineToolsDataStore.edit { it[Keys.STORAGE_LABEL] = label }
    }
}
