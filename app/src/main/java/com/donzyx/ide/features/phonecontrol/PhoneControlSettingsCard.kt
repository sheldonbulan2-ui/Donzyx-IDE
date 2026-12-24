package com.donzyx.ide.features.phonecontrol

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.platform.LocalActivityBridge
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.phonecontrol.PhoneControlForegroundService
import com.donzyx.ide.engine.phonecontrol.PhoneControlOverlayManager
import com.donzyx.ide.engine.phonecontrol.ShizukuSetupManager

/**
 * Pro Mode-exclusive Phone Control settings & 1-tap Shizuku setup card.
 * Strictly gated behind ProModeLockManager.canRunProMode() with its own independent ON/OFF toggle.
 */
@Composable
fun PhoneControlSettingsCard(
    onLockedTap: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val bridge = LocalActivityBridge.current
    val lockMgr = container.proModeLockManager
    val prefs = container.overlayThemePrefs
    val shizuku = container.shizukuSetupManager

    val proUnlocked by container.proUnlockedFlow.collectAsState()
    val proEnabled by container.proEnabledFlow.collectAsState()
    val proReady = proUnlocked && proEnabled
    var pcEnabled by remember { mutableStateOf(prefs.isPhoneControlEnabled) }
    var continuousVoice by remember { mutableStateOf(container.voiceTextControlManager.isContinuousMode) }
    var shizukuSnap by remember { mutableStateOf(shizuku.snapshot) }
    var glowEnabled by remember { mutableStateOf(prefs.isGlowEnabled) }
    var pointerEnabled by remember { mutableStateOf(prefs.isPointerEnabled) }
    var confirmSensitive by remember { mutableStateOf(prefs.isConfirmSensitiveActions) }
    var bgAlpha by remember { mutableIntStateOf(prefs.bgAlphaPercent) }
    var glowIntensity by remember { mutableIntStateOf(prefs.glowIntensityPercent) }
    var accentHex by remember { mutableIntStateOf(prefs.accentColor) }
    var glowHex by remember { mutableIntStateOf(prefs.glowColor) }
    var bgHex by remember { mutableIntStateOf(prefs.bgColor) }
    var textHex by remember { mutableIntStateOf(prefs.textColor) }

    val overlayOk = remember(pcEnabled, shizukuSnap) { PhoneControlOverlayManager.canDrawOverlays(context) }
    val micOk = remember(pcEnabled, shizukuSnap) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    DisposableEffect(shizuku) {
        shizuku.setStatusListener(ShizukuSetupManager.StatusListener { shizukuSnap = it })
        onDispose { shizuku.setStatusListener(null) }
    }

    DonzyxCard(
        modifier = Modifier.fillMaxWidth().alpha(if (proReady) 1f else 0.85f),
        borderColor = if (proReady && pcEnabled) c.accent else c.warning.copy(alpha = 0.45f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                imageVector = if (proReady) Icons.Rounded.PhoneAndroid else Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (proReady) c.accent else c.warning,
                modifier = Modifier.size(18.dp)
            )
            Column(Modifier.weight(1f)) {
                Text("Phone Control", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(
                    if (proReady) "Real-time AI phone automation & visual assistance"
                    else "Pro Mode Exclusive • Unlock & turn ON Pro Mode first",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textMuted
                )
            }
            DonzyxBadge(
                if (!proReady) "LOCKED" else if (pcEnabled) "ON" else "OFF",
                color = if (!proReady) c.warning else if (pcEnabled) c.success else c.textMuted
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Enable Phone Control", style = MaterialTheme.typography.bodySmall, color = c.textPrimary, modifier = Modifier.weight(1f))
            DonzyxSwitch(
                checked = proReady && pcEnabled,
                onCheckedChange = { want ->
                    if (!proReady) {
                        pcEnabled = false
                        onLockedTap()
                    } else {
                        pcEnabled = want
                        prefs.isPhoneControlEnabled = want
                        if (!want) PhoneControlForegroundService.stopSession(context)
                        onToast(if (want) "Phone Control ON" else "Phone Control OFF", false)
                    }
                }
            )
        }

        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = c.background,
            border = BorderStroke(1.dp, c.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = c.info, modifier = Modifier.size(15.dp))
                    Text("Shizuku 1-Tap Setup", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                }
                Text(shizukuSnap.engineLabel, style = MaterialTheme.typography.labelSmall, color = if (shizukuSnap.permissionGranted) c.success else c.warning)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DonzyxBadge(if (shizukuSnap.installed) "1. Installed" else "1. Missing", color = if (shizukuSnap.installed) c.success else c.error)
                    DonzyxBadge(if (shizukuSnap.running) "2. Running" else "2. Stopped", color = if (shizukuSnap.running) c.success else c.warning)
                    DonzyxBadge(if (shizukuSnap.permissionGranted) "3. Granted" else "3. Grant Needed", color = if (shizukuSnap.permissionGranted) c.success else c.warning)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DonzyxButton(
                        text = if (shizukuSnap.installed) "Open Shizuku" else "Install Shizuku",
                        variant = ButtonVariant.Secondary,
                        onClick = { if (!proReady) onLockedTap() else shizuku.openShizukuOrDownload() },
                        modifier = Modifier.weight(1f)
                    )
                    DonzyxButton(
                        text = "Grant Access",
                        onClick = {
                            if (!proReady) onLockedTap()
                            else if (!shizukuSnap.running) {
                                shizuku.openShizukuOrDownload()
                                onToast("Start Shizuku service first, then tap Grant Access", false)
                            } else {
                                shizuku.requestTouchPermission()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DonzyxButton(
                text = if (overlayOk) "Overlay OK" else "Allow Overlay",
                variant = ButtonVariant.Secondary,
                onClick = {
                    if (!proReady) onLockedTap()
                    else runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    }
                },
                modifier = Modifier.weight(1f)
            )
            DonzyxButton(
                text = if (micOk) "Mic OK" else "Allow Mic",
                variant = ButtonVariant.Secondary,
                onClick = { if (!proReady) onLockedTap() else bridge.requestMicPermission() },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(6.dp))
        DonzyxButton(
            text = if (container.screenVisionCaptureManager.hasMediaProjectionConsent()) "Screen Fallback Active (MediaProjection)" else "Enable Screen Capture Fallback",
            variant = ButtonVariant.Secondary,
            onClick = {
                if (!proReady) onLockedTap() else bridge.requestMediaProjection()
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Continuous Voice Listening", style = MaterialTheme.typography.bodySmall, color = c.textPrimary, modifier = Modifier.weight(1f))
            DonzyxSwitch(
                checked = continuousVoice && proReady,
                onCheckedChange = { want ->
                    if (!proReady) onLockedTap()
                    else {
                        continuousVoice = want
                        container.voiceTextControlManager.isContinuousMode = want
                    }
                }
            )
        }

        if (proReady) {
            Spacer(Modifier.height(10.dp))
            Text("Overlay Customization (Live Preview)", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(bgHex).copy(alpha = bgAlpha / 100f),
                border = BorderStroke(2.dp, if (glowEnabled) Color(glowHex) else Color(accentHex)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Step 1/4: Tapping Run Server in Donzyx IDE",
                    color = Color(textHex),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            ColorSwatchRow("Accent", accentHex, listOf("#38BDF8", "#8B5CF6", "#22C55E", "#F59E0B")) {
                accentHex = it; prefs.accentColor = it
            }
            ColorSwatchRow("Edge Glow", glowHex, listOf("#7C3AED", "#06B6D4", "#10B981", "#F59E0B")) {
                glowHex = it; prefs.glowColor = it
            }
            ColorSwatchRow("HUD Bg", bgHex, listOf("#0B1120", "#111827", "#000000", "#1E1B4B")) {
                bgHex = it; prefs.bgColor = it
            }
            ColorSwatchRow("Text", textHex, listOf("#F8FAFC", "#E0F2FE", "#DCFCE7", "#FEF3C7")) {
                textHex = it; prefs.textColor = it
            }
            Text("HUD Opacity: $bgAlpha%", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            Slider(value = bgAlpha.toFloat(), onValueChange = { bgAlpha = it.toInt(); prefs.bgAlphaPercent = bgAlpha }, valueRange = 25f..100f)
            Text("Glow Intensity: $glowIntensity%", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            Slider(value = glowIntensity.toFloat(), onValueChange = { glowIntensity = it.toInt(); prefs.glowIntensityPercent = glowIntensity }, valueRange = 20f..100f)

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Animated Edge Glow", style = MaterialTheme.typography.bodySmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                DonzyxSwitch(checked = glowEnabled, onCheckedChange = { glowEnabled = it; prefs.isGlowEnabled = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Visual Pointer & Tap Ripple", style = MaterialTheme.typography.bodySmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                DonzyxSwitch(checked = pointerEnabled, onCheckedChange = { pointerEnabled = it; prefs.isPointerEnabled = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Confirm Sensitive Actions (Recommended)", style = MaterialTheme.typography.bodySmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                DonzyxSwitch(checked = confirmSensitive, onCheckedChange = { confirmSensitive = it; prefs.isConfirmSensitiveActions = it })
            }
        }

        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = c.success.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, c.success.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = c.success, modifier = Modifier.size(14.dp))
                    Text("Zero-Retention Privacy • RAM Only", style = MaterialTheme.typography.labelSmall, color = c.success)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = c.info, modifier = Modifier.size(14.dp))
                    Text("Kill Switch: Double Vol-Down or Double Esc (500ms)", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        DonzyxButton(
            text = if (!proReady) "Phone Control (Locked)" else if (container.phoneControlAgentLoop.isRunning) "Stop Phone Control" else "Launch Floating Bubble",
            variant = if (container.phoneControlAgentLoop.isRunning) ButtonVariant.Destructive else ButtonVariant.Primary,
            onClick = {
                if (!proReady) {
                    onLockedTap()
                } else if (container.phoneControlAgentLoop.isRunning) {
                    PhoneControlForegroundService.stopSession(context)
                    onToast("Phone Control stopped", false)
                } else if (!pcEnabled) {
                    onToast("Turn ON Phone Control toggle first", true)
                } else if (!overlayOk) {
                    onToast("Allow 'Display Over Other Apps' first", true)
                } else {
                    PhoneControlForegroundService.startSession(context, null)
                    onToast("Phone Control bubble launched", false)
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ColorSwatchRow(
    label: String,
    selected: Int,
    hexOptions: List<String>,
    onPick: (Int) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textMuted, modifier = Modifier.padding(end = 4.dp))
        hexOptions.forEach { hex ->
            val colInt = AndroidColor.parseColor(hex)
            Surface(
                shape = CircleShape,
                color = Color(colInt),
                border = BorderStroke(if (selected == colInt) 2.5.dp else 1.dp, if (selected == colInt) Color.White else c.border),
                modifier = Modifier.size(22.dp).clickable { onPick(colInt) }
            ) { Box(Modifier.background(Color.Transparent)) }
        }
    }
}
