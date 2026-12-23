package com.donzyx.ide.core.auth

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.donzyx.ide.BuildConfig
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.security.KeystoreManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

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
    data class OtpRequired(val email: String, val displayName: String, val message: String) : AuthResult
    data class Failure(val message: String, val httpCode: Int? = null, val needsServerConfig: Boolean = false) : AuthResult
}

data class SupabaseAuthStatus(
    val reachable: Boolean,
    val emailEnabled: Boolean = false,
    val googleEnabled: Boolean = false,
    val autoConfirmEmail: Boolean = false,
    val error: String? = null
)

/**
 * Real asynchronous network authentication client preconfigured for Supabase Auth
 * (public URL + publishable key only — zero DB passwords or service_role secrets).
 * Supports Email/Password Sign-Up, Sign-In, and Google OAuth via deep link callback.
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

    fun currentBaseUrl(): String =
        keystore.getString(KeystoreManager.KEY_AUTH_BASE_URL)?.trim()?.takeIf { it.isNotBlank() }
            ?: BuildConfig.SUPABASE_URL

    fun currentApiKey(): String =
        keystore.getString(KeystoreManager.KEY_AUTH_API_KEY)?.trim()?.takeIf { it.isNotBlank() }
            ?: BuildConfig.SUPABASE_PUBLISHABLE_KEY

    fun saveAuthServerConfig(baseUrl: String, apiKey: String) {
        keystore.putString(KeystoreManager.KEY_AUTH_BASE_URL, baseUrl.trim().trimEnd('/'))
        keystore.putString(KeystoreManager.KEY_AUTH_API_KEY, apiKey.trim())
    }

    fun isSupabaseConfigured(): Boolean {
        val url = currentBaseUrl()
        return url.contains("supabase.co", true) || url.contains("/auth/v1", true)
    }

    suspend fun fetchSupabaseStatus(): SupabaseAuthStatus = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext SupabaseAuthStatus(reachable = false, error = "No internet connection")
        }
        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val apiKey = currentApiKey()
        val req = Request.Builder()
            .url("$root/auth/v1/settings")
            .header("apikey", apiKey)
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SupabaseAuthStatus(reachable = false, error = "HTTP ${resp.code}")
                }
                val obj = JSONObject(resp.body?.string().orEmpty())
                val ext = obj.optJSONObject("external")
                SupabaseAuthStatus(
                    reachable = true,
                    emailEnabled = ext?.optBoolean("email", false) == true,
                    googleEnabled = ext?.optBoolean("google", false) == true,
                    autoConfirmEmail = obj.optBoolean("mailer_autoconfirm", false)
                )
            }
        }.getOrElse {
            SupabaseAuthStatus(reachable = false, error = it.message)
        }
    }

    fun buildGoogleOAuthUrl(deviceId: String): String {
        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val redirect = URLEncoder.encode(BuildConfig.OAUTH_REDIRECT_URI, "UTF-8")
        return "$root/auth/v1/authorize?provider=google&redirect_to=$redirect&device_id=$deviceId"
    }

    /**
     * Parses `donzyxide://auth/callback#access_token=...&refresh_token=...` returned
     * by Supabase Google OAuth, verifies the token via `GET /auth/v1/user`, and persists it.
     */
    suspend fun completeOAuthCallback(uri: Uri): AuthResult = withContext(Dispatchers.IO) {
        val params = parseCallbackParams(uri)
        val errDesc = params["error_description"] ?: params["error"]
        if (!errDesc.isNullOrBlank()) {
            return@withContext AuthResult.Failure(errDesc.replace('+', ' '))
        }
        val accessToken = params["access_token"].orEmpty().trim()
        val refreshToken = params["refresh_token"].orEmpty().trim()
        if (accessToken.isBlank()) {
            return@withContext AuthResult.Failure("Google sign-in callback did not include an access token. Ensure Implicit flow or redirect URL donzyxide://auth/callback is enabled in Supabase.")
        }

        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val apiKey = currentApiKey()
        val req = Request.Builder()
            .url("$root/auth/v1/user")
            .header("apikey", apiKey)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AuthResult.Failure(parseServerError(resp.code, raw), httpCode = resp.code)
                }
                val obj = JSONObject(raw)
                val email = obj.optString("email").ifBlank { "user@google" }
                val meta = obj.optJSONObject("user_metadata")
                val name = meta?.optString("full_name").orEmpty()
                    .ifBlank { meta?.optString("name").orEmpty() }
                    .ifBlank { meta?.optString("display_name").orEmpty() }
                    .ifBlank { email.substringBefore("@") }
                val userId = obj.optString("id").ifBlank { "usr-${email.hashCode()}" }
                val session = AuthSession(userId, email, name, accessToken, refreshToken)
                persistSession(session)
                DonzyxLogger.info("AUTH", "Google OAuth session verified for $email")
                AuthResult.Success(session)
            }
        } catch (e: Exception) {
            DonzyxLogger.error("AUTH", "OAuth user verification failed", e)
            AuthResult.Failure("Failed verifying Google session: ${e.message}")
        }
    }

    private fun parseCallbackParams(uri: Uri): Map<String, String> {
        val map = mutableMapOf<String, String>()
        uri.query?.split('&')?.forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                map[Uri.decode(pair.substring(0, idx))] = Uri.decode(pair.substring(idx + 1))
            }
        }
        uri.fragment?.split('&')?.forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                map[Uri.decode(pair.substring(0, idx))] = Uri.decode(pair.substring(idx + 1))
            }
        }
        return map
    }

    /**
     * Verifies a 6-digit Supabase OTP code via `POST /auth/v1/verify`.
     * Supports type = "signup", "email" (passwordless OTP login), or "recovery" (password reset).
     */
    suspend fun verifyEmailOtp(
        email: String,
        otpCode: String,
        type: String = "signup",
        displayName: String = ""
    ): AuthResult = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext AuthResult.Failure("No internet connection. Connect to Wi-Fi or mobile data and retry.")
        }
        val cleanEmail = email.trim()
        val cleanCode = otpCode.filter(Char::isDigit).trim()
        if (cleanCode.length != 6) {
            return@withContext AuthResult.Failure("Enter the 6-digit verification code sent to your email.")
        }
        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val apiKey = currentApiKey()
        val body = JSONObject()
            .put("type", type)
            .put("email", cleanEmail)
            .put("token", cleanCode)
        val reqBuilder = Request.Builder()
            .url("$root/auth/v1/verify")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("apikey", apiKey)
            if (!apiKey.startsWith("sb_publishable_")) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }
        }
        try {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val friendly = parseServerError(response.code, raw)
                    DonzyxLogger.warn("AUTH", "OTP verify ($type) failed HTTP ${response.code}: $friendly")
                    return@withContext AuthResult.Failure(friendly, httpCode = response.code)
                }
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                    ?: return@withContext AuthResult.Failure("Invalid JSON returned by server.", httpCode = response.code)
                val session = parseSession(AuthBackendMode.SUPABASE, obj, cleanEmail, displayName)
                    ?: return@withContext AuthResult.Failure("Verification succeeded but no session token was returned.", httpCode = response.code)
                if (type != "recovery") {
                    persistSession(session)
                }
                DonzyxLogger.info("AUTH", "Email OTP ($type) verified for ${session.email}")
                AuthResult.Success(session)
            }
        } catch (e: Exception) {
            DonzyxLogger.error("AUTH", "OTP verify ($type) error", e)
            AuthResult.Failure(e.message ?: "Unable to verify code.")
        }
    }

    suspend fun verifySignupOtp(
        email: String,
        otpCode: String,
        displayName: String = ""
    ): AuthResult = verifyEmailOtp(email, otpCode, type = "signup", displayName = displayName)

    /**
     * Sends a 6-digit email OTP anytime (works for both new AND existing verified accounts).
     * Uses Supabase `POST /auth/v1/otp` with `create_user: true`.
     */
    suspend fun sendEmailOtp(email: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext Result.failure(IllegalStateException("No internet connection."))
        }
        val cleanEmail = email.trim()
        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val apiKey = currentApiKey()
        val body = JSONObject()
            .put("email", cleanEmail)
            .put("create_user", true)
        val reqBuilder = Request.Builder()
            .url("$root/auth/v1/otp")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("apikey", apiKey)
            if (!apiKey.startsWith("sb_publishable_")) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }
        }
        runCatching {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(parseServerError(response.code, raw))
                }
                DonzyxLogger.info("AUTH", "Email OTP requested for $cleanEmail")
                "6-digit login code sent to $cleanEmail."
            }
        }
    }

    /**
     * Sends a 6-digit password reset OTP via Supabase `POST /auth/v1/recover`.
     */
    suspend fun sendPasswordResetOtp(email: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext Result.failure(IllegalStateException("No internet connection."))
        }
        val cleanEmail = email.trim()
        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val apiKey = currentApiKey()
        val body = JSONObject().put("email", cleanEmail)
        val reqBuilder = Request.Builder()
            .url("$root/auth/v1/recover")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("apikey", apiKey)
            if (!apiKey.startsWith("sb_publishable_")) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }
        }
        runCatching {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(parseServerError(response.code, raw))
                }
                DonzyxLogger.info("AUTH", "Password reset OTP requested for $cleanEmail")
                "6-digit password reset code sent to $cleanEmail."
            }
        }
    }

    /**
     * Updates the authenticated user's password via Supabase `PUT /auth/v1/user`.
     */
    suspend fun updatePassword(accessToken: String, newPassword: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext Result.failure(IllegalStateException("No internet connection."))
        }
        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val apiKey = currentApiKey()
        val body = JSONObject().put("password", newPassword)
        val reqBuilder = Request.Builder()
            .url("$root/auth/v1/user")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .put(body.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("apikey", apiKey)
        }
        runCatching {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(parseServerError(response.code, raw))
                }
                DonzyxLogger.info("AUTH", "Password updated successfully")
                Unit
            }
        }
    }

    /**
     * Resends the Supabase signup confirmation OTP email via `POST /auth/v1/resend`.
     */
    suspend fun resendSignupOtp(email: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext Result.failure(IllegalStateException("No internet connection."))
        }
        val root = currentBaseUrl().removeSuffix("/auth/v1").trimEnd('/')
        val apiKey = currentApiKey()
        val body = JSONObject()
            .put("type", "signup")
            .put("email", email.trim())
        val reqBuilder = Request.Builder()
            .url("$root/auth/v1/resend")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("apikey", apiKey)
            if (!apiKey.startsWith("sb_publishable_")) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }
        }
        runCatching {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error(parseServerError(response.code, raw))
                }
                "Verification code resent to ${email.trim()}."
            }
        }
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
                message = "Authentication server is not configured yet.",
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
                if (session == null) {
                    return@withContext if (isRegister && detectedMode == AuthBackendMode.SUPABASE) {
                        val identities = obj.optJSONArray("identities")
                            ?: obj.optJSONObject("user")?.optJSONArray("identities")
                        val isExistingOrPending = identities != null && identities.length() == 0
                        if (isExistingOrPending) {
                            DonzyxLogger.warn("AUTH", "Signup returned empty identities for $email; attempting resend OTP")
                            val resendResult = resendSignupOtp(email)
                            if (resendResult.isSuccess) {
                                AuthResult.OtpRequired(
                                    email = email,
                                    displayName = displayName,
                                    message = "We sent a fresh 6-digit verification code to $email."
                                )
                            } else {
                                val errText = resendResult.exceptionOrNull()?.message.orEmpty()
                                val alreadyConfirmed = errText.contains("already", true) ||
                                    errText.contains("confirmed", true)
                                if (alreadyConfirmed) {
                                    AuthResult.Failure("This email is already registered and verified. Please sign in instead.")
                                } else {
                                    AuthResult.OtpRequired(
                                        email = email,
                                        displayName = displayName,
                                        message = "This email already requested a code. Check Inbox/Spam, or wait a moment and tap Resend Code. ${errText}".trim()
                                    )
                                }
                            }
                        } else {
                            DonzyxLogger.info("AUTH", "Signup succeeded; OTP verification required for $email")
                            AuthResult.OtpRequired(
                                email = email,
                                displayName = displayName,
                                message = "We sent a 6-digit verification code to $email. Enter it below to activate your account."
                            )
                        }
                    } else {
                        AuthResult.Failure(
                            if (isRegister) "Account created! Please check your email inbox to verify your account before signing in."
                            else "Server response did not contain a valid session access token.",
                            httpCode = response.code
                        )
                    }
                }

                persistSession(session)
                DonzyxLogger.info("AUTH", "Authenticated session saved for ${session.email}")
                AuthResult.Success(session)
            }
        } catch (e: java.net.SocketTimeoutException) {
            DonzyxLogger.warn("AUTH", "Auth request timed out: ${e.message}")
            AuthResult.Failure("Connection timed out after 30s. Check your internet speed and retry.")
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
                // Modern sb_publishable_ keys must be sent in `apikey` header (not as Bearer JWT)
                if (!apiKey.startsWith("sb_publishable_")) {
                    hdr["Authorization"] = "Bearer $apiKey"
                }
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
            code == 429 -> parsed.ifBlank { "Too many attempts. Please wait 60 seconds and retry." }
            else -> parsed.ifBlank { "Server returned HTTP $code." }
        }
    }

    fun persistVerifiedSession(session: AuthSession) = persistSession(session)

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
