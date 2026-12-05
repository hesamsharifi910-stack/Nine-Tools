package com.nine.tools.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.nineToolsDataStore: DataStore<Preferences> by preferencesDataStore(name = "nine_tools_settings")

data class AppSettings(
    val language: AppLanguage = AppLanguage.FA,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val imageQuality: QualityPreset = QualityPreset.HIGH,
    val videoQuality: QualityPreset = QualityPreset.HIGH,
    val audioQuality: QualityPreset = QualityPreset.HIGH,
    val safRootUri: String = "",
    val customStoragePathLabel: String = "Nine Tools/"
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IMAGE_QUALITY = stringPreferencesKey("image_quality")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val SAF_ROOT_URI = stringPreferencesKey("saf_root_uri")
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
            safRootUri = prefs[Keys.SAF_ROOT_URI] ?: "",
            customStoragePathLabel = prefs[Keys.STORAGE_LABEL] ?: "Nine Tools/"
        )
    }

    suspend fun currentSafRootUri(): String = settingsFlow.first().safRootUri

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

    suspend fun setSafRootConfig(uriString: String, displayLabel: String) {
        context.nineToolsDataStore.edit {
            it[Keys.SAF_ROOT_URI] = uriString
            it[Keys.STORAGE_LABEL] = displayLabel
        }
    }
}
