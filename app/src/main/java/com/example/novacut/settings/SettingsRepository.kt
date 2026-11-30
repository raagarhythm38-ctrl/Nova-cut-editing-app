package com.example.novacut.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "novacut_settings")

enum class AppThemeMode(val label: String) {
    OBSIDIAN_DARK("Obsidian Dark"),
    AMOLED_BLACK("AMOLED Black"),
    MIDNIGHT_SLATE("Midnight Slate")
}

enum class AppLanguage(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    HINDI("hi", "हिन्दी (Hindi)")
}

enum class PreviewQuality(val label: String, val maxHeight: Int) {
    LOW_480P("480p Fast (Low RAM)", 480),
    BALANCED_720P("720p Balanced", 720),
    HIGH_1080P("1080p Sharp", 1080)
}

enum class ExportQualityPreset(val label: String, val bitrateMbps: Float) {
    LOW("Low (4 Mbps)", 4f),
    MEDIUM("Medium (8 Mbps)", 8f),
    HIGH("High (14 Mbps)", 14f)
}

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.OBSIDIAN_DARK,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val defaultResolutionHeight: Int = 1080,
    val defaultFrameRate: Int = 30,
    val previewQuality: PreviewQuality = PreviewQuality.BALANCED_720P,
    val exportQuality: ExportQualityPreset = ExportQualityPreset.MEDIUM,
    val onlineAiEnabled: Boolean = false,
    val onlineAiConsentAccepted: Boolean = false,
    val hardwareDecodingEnabled: Boolean = true,
    val lowRamOptimizationEnabled: Boolean = true
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language_code")
        val DEFAULT_RES = intPreferencesKey("default_resolution")
        val DEFAULT_FPS = intPreferencesKey("default_fps")
        val PREVIEW_QUALITY = stringPreferencesKey("preview_quality")
        val EXPORT_QUALITY = stringPreferencesKey("export_quality")
        val ONLINE_AI_ENABLED = booleanPreferencesKey("online_ai_enabled")
        val ONLINE_AI_CONSENT = booleanPreferencesKey("online_ai_consent")
        val HW_DECODE = booleanPreferencesKey("hw_decode_enabled")
        val LOW_RAM_OPT = booleanPreferencesKey("low_ram_optimization")
    }

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            themeMode = runCatching {
                AppThemeMode.valueOf(prefs[Keys.THEME] ?: AppThemeMode.OBSIDIAN_DARK.name)
            }.getOrDefault(AppThemeMode.OBSIDIAN_DARK),
            language = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] }
                ?: AppLanguage.ENGLISH,
            defaultResolutionHeight = prefs[Keys.DEFAULT_RES] ?: 1080,
            defaultFrameRate = prefs[Keys.DEFAULT_FPS] ?: 30,
            previewQuality = runCatching {
                PreviewQuality.valueOf(prefs[Keys.PREVIEW_QUALITY] ?: PreviewQuality.BALANCED_720P.name)
            }.getOrDefault(PreviewQuality.BALANCED_720P),
            exportQuality = runCatching {
                ExportQualityPreset.valueOf(prefs[Keys.EXPORT_QUALITY] ?: ExportQualityPreset.MEDIUM.name)
            }.getOrDefault(ExportQualityPreset.MEDIUM),
            onlineAiEnabled = prefs[Keys.ONLINE_AI_ENABLED] ?: false,
            onlineAiConsentAccepted = prefs[Keys.ONLINE_AI_CONSENT] ?: false,
            hardwareDecodingEnabled = prefs[Keys.HW_DECODE] ?: true,
            lowRamOptimizationEnabled = prefs[Keys.LOW_RAM_OPT] ?: true
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setDefaultResolution(height: Int) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_RES] = height }
    }

    suspend fun setDefaultFrameRate(fps: Int) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_FPS] = fps }
    }

    suspend fun setPreviewQuality(quality: PreviewQuality) {
        context.settingsDataStore.edit { it[Keys.PREVIEW_QUALITY] = quality.name }
    }

    suspend fun setExportQuality(quality: ExportQualityPreset) {
        context.settingsDataStore.edit { it[Keys.EXPORT_QUALITY] = quality.name }
    }

    suspend fun setOnlineAiEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.ONLINE_AI_ENABLED] = enabled }
    }

    suspend fun setOnlineAiConsentAccepted(accepted: Boolean) {
        context.settingsDataStore.edit { it[Keys.ONLINE_AI_CONSENT] = accepted }
    }

    suspend fun setHardwareDecodingEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HW_DECODE] = enabled }
    }

    suspend fun setLowRamOptimizationEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.LOW_RAM_OPT] = enabled }
    }
}
