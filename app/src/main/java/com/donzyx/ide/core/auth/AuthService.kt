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
import java.util.concurrent.TimeUnit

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

data class AuthServerStatus(
    val reachable: Boolean,
    val emailEnabled: Boolean = false,
    val googleEnabled: Boolean = false,
    val autoConfirmEmail: Boolean = false,
    val error: String? = null
)

/**
 * Real network authentication client backed by TiDB Cloud (PostgreSQL-compatible)
 * via Vercel Serverless API (`https://donzyx-ide-panel.vercel.app/api/auth/`).
 * Zero database credentials are stored inside the APK.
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
        keystore.getString(KeystoreManager.KEY_AUTH_BASE_URL)?.trim()?.takeIf {
            it.isNotBlank() && !it.contains("supabase.co", true)
        } ?: BuildConfig.AUTH_API_URL

    fun saveAuthServerConfig(baseUrl: String, apiKey: String = "") {
        keystore.putString(KeystoreManager.KEY_AUTH_BASE_URL, baseUrl.trim().trimEnd('/'))
        if (apiKey.isNotBlank()) keystore.putString(KeystoreManager.KEY_AUTH_API_KEY, apiKey.trim())
    }

    suspend fun fetchSupabaseStatus(): AuthServerStatus = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext AuthServerStatus(reachable = false, error = "No internet connection")
        }
        val req = Request.Builder()
            .url("${currentBaseUrl()}/api/auth/health")
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext AuthServerStatus(reachable = false, error = "HTTP ${resp.code}")
                }
                val obj = JSONObject(resp.body?.string().orEmpty())
                AuthServerStatus(
                    reachable = obj.optString("status") == "ok",
                    emailEnabled = obj.optBoolean("smtpConfigured", true),
                    googleEnabled = obj.optBoolean("googleOAuthConfigured", false),
                    autoConfirmEmail = false
                )
            }
        }.getOrElse {
            AuthServerStatus(reachable = false, error = it.message)
        }
    }

    fun buildGoogleOAuthUrl(deviceId: String): String =
        "${currentBaseUrl()}/api/auth/google?device_id=${Uri.encode(deviceId)}"

    suspend fun completeOAuthCallback(uri: Uri): AuthResult = withContext(Dispatchers.IO) {
        val params = parseCallbackParams(uri)
        val errDesc = params["error_description"] ?: params["error"]
        if (!errDesc.isNullOrBlank()) {
            return@withContext AuthResult.Failure(errDesc.replace('+', ' '))
        }
        val accessToken = params["access_token"].orEmpty().trim()
        if (accessToken.isBlank()) {
            return@withContext AuthResult.Failure("Google sign-in callback did not include an access token.")
        }
        val req = Request.Builder()
            .url("${currentBaseUrl()}/api/auth/me")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AuthResult.Failure(parseError(resp.code, raw), httpCode = resp.code)
                }
                val obj = JSONObject(raw)
                val userObj = obj.optJSONObject("user")
                val email = userObj?.optString("email").orEmpty().ifBlank { params["email"].orEmpty() }
                val name = userObj?.optString("display_name").orEmpty()
                    .ifBlank { params["name"].orEmpty() }
                    .ifBlank { email.substringBefore("@") }
                val userId = userObj?.optString("id").orEmpty().ifBlank { params["user_id"].orEmpty() }
                val session = AuthSession(userId, email, name, accessToken)
                persistSession(session)
                DonzyxLogger.info("AUTH", "Google OAuth session verified (TiDB) for $email")
                AuthResult.Success(session)
            }
        } catch (e: Exception) {
            DonzyxLogger.error("AUTH", "Google OAuth verification failed", e)
            AuthResult.Failure("Failed verifying Google session: ${e.message}")
        }
    }

    private fun parseCallbackParams(uri: Uri): Map<String, String> {
        val map = mutableMapOf<String, String>()
        listOfNotNull(uri.query, uri.fragment).forEach { segment ->
            segment.split('&').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) map[Uri.decode(pair.substring(0, idx))] = Uri.decode(pair.substring(idx + 1))
            }
        }
        return map
    }

    suspend fun register(
        email: String,
        password: String,
        displayName: String,
        deviceId: String
    ): AuthResult = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext AuthResult.Failure("No internet connection. Connect to Wi-Fi or mobile data and retry.")
        }
        val cleanEmail = email.trim().lowercase()
        val cleanName = displayName.trim().ifEmpty { cleanEmail.substringBefore("@") }
        val body = JSONObject()
            .put("email", cleanEmail)
            .put("password", password)
            .put("display_name", cleanName)
            .put("device_id", deviceId)

        postAuth("/api/auth/register", body) { code, obj ->
            if (obj.optBoolean("otp_required", true)) {
                AuthResult.OtpRequired(
                    email = obj.optString("email", cleanEmail),
                    displayName = obj.optString("display_name", cleanName),
                    message = obj.optString("message", "We sent a 6-digit verification code to $cleanEmail.")
                )
            } else {
                val session = parseSession(obj, cleanEmail, cleanName)
                if (session != null) {
                    persistSession(session)
                    AuthResult.Success(session)
                } else {
                    AuthResult.Failure("Unexpected register response (HTTP $code).", httpCode = code)
                }
            }
        }
    }

    suspend fun signIn(
        email: String,
        password: String,
        deviceId: String
    ): AuthResult = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext AuthResult.Failure("No internet connection. Connect to Wi-Fi or mobile data and retry.")
        }
        val cleanEmail = email.trim().lowercase()
        val body = JSONObject()
            .put("email", cleanEmail)
            .put("password", password)
            .put("device_id", deviceId)

        postAuth("/api/auth/login", body) { code, obj ->
            if (obj.optBoolean("otp_required", false)) {
                AuthResult.OtpRequired(
                    email = obj.optString("email", cleanEmail),
                    displayName = obj.optString("display_name", cleanEmail.substringBefore("@")),
                    message = obj.optString("message", "Please verify your email with the 6-digit code we sent.")
                )
            } else {
                val session = parseSession(obj, cleanEmail, "")
                    ?: return@postAuth AuthResult.Failure("Missing access token in login response.", httpCode = code)
                persistSession(session)
                AuthResult.Success(session)
            }
        }
    }

    suspend fun verifyEmailOtp(
        email: String,
        otpCode: String,
        type: String = "signup",
        displayName: String = ""
    ): AuthResult = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) {
            return@withContext AuthResult.Failure("No internet connection. Connect to Wi-Fi or mobile data and retry.")
        }
        val cleanEmail = email.trim().lowercase()
        val cleanCode = otpCode.filter(Char::isDigit).trim()
        if (cleanCode.length != 6) {
            return@withContext AuthResult.Failure("Enter the 6-digit verification code sent to your email.")
        }
        val body = JSONObject()
            .put("email", cleanEmail)
            .put("token", cleanCode)
            .put("type", type)

        postAuth("/api/auth/verify-otp", body) { code, obj ->
            val session = parseSession(obj, cleanEmail, displayName)
                ?: return@postAuth AuthResult.Failure("Verification succeeded but no session token was returned.", httpCode = code)
            if (type != "recovery") {
                persistSession(session)
            }
            AuthResult.Success(session)
        }
    }

    suspend fun verifySignupOtp(
        email: String,
        otpCode: String,
        displayName: String = ""
    ): AuthResult = verifyEmailOtp(email, otpCode, type = "signup", displayName = displayName)

    suspend fun resendSignupOtp(email: String, type: String = "signup"): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext Result.failure(IllegalStateException("No internet connection."))
        val body = JSONObject().put("email", email.trim().lowercase()).put("type", type)
        postMessage("/api/auth/resend-otp", body, "New 6-digit code sent to ${email.trim()}.")
    }

    suspend fun sendEmailOtp(email: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext Result.failure(IllegalStateException("No internet connection."))
        val body = JSONObject().put("email", email.trim().lowercase())
        postMessage("/api/auth/otp-login", body, "6-digit login code sent to ${email.trim()}.")
    }

    suspend fun sendPasswordResetOtp(email: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext Result.failure(IllegalStateException("No internet connection."))
        val body = JSONObject().put("email", email.trim().lowercase())
        postMessage("/api/auth/forgot-password", body, "6-digit password reset code sent to ${email.trim()}.")
    }

    suspend fun updatePassword(accessToken: String, newPassword: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext Result.failure(IllegalStateException("No internet connection."))
        val body = JSONObject().put("password", newPassword)
        val req = Request.Builder()
            .url("${currentBaseUrl()}/api/auth/reset-password")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(resp.code, raw))
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                val upgradedToken = obj?.optString("access_token").orEmpty()
                if (upgradedToken.isNotBlank()) {
                    keystore.putString(KeystoreManager.KEY_SESSION_TOKEN, upgradedToken)
                }
                Unit
            }
        }
    }

    suspend fun sendChangePasswordOtp(): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext Result.failure(IllegalStateException("No internet connection."))
        val token = keystore.getString(KeystoreManager.KEY_SESSION_TOKEN).orEmpty().trim()
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("You must be signed in to request an OTP."))
        val req = Request.Builder()
            .url("${currentBaseUrl()}/api/auth/send-password-otp")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(resp.code, raw))
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                obj?.optString("message")?.takeIf { it.isNotBlank() } ?: "6-digit OTP sent to your email."
            }
        }
    }

    suspend fun changePassword(currentPassword: String, newPassword: String, otpCode: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext Result.failure(IllegalStateException("No internet connection."))
        val token = keystore.getString(KeystoreManager.KEY_SESSION_TOKEN).orEmpty().trim()
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("You must be signed in to change your password."))
        val cleanOtp = otpCode.filter(Char::isDigit).trim()
        if (cleanOtp.length != 6) {
            return@withContext Result.failure(IllegalStateException("Enter the 6-digit OTP code sent to your email."))
        }
        val body = JSONObject()
            .put("current_password", currentPassword)
            .put("new_password", newPassword)
            .put("otp_code", cleanOtp)
        val req = Request.Builder()
            .url("${currentBaseUrl()}/api/auth/change-password")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(resp.code, raw))
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                val upgradedToken = obj?.optString("access_token").orEmpty()
                if (upgradedToken.isNotBlank()) {
                    keystore.putString(KeystoreManager.KEY_SESSION_TOKEN, upgradedToken)
                }
                obj?.optString("message")?.takeIf { it.isNotBlank() } ?: "Password updated successfully."
            }
        }
    }

    suspend fun updateProfileName(displayName: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext Result.failure(IllegalStateException("No internet connection."))
        val token = keystore.getString(KeystoreManager.KEY_SESSION_TOKEN).orEmpty().trim()
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("Not signed in."))
        val body = JSONObject().put("display_name", displayName.trim())
        val req = Request.Builder()
            .url("${currentBaseUrl()}/api/auth/profile")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(resp.code, raw))
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                val upgradedToken = obj?.optString("access_token").orEmpty()
                if (upgradedToken.isNotBlank()) {
                    keystore.putString(KeystoreManager.KEY_SESSION_TOKEN, upgradedToken)
                }
                keystore.putString(KeystoreManager.KEY_AUTH_NAME, displayName.trim())
                displayName.trim()
            }
        }
    }

    private fun postAuth(
        path: String,
        body: JSONObject,
        onSuccess: (Int, JSONObject) -> AuthResult
    ): AuthResult {
        val req = Request.Builder()
            .url("${currentBaseUrl()}$path")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val friendly = parseError(resp.code, raw)
                    DonzyxLogger.warn("AUTH", "$path failed HTTP ${resp.code}: $friendly")
                    return AuthResult.Failure(friendly, httpCode = resp.code)
                }
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                    ?: return AuthResult.Failure("Invalid JSON returned by server.", httpCode = resp.code)
                onSuccess(resp.code, obj)
            }
        } catch (e: java.net.SocketTimeoutException) {
            AuthResult.Failure("Connection timed out after 30s. Check your internet speed and retry.")
        } catch (e: java.io.IOException) {
            AuthResult.Failure("Network error: ${e.message ?: "Unable to reach auth server"}")
        } catch (e: Exception) {
            DonzyxLogger.error("AUTH", "Unexpected auth error on $path", e)
            AuthResult.Failure(e.message ?: "Unexpected authentication error")
        }
    }

    private fun postMessage(path: String, body: JSONObject, fallbackOk: String): Result<String> {
        val req = Request.Builder()
            .url("${currentBaseUrl()}$path")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(parseError(resp.code, raw))
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                obj?.optString("message")?.takeIf { it.isNotBlank() } ?: fallbackOk
            }
        }
    }

    private fun parseSession(obj: JSONObject, fallbackEmail: String, fallbackName: String): AuthSession? {
        val token = obj.optString("access_token").trim()
        if (token.isBlank()) return null
        val userObj = obj.optJSONObject("user")
        val userId = userObj?.optString("id").orEmpty().ifBlank { "usr-${fallbackEmail.hashCode()}" }
        val email = userObj?.optString("email").orEmpty().ifBlank { fallbackEmail }
        val name = userObj?.optString("display_name").orEmpty()
            .ifBlank { fallbackName.ifBlank { email.substringBefore("@") } }
        return AuthSession(userId, email, name, token)
    }

    private fun parseError(code: Int, raw: String): String {
        val parsed = runCatching {
            val obj = JSONObject(raw)
            obj.optString("error")
                .ifBlank { obj.optString("message") }
                .ifBlank { obj.optString("msg") }
        }.getOrDefault("")
        return parsed.ifBlank { "Server returned HTTP $code." }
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
