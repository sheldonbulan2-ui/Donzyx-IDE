package com.donzyx.ide.core.auth

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.security.KeystoreManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AuthConfig(
    val baseUrl: String,
    val apiKey: String = "",
    val mode: AuthBackendMode = AuthBackendMode.REST
)

enum class AuthBackendMode(val label: String) {
    REST("Custom REST API"),
    SUPABASE("Supabase Auth"),
    FIREBASE("Firebase Identity Toolkit")
}

data class AuthSession(
    val userId: String,
    val email: String,
    val displayName: String,
    val accessToken: String,
    val refreshToken: String = ""
)

sealed interface AuthResult {
    data class Success(val session: AuthSession) : AuthResult
    data class Failure(val message: String, val httpCode: Int? = null, val needsServerConfig: Boolean = false) : AuthResult
}

/**
 * Real asynchronous network authentication client.
 * - Zero fake delays
 * - Zero offline bypasses
 * - Requires real ConnectivityManager internet + real HTTP 200/201 response
 */
class AuthService(
    private val context: Context,
    private val keystore: KeystoreManager,
    baseOkHttp: OkHttpClient
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client = baseOkHttp.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    }

    fun currentBaseUrl(): String = keystore.getString(KeystoreManager.KEY_AUTH_BASE_URL).orEmpty().trim()
    fun currentApiKey(): String = keystore.getString(KeystoreManager.KEY_AUTH_API_KEY).orEmpty().trim()

    fun saveAuthServerConfig(baseUrl: String, apiKey: String) {
        keystore.putString(KeystoreManager.KEY_AUTH_BASE_URL, baseUrl.trim().trimEnd('/'))
        keystore.putString(KeystoreManager.KEY_AUTH_API_KEY, apiKey.trim())
    }

    suspend fun register(
        email: String,
        password: String,
        displayName: String,
        deviceId: String
    ): AuthResult = authenticate(
        isRegister = true,
        email = email.trim(),
        password = password,
        displayName = displayName.trim().ifEmpty { email.trim().substringBefore("@") },
        deviceId = deviceId
    )

    suspend fun signIn(
        email: String,
        password: String,
        deviceId: String
    ): AuthResult = authenticate(
        isRegister = false,
        email = email.trim(),
        password = password,
        displayName = "",
        deviceId = deviceId
    )

    private suspend fun authenticate(
        isRegister: Boolean,
        email: String,
        password: String,
        displayName: String,
        deviceId: String
    ): AuthResult = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext AuthResult.Failure("No internet connection detected. Connect to Wi-Fi or mobile data and retry.")
        }
        val baseUrl = currentBaseUrl()
        val apiKey = currentApiKey()
        if (baseUrl.isBlank()) {
            return@withContext AuthResult.Failure(
                message = "Authentication server is not configured yet. Tap \"Server Config\" to enter your Supabase, Firebase, or REST Auth URL.",
                needsServerConfig = true
            )
        }
        if (!baseUrl.startsWith("https://") && !baseUrl.contains("127.0.0.1") && !baseUrl.contains("localhost") && !baseUrl.contains("192.168.")) {
            return@withContext AuthResult.Failure("Auth server URL must use https:// (or local LAN/localhost).")
        }

        val detectedMode = when {
            baseUrl.contains("supabase.co", true) || baseUrl.contains("/auth/v1", true) -> AuthBackendMode.SUPABASE
            baseUrl.contains("identitytoolkit.googleapis.com", true) -> AuthBackendMode.FIREBASE
            else -> AuthBackendMode.REST
        }

        val (url, payload, headers) = buildRequest(detectedMode, baseUrl, apiKey, isRegister, email, password, displayName, deviceId)
        val reqBuilder = Request.Builder().url(url).post(payload.toString().toRequestBody(jsonMedia))
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        try {
            DonzyxLogger.info("AUTH", "Sending ${if (isRegister) "register" else "signin"} request to ${detectedMode.label}")
            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.code !in listOf(200, 201)) {
                    val friendly = parseServerError(response.code, raw)
                    DonzyxLogger.warn("AUTH", "Auth failed HTTP ${response.code}: $friendly")
                    return@withContext AuthResult.Failure(friendly, httpCode = response.code)
                }

                val obj = runCatching { JSONObject(raw) }.getOrNull()
                    ?: return@withContext AuthResult.Failure("Invalid JSON returned by auth server.", httpCode = response.code)

                val session = parseSession(detectedMode, obj, email, displayName)
                    ?: return@withContext AuthResult.Failure(
                        if (isRegister) "Account created, please verify your email before signing in."
                        else "Server response did not contain a valid session access token.",
                        httpCode = response.code
                    )

                persistSession(session)
                DonzyxLogger.info("AUTH", "Authenticated session saved for ${session.email}")
                AuthResult.Success(session)
            }
        } catch (e: java.net.SocketTimeoutException) {
            DonzyxLogger.warn("AUTH", "Auth request timed out: ${e.message}")
            AuthResult.Failure("Connection timed out after 30s. Check your internet speed or server URL and retry.")
        } catch (e: java.io.IOException) {
            DonzyxLogger.warn("AUTH", "Auth network error: ${e.message}")
            AuthResult.Failure("Network error: ${e.message ?: "Unable to reach authentication server"}")
        } catch (e: Exception) {
            DonzyxLogger.error("AUTH", "Unexpected auth error", e)
            AuthResult.Failure(e.message ?: "Unexpected authentication error")
        }
    }

    private fun buildRequest(
        mode: AuthBackendMode,
        baseUrl: String,
        apiKey: String,
        isRegister: Boolean,
        email: String,
        password: String,
        displayName: String,
        deviceId: String
    ): Triple<String, JSONObject, Map<String, String>> = when (mode) {
        AuthBackendMode.SUPABASE -> {
            val root = baseUrl.removeSuffix("/auth/v1").trimEnd('/')
            val path = if (isRegister) "$root/auth/v1/signup" else "$root/auth/v1/token?grant_type=password"
            val body = JSONObject().put("email", email).put("password", password)
            if (isRegister) {
                body.put("data", JSONObject().put("display_name", displayName).put("device_id", deviceId))
            }
            val hdr = mutableMapOf("Content-Type" to "application/json")
            if (apiKey.isNotBlank()) {
                hdr["apikey"] = apiKey
                hdr["Authorization"] = "Bearer $apiKey"
            }
            Triple(path, body, hdr)
        }
        AuthBackendMode.FIREBASE -> {
            val action = if (isRegister) "accounts:signUp" else "accounts:signInWithPassword"
            val path = "https://identitytoolkit.googleapis.com/v1/$action?key=$apiKey"
            val body = JSONObject()
                .put("email", email)
                .put("password", password)
                .put("returnSecureToken", true)
            Triple(path, body, mapOf("Content-Type" to "application/json"))
        }
        AuthBackendMode.REST -> {
            val path = if (isRegister) "$baseUrl/register" else "$baseUrl/login"
            val body = JSONObject()
                .put("email", email)
                .put("password", password)
                .put("device_id", deviceId)
            if (isRegister) body.put("display_name", displayName)
            val hdr = mutableMapOf("Content-Type" to "application/json")
            if (apiKey.isNotBlank()) hdr["Authorization"] = "Bearer $apiKey"
            Triple(path, body, hdr)
        }
    }

    private fun parseSession(mode: AuthBackendMode, obj: JSONObject, fallbackEmail: String, fallbackName: String): AuthSession? {
        val token = when (mode) {
            AuthBackendMode.FIREBASE -> obj.optString("idToken")
            AuthBackendMode.SUPABASE -> obj.optString("access_token")
            AuthBackendMode.REST -> obj.optString("access_token").ifBlank { obj.optString("token") }
        }.trim()
        if (token.isBlank()) return null

        val userObj = obj.optJSONObject("user")
        val userId = userObj?.optString("id").orEmpty()
            .ifBlank { obj.optString("localId") }
            .ifBlank { obj.optString("user_id") }
            .ifBlank { "usr-${fallbackEmail.hashCode()}" }
        val email = userObj?.optString("email").orEmpty().ifBlank { obj.optString("email", fallbackEmail) }
        val name = userObj?.optJSONObject("user_metadata")?.optString("display_name").orEmpty()
            .ifBlank { obj.optString("displayName") }
            .ifBlank { obj.optString("display_name") }
            .ifBlank { fallbackName.ifBlank { email.substringBefore("@") } }
        val refresh = obj.optString("refresh_token").ifBlank { obj.optString("refreshToken") }
        return AuthSession(userId, email, name, token, refresh)
    }

    private fun parseServerError(code: Int, raw: String): String {
        val parsed = runCatching {
            val obj = JSONObject(raw)
            obj.optString("error_description")
                .ifBlank { obj.optString("msg") }
                .ifBlank { obj.optString("message") }
                .ifBlank { obj.optJSONObject("error")?.optString("message").orEmpty() }
                .ifBlank { obj.optString("error") }
        }.getOrDefault("")
        return when {
            parsed.contains("EMAIL_EXISTS", true) || parsed.contains("already registered", true) || code == 409 ->
                "This email address is already registered. Try signing in instead."
            code == 400 || code == 401 -> parsed.ifBlank { "Invalid email or password (HTTP $code)." }
            code == 429 -> "Too many attempts. Please wait a moment and retry."
            else -> parsed.ifBlank { "Server returned HTTP $code." }
        }
    }

    private fun persistSession(session: AuthSession) {
        keystore.putString(KeystoreManager.KEY_AUTH_USER_ID, session.userId)
        keystore.putString(KeystoreManager.KEY_AUTH_EMAIL, session.email)
        keystore.putString(KeystoreManager.KEY_AUTH_NAME, session.displayName)
        keystore.putString(KeystoreManager.KEY_SESSION_TOKEN, session.accessToken)
        if (session.refreshToken.isNotBlank()) {
            keystore.putString(KeystoreManager.KEY_REFRESH_TOKEN, session.refreshToken)
        }
    }
}
