package com.donzyx.ide.features.onboarding

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.auth.AuthResult
import com.donzyx.ide.core.data.datastore.AppSettings
import com.donzyx.ide.core.data.datastore.OnboardingStep
import com.donzyx.ide.core.data.manifests.DistroEntry
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxErrorBanner
import com.donzyx.ide.core.ui.components.DonzyxLogoMark
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.core.ui.theme.StackColors
import com.donzyx.ide.engine.diagnostics.CheckStatus
import com.donzyx.ide.engine.diagnostics.DeviceDiagnostics
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplashScreen(
    onGetStarted: () -> Unit,
    onSignIn: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(c.background, c.surface.copy(alpha = 0.65f), c.background)))
            .padding(DonzyxSpacing.xxl)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(Modifier.weight(1f))
            DonzyxLogoMark(size = 128.dp)
            Spacer(Modifier.height(DonzyxSpacing.xl))
            Text("Donzyx IDE", style = MaterialTheme.typography.displaySmall, color = c.textPrimary)
            Spacer(Modifier.height(DonzyxSpacing.xs))
            Text("Code • Build • Run • AI", style = MaterialTheme.typography.titleMedium, color = c.info)
            Spacer(Modifier.height(DonzyxSpacing.lg))
            Text(
                "The All-In-One Mobile AI-Powered Developer Environment\nfor Full Web, Android APK, Python, and C++",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(DonzyxSpacing.xl))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
            ) {
                DonzyxBadge("Full Web", color = StackColors.Web, icon = Icons.Rounded.Language)
                DonzyxBadge("Android APK", color = StackColors.Apk, icon = Icons.Rounded.Android)
                DonzyxBadge("Python", color = StackColors.Python, icon = Icons.Rounded.Code)
                DonzyxBadge("C++", color = StackColors.Cpp, icon = Icons.Rounded.Settings)
            }
            Spacer(Modifier.weight(1f))
            DonzyxButton(
                text = "Get Started",
                trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                onClick = onGetStarted,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(DonzyxSpacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Already have an account?", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                TextButton(onClick = onSignIn) {
                    Text("Sign In", color = c.accent, style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(
                "OpenCode Powered • v1.4.5-stable • PRoot Linux Architecture",
                style = MaterialTheme.typography.labelSmall,
                color = c.textMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun AuthScreen(
    initialMode: String,
    onBack: () -> Unit,
    onAuthenticated: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())

    var isRegister by remember { mutableStateOf(initialMode != "signin") }
    var email by remember { mutableStateOf(container.keystore.getString(KeystoreManager.KEY_AUTH_EMAIL).orEmpty()) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(container.keystore.getString(KeystoreManager.KEY_AUTH_NAME).orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }
    var acceptTerms by remember { mutableStateOf(false) }
    var keepSession by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(false) }
    var loadingLabel by remember { mutableStateOf("Please wait...") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Email OTP verification + Forgot Password state
    var otpStepActive by remember { mutableStateOf(false) }
    var otpMode by remember { mutableStateOf("signup") } // "signup" | "email" | "recovery"
    var otpEmail by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var otpMessage by remember { mutableStateOf("") }
    var resendingOtp by remember { mutableStateOf(false) }
    var resendCooldownSec by remember { mutableStateOf(0) }
    var forgotStepActive by remember { mutableStateOf(false) }
    var resetPasswordStepActive by remember { mutableStateOf(false) }
    var recoverySession by remember { mutableStateOf<com.donzyx.ide.core.auth.AuthSession?>(null) }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var showBiometricOptIn by remember { mutableStateOf(false) }

    LaunchedEffect(resendCooldownSec) {
        if (resendCooldownSec > 0) {
            kotlinx.coroutines.delay(1000L)
            resendCooldownSec -= 1
        }
    }

    val deviceId = container.deviceId

    // Strict 3-condition Biometric gating (Android 8–15 safe)
    val biometricSupported = remember(context) {
        runCatching {
            val mgr = BiometricManager.from(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
            }
        }.getOrDefault(false)
    }
    val hasRegisteredAccount = settings.hasRegisteredAccount && container.keystore.hasRegisteredAccount()
    val showBiometricButton = !otpStepActive && hasRegisteredAccount && biometricSupported && settings.biometricEnabled

    fun submit() {
        if (isLoading) return
        errorMsg = null
        val emailTrim = email.trim()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(emailTrim).matches()) {
            errorMsg = "Enter a valid email address."
            return
        }
        if (password.length < 8) {
            errorMsg = "Password must be at least 8 characters."
            return
        }
        if (isRegister && password != confirmPassword) {
            errorMsg = "Passwords do not match."
            return
        }
        if (isRegister && !acceptTerms) {
            errorMsg = "Please accept the Terms of Service & Privacy Policy."
            return
        }
        if (!container.authService.isNetworkAvailable()) {
            errorMsg = "No internet connection. Connect to Wi-Fi or mobile data and try again."
            return
        }

        loadingLabel = if (isRegister) "Creating your account..." else "Signing in..."
        isLoading = true
        scope.launch {
            val result = if (isRegister) {
                container.authService.register(emailTrim, password, displayName, deviceId)
            } else {
                container.authService.signIn(emailTrim, password, deviceId)
            }
            isLoading = false
            when (result) {
                is AuthResult.Success -> {
                    container.keystore.putString(KeystoreManager.KEY_KEEP_SESSION, keepSession.toString())
                    container.settingsStore.setDisplayName(result.session.displayName)
                    container.settingsStore.setHasRegisteredAccount(true)
                    container.settingsStore.setOnboardingStep(OnboardingStep.DEVICE_CHECK)
                    if (isRegister && biometricSupported && !settings.biometricEnabled) {
                        showBiometricOptIn = true
                    } else {
                        onAuthenticated()
                    }
                }
                is AuthResult.OtpRequired -> {
                    otpEmail = result.email
                    otpMode = "signup"
                    otpMessage = result.message
                    otpCode = ""
                    otpStepActive = true
                    forgotStepActive = false
                    resetPasswordStepActive = false
                    resendCooldownSec = 60
                    errorMsg = null
                    onToast("6-digit verification code sent to ${result.email}", false)
                }
                is AuthResult.Failure -> {
                    errorMsg = result.message
                }
            }
        }
    }

    fun requestEmailOtpLogin() {
        if (isLoading) return
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            errorMsg = "Enter a valid email address first."
            return
        }
        errorMsg = null
        loadingLabel = "Sending 6-digit OTP..."
        isLoading = true
        scope.launch {
            val r = container.authService.sendEmailOtp(cleanEmail)
            isLoading = false
            r.onSuccess { msg ->
                otpEmail = cleanEmail
                otpMode = "email"
                otpMessage = msg
                otpCode = ""
                otpStepActive = true
                forgotStepActive = false
                resetPasswordStepActive = false
                resendCooldownSec = 60
                onToast(msg, false)
            }.onFailure {
                errorMsg = it.message ?: "Failed to send verification code."
            }
        }
    }

    fun requestPasswordReset() {
        if (isLoading) return
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            errorMsg = "Enter the email address for your account."
            return
        }
        errorMsg = null
        loadingLabel = "Sending reset code..."
        isLoading = true
        scope.launch {
            val r = container.authService.sendPasswordResetOtp(cleanEmail)
            isLoading = false
            r.onSuccess { msg ->
                otpEmail = cleanEmail
                otpMode = "recovery"
                otpMessage = msg
                otpCode = ""
                forgotStepActive = false
                otpStepActive = true
                resetPasswordStepActive = false
                resendCooldownSec = 60
                onToast(msg, false)
            }.onFailure {
                errorMsg = it.message ?: "Failed to send reset code."
            }
        }
    }

    fun submitNewPassword() {
        if (isLoading) return
        val session = recoverySession
        if (session == null) {
            errorMsg = "Recovery session expired. Please request a new reset code."
            return
        }
        if (newPassword.length < 8) {
            errorMsg = "New password must be at least 8 characters."
            return
        }
        if (newPassword != confirmNewPassword) {
            errorMsg = "Passwords do not match."
            return
        }
        errorMsg = null
        loadingLabel = "Updating password..."
        isLoading = true
        scope.launch {
            val r = container.authService.updatePassword(session.accessToken, newPassword)
            isLoading = false
            r.onSuccess {
                container.authService.persistVerifiedSession(session)
                container.keystore.putString(KeystoreManager.KEY_KEEP_SESSION, "true")
                container.settingsStore.setDisplayName(session.displayName)
                container.settingsStore.setHasRegisteredAccount(true)
                container.settingsStore.setOnboardingStep(OnboardingStep.DEVICE_CHECK)
                onToast("Password updated! Signed in.", false)
                onAuthenticated()
            }.onFailure {
                errorMsg = it.message ?: "Failed to update password."
            }
        }
    }

    fun submitOtp() {
        if (isLoading) return
        errorMsg = null
        val clean = otpCode.filter(Char::isDigit).trim()
        if (clean.length != 6) {
            errorMsg = "Enter the 6-digit verification code from your email."
            return
        }
        loadingLabel = "Verifying code..."
        isLoading = true
        scope.launch {
            val result = container.authService.verifyEmailOtp(otpEmail, clean, type = otpMode, displayName = displayName)
            isLoading = false
            when (result) {
                is AuthResult.Success -> {
                    if (otpMode == "recovery") {
                        recoverySession = result.session
                        newPassword = ""
                        confirmNewPassword = ""
                        otpStepActive = false
                        resetPasswordStepActive = true
                        errorMsg = null
                        onToast("Code verified! Set your new password.", false)
                    } else {
                        container.keystore.putString(KeystoreManager.KEY_KEEP_SESSION, "true")
                        container.settingsStore.setDisplayName(result.session.displayName)
                        container.settingsStore.setHasRegisteredAccount(true)
                        container.settingsStore.setOnboardingStep(OnboardingStep.DEVICE_CHECK)
                        onToast("Email verified! Welcome to Donzyx IDE.", false)
                        if (biometricSupported && !settings.biometricEnabled) {
                            showBiometricOptIn = true
                        } else {
                            onAuthenticated()
                        }
                    }
                }
                is AuthResult.Failure -> errorMsg = result.message
                is AuthResult.OtpRequired -> errorMsg = result.message
            }
        }
    }

    fun triggerBiometricLogin() {
        val activity = context as? FragmentActivity
        if (activity == null || !showBiometricButton) return
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Donzyx IDE")
            .setSubtitle("Verify your identity to continue")
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                } else {
                    setNegativeButtonText("Cancel")
                }
            }
            .build()
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    scope.launch { container.settingsStore.setOnboardingStep(OnboardingStep.DEVICE_CHECK) }
                    onAuthenticated()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onToast(errString.toString(), true)
                }
            }
        )
        runCatching { prompt.authenticate(promptInfo) }
            .onFailure { onToast("Biometric prompt failed: ${it.message}", true) }
    }

    Box(modifier = Modifier.fillMaxSize().background(c.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            DonzyxTopBar(
                title = "Donzyx IDE",
                onBack = if (isLoading) null else {
                    {
                        when {
                            resetPasswordStepActive -> { resetPasswordStepActive = false; errorMsg = null }
                            forgotStepActive -> { forgotStepActive = false; errorMsg = null }
                            otpStepActive -> { otpStepActive = false; errorMsg = null }
                            else -> onBack()
                        }
                    }
                },
                leadingContent = {
                    DonzyxLogoMark(size = 26.dp)
                    Spacer(Modifier.width(6.dp))
                }
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(DonzyxSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (resetPasswordStepActive) {
                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    Text("Set New Password", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
                    Spacer(Modifier.height(DonzyxSpacing.xs))
                    Text(
                        "Choose a strong new password (at least 8 characters).",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(DonzyxSpacing.xl))
                    DonzyxTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; errorMsg = null },
                        label = "New Password",
                        leadingIcon = Icons.Rounded.Lock,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(DonzyxSpacing.md))
                    DonzyxTextField(
                        value = confirmNewPassword,
                        onValueChange = { confirmNewPassword = it; errorMsg = null },
                        label = "Confirm New Password",
                        leadingIcon = Icons.Rounded.Lock,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg != null) {
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        DonzyxErrorBanner(message = "Reset Error", detail = errorMsg, retryLabel = "Retry", onRetry = ::submitNewPassword)
                    }
                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    DonzyxButton(
                        text = "Update Password & Sign In",
                        onClick = ::submitNewPassword,
                        enabled = !isLoading,
                        loading = isLoading,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (forgotStepActive) {
                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    Text("Forgot Password", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
                    Spacer(Modifier.height(DonzyxSpacing.xs))
                    Text(
                        "Enter your account email to receive a 6-digit password reset code.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(DonzyxSpacing.xl))
                    DonzyxTextField(
                        value = email,
                        onValueChange = { email = it; errorMsg = null },
                        label = "Email Address",
                        placeholder = "you@example.com",
                        leadingIcon = Icons.Rounded.Email,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg != null) {
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        DonzyxErrorBanner(message = "Reset Error", detail = errorMsg, retryLabel = "Retry", onRetry = ::requestPasswordReset)
                    }
                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    DonzyxButton(
                        text = "Send 6-Digit Reset Code",
                        onClick = ::requestPasswordReset,
                        enabled = !isLoading,
                        loading = isLoading,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    TextButton(onClick = { forgotStepActive = false; errorMsg = null }) {
                        Text("Back to Sign In", color = c.textSecondary)
                    }
                } else if (otpStepActive) {
                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(c.accentSoft)
                            .border(1.5.dp, c.accent.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, tint = c.accent, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    Text(
                        when (otpMode) {
                            "recovery" -> "Reset Password Code"
                            "email" -> "Sign-In Verification"
                            else -> "Verify Your Email"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(DonzyxSpacing.xs))
                    Text(
                        otpMessage.ifBlank { "Enter the 6-digit verification code sent to $otpEmail." },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(DonzyxSpacing.xl))
                    DonzyxTextField(
                        value = otpCode,
                        onValueChange = { otpCode = it.filter(Char::isDigit).take(6); errorMsg = null },
                        label = "6-Digit Verification Code",
                        placeholder = "123456",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorMsg != null) {
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        DonzyxErrorBanner(message = "Verification Error", detail = errorMsg, retryLabel = "Retry", onRetry = ::submitOtp)
                    }
                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    DonzyxButton(
                        text = if (otpMode == "recovery") "Verify & Reset Password" else "Verify & Continue",
                        onClick = ::submitOtp,
                        enabled = !isLoading && otpCode.length == 6,
                        loading = isLoading,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            enabled = !resendingOtp && !isLoading && resendCooldownSec == 0,
                            onClick = {
                                resendingOtp = true
                                errorMsg = null
                                scope.launch {
                                    val r = when (otpMode) {
                                        "recovery" -> container.authService.sendPasswordResetOtp(otpEmail)
                                        "email" -> container.authService.sendEmailOtp(otpEmail)
                                        else -> container.authService.resendSignupOtp(otpEmail)
                                    }
                                    resendingOtp = false
                                    r.onSuccess {
                                        resendCooldownSec = 60
                                        onToast(it, false)
                                    }.onFailure {
                                        errorMsg = it.message ?: "Failed to resend code."
                                    }
                                }
                            }
                        ) {
                            val resendLabel = when {
                                resendingOtp -> "Sending..."
                                resendCooldownSec > 0 -> "Resend (${resendCooldownSec}s)"
                                else -> "Resend Code"
                            }
                            Text(resendLabel, color = if (resendCooldownSec > 0) c.textMuted else c.accent)
                        }
                        Text("•", color = c.textMuted)
                        TextButton(onClick = { otpStepActive = false; isRegister = false; errorMsg = null }) {
                            Text("Back to Sign In", color = c.textSecondary)
                        }
                    }
                } else {
                    Text(
                        text = if (isRegister) "Create Account" else "Sign In",
                        style = MaterialTheme.typography.headlineMedium,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(DonzyxSpacing.xs))
                    Text(
                        text = if (isRegister) "Sign up with your email to receive a verification code."
                        else "Welcome back! Sign in to access your workspace.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(DonzyxSpacing.xl))

                    if (isRegister) {
                        DonzyxTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = "Display Name",
                            placeholder = "Your name",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(DonzyxSpacing.md))
                    }

                    DonzyxTextField(
                        value = email,
                        onValueChange = { email = it; errorMsg = null },
                        label = "Email Address",
                        placeholder = "you@example.com",
                        leadingIcon = Icons.Rounded.Email,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(DonzyxSpacing.md))

                    DonzyxTextField(
                        value = password,
                        onValueChange = { password = it; errorMsg = null },
                        label = "Password",
                        leadingIcon = Icons.Rounded.Lock,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailing = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle password",
                                    tint = c.textSecondary
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isRegister) {
                        Spacer(Modifier.height(DonzyxSpacing.md))
                        DonzyxTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it; errorMsg = null },
                            label = "Confirm Password",
                            leadingIcon = Icons.Rounded.Lock,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = if (isRegister) acceptTerms else keepSession,
                            onCheckedChange = { if (isRegister) acceptTerms = it else keepSession = it },
                            colors = CheckboxDefaults.colors(checkedColor = c.accent, uncheckedColor = c.textMuted)
                        )
                        Text(
                            text = if (isRegister) "I agree to the Terms of Service & Privacy Policy" else "Keep session active",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    }

                    if (errorMsg != null) {
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        DonzyxErrorBanner(
                            message = if (isRegister) "Registration Error" else "Sign-In Error",
                            detail = errorMsg,
                            retryLabel = "Retry",
                            onRetry = ::submit
                        )
                    }

                    if (!isRegister) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { forgotStepActive = true; errorMsg = null }) {
                                Text("Forgot password?", style = MaterialTheme.typography.bodySmall, color = c.accent)
                            }
                        }
                    }

                    Spacer(Modifier.height(DonzyxSpacing.md))
                    DonzyxButton(
                        text = if (isRegister) "Create Account" else "Sign In",
                        onClick = ::submit,
                        enabled = !isLoading,
                        loading = isLoading,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!isRegister) {
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        DonzyxButton(
                            text = "Sign in with Email OTP",
                            variant = ButtonVariant.Secondary,
                            leadingIcon = Icons.Rounded.MarkEmailRead,
                            enabled = !isLoading,
                            onClick = ::requestEmailOtpLogin,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    DonzyxButton(
                        text = "Continue with Google",
                        variant = ButtonVariant.Secondary,
                        enabled = !isLoading,
                        onClick = {
                            if (!container.authService.isNetworkAvailable()) {
                                errorMsg = "No internet connection. Connect to Wi-Fi or mobile data first."
                                return@DonzyxButton
                            }
                            loadingLabel = "Opening Google Sign-In..."
                            isLoading = true
                            errorMsg = null
                            scope.launch {
                                val st = container.authService.fetchSupabaseStatus()
                                isLoading = false
                                when {
                                    !st.reachable -> errorMsg = "Unable to reach authentication server (${st.error ?: "offline"})."
                                    !st.googleEnabled -> errorMsg = "Google Sign-In is currently unavailable. Please use email sign-up or try again later."
                                    else -> {
                                        val authUrl = container.authService.buildGoogleOAuthUrl(deviceId)
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)))
                                        }.onFailure {
                                            errorMsg = "No browser available to complete Google sign-in."
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (showBiometricButton) {
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        DonzyxButton(
                            text = "Unlock with Biometrics",
                            variant = ButtonVariant.Secondary,
                            leadingIcon = Icons.Rounded.Fingerprint,
                            onClick = ::triggerBiometricLogin,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(DonzyxSpacing.lg))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (isRegister) "Already have an account?" else "Need an account?",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                        TextButton(onClick = { isRegister = !isRegister; errorMsg = null }, enabled = !isLoading) {
                            Text(
                                if (isRegister) "Sign In" else "Create Account",
                                color = c.accent,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        // Real network-dependent loading overlay (NO fake delay!)
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                DonzyxCard(highlighted = true, modifier = Modifier.padding(DonzyxSpacing.xxl)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(DonzyxSpacing.md)) {
                        CircularProgressIndicator(color = c.accent, strokeWidth = 3.dp, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(DonzyxSpacing.md))
                        Text(loadingLabel, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text("Please keep the app open while we verify.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    if (showBiometricOptIn) {
        AlertDialog(
            onDismissRequest = { showBiometricOptIn = false; onAuthenticated() },
            title = { Text("Enable Biometric Unlock?") },
            text = { Text("Would you like to unlock Donzyx IDE with your fingerprint/screen lock next time?") },
            confirmButton = {
                TextButton(onClick = {
                    showBiometricOptIn = false
                    scope.launch {
                        container.settingsStore.setBiometricEnabled(true)
                        onAuthenticated()
                    }
                }) { Text("Enable") }
            },
            dismissButton = {
                TextButton(onClick = { showBiometricOptIn = false; onAuthenticated() }) { Text("Not Now") }
            }
        )
    }
}

@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    onContinue: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())
    var scanCount by remember { mutableStateOf(0) }

    val snapshot = remember(scanCount, settings.activeDistroId) {
        DeviceDiagnostics.scan(
            context = context,
            rootFsInstalled = container.prootRuntime.isRootFsVerified(settings.activeDistroId),
            deviceId = container.deviceId
        )
    }

    LaunchedEffect(Unit) {
        container.settingsStore.setOnboardingStep(OnboardingStep.DEVICE_CHECK)
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Device Diagnostics",
            onBack = onBack,
            actions = {
                IconButton(onClick = { scanCount++ }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Re-scan", tint = c.textPrimary)
                }
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(
                highlighted = !snapshot.hasFailure,
                borderColor = if (snapshot.hasFailure) c.error.copy(alpha = 0.5f) else c.info.copy(alpha = 0.45f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.lg)) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(c.info.copy(alpha = 0.14f))
                            .border(2.dp, if (snapshot.hasFailure) c.error else c.info, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (snapshot.hasFailure) Icons.Rounded.ErrorOutline else Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (snapshot.hasFailure) c.error else c.info,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        DonzyxBadge(
                            text = if (snapshot.hasFailure) "ACTION REQUIRED" else "COMPATIBILITY VERIFIED",
                            color = if (snapshot.hasFailure) c.error else c.info
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("System Compatibility Check", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(snapshot.model, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }

            snapshot.items.forEach { item ->
                val statusColor = when (item.status) {
                    CheckStatus.PASS -> c.success
                    CheckStatus.WARN -> c.warning
                    CheckStatus.FAIL -> c.error
                }
                val statusIcon = when (item.status) {
                    CheckStatus.PASS -> Icons.Rounded.CheckCircle
                    CheckStatus.WARN -> Icons.Rounded.WarningAmber
                    CheckStatus.FAIL -> Icons.Rounded.ErrorOutline
                }
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(statusColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(statusIcon, contentDescription = item.status.name, tint = statusColor, modifier = Modifier.size(22.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text(item.summary, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            if (item.detail.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(item.detail, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                            }
                        }
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Column(modifier = Modifier.padding(DonzyxSpacing.lg)) {
                DonzyxButton(
                    text = "Continue Setup",
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        scope.launch { container.settingsStore.setOnboardingStep(OnboardingStep.DISTRO) }
                        onContinue()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun DistroPickerScreen(
    onBack: () -> Unit,
    onInstallDistro: (String) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var distros by remember { mutableStateOf<List<DistroEntry>>(emptyList()) }
    var selectedId by remember { mutableStateOf("ubuntu-24.04") }

    LaunchedEffect(Unit) {
        container.settingsStore.setOnboardingStep(OnboardingStep.DISTRO)
        distros = container.manifestRepo.loadDistros().distros
        if (distros.isNotEmpty()) {
            selectedId = distros.firstOrNull { it.recommended }?.id ?: distros.first().id
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "Choose Linux Distribution", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            Text("Select Linux Environment", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
            Text(
                "Downloads the official Linux RootFS tarball and runs real apt-get / apk compiler installation inside PRoot.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )

            distros.forEach { d ->
                val selected = d.id == selectedId
                val brandColor = when {
                    d.id.startsWith("ubuntu") -> Color(0xFFE95420)
                    d.id.startsWith("debian") -> Color(0xFFD70A53)
                    else -> Color(0xFF0D597F)
                }
                DonzyxCard(
                    modifier = Modifier.fillMaxWidth(),
                    highlighted = selected,
                    onClick = { selectedId = d.id }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(brandColor.copy(alpha = 0.2f))
                                .border(1.5.dp, brandColor.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                d.name.take(2).uppercase(),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = brandColor
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text("${d.name} (${d.subtitle})", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Spacer(Modifier.height(4.dp))
                            DonzyxBadge(
                                text = "${d.badge} • ~${d.estimatedMb} MB tarball",
                                color = if (d.experimental) c.warning else c.accent
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(d.description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            if (d.warning.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Warning: ${d.warning}", style = MaterialTheme.typography.labelSmall, color = c.warning)
                            }
                        }
                        RadioButton(
                            selected = selected,
                            onClick = { selectedId = d.id },
                            colors = RadioButtonDefaults.colors(selectedColor = c.accent, unselectedColor = c.textMuted)
                        )
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
            ) {
                Text(
                    "Requires Wi-Fi/data + 1.2 GB+ free storage for compilers.",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = "Install",
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        scope.launch {
                            container.settingsStore.setActiveDistro(selectedId)
                            container.terminalManager.activeDistroId = selectedId
                            container.settingsStore.setOnboardingStep(OnboardingStep.INSTALL)
                            onInstallDistro(selectedId)
                        }
                    }
                )
            }
        }
    }
}
