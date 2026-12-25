package com.donzyx.ide.features.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.donzyx.ide.BuildConfig
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.ui.animations.PulsingStatusDot
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxLogoMark
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.core.ui.theme.StackColors
import com.donzyx.ide.engine.builders.ProjectScaffolder
import com.donzyx.ide.engine.diagnostics.DeviceDiagnostics
import com.donzyx.ide.features.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    onNavigate: (String) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    val projects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val serverStatus by container.webServer.status.collectAsState()

    var refreshTick by remember { mutableIntStateOf(0) }
    val snap = remember(refreshTick, settings.activeDistroId) {
        DeviceDiagnostics.scan(context, container.prootRuntime.isRootFsVerified(settings.activeDistroId), container.deviceId)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = c.surface,
                drawerContentColor = c.textPrimary
            ) {
                Column(modifier = Modifier.padding(DonzyxSpacing.lg)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                        DonzyxLogoMark(size = 34.dp)
                        Column {
                            Text("Donzyx IDE", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                        }
                    }
                    Spacer(Modifier.height(DonzyxSpacing.md))
                    DonzyxCard(
                        contentPadding = PaddingValues(10.dp),
                        cornerRadius = DonzyxRadii.sm,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Device ID", container.deviceId))
                            onToast("Device ID copied", false)
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(container.deviceId, style = MaterialTheme.typography.labelMedium, color = c.info, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Device ID", tint = c.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                HorizontalDivider(color = c.borderSubtle)
                val drawerItems = listOf(
                    Triple("Profile & Archived Chats", Icons.Rounded.Person, Routes.PROFILE),
                    Triple("Projects Workspace", Icons.Rounded.Folder, Routes.PROJECTS),
                    Triple("AI Chat", Icons.Rounded.AutoAwesome, Routes.AI_CHAT),
                    Triple("Phone Control", Icons.Rounded.PhoneAndroid, Routes.PHONE_CONTROL),
                    Triple("Terminal & Logs", Icons.Rounded.Terminal, Routes.TERMINAL),
                    Triple("Local Web Server", Icons.Rounded.Language, Routes.webServer("active")),
                    Triple("MCP Servers", Icons.Rounded.Hub, Routes.MCP_SERVERS),
                    Triple("Skills & Plugins", Icons.Rounded.Extension, Routes.SKILLS_PLUGINS),
                    Triple("SQLite & Git", Icons.Rounded.Storage, Routes.DB_GIT),
                    Triple("Appearance & Theme", Icons.Rounded.Palette, Routes.APPEARANCE),
                    Triple("Device Diagnostics", Icons.Rounded.Info, Routes.DIAGNOSTICS),
                    Triple("About & Updates", Icons.Rounded.Settings, Routes.ABOUT)
                )
                Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = DonzyxSpacing.sm, vertical = DonzyxSpacing.sm)) {
                    drawerItems.forEach { (label, icon, route) ->
                        NavigationDrawerItem(
                            label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
                            icon = { Icon(icon, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                onNavigate(route)
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                unselectedContainerColor = Color.Transparent,
                                unselectedTextColor = c.textPrimary,
                                unselectedIconColor = c.textSecondary
                            )
                        )
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.background)
        ) {
            // Top bar matching Reference (7)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DonzyxSpacing.sm, vertical = DonzyxSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                    Icon(Icons.Rounded.Menu, contentDescription = "Open Menu", tint = c.textPrimary)
                }
                DonzyxLogoMark(size = 28.dp)
                Spacer(Modifier.width(8.dp))
                Text("Donzyx IDE", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = c.textPrimary, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    scope.launch {
                        val synced = withContext(Dispatchers.IO) {
                            var updated = 0
                            projects.forEach { p ->
                                val dir = File(p.rootPath)
                                if (dir.exists()) {
                                    val count = ProjectScaffolder.countFiles(dir)
                                    if (count != p.fileCount) {
                                        container.database.projectDao().upsert(p.copy(fileCount = count))
                                    }
                                    updated++
                                }
                            }
                            updated
                        }
                        refreshTick++
                        onToast("Synced $synced project(s) from disk", false)
                    }
                }) {
                    Icon(Icons.Rounded.Sync, contentDescription = "Sync", tint = c.success)
                }
                IconButton(onClick = { onNavigate(Routes.INSTALL_LOGS) }) {
                    Icon(Icons.Rounded.Notifications, contentDescription = "Logs & Alerts", tint = c.textSecondary)
                }
                IconButton(onClick = { onNavigate(Routes.PROFILE) }) {
                    Icon(Icons.Rounded.Person, contentDescription = "Profile", tint = c.textSecondary)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = DonzyxSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
            ) {
                // Greeting pill
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    DonzyxCard(
                        cornerRadius = 50.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Device ID", container.deviceId))
                            onToast("Copied ${container.deviceId}", false)
                        }
                    ) {
                        Text(
                            text = "Hello, ${settings.displayName}! • Device ${container.deviceId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Storage & Runtime status card
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    val usedRatio = ((snap.totalStorageGb - snap.freeStorageGb) / snap.totalStorageGb.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = String.format(Locale.US, "%.1f GB", snap.freeStorageGb),
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary
                        )
                        Text(
                            text = String.format(Locale.US, " / %.1f GB Available", snap.totalStorageGb),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    }
                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    LinearProgressIndicator(
                        progress = { usedRatio },
                        color = c.accent,
                        trackColor = c.surfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                    )
                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PulsingStatusDot(
                            color = if (container.prootRuntime.isRootFsVerified(settings.activeDistroId)) c.success else c.info,
                            size = 7.dp
                        )
                        Text(
                            text = "${settings.activeDistroId} | Server: ${if (serverStatus.running) ":${serverStatus.port}" else "Idle"} | AI: ${settings.activeModelName.take(14)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                WorkspaceHero(onCreate = { onNavigate(Routes.PROJECT_TYPE) })

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Project templates", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text("Choose a starting point for your workspace.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }

                // 2x2 Stack Quick-Create Grid
                Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md), modifier = Modifier.fillMaxWidth()) {
                    StackQuickCard(
                        title = "Full Web Project",
                        subtitle = "HTML5, CSS, JS, PHP, Node.js",
                        icon = Icons.Rounded.Language,
                        color = StackColors.Web,
                        onClick = { onNavigate(Routes.CONFIG_WEB) },
                        modifier = Modifier.weight(1f)
                    )
                    StackQuickCard(
                        title = "Android APK",
                        subtitle = "Java, Kotlin, Gradle, AAPT2",
                        icon = Icons.Rounded.Android,
                        color = StackColors.Apk,
                        onClick = { onNavigate(Routes.CONFIG_APK) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md), modifier = Modifier.fillMaxWidth()) {
                    StackQuickCard(
                        title = "Python App",
                        subtitle = "Scripts, Flask/FastAPI, AI",
                        icon = Icons.Rounded.Code,
                        color = StackColors.Python,
                        onClick = { onNavigate(Routes.CONFIG_PYTHON) },
                        modifier = Modifier.weight(1f)
                    )
                    StackQuickCard(
                        title = "C++ Native",
                        subtitle = "GCC/Clang, CMake, Native",
                        icon = Icons.Rounded.Settings,
                        color = StackColors.Cpp,
                        onClick = { onNavigate(Routes.CONFIG_CPP) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Recent Projects card
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Recent Projects", style = MaterialTheme.typography.titleMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onNavigate(Routes.PROJECTS) }) {
                            Text("View All", color = c.accent, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (projects.isEmpty()) {
                        Text(
                            "No projects yet. Tap \"Create New Project\" above to scaffold your first workspace.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            projects.take(4).forEach { p ->
                                val tint = StackColors.colorFor(p.stack)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(DonzyxRadii.sm))
                                        .clickable { onNavigate(Routes.editor(p.id, p.entryFile)) }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(tint)
                                    )
                                    Text(p.name, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                                    DonzyxBadge(p.stack, color = tint)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(DonzyxSpacing.sm))
            }

            DonzyxBottomNav(currentRoute = Routes.HOME, onNavigate = onNavigate)
        }
    }
}

@Composable
private fun WorkspaceHero(onCreate: () -> Unit) {
    val c = DonzyxThemeTokens.colors
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF173D38), Color(0xFF102724))))
            .border(1.dp, Color(0xFF376059), shape)
    ) {
        Canvas(Modifier.align(Alignment.TopEnd).size(126.dp)) {
            val w = size.width
            val h = size.height
            val line = Color(0xFF64C8AF)
            for (i in 0..6) {
                val inset = w * (0.04f + i * 0.052f)
                val path = Path().apply {
                    moveTo(w * 0.52f, inset)
                    lineTo(w - inset, h * 0.30f)
                    lineTo(w - inset, h * 0.65f)
                    lineTo(w * 0.52f, h - inset)
                    lineTo(inset, h * 0.65f)
                    lineTo(inset, h * 0.30f)
                    close()
                }
                drawPath(path, line.copy(alpha = 0.12f + i * 0.035f), style = Stroke(1.3.dp.toPx()))
            }
            drawLine(line, Offset(w * 0.42f, h * 0.48f), Offset(w * 0.34f, h * 0.55f), 2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(line, Offset(w * 0.59f, h * 0.48f), Offset(w * 0.67f, h * 0.55f), 2.dp.toPx(), cap = StrokeCap.Round)
        }
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("WORKSPACE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8CDEC7))
            Spacer(Modifier.height(10.dp))
            Text("Build something\nnew.", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFEFF9F4))
            Spacer(Modifier.height(8.dp))
            Text("Start a project on your device.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB4D3C9))
            Spacer(Modifier.height(18.dp))
            Surface(
                onClick = onCreate,
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFB8EBD6),
                contentColor = Color(0xFF12362D)
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Create New Project", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun StackQuickCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    DonzyxCard(
        modifier = modifier,
        borderColor = color.copy(alpha = 0.35f),
        onClick = onClick,
        contentPadding = PaddingValues(DonzyxSpacing.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(DonzyxRadii.sm))
                    .background(color.copy(alpha = 0.14f))
                    .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(DonzyxRadii.sm)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(DonzyxSpacing.sm))
        Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DonzyxBottomNav(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val items = listOf(
        Triple("Home", Icons.Rounded.Home, Routes.HOME),
        Triple("Projects", Icons.Rounded.Folder, Routes.PROJECTS),
        Triple("AI Chat", Icons.Rounded.AutoAwesome, Routes.AI_CHAT),
        Triple("Terminal", Icons.Rounded.Terminal, Routes.TERMINAL),
        Triple("Settings", Icons.Rounded.Settings, Routes.SETTINGS_HUB)
    )
    Surface(color = c.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
            HorizontalDivider(color = c.borderSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { (label, icon, route) ->
                    val selected = currentRoute == route
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { if (!selected) onNavigate(route) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) c.accentSoft else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = if (selected) c.accent else c.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) c.accent else c.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
