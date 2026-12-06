package ai.dika.dai.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.System,
    val reducedMotion: Boolean = false,
    val defaultProviderId: String? = null,
    val defaultModelId: String? = null,
    val overlayEnabled: Boolean = true,
    val requireConfirmationForHighRisk: Boolean = true,
    val maxSteps: Int = 20,
    val translationSource: String = "auto",
    val translationTarget: String = "id",
    val autoReadScreen: Boolean = true,
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "dai_settings")

class SettingsStore(context: Context) {
    private val store = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = store.data.map { prefs ->
        AppSettings(
            theme = runCatching { ThemeMode.valueOf(prefs[THEME] ?: ThemeMode.System.name) }
                .getOrDefault(ThemeMode.System),
            reducedMotion = prefs[REDUCED_MOTION] ?: false,
            defaultProviderId = prefs[DEFAULT_PROVIDER],
            defaultModelId = prefs[DEFAULT_MODEL],
            overlayEnabled = prefs[OVERLAY] ?: true,
            requireConfirmationForHighRisk = prefs[CONFIRM_HIGH_RISK] ?: true,
            maxSteps = prefs[MAX_STEPS] ?: 20,
            translationSource = prefs[TRANSLATION_SOURCE] ?: "auto",
            translationTarget = prefs[TRANSLATION_TARGET] ?: "id",
            autoReadScreen = prefs[AUTO_READ_SCREEN] ?: true,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setTheme(mode: ThemeMode) = edit { it[THEME] = mode.name }
    suspend fun setReducedMotion(enabled: Boolean) = edit { it[REDUCED_MOTION] = enabled }
    suspend fun setDefaultProvider(id: String?) = edit {
        if (id == null) it.remove(DEFAULT_PROVIDER) else it[DEFAULT_PROVIDER] = id
    }
    suspend fun setDefaultModel(id: String?) = edit {
        if (id == null) it.remove(DEFAULT_MODEL) else it[DEFAULT_MODEL] = id
    }
    suspend fun setOverlayEnabled(enabled: Boolean) = edit { it[OVERLAY] = enabled }
    suspend fun setConfirmHighRisk(enabled: Boolean) = edit { it[CONFIRM_HIGH_RISK] = enabled }
    suspend fun setMaxSteps(steps: Int) = edit { it[MAX_STEPS] = steps.coerceIn(3, 60) }
    suspend fun setTranslationSource(code: String) = edit { it[TRANSLATION_SOURCE] = code }
    suspend fun setTranslationTarget(code: String) = edit { it[TRANSLATION_TARGET] = code }
    suspend fun setAutoReadScreen(enabled: Boolean) = edit { it[AUTO_READ_SCREEN] = enabled }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit { block(it) }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val DEFAULT_PROVIDER = stringPreferencesKey("default_provider")
        val DEFAULT_MODEL = stringPreferencesKey("default_model")
        val OVERLAY = booleanPreferencesKey("overlay_enabled")
        val CONFIRM_HIGH_RISK = booleanPreferencesKey("confirm_high_risk")
        val MAX_STEPS = intPreferencesKey("max_steps")
        val TRANSLATION_SOURCE = stringPreferencesKey("translation_source")
        val TRANSLATION_TARGET = stringPreferencesKey("translation_target")
        val AUTO_READ_SCREEN = booleanPreferencesKey("auto_read_screen")
    }
}
