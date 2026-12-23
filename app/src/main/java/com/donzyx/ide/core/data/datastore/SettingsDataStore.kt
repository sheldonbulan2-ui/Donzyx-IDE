package com.donzyx.ide.core.data.datastore

import android.content.Context
import androidx.compose.runtime.Immutable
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

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "donzyx_settings")

enum class ThemeMode(val label: String) {
    DARK("Dark Mode"),
    OLED("OLED Black"),
    LIGHT("Light Mode"),
    SYSTEM("System Default")
}

enum class AccentPreset(val label: String, val hex: Long) {
    INDIGO("Donzyx Indigo", 0xFF4F46E5),
    CYAN("Cyber Cyan", 0xFF06B6D4),
    EMERALD("Android Emerald", 0xFF10B981),
    AMBER("Developer Amber", 0xFFD97706)
}

enum class EditorFont(val label: String) {
    FIRA_CODE("Fira Code Mono"),
    JETBRAINS("JetBrains Mono"),
    SOURCE_CODE("Source Code Pro")
}

enum class OnboardingStep(val route: String) {
    SPLASH("splash"),
    AUTH("auth/register"),
    DEVICE_CHECK("diagnostics"),
    PERMISSIONS("permissions"),
    DISTRO("distro"),
    INSTALL("install"),
    AI_SETUP("ai_setup"),
    DASHBOARD("home")
}

@Immutable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPreset: AccentPreset = AccentPreset.INDIGO,
    val editorFont: EditorFont = EditorFont.FIRA_CODE,
    val fontSizePt: Int = 13,
    val lineSpacing: Float = 1.35f,
    val syntaxTheme: String = "Midnight Developer Dark",
    val showLineNumbers: Boolean = true,
    val bracketMatching: Boolean = true,
    val showMiniMap: Boolean = false,
    val autoComplete: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val reduceMotion: Boolean = false,
    val autoApproveAgent: Boolean = false,
    val autoSaveEditor: Boolean = false,
    val activeDistroId: String = "ubuntu-24.04",
    val activeModelId: String = "gemini-3.5-flash-lite",
    val activeModelName: String = "Gemini 3.5 Flash Lite",
    val activeProjectId: String? = null,
    val onboardingCompleted: Boolean = false,
    val currentOnboardingStep: OnboardingStep = OnboardingStep.SPLASH,
    val environmentInstalled: Boolean = false,
    val displayName: String = "Developer",
    val avatarPath: String = "",
    val hasRegisteredAccount: Boolean = false,
    val biometricEnabled: Boolean = false,
    val lastUpdateCheckMs: Long = 0L
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val EDITOR_FONT = stringPreferencesKey("editor_font")
        val FONT_SIZE_PT = intPreferencesKey("font_size_pt")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val SYNTAX_THEME = stringPreferencesKey("syntax_theme")
        val SHOW_LINE_NUMBERS = booleanPreferencesKey("show_line_numbers")
        val BRACKET_MATCHING = booleanPreferencesKey("bracket_matching")
        val SHOW_MINI_MAP = booleanPreferencesKey("show_mini_map")
        val AUTO_COMPLETE = booleanPreferencesKey("auto_complete")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val AUTO_APPROVE_AGENT = booleanPreferencesKey("auto_approve_agent")
        val AUTO_SAVE_EDITOR = booleanPreferencesKey("auto_save_editor")
        val ACTIVE_DISTRO_ID = stringPreferencesKey("active_distro_id")
        val ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        val ACTIVE_MODEL_NAME = stringPreferencesKey("active_model_name")
        val ACTIVE_PROJECT_ID = stringPreferencesKey("active_project_id")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val CURRENT_ONBOARDING_STEP = stringPreferencesKey("current_onboarding_step")
        val ENVIRONMENT_INSTALLED = booleanPreferencesKey("environment_installed")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val AVATAR_PATH = stringPreferencesKey("avatar_path")
        val HAS_REGISTERED_ACCOUNT = booleanPreferencesKey("has_registered_account")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val LAST_UPDATE_CHECK_MS = stringPreferencesKey("last_update_check_ms")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { runCatching { AccentPreset.valueOf(it) }.getOrNull() } ?: AccentPreset.INDIGO,
            editorFont = prefs[Keys.EDITOR_FONT]?.let { runCatching { EditorFont.valueOf(it) }.getOrNull() } ?: EditorFont.FIRA_CODE,
            fontSizePt = (prefs[Keys.FONT_SIZE_PT] ?: 13).coerceIn(10, 22),
            lineSpacing = (prefs[Keys.LINE_SPACING] ?: 1.35f).coerceIn(1.2f, 1.8f),
            syntaxTheme = prefs[Keys.SYNTAX_THEME] ?: "Midnight Developer Dark",
            showLineNumbers = prefs[Keys.SHOW_LINE_NUMBERS] ?: true,
            bracketMatching = prefs[Keys.BRACKET_MATCHING] ?: true,
            showMiniMap = prefs[Keys.SHOW_MINI_MAP] ?: false,
            autoComplete = prefs[Keys.AUTO_COMPLETE] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: false,
            reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
            autoApproveAgent = prefs[Keys.AUTO_APPROVE_AGENT] ?: false,
            autoSaveEditor = prefs[Keys.AUTO_SAVE_EDITOR] ?: false,
            activeDistroId = prefs[Keys.ACTIVE_DISTRO_ID] ?: "ubuntu-24.04",
            activeModelId = prefs[Keys.ACTIVE_MODEL_ID] ?: "gemini-3.5-flash-lite",
            activeModelName = prefs[Keys.ACTIVE_MODEL_NAME] ?: "Gemini 3.5 Flash Lite",
            activeProjectId = prefs[Keys.ACTIVE_PROJECT_ID],
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            currentOnboardingStep = prefs[Keys.CURRENT_ONBOARDING_STEP]
                ?.let { runCatching { OnboardingStep.valueOf(it) }.getOrNull() }
                ?: OnboardingStep.SPLASH,
            environmentInstalled = prefs[Keys.ENVIRONMENT_INSTALLED] ?: false,
            displayName = prefs[Keys.DISPLAY_NAME] ?: "Developer",
            avatarPath = prefs[Keys.AVATAR_PATH] ?: "",
            hasRegisteredAccount = prefs[Keys.HAS_REGISTERED_ACCOUNT] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS]?.toLongOrNull() ?: 0L
        )
    }

    suspend fun updateAppearance(
        themeMode: ThemeMode,
        accentPreset: AccentPreset,
        editorFont: EditorFont,
        fontSizePt: Int,
        lineSpacing: Float,
        syntaxTheme: String,
        showLineNumbers: Boolean,
        bracketMatching: Boolean,
        showMiniMap: Boolean,
        autoComplete: Boolean,
        showHiddenFiles: Boolean,
        reduceMotion: Boolean
    ) {
        context.dataStore.edit { p ->
            p[Keys.THEME_MODE] = themeMode.name
            p[Keys.ACCENT_PRESET] = accentPreset.name
            p[Keys.EDITOR_FONT] = editorFont.name
            p[Keys.FONT_SIZE_PT] = fontSizePt.coerceIn(10, 22)
            p[Keys.LINE_SPACING] = lineSpacing.coerceIn(1.2f, 1.8f)
            p[Keys.SYNTAX_THEME] = syntaxTheme
            p[Keys.SHOW_LINE_NUMBERS] = showLineNumbers
            p[Keys.BRACKET_MATCHING] = bracketMatching
            p[Keys.SHOW_MINI_MAP] = showMiniMap
            p[Keys.AUTO_COMPLETE] = autoComplete
            p[Keys.SHOW_HIDDEN_FILES] = showHiddenFiles
            p[Keys.REDUCE_MOTION] = reduceMotion
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) { context.dataStore.edit { it[Keys.THEME_MODE] = mode.name } }
    suspend fun setAccentPreset(accent: AccentPreset) { context.dataStore.edit { it[Keys.ACCENT_PRESET] = accent.name } }
    suspend fun setActiveDistro(id: String) { context.dataStore.edit { it[Keys.ACTIVE_DISTRO_ID] = id } }
    suspend fun setActiveModel(id: String, name: String) {
        context.dataStore.edit {
            it[Keys.ACTIVE_MODEL_ID] = id
            it[Keys.ACTIVE_MODEL_NAME] = name
        }
    }
    suspend fun setActiveProject(id: String?) {
        context.dataStore.edit {
            if (id == null) it.remove(Keys.ACTIVE_PROJECT_ID) else it[Keys.ACTIVE_PROJECT_ID] = id
        }
    }
    suspend fun setOnboardingStep(step: OnboardingStep) {
        context.dataStore.edit { it[Keys.CURRENT_ONBOARDING_STEP] = step.name }
    }
    suspend fun setOnboardingCompleted(done: Boolean) {
        context.dataStore.edit {
            it[Keys.ONBOARDING_COMPLETED] = done
            if (done) it[Keys.CURRENT_ONBOARDING_STEP] = OnboardingStep.DASHBOARD.name
        }
    }
    suspend fun setEnvironmentInstalled(done: Boolean) { context.dataStore.edit { it[Keys.ENVIRONMENT_INSTALLED] = done } }
    suspend fun setDisplayName(name: String) { context.dataStore.edit { it[Keys.DISPLAY_NAME] = name.trim().ifEmpty { "Developer" } } }
    suspend fun setAvatarPath(path: String) { context.dataStore.edit { it[Keys.AVATAR_PATH] = path } }
    suspend fun setHasRegisteredAccount(registered: Boolean) { context.dataStore.edit { it[Keys.HAS_REGISTERED_ACCOUNT] = registered } }
    suspend fun setAutoApproveAgent(enabled: Boolean) { context.dataStore.edit { it[Keys.AUTO_APPROVE_AGENT] = enabled } }
    suspend fun setAutoSaveEditor(enabled: Boolean) { context.dataStore.edit { it[Keys.AUTO_SAVE_EDITOR] = enabled } }
    suspend fun setBiometricEnabled(enabled: Boolean) { context.dataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled } }
    suspend fun setShowHiddenFiles(enabled: Boolean) { context.dataStore.edit { it[Keys.SHOW_HIDDEN_FILES] = enabled } }
    suspend fun setLastUpdateCheckMs(ms: Long) { context.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = ms.toString() } }
}
