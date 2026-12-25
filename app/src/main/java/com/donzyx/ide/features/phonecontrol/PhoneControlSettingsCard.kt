package com.donzyx.ide.features.phonecontrol

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.platform.LocalActivityBridge
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.phonecontrol.PhoneControlForegroundService
import com.donzyx.ide.engine.phonecontrol.PhoneControlOverlayManager
import com.donzyx.ide.engine.phonecontrol.ShizukuSetupManager
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes

/**
 * Clean, distraction-free Phone Control workspace designed with ui-ux-pro-max rules:
 * - Zero gradient/badge clutter; crisp semantic cards and >=48dp touch targets
 * - Instant Shizuku auto-connect on binder arrival + 1-tap Wireless Debugging shortcut
 * - Live lifecycle permission refresh when returning from Android Settings or Shizuku
 */
@Composable
fun PhoneControlScreen(
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val bridge = LocalActivityBridge.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = container.overlayThemePrefs
    val shizuku = container.shizukuSetupManager
    val customProviders by container.database.customApiProviderDao().observeAll().collectAsState(initial = emptyList())

    var pcEnabled by remember { mutableStateOf(prefs.isPhoneControlEnabled) }
    var shizukuSnap by remember { mutableStateOf(shizuku.snapshot) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var showAdvanced by remember { mutableStateOf(false) }

    var continuousVoice by remember { mutableStateOf(container.voiceTextControlManager.isContinuousMode) }
    var glowEnabled by remember { mutableStateOf(prefs.isGlowEnabled) }
    var pointerEnabled by remember { mutableStateOf(prefs.isPointerEnabled) }
    var confirmSensitive by remember { mutableStateOf(prefs.isConfirmSensitiveActions) }
    var autoReturnIde by remember { mutableStateOf(prefs.isAutoReturnToIde) }
    var blockProtected by remember { mutableStateOf(prefs.isBlockProtectedApps) }
    var accentHex by remember { mutableIntStateOf(prefs.accentColor) }

    val overlayOk = remember(pcEnabled, shizukuSnap, resumeTick) {
        PhoneControlOverlayManager.canDrawOverlays(context)
    }
    val micOk = remember(pcEnabled, shizukuSnap, resumeTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val screenFallbackOk = remember(pcEnabled, shizukuSnap, resumeTick) {
        container.screenVisionCaptureManager.hasMediaProjectionConsent()
    }

    DisposableEffect(shizuku) {
        shizuku.setStatusListener(ShizukuSetupManager.StatusListener { snap ->
            shizukuSnap = snap
        })
        onDispose { shizuku.setStatusListener(null) }
    }

    // Automatically refresh Shizuku + permission states immediately when returning from Shizuku or Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
                shizukuSnap = shizuku.snapshot
                if (shizukuSnap.running && !shizukuSnap.permissionGranted) {
                    shizuku.requestTouchPermission()
                } else if (shizukuSnap.permissionGranted) {
                    shizuku.bindUserService()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shizukuReady = shizukuSnap.running && shizukuSnap.permissionGranted
    val canStartSession = pcEnabled && overlayOk && (shizukuReady || shizukuSnap.accessibilityActive)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
        DonzyxTopBar(
            title = "Phone Control",
            subtitle = if (shizukuReady) "Shizuku hardware touches ready" else "On-device screen assistance",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            // 1. Primary Control Card
            Surface(
                shape = RoundedCornerShape(DonzyxRadii.md),
                color = c.surface,
                border = BorderStroke(1.dp, if (pcEnabled) c.accent.copy(alpha = 0.55f) else c.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(DonzyxSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        canStartSession -> c.success
                                        pcEnabled -> c.warning
                                        else -> c.textMuted
                                    }
                                )
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Phone Control Service",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = c.textPrimary
                            )
                            Text(
                                text = when {
                                    !pcEnabled -> "Turn on to command your phone directly from AI Chat"
                                    !overlayOk -> "Grant 'Display over other apps' below for visual HUD"
                                    shizukuReady -> "Active in AI Chat • Shizuku hardware touches ready"
                                    shizukuSnap.accessibilityActive -> "Active in AI Chat • Accessibility control ready"
                                    else -> "Connect Shizuku or enable Accessibility below"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary
                            )
                        }
                        DonzyxSwitch(
                            checked = pcEnabled,
                            onCheckedChange = { want ->
                                pcEnabled = want
                                prefs.isPhoneControlEnabled = want
                                if (!want) {
                                    PhoneControlForegroundService.stopSession(context)
                                }
                            }
                        )
                    }

                    if (pcEnabled) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            DonzyxButton(
                                text = "Command in AI Chat",
                                leadingIcon = Icons.Rounded.PlayArrow,
                                onClick = {
                                    if (customProviders.none { it.enabled }) {
                                        onToast("Add your AI API key first", true)
                                        onNavigate(Routes.API_KEYS)
                                    } else {
                                        onToast("Phone Control is active — type any command in AI Chat!", false)
                                        onNavigate(Routes.AI_CHAT)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            DonzyxButton(
                                text = "Stop",
                                leadingIcon = Icons.Rounded.Stop,
                                variant = ButtonVariant.Secondary,
                                onClick = {
                                    PhoneControlForegroundService.stopSession(context)
                                    onToast("Phone Control stopped", false)
                                }
                            )
                        }
                    }
                }
            }

            // 2. Fast Shizuku Connection Card
            Surface(
                shape = RoundedCornerShape(DonzyxRadii.md),
                color = c.surface,
                border = BorderStroke(1.dp, c.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(DonzyxSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Shizuku Touch Engine",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = c.textPrimary
                            )
                            Text(
                                text = if (shizukuReady) "Connected • Hardware taps, swipes & text active"
                                else "Auto-detects Shizuku as soon as Wireless Debugging starts",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (shizukuReady) c.success else c.textSecondary
                            )
                        }
                        DonzyxBadge(
                            text = if (shizukuReady) "CONNECTED" else if (shizukuSnap.running) "AUTHORIZE" else "OFFLINE",
                            color = if (shizukuReady) c.success else if (shizukuSnap.running) c.warning else c.textMuted
                        )
                    }

                    // Clean 3-step horizontal checklist
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ShizukuStepItem("1. Installed", shizukuSnap.installed)
                        ShizukuStepItem("2. Running", shizukuSnap.running)
                        ShizukuStepItem("3. Authorized", shizukuSnap.permissionGranted)
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DonzyxButton(
                            text = when {
                                !shizukuSnap.installed -> "Install Shizuku"
                                !shizukuSnap.running -> "Start Shizuku"
                                !shizukuSnap.permissionGranted -> "Authorize in 1 Tap"
                                else -> "Reconnect"
                            },
                            onClick = {
                                val msg = shizuku.quickConnect()
                                shizukuSnap = shizuku.snapshot
                                onToast(msg, false)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DonzyxButton(
                            text = "Wireless Debug",
                            leadingIcon = Icons.Rounded.DeveloperMode,
                            variant = ButtonVariant.Secondary,
                            onClick = { shizuku.openWirelessDebuggingSettings() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 3. System Permissions Checklist
            Surface(
                shape = RoundedCornerShape(DonzyxRadii.md),
                color = c.surface,
                border = BorderStroke(1.dp, c.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Text(
                        text = "Required Permissions",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = c.textPrimary,
                        modifier = Modifier.padding(horizontal = DonzyxSpacing.lg, vertical = 10.dp)
                    )
                    HorizontalDivider(color = c.borderSubtle)
                    PermissionRow(
                        icon = Icons.Rounded.Layers,
                        title = "Display over other apps",
                        subtitle = "Shows the floating control bubble and tap pointer",
                        granted = overlayOk,
                        actionLabel = if (overlayOk) "Granted" else "Allow",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                )
                            }
                        }
                    )
                    HorizontalDivider(color = c.borderSubtle)
                    PermissionRow(
                        icon = Icons.Rounded.Mic,
                        title = "Microphone voice commands",
                        subtitle = "Speak instructions while browsing other apps",
                        granted = micOk,
                        actionLabel = if (micOk) "Granted" else "Allow",
                        onClick = { bridge.requestMicPermission() }
                    )
                    HorizontalDivider(color = c.borderSubtle)
                    PermissionRow(
                        icon = Icons.Rounded.ScreenshotMonitor,
                        title = "Screen capture fallback",
                        subtitle = "Used only when Shizuku is offline (never saved to disk)",
                        granted = screenFallbackOk,
                        actionLabel = if (screenFallbackOk) "Active" else "Enable",
                        onClick = { bridge.requestMediaProjection() }
                    )
                    HorizontalDivider(color = c.borderSubtle)
                    PermissionRow(
                        icon = Icons.Rounded.Key,
                        title = "Vision AI API Key",
                        subtitle = if (customProviders.any { it.enabled }) {
                            "Using ${customProviders.first { it.enabled }.name}"
                        } else {
                            "Add a Gemini, OpenAI, OpenRouter, or Claude key"
                        },
                        granted = customProviders.any { it.enabled },
                        actionLabel = "Configure",
                        onClick = { onNavigate(Routes.API_KEYS) }
                    )
                }
            }

            // 4. Collapsible Behavior & Appearance (clean, tucked out of the way by default)
            Surface(
                shape = RoundedCornerShape(DonzyxRadii.md),
                color = c.surface,
                border = BorderStroke(1.dp, c.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(horizontal = DonzyxSpacing.lg)
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Behavior, Safety & Overlay Style",
                            style = MaterialTheme.typography.titleSmall,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (showAdvanced) "Collapse" else "Expand",
                            tint = c.textSecondary
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(
                            modifier = Modifier.padding(
                                start = DonzyxSpacing.lg,
                                end = DonzyxSpacing.lg,
                                bottom = DonzyxSpacing.lg
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            HorizontalDivider(color = c.borderSubtle)
                            CleanToggleRow(
                                title = "Confirm sensitive actions",
                                subtitle = "Pause before payments, deletions, messages, calls, or passwords",
                                checked = confirmSensitive,
                                onCheckedChange = {
                                    confirmSensitive = it
                                    prefs.isConfirmSensitiveActions = it
                                }
                            )
                            CleanToggleRow(
                                title = "Auto-return to Donzyx IDE",
                                subtitle = "Bring AI Chat back to foreground after inspect or completion",
                                checked = autoReturnIde,
                                onCheckedChange = {
                                    autoReturnIde = it
                                    prefs.isAutoReturnToIde = it
                                }
                            )
                            CleanToggleRow(
                                title = "Privacy blocklist (Banking & Passwords)",
                                subtitle = "Automatically pause if GCash, Maya, BDO, BPI, or password managers open",
                                checked = blockProtected,
                                onCheckedChange = {
                                    blockProtected = it
                                    prefs.isBlockProtectedApps = it
                                }
                            )
                            CleanToggleRow(
                                title = "Continuous voice listening",
                                subtitle = "Keep listening for follow-up voice steering",
                                checked = continuousVoice,
                                onCheckedChange = {
                                    continuousVoice = it
                                    container.voiceTextControlManager.isContinuousMode = it
                                }
                            )
                            CleanToggleRow(
                                title = "Screen edge status glow",
                                subtitle = "Subtle border indicator while session is active",
                                checked = glowEnabled,
                                onCheckedChange = {
                                    glowEnabled = it
                                    prefs.isGlowEnabled = it
                                }
                            )
                            CleanToggleRow(
                                title = "Touch pointer & tap ripple",
                                subtitle = "Show visual pointer before each automated tap",
                                checked = pointerEnabled,
                                onCheckedChange = {
                                    pointerEnabled = it
                                    prefs.isPointerEnabled = it
                                }
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Highlight Color", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    listOf("#38BDF8", "#6366F1", "#10B981", "#F59E0B").forEach { hex ->
                                        val parsed = AndroidColor.parseColor(hex)
                                        val selected = accentHex == parsed
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color(parsed))
                                                .border(
                                                    width = if (selected) 2.5.dp else 1.dp,
                                                    color = if (selected) c.textPrimary else c.border,
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    accentHex = parsed
                                                    prefs.accentColor = parsed
                                                    prefs.glowColor = parsed
                                                }
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Emergency stop: double-press Volume Down (or Escape on keyboard) within 0.5s. Zero screen or mic data is ever written to storage.",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textMuted
                            )
                        }
                    }
                }
            }
        }

        DonzyxBottomNav(
            currentRoute = Routes.HOME,
            onNavigate = onNavigate
        )
    }
}

@Composable
private fun ShizukuStepItem(label: String, done: Boolean) {
    val c = DonzyxThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) c.success else c.textMuted,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (done) c.textPrimary else c.textSecondary
        )
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = DonzyxSpacing.lg, vertical = 12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) c.success else c.textSecondary,
            modifier = Modifier.size(20.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = c.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (granted) c.success.copy(alpha = 0.12f) else c.surfaceElevated,
            border = BorderStroke(1.dp, if (granted) c.success.copy(alpha = 0.4f) else c.border)
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (granted) c.success else c.textPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun CleanToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        }
        DonzyxSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
