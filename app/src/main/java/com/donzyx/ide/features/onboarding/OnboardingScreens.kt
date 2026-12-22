package com.donzyx.ide.features.onboarding

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.manifests.DistroEntry
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxLogoMark
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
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
            .background(
                Brush.verticalGradient(
                    colors = listOf(c.background, c.surface.copy(alpha = 0.65f), c.background)
                )
            )
            .padding(DonzyxSpacing.xxl)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(Modifier.weight(1f))
            DonzyxLogoMark(size = 132.dp)
            Spacer(Modifier.height(DonzyxSpacing.xl))
            Text(
                text = "Donzyx IDE",
                style = MaterialTheme.typography.displaySmall,
                color = c.textPrimary
            )
            Spacer(Modifier.height(DonzyxSpacing.xs))
            Text(
                text = "Code • Build • Run • AI",
                style = MaterialTheme.typography.titleMedium,
                color = c.info
            )
            Spacer(Modifier.height(DonzyxSpacing.lg))
            Text(
                text = "The All-In-One Mobile AI-Powered Developer Environment\nfor Full Web, Android APK, Python, and C++",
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
            Spacer(Modifier.height(DonzyxSpacing.xs))
            Text(
                text = "OpenCode Powered • v1.4.2-stable • PRoot Linux Architecture",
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

    var isRegister by remember { mutableStateOf(initialMode != "signin") }
    var email by remember { mutableStateOf(container.keystore.getString(KeystoreManager.KEY_AUTH_EMAIL).orEmpty()) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(container.keystore.getString(KeystoreManager.KEY_AUTH_NAME).orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }
    var acceptTerms by remember { mutableStateOf(true) }
    var keepSession by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val deviceId = container.deviceId

    fun copyDeviceId() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Donzyx Device ID", deviceId))
        onToast("Device ID copied: $deviceId", false)
    }

    fun submit() {
        errorMsg = null
        val emailTrim = email.trim()
        if (!emailTrim.contains("@") || !emailTrim.contains(".")) {
            errorMsg = "Enter a valid email address."
            return
        }
        if (password.length < 6) {
            errorMsg = "Password must be at least 6 characters."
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
        val finalName = displayName.trim().ifEmpty { emailTrim.substringBefore("@") }
        container.keystore.putString(KeystoreManager.KEY_AUTH_EMAIL, emailTrim)
        container.keystore.putString(KeystoreManager.KEY_AUTH_NAME, finalName)
        container.keystore.putString(KeystoreManager.KEY_AUTH_MODE, "account")
        container.keystore.putString(KeystoreManager.KEY_KEEP_SESSION, keepSession.toString())
        scope.launch {
            container.settingsStore.setDisplayName(finalName)
            onToast("Local profile saved — cloud sync requires backend setup", false)
            onAuthenticated()
        }
    }

    fun tryBiometric() {
        val activity = context as? FragmentActivity
        val mgr = BiometricManager.from(context)
        val canAuth = mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        if (activity == null || canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            onToast("Biometric unlock not available on this device", true)
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onToast("Unlocked via biometrics", false)
                    onAuthenticated()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onToast(errString.toString(), true)
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Donzyx IDE")
                .setSubtitle("Verify identity for local workspace")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
        DonzyxTopBar(
            title = "Donzyx IDE",
            onBack = onBack,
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
            Text(
                text = if (isRegister) "Create Account" else "Welcome Back",
                style = MaterialTheme.typography.headlineMedium,
                color = c.textPrimary
            )
            Spacer(Modifier.height(DonzyxSpacing.xs))
            Text(
                text = if (isRegister) "Join Donzyx IDE and unlock full-stack on-device coding"
                else "Sign in to access your local workspace and settings",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(DonzyxSpacing.lg))

            // Copyable Unique Device ID pill
            DonzyxCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = DonzyxSpacing.md, vertical = DonzyxSpacing.sm),
                cornerRadius = DonzyxRadii.md,
                onClick = ::copyDeviceId
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = c.info, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(DonzyxSpacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text("Unique Device ID", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                        Text(deviceId, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    }
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Device ID", tint = c.accent, modifier = Modifier.size(18.dp))
                }
            }

            Spacer(Modifier.height(DonzyxSpacing.lg))

            if (isRegister) {
                DonzyxTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = "Display Name",
                    placeholder = "Developer",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(DonzyxSpacing.md))
            }

            DonzyxTextField(
                value = email,
                onValueChange = { email = it; errorMsg = null },
                label = "Email Address",
                placeholder = "dev@donzyx.com",
                leadingIcon = Icons.Rounded.Email,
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
                Spacer(Modifier.height(DonzyxSpacing.xs))
                Text(errorMsg!!, color = c.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(DonzyxSpacing.md))
            DonzyxButton(
                text = if (isRegister) "Register" else "Sign In",
                onClick = ::submit,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(DonzyxSpacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                DonzyxButton(
                    text = "Continue Offline",
                    variant = ButtonVariant.Secondary,
                    onClick = {
                        container.keystore.putString(KeystoreManager.KEY_AUTH_MODE, "offline")
                        scope.launch {
                            if (displayName.isNotBlank()) container.settingsStore.setDisplayName(displayName)
                            onAuthenticated()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = "Biometrics",
                    variant = ButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.Fingerprint,
                    onClick = ::tryBiometric,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(DonzyxSpacing.lg))
            Text("— or connect OAuth (requires client config) —", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            Spacer(Modifier.height(DonzyxSpacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                listOf("Google", "GitHub", "GitLab").forEach { provider ->
                    DonzyxCard(
                        cornerRadius = DonzyxRadii.md,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        onClick = { onToast("$provider OAuth not configured in this build — use Offline or Email", true) }
                    ) {
                        Text(provider, style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                    }
                }
            }

            Spacer(Modifier.height(DonzyxSpacing.lg))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isRegister) "Already have an account?" else "New to Donzyx IDE?",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
                TextButton(onClick = { isRegister = !isRegister; errorMsg = null }) {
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

@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    onContinue: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    var scanCount by remember { mutableStateOf(0) }

    val snapshot = remember(scanCount) {
        DeviceDiagnostics.scan(
            context = context,
            rootFsInstalled = container.prootRuntime.isRootFsReady("ubuntu-24.04"),
            deviceId = container.deviceId
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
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
                        Text(
                            "${snapshot.model} • Device ${container.deviceId}",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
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
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(statusColor.copy(alpha = 0.16f)),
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
                Text(
                    text = "All core workspace checks complete.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(DonzyxSpacing.sm))
                DonzyxButton(
                    text = "Continue Setup",
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = onContinue,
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
        distros = container.manifestRepo.loadDistros().distros
        if (distros.isNotEmpty()) {
            selectedId = distros.firstOrNull { it.recommended }?.id ?: distros.first().id
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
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
                "Donzyx IDE supports an isolated PRoot Linux container on your phone for Web, Android APK, Python, and C++ toolchains.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary
            )
            Spacer(Modifier.height(DonzyxSpacing.xs))

            distros.forEach { d ->
                val selected = d.id == selectedId
                val brandColor = when {
                    d.id.startsWith("ubuntu") -> Color(0xFFE95420)
                    d.id.startsWith("debian") -> Color(0xFFD70A53)
                    d.id.startsWith("alpine") -> Color(0xFF0D597F)
                    else -> Color(0xFF1793D1)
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
                                text = "${d.badge} • ~${d.estimatedMb} MB",
                                color = if (d.experimental) c.warning else c.accent
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(d.description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            if (d.warning.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Warning: ${d.warning}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.warning
                                )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(DonzyxSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
            ) {
                Text(
                    "Ubuntu recommended for full C++, APK, Web & Python compatibility.",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = "Setup",
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        scope.launch {
                            container.settingsStore.setActiveDistro(selectedId)
                            onInstallDistro(selectedId)
                        }
                    }
                )
            }
        }
    }
}
