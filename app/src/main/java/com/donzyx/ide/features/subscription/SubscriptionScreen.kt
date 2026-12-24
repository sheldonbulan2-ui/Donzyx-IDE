package com.donzyx.ide.features.subscription

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.ai.pro.ProjectTypeDetector
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import com.donzyx.ide.features.phonecontrol.PhoneControlSettingsCard
import com.donzyx.ide.features.pro.ProCheckpointsSheet
import com.donzyx.ide.features.pro.ProModeSettingsSection
import java.io.File

/**
 * Subscription Hub — houses unlocked Pro Mode & Phone Control with polished
 * ui-ux-pro-max hierarchy, high contrast, >=44dp touch targets, and clear status cards.
 */
@Composable
fun SubscriptionScreen(
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val proUnlocked by container.proUnlockedFlow.collectAsState()
    val proEnabled by container.proEnabledFlow.collectAsState()
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val settings by container.settingsStore.settings.collectAsState(initial = com.donzyx.ide.core.data.datastore.AppSettings())
    val activeProject = remember(allProjects, settings.activeProjectId) {
        allProjects.firstOrNull { it.id == settings.activeProjectId } ?: allProjects.firstOrNull()
    }
    val detectedTarget = remember(activeProject) {
        activeProject?.let { ProjectTypeDetector.detect(File(it.rootPath)) }
    }

    var selectedTab by remember { mutableStateOf(0) } // 0 = Pro Mode, 1 = Phone Control
    var showCheckpoints by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
        DonzyxTopBar(
            title = "Subscription",
            subtitle = "Pro Mode & Phone Control",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            // Hero Subscription Banner
            Surface(
                shape = RoundedCornerShape(DonzyxRadii.lg),
                color = c.surface,
                border = BorderStroke(
                    1.dp,
                    Brush.linearGradient(listOf(c.accent.copy(alpha = 0.75f), c.info.copy(alpha = 0.5f)))
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.horizontalGradient(
                                listOf(c.accent.copy(alpha = 0.14f), c.info.copy(alpha = 0.08f))
                            )
                        )
                        .padding(DonzyxSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WorkspacePremium,
                                contentDescription = "Donzyx Pro",
                                tint = c.accent,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Donzyx Pro",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = c.textPrimary
                                )
                                DonzyxBadge(
                                    text = if (proUnlocked) "UNLOCKED" else "ACTIVE",
                                    color = c.success
                                )
                            }
                            Text(
                                text = "All Pro Mode & Phone Control tools are unlocked using your own custom API keys.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DonzyxButton(
                            text = "Configure API Keys",
                            leadingIcon = Icons.Rounded.Key,
                            variant = ButtonVariant.Secondary,
                            onClick = { onNavigate(Routes.API_KEYS) },
                            modifier = Modifier.weight(1f)
                        )
                        if (activeProject != null) {
                            DonzyxButton(
                                text = "Checkpoints",
                                leadingIcon = Icons.Rounded.History,
                                variant = ButtonVariant.Secondary,
                                onClick = { showCheckpoints = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Segmented Switcher (>= 44dp touch targets)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SubscriptionSegmentTab(
                        label = "Pro Mode",
                        icon = Icons.Rounded.AutoAwesome,
                        selected = selectedTab == 0,
                        badge = if (proEnabled) "ON" else "OFF",
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    SubscriptionSegmentTab(
                        label = "Phone Control",
                        icon = Icons.Rounded.PhoneAndroid,
                        selected = selectedTab == 1,
                        badge = if (container.overlayThemePrefs.isPhoneControlEnabled) "ON" else "OFF",
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (selectedTab == 0) {
                // Pro Mode Master Control Card
                DonzyxCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (proEnabled) c.accent else c.border
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (proEnabled) c.accent.copy(alpha = 0.16f) else c.surfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = "Pro Mode",
                                tint = if (proEnabled) c.accent else c.textSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Pro Mode Engine",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = c.textPrimary
                            )
                            Text(
                                text = if (proEnabled) {
                                    "Active • Target: ${detectedTarget?.shortBadge() ?: "AUTO"}"
                                } else {
                                    "Turn ON for multi-file scaffolding, diff review & auto-fix"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary
                            )
                        }
                        DonzyxSwitch(
                            checked = proEnabled,
                            onCheckedChange = { want ->
                                val ok = container.proModeLockManager.setProModeEnabled(want)
                                onToast(
                                    if (ok) "Pro Mode turned ON" else if (want) "Enable Pro Mode failed" else "Pro Mode turned OFF",
                                    false
                                )
                            }
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    val highlights = listOf(
                        "Automatic multi-file creation inside your project folder",
                        "5 role-based AI slots (Architect, Coder, Reviewer, Debugger, Failover)",
                        "Visual diff preview, .donzyx/rules.md & 1-tap checkpoint rollback",
                        "5-cycle anti-loop auto-fix with PRoot syntax verification"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        highlights.forEach { line ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = c.success,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(line, style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
                            }
                        }
                    }
                }

                // 5-Slot Role Router & .donzyx/rules.md editor
                ProModeSettingsSection(
                    activeProjectRoot = activeProject?.rootPath?.let { File(it) },
                    activeProjectId = activeProject?.id,
                    onLockedTap = {},
                    onToast = onToast
                )
            } else {
                // Phone Control Section (automatically enables Pro Mode toggle if user flips it on from here)
                DonzyxCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = "Zero-Retention Privacy",
                            tint = c.success,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Zero-Retention RAM-Only",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = c.textPrimary
                            )
                            Text(
                                "Screen captures and microphone audio stay strictly in memory and are never written to storage.",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                        }
                    }
                }

                PhoneControlSettingsCard(
                    onLockedTap = {
                        container.proModeLockManager.setProModeEnabled(true)
                        onToast("Pro Mode enabled for Phone Control", false)
                    },
                    onToast = onToast
                )
            }

            Spacer(Modifier.height(DonzyxSpacing.md))
        }

        DonzyxBottomNav(
            currentRoute = Routes.HOME,
            onNavigate = onNavigate
        )
    }

    if (showCheckpoints && activeProject != null) {
        ProCheckpointsSheet(
            projectId = activeProject.id,
            projectRoot = File(activeProject.rootPath),
            onRestored = {
                showCheckpoints = false
                onToast("Checkpoint restored", false)
            },
            onDismiss = { showCheckpoints = false }
        )
    }
}

@Composable
private fun SubscriptionSegmentTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badge: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) c.accent.copy(alpha = 0.16f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, c.accent.copy(alpha = 0.65f)) else null,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) c.accent else c.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) c.accent else c.textSecondary,
                maxLines = 1
            )
            Spacer(Modifier.width(6.dp))
            DonzyxBadge(
                text = badge,
                color = if (badge == "ON") c.success else c.textMuted
            )
        }
    }
}
