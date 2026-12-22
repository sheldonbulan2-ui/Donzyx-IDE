package com.donzyx.ide.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.donzyx.ide.core.logging.DonzyxLogger

/**
 * Keystore-backed AES-256-GCM encrypted preferences for Device ID, session tokens,
 * BYOK API keys, Git PATs, and MCP auth headers.
 */
class KeystoreManager(context: Context) {
    private val prefs: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        DonzyxLogger.warn("SEC", "Keystore unavailable on this runtime; using isolated private prefs: ${e.message}")
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
    }

    fun getString(key: String, default: String? = null): String? = prefs.getString(key, default)

    fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun putApiKey(providerId: String, apiKey: String) {
        putString("api_key_$providerId", apiKey.trim())
    }

    fun getApiKey(providerId: String): String? = getString("api_key_$providerId")?.takeIf { it.isNotBlank() }

    fun clearSession() {
        remove(KEY_SESSION_TOKEN)
        remove(KEY_AUTH_EMAIL)
    }

    companion object {
        private const val FILE_NAME = "donzyx_secure_prefs"
        const val KEY_DEVICE_ID = "unique_device_id"
        const val KEY_SESSION_TOKEN = "session_token"
        const val KEY_AUTH_EMAIL = "auth_email"
        const val KEY_AUTH_NAME = "auth_display_name"
        const val KEY_AUTH_MODE = "auth_mode" // "offline" | "account"
        const val KEY_GITHUB_TOKEN = "github_cloud_build_pat"
        const val KEY_GIT_PAT = "git_source_control_pat"
        const val KEY_KEEP_SESSION = "keep_session_active"
    }
}
