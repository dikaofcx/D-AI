package com.example.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.daiDataStore: DataStore<Preferences> by preferencesDataStore(name = "dai_preferences")

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

data class DaiPreferences(
    val onboardingCompleted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val textOnlyScreenContext: Boolean = true,
    val sendScreenshotsToVisionModels: Boolean = false,
    val confirmHighImpactActions: Boolean = true,
    val reducedMotion: Boolean = false,
    val memoryRetentionDays: Int = 30,
    val overlayX: Int = 32,
    val overlayY: Int = 260,
    val overlayWidthDp: Int = 310,
    val overlayHeightDp: Int = 380,
    val overlayLogoAlpha: Float = 0.94f,
    val overlayLogoVisible: Boolean = true,
    val overlayExpandedDefault: Boolean = false,
    val translationSourceLang: String = "Auto",
    val translationTargetLang: String = "Indonesian",
    val githubRepoSlug: String = com.example.BuildConfig.DEFAULT_GITHUB_REPO,
    val autoCheckUpdates: Boolean = true,
    val lastInstalledReleaseAssetId: Long = 0L
)

class AppPreferencesStore(private val context: Context) {
    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TEXT_ONLY_CONTEXT = booleanPreferencesKey("text_only_context")
        val SEND_SCREENSHOTS = booleanPreferencesKey("send_screenshots")
        val CONFIRM_HIGH_IMPACT = booleanPreferencesKey("confirm_high_impact")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val RETENTION_DAYS = intPreferencesKey("retention_days")
        val OVERLAY_X = intPreferencesKey("overlay_x")
        val OVERLAY_Y = intPreferencesKey("overlay_y")
        val OVERLAY_WIDTH_DP = intPreferencesKey("overlay_width_dp")
        val OVERLAY_HEIGHT_DP = intPreferencesKey("overlay_height_dp")
        val OVERLAY_LOGO_ALPHA = floatPreferencesKey("overlay_logo_alpha")
        val OVERLAY_LOGO_VISIBLE = booleanPreferencesKey("overlay_logo_visible")
        val OVERLAY_EXPANDED = booleanPreferencesKey("overlay_expanded")
        val TRANSLATION_SOURCE = stringPreferencesKey("translation_source")
        val TRANSLATION_TARGET = stringPreferencesKey("translation_target")
        val GITHUB_REPO_SLUG = stringPreferencesKey("github_repo_slug")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val LAST_RELEASE_ASSET_ID = androidx.datastore.preferences.core.longPreferencesKey("last_release_asset_id")
    }

    val preferences: Flow<DaiPreferences> = context.daiDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val theme = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.DARK)
        DaiPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = theme,
            textOnlyScreenContext = prefs[Keys.TEXT_ONLY_CONTEXT] ?: true,
            sendScreenshotsToVisionModels = prefs[Keys.SEND_SCREENSHOTS] ?: false,
            confirmHighImpactActions = prefs[Keys.CONFIRM_HIGH_IMPACT] ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            memoryRetentionDays = prefs[Keys.RETENTION_DAYS] ?: 30,
            overlayX = prefs[Keys.OVERLAY_X] ?: 32,
            overlayY = prefs[Keys.OVERLAY_Y] ?: 260,
            overlayWidthDp = (prefs[Keys.OVERLAY_WIDTH_DP] ?: 310).coerceIn(220, 620),
            overlayHeightDp = (prefs[Keys.OVERLAY_HEIGHT_DP] ?: 380).coerceIn(220, 760),
            overlayLogoAlpha = (prefs[Keys.OVERLAY_LOGO_ALPHA] ?: 0.94f).coerceIn(0.10f, 1.0f),
            overlayLogoVisible = prefs[Keys.OVERLAY_LOGO_VISIBLE] ?: true,
            overlayExpandedDefault = prefs[Keys.OVERLAY_EXPANDED] ?: false,
            translationSourceLang = prefs[Keys.TRANSLATION_SOURCE] ?: "Auto",
            translationTargetLang = prefs[Keys.TRANSLATION_TARGET] ?: "Indonesian",
            githubRepoSlug = prefs[Keys.GITHUB_REPO_SLUG]?.takeIf { it.isNotBlank() } ?: com.example.BuildConfig.DEFAULT_GITHUB_REPO,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            lastInstalledReleaseAssetId = prefs[Keys.LAST_RELEASE_ASSET_ID] ?: 0L
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.daiDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.daiDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setSendScreenshotsToVision(enabled: Boolean) {
        context.daiDataStore.edit {
            it[Keys.SEND_SCREENSHOTS] = enabled
            it[Keys.TEXT_ONLY_CONTEXT] = !enabled
        }
    }

    suspend fun setConfirmHighImpact(enabled: Boolean) {
        context.daiDataStore.edit { it[Keys.CONFIRM_HIGH_IMPACT] = enabled }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.daiDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setMemoryRetentionDays(days: Int) {
        context.daiDataStore.edit { it[Keys.RETENTION_DAYS] = days.coerceIn(1, 365) }
    }

    suspend fun saveOverlayPosition(x: Int, y: Int) {
        context.daiDataStore.edit {
            it[Keys.OVERLAY_X] = x
            it[Keys.OVERLAY_Y] = y
        }
    }

    suspend fun saveOverlaySize(widthDp: Int, heightDp: Int) {
        context.daiDataStore.edit {
            it[Keys.OVERLAY_WIDTH_DP] = widthDp.coerceIn(220, 620)
            it[Keys.OVERLAY_HEIGHT_DP] = heightDp.coerceIn(220, 760)
        }
    }

    suspend fun setOverlayLogoAlpha(alpha: Float) {
        context.daiDataStore.edit {
            it[Keys.OVERLAY_LOGO_ALPHA] = alpha.coerceIn(0.10f, 1.0f)
        }
    }

    suspend fun setOverlayLogoVisible(visible: Boolean) {
        context.daiDataStore.edit {
            it[Keys.OVERLAY_LOGO_VISIBLE] = visible
        }
    }

    suspend fun setTranslationLanguages(source: String, target: String) {
        context.daiDataStore.edit {
            it[Keys.TRANSLATION_SOURCE] = source
            it[Keys.TRANSLATION_TARGET] = target
        }
    }

    suspend fun setGithubRepoSlug(slug: String) {
        context.daiDataStore.edit {
            it[Keys.GITHUB_REPO_SLUG] = slug.trim()
        }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.daiDataStore.edit {
            it[Keys.AUTO_CHECK_UPDATES] = enabled
        }
    }

    suspend fun setLastInstalledReleaseAssetId(assetId: Long) {
        context.daiDataStore.edit {
            it[Keys.LAST_RELEASE_ASSET_ID] = assetId
        }
    }
}
