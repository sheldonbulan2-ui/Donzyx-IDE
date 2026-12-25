package com.donzyx.ide.features.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.donzyx.ide.BuildConfig
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.McpServerEntity
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.data.database.SkillEntity
import com.donzyx.ide.core.security.SecretRedactor
import com.donzyx.ide.core.storage.ProjectStorageManager
import com.donzyx.ide.engine.builders.ProjectScaffolder
import com.donzyx.ide.engine.db.SqlColumnSchema
import com.donzyx.ide.core.data.datastore.AccentPreset
import com.donzyx.ide.core.data.datastore.EditorFont
import com.donzyx.ide.core.data.datastore.ThemeMode
import com.donzyx.ide.core.data.manifests.UpdatesManifest
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.ui.animations.PulsingStatusDot
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxLogoMark
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.db.SqlResult
import com.donzyx.ide.engine.db.SqliteInspector
import com.donzyx.ide.engine.diagnostics.DeviceDiagnostics
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

@Composable
fun SettingsHubScreen(onNavigate: (String) -> Unit) {
    val c = DonzyxThemeTokens.colors
    val rows = listOf(
        Triple("Profile & Account", "Photo, name, OTP password change & archived chats", Icons.Rounded.Person to Routes.PROFILE),
        Triple("Phone Control", "Fast Shizuku connect & live screen assistance", Icons.Rounded.PhoneAndroid to Routes.PHONE_CONTROL),
        Triple("Appearance & Theme", "Dark, OLED, Light, accents & editor fonts", Icons.Rounded.Palette to Routes.APPEARANCE),
        Triple("API Keys & Git Token", "Gemini, OpenRouter, DeepSeek, OpenAI, Claude & PAT", Icons.Rounded.Key to Routes.API_KEYS),
        Triple("SQLite Studio & Git", "Project databases, data grid, clone, branch & push", Icons.Rounded.Storage to Routes.DB_GIT),
        Triple("MCP Servers", "Local stdio, OpenCode CLI, SSE & HTTP servers", Icons.Rounded.Hub to Routes.MCP_SERVERS),
        Triple("Skills & Plugins", "Installed packs, Marketplace & custom SKILL.md", Icons.Rounded.Extension to Routes.SKILLS_PLUGINS),
        Triple("Device Diagnostics", "Hardware, RAM, storage, ABI & PRoot checks", Icons.Rounded.Terminal to Routes.DIAGNOSTICS),
        Triple("About & Updates", "Device ID, version, changelog & manifest check", Icons.Rounded.Info to Routes.ABOUT)
    )
    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "Settings")
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
        ) {
            rows.forEach { (title, sub, pair) ->
                DonzyxCard(modifier = Modifier.fillMaxWidth(), onClick = { onNavigate(pair.second) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                        Icon(pair.first, contentDescription = null, tint = c.accent, modifier = Modifier.size(24.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.textMuted)
                    }
                }
            }
        }
        DonzyxBottomNav(currentRoute = Routes.SETTINGS_HUB, onNavigate = onNavigate)
    }
}

@Composable
fun McpServersScreen(
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val servers by container.database.mcpServerDao().observeAll().collectAsState(initial = emptyList())
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "MCP Servers",
            onBack = onBack,
            actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, "Add MCP", tint = c.accent) } }
        )
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            Text("Model Context Protocol (MCP) Servers", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
            DonzyxBadge("${servers.count { it.connected }} Connected • Protocol v1.0.4", color = c.success)
            servers.forEach { s ->
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DonzyxBadge(s.transport, color = if (s.connected) c.success else c.textSecondary)
                                DonzyxBadge(s.badge, color = if (s.authRequired) c.warning else c.info)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PulsingStatusDot(color = if (s.connected) c.success else c.textMuted, active = s.connected)
                                Text(s.lastStatus, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                            Text(s.toolsCsv.replace(",", ", "), style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                        }
                        DonzyxSwitch(checked = s.enabled, onCheckedChange = { on ->
                            scope.launch {
                                val verifiedDistro = container.terminalManager.resolvedDistroId()
                                val hasGit = on && s.id == "git-tools-mcp" && verifiedDistro != null &&
                                    container.prootRuntime.probeGuestBinary(verifiedDistro, "git") != null
                                val hasGhToken = !container.keystore.getString(KeystoreManager.KEY_GITHUB_TOKEN).isNullOrBlank()
                                val nextConnected = when {
                                    !on -> false
                                    s.endpoint.startsWith("builtin://") -> true
                                    s.id == "git-tools-mcp" -> hasGit
                                    s.id == "github-api-mcp" -> hasGhToken
                                    else -> false
                                }
                                container.database.mcpServerDao().upsert(
                                    s.copy(
                                        enabled = on,
                                        connected = nextConnected,
                                        lastStatus = when {
                                            !on -> "Disabled"
                                            s.endpoint.startsWith("builtin://") -> "Built-in Ready"
                                            s.id == "git-tools-mcp" && hasGit -> "Connected (git in $verifiedDistro)"
                                            s.id == "git-tools-mcp" -> "Requires PRoot Linux + git"
                                            s.id == "github-api-mcp" && hasGhToken -> "Token present — remote handshake on call"
                                            s.authRequired -> "Auth Required — Add GitHub PAT"
                                            else -> "Enabled — awaiting runtime handshake"
                                        }
                                    )
                                )
                            }
                        })
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                val context = LocalContext.current
                DonzyxButton("Export JSON", variant = ButtonVariant.Secondary, onClick = {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching {
                                val arr = JSONArray()
                                servers.forEach { s ->
                                    arr.put(
                                        JSONObject()
                                            .put("id", s.id)
                                            .put("name", s.name)
                                            .put("transport", s.transport)
                                            .put("endpoint", s.endpoint)
                                            .put("enabled", s.enabled)
                                            .put("tools", JSONArray(s.toolsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }))
                                    )
                                }
                                val payload = JSONObject().put("mcpServers", arr).toString(2)
                                container.prootRuntime.mcpDir.mkdirs()
                                val outFile = File(container.prootRuntime.mcpDir, "mcp_servers.json")
                                outFile.writeText(payload, Charsets.UTF_8)
                                outFile to payload
                            }
                        }
                        res.onSuccess { (file, payload) ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("MCP JSON", payload))
                            onToast("Saved ${file.name} (${servers.size} servers) & copied", false)
                        }.onFailure { err ->
                            onToast("Export failed: ${err.message}", true)
                        }
                    }
                }, modifier = Modifier.weight(1f))
                DonzyxButton("+ Add Server", onClick = { showAdd = true }, modifier = Modifier.weight(1f))
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add MCP Server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DonzyxTextField(value = name, onValueChange = { name = it }, label = "Server Name", placeholder = "my-mcp-server")
                    DonzyxTextField(value = endpoint, onValueChange = { endpoint = it }, label = "Endpoint URL / Command", placeholder = "https://.../sse")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            container.database.mcpServerDao().upsert(
                                McpServerEntity(
                                    id = UUID.randomUUID().toString(),
                                    name = name.trim(),
                                    transport = if (endpoint.startsWith("http")) "REMOTE_SSE" else "LOCAL_STDIO",
                                    badge = "Custom",
                                    endpoint = endpoint.trim(),
                                    toolsCsv = "custom_tool",
                                    enabled = false,
                                    connected = false,
                                    lastStatus = "Configured — test handshake pending"
                                )
                            )
                            showAdd = false; name = ""; endpoint = ""
                            onToast("MCP server added", false)
                        }
                    }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun SkillsPluginsScreen(
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val plugins by container.database.pluginDao().observeAll().collectAsState(initial = emptyList())
    val skills by container.database.skillDao().observeAll().collectAsState(initial = emptyList())
    var tab by remember { mutableIntStateOf(0) }
    var showAddSkill by remember { mutableStateOf(false) }
    var skillName by remember { mutableStateOf("") }
    var skillInstructions by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "Skills & Plugins", onBack = onBack)
        Row(modifier = Modifier.padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Installed (${plugins.size})", "Skills (${skills.size})", "Custom").forEachIndexed { idx, label ->
                FilterChip(
                    selected = tab == idx,
                    onClick = { tab = idx },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent, selectedLabelColor = Color.White)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            if (tab == 0) {
                plugins.forEach { p ->
                    DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Spacer(Modifier.height(4.dp))
                                DonzyxBadge(p.category, color = c.info)
                                Spacer(Modifier.height(4.dp))
                                Text(p.description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                                Text("${p.version} • ${p.author}", style = MaterialTheme.typography.labelSmall, color = if (p.enabled) c.success else c.textMuted)
                            }
                            DonzyxSwitch(checked = p.enabled, onCheckedChange = { on ->
                                scope.launch { container.database.pluginDao().upsert(p.copy(enabled = on)) }
                            })
                        }
                    }
                }
            } else {
                val list = if (tab == 2) skills.filter { it.isCustom } else skills
                list.forEach { sk ->
                    DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(sk.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                DonzyxBadge(sk.category, color = c.accent)
                                Spacer(Modifier.height(4.dp))
                                Text(sk.description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            }
                            DonzyxSwitch(checked = sk.enabled, onCheckedChange = { on ->
                                scope.launch { container.database.skillDao().upsert(sk.copy(enabled = on)) }
                            })
                            if (sk.isCustom) {
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val slug = sk.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { sk.id }
                                            File(container.prootRuntime.skillsDir, slug).deleteRecursively()
                                        }
                                        container.database.skillDao().deleteById(sk.id)
                                        onToast("Deleted skill ${sk.name}", false)
                                    }
                                }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete Skill", tint = c.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Box(modifier = Modifier.padding(DonzyxSpacing.lg)) {
                DonzyxButton("+ Install Custom Skill", onClick = { showAddSkill = true }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showAddSkill) {
        AlertDialog(
            onDismissRequest = { showAddSkill = false },
            title = { Text("Add Custom Skill") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DonzyxTextField(value = skillName, onValueChange = { skillName = it }, label = "Skill Name")
                    DonzyxTextField(value = skillInstructions, onValueChange = { skillInstructions = it }, label = "SKILL.md Instructions", singleLine = false, maxLines = 4)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (skillName.isNotBlank()) {
                        val cleanName = skillName.trim()
                        val cleanBody = skillInstructions.trim()
                        scope.launch {
                            val slug = cleanName.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "custom-skill" }
                            val skillFile = withContext(Dispatchers.IO) {
                                val dir = File(container.prootRuntime.skillsDir, slug).apply { mkdirs() }
                                File(dir, "SKILL.md").apply {
                                    writeText("---\nname: $cleanName\ncategory: Custom\n---\n\n$cleanBody\n", Charsets.UTF_8)
                                }
                            }
                            container.database.skillDao().upsert(
                                SkillEntity(UUID.randomUUID().toString(), cleanName, "Custom", cleanBody.take(80), "v1.0.0", "User", true, true, cleanBody)
                            )
                            showAddSkill = false; skillName = ""; skillInstructions = ""
                            onToast("Saved ${skillFile.parentFile?.name}/SKILL.md", false)
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddSkill = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AppearanceScreen(
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val current by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )

    var themeMode by remember(current.themeMode) { mutableStateOf(current.themeMode) }
    var accent by remember(current.accentPreset) { mutableStateOf(current.accentPreset) }
    var font by remember(current.editorFont) { mutableStateOf(current.editorFont) }
    var fontSize by remember(current.fontSizePt) { mutableFloatStateOf(current.fontSizePt.toFloat()) }
    var lineSpacing by remember(current.lineSpacing) { mutableFloatStateOf(current.lineSpacing) }
    var lineNumbers by remember(current.showLineNumbers) { mutableStateOf(current.showLineNumbers) }
    var brackets by remember(current.bracketMatching) { mutableStateOf(current.bracketMatching) }
    var miniMap by remember(current.showMiniMap) { mutableStateOf(current.showMiniMap) }
    var autoComplete by remember(current.autoComplete) { mutableStateOf(current.autoComplete) }
    var reduceMotion by remember(current.reduceMotion) { mutableStateOf(current.reduceMotion) }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "Appearance & Theme", onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            Text("Theme Mode", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    ThemeMode.DARK to Color(0xFF141724),
                    ThemeMode.OLED to Color(0xFF000000),
                    ThemeMode.LIGHT to Color(0xFFF8F9FC)
                ).forEach { (mode, bg) ->
                    val selected = themeMode == mode
                    DonzyxCard(
                        modifier = Modifier.weight(1f),
                        highlighted = selected,
                        contentPadding = PaddingValues(8.dp),
                        onClick = {
                            themeMode = mode
                            scope.launch { container.settingsStore.setThemeMode(mode) }
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bg)
                                .border(1.dp, c.border, RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(mode.label.substringBefore(" "), style = MaterialTheme.typography.labelSmall, color = c.textPrimary)
                    }
                }
            }

            Text("Accent Color", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                AccentPreset.entries.forEach { preset ->
                    val selected = accent == preset
                    DonzyxCard(
                        modifier = Modifier.weight(1f),
                        highlighted = selected,
                        contentPadding = PaddingValues(8.dp),
                        onClick = {
                            accent = preset
                            scope.launch { container.settingsStore.setAccentPreset(preset) }
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(preset.hex))
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(preset.label.substringAfter(" "), style = MaterialTheme.typography.labelSmall, color = c.textPrimary, maxLines = 1)
                    }
                }
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("Editor Typography", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(DonzyxRadii.sm)).background(c.terminalBackground).padding(12.dp)
                ) {
                    Text(
                        "void main() { std::cout << \"OK\"; }",
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSize.toInt().sp,
                        color = c.textPrimary
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Font Size: ${fontSize.toInt()} pt", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                Slider(
                    value = fontSize,
                    onValueChange = { fontSize = it },
                    valueRange = 10f..22f,
                    colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent)
                )
                Text("Line Spacing: ${String.format(Locale.US, "%.2fx", lineSpacing)}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                Slider(
                    value = lineSpacing,
                    onValueChange = { lineSpacing = it },
                    valueRange = 1.2f..1.8f,
                    colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent)
                )
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm)) {
                SettingToggle("Show Line Numbers", lineNumbers) { lineNumbers = it }
                SettingToggle("Bracket Color Matching", brackets) { brackets = it }
                SettingToggle("Code Mini-Map", miniMap) { miniMap = it }
                SettingToggle("Auto-Complete Suggestions", autoComplete) { autoComplete = it }
                SettingToggle("Reduce Motion", reduceMotion) { reduceMotion = it }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Box(modifier = Modifier.padding(DonzyxSpacing.lg)) {
                DonzyxButton("Apply & Save Theme", onClick = {
                    scope.launch {
                        container.settingsStore.updateAppearance(
                            themeMode, accent, font, fontSize.toInt(), lineSpacing,
                            current.syntaxTheme, lineNumbers, brackets, miniMap, autoComplete,
                            current.showHiddenFiles, reduceMotion
                        )
                        onToast("Theme & editor preferences saved", false)
                    }
                }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = DonzyxThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
        DonzyxSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun DbAndGitScreen(
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val appSettings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    val activeProject = remember(allProjects, appSettings.activeProjectId) {
        allProjects.firstOrNull { it.id == appSettings.activeProjectId } ?: allProjects.firstOrNull()
    }
    val projectDir = remember(activeProject) { activeProject?.let { File(it.rootPath) } }
    val ideInternalDb = remember { context.getDatabasePath("donzyx.db") }

    var activeSection by remember { mutableIntStateOf(0) } // 0 = SQLite Studio, 1 = Git Source Control

    // ---------------- SQLite Studio State ----------------
    var dbRefreshTick by remember { mutableIntStateOf(0) }
    var dbFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var selectedDb by remember { mutableStateOf<File?>(null) }
    var tables by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedTable by remember { mutableStateOf<String?>(null) }
    var schemaCols by remember { mutableStateOf<List<SqlColumnSchema>>(emptyList()) }
    var showSchema by remember { mutableStateOf(false) }
    var sql by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<SqlResult?>(null) }
    var sqlError by remember { mutableStateOf<String?>(null) }
    var showCreateDbDialog by remember { mutableStateOf(false) }
    var newDbName by remember { mutableStateOf("app.db") }

    LaunchedEffect(projectDir, dbRefreshTick) {
        val discovered = withContext(Dispatchers.IO) {
            SqliteInspector.discoverDatabaseFiles(projectDir, ideInternalDb)
        }
        dbFiles = discovered
        if (selectedDb == null || selectedDb !in discovered) {
            selectedDb = discovered.firstOrNull()
        }
    }

    fun loadTablesAndPreview(db: File?) {
        if (db == null || !db.exists()) {
            tables = emptyList()
            selectedTable = null
            result = null
            return
        }
        scope.launch {
            val tblRes = withContext(Dispatchers.IO) { SqliteInspector.listTables(db) }
            tblRes.onSuccess { list ->
                tables = list
                sqlError = null
                val firstTbl = list.firstOrNull()
                selectedTable = firstTbl
                if (firstTbl != null) {
                    val q = "SELECT * FROM ${SqliteInspector.quoteIdentifier(firstTbl)} LIMIT 100;"
                    sql = q
                    val dataRes = withContext(Dispatchers.IO) {
                        val sch = SqliteInspector.inspectTableSchema(db, firstTbl).getOrDefault(emptyList())
                        val rows = SqliteInspector.executeQuery(db, q).getOrNull()
                        sch to rows
                    }
                    schemaCols = dataRes.first
                    result = dataRes.second
                } else {
                    schemaCols = emptyList()
                    result = null
                    sql = "CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, price REAL DEFAULT 0);"
                }
            }.onFailure {
                sqlError = it.message
            }
        }
    }

    LaunchedEffect(selectedDb) {
        loadTablesAndPreview(selectedDb)
    }

    // ---------------- Git Source Control State ----------------
    val verifiedDistro = container.terminalManager.resolvedDistroId()
    var gitBusy by remember { mutableStateOf(false) }
    var gitBranch by remember { mutableStateOf("—") }
    var gitRemoteUrl by remember { mutableStateOf("") }
    var gitStatusRows by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var gitOutput by remember {
        mutableStateOf(
            "Active workspace: ${activeProject?.let { container.projectStorageManager.getDisplayPath(it.name) } ?: "Phone Storage/donzyxideprojects"}"
        )
    }
    var commitMsg by remember { mutableStateOf("") }
    var showCloneDialog by remember { mutableStateOf(false) }
    var cloneUrl by remember { mutableStateOf("") }
    var showBranchDialog by remember { mutableStateOf(false) }
    var newBranchName by remember { mutableStateOf("") }
    var showRemoteDialog by remember { mutableStateOf(false) }
    var remoteUrlInput by remember { mutableStateOf("") }

    fun buildPatAuthGitCommand(rawGitCmd: String): String {
        val pat = container.keystore.getString(KeystoreManager.KEY_GITHUB_TOKEN)?.trim().orEmpty()
        if (pat.isEmpty()) return rawGitCmd
        val safePat = pat.replace("'", "'\\''")
        // Ephemeral in-RAM /tmp GIT_ASKPASS script removed immediately after command exits — never written into .git/config!
        return """
            __dz_ask=/tmp/.dz_git_ask_$$
            printf '#!/bin/sh\ncase "${'$'}1" in\n*Username*) echo "x-access-token" ;;\n*) echo '\''$safePat'\'' ;;\nesac\n' > "${'$'}__dz_ask"
            chmod 700 "${'$'}__dz_ask"
            GIT_TERMINAL_PROMPT=0 GIT_ASKPASS="${'$'}__dz_ask" $rawGitCmd
            __dz_ec=${'$'}?
            rm -f "${'$'}__dz_ask"
            exit ${'$'}__dz_ec
        """.trimIndent()
    }

    fun refreshGitState() {
        val distro = verifiedDistro ?: return
        val hostDir = projectDir ?: return
        if (!File(hostDir, ".git").exists()) {
            gitBranch = "not initialized"
            gitRemoteUrl = ""
            gitStatusRows = emptyList()
            return
        }
        scope.launch {
            val guestDir = container.prootRuntime.hostToGuestDir(hostDir)
            val (_, branchOut) = container.prootRuntime.execCapture(
                distro,
                "git symbolic-ref --short HEAD 2>/dev/null || git rev-parse --short HEAD 2>/dev/null || echo main",
                guestDir,
                maxLines = 5
            )
            gitBranch = branchOut.lines().firstOrNull()?.trim().orEmpty().ifBlank { "main" }

            val (_, remOut) = container.prootRuntime.execCapture(
                distro,
                "git remote get-url origin 2>/dev/null || true",
                guestDir,
                maxLines = 5
            )
            gitRemoteUrl = SecretRedactor.redact(remOut.lines().firstOrNull()?.trim().orEmpty())

            val (_, stOut) = container.prootRuntime.execCapture(
                distro,
                "git status --porcelain 2>/dev/null || true",
                guestDir,
                maxLines = 80
            )
            gitStatusRows = stOut.lines()
                .filter { it.length >= 4 }
                .map { line -> line.substring(0, 2).trim().ifEmpty { "M" } to line.substring(3).trim() }
        }
    }

    LaunchedEffect(activeSection, projectDir, verifiedDistro) {
        if (activeSection == 1) refreshGitState()
    }

    fun runGit(command: String, usePatAuth: Boolean = false, onDone: (() -> Unit)? = null) {
        val distro = verifiedDistro
        if (distro == null) {
            gitOutput = "Linux RootFS is not installed yet. Install Ubuntu/Debian/Alpine first to run Git."
            onToast("Install Linux RootFS first", true)
            return
        }
        gitBusy = true
        scope.launch {
            val hostDir = projectDir ?: container.projectStorageManager.rootProjectsDir
            hostDir.mkdirs()
            val guestDir = container.prootRuntime.hostToGuestDir(hostDir)
            val safeDirFix = "git config --global --add safe.directory '*' >/dev/null 2>&1 || true; "
            val fullCmd = safeDirFix + if (usePatAuth) buildPatAuthGitCommand(command) else command
            val (exit, out) = container.prootRuntime.execCapture(distro, fullCmd, guestDir, maxLines = 160)
            gitBusy = false
            val cleanOut = SecretRedactor.redact(out.trim())
            gitOutput = if (cleanOut.isEmpty()) "Completed (exit $exit)" else "$cleanOut\n[exit $exit]"
            refreshGitState()
            onDone?.invoke()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "SQLite Studio & Git",
            subtitle = activeProject?.name ?: "Phone Storage/donzyxideprojects",
            onBack = onBack
        )

        // Clean Segmented Tab Bar
        Surface(
            color = c.surface,
            border = BorderStroke(1.dp, c.borderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("SQLite Studio", "Git Source Control").forEachIndexed { idx, label ->
                    val selected = activeSection == idx
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (selected) c.accent.copy(alpha = 0.16f) else Color.Transparent,
                        border = if (selected) BorderStroke(1.dp, c.accent.copy(alpha = 0.6f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { activeSection = idx }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) c.accent else c.textSecondary
                            )
                        }
                    }
                }
            }
        }

        if (activeSection == 0) {
            // ==================== SQLITE STUDIO ====================
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
            ) {
                // Database File Picker + Create New .db
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Database Files (${dbFiles.size})", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text(
                                selectedDb?.let {
                                    if (projectDir != null && it.absolutePath.startsWith(projectDir.absolutePath)) {
                                        "${activeProject?.name}/${it.relativeTo(projectDir).path}"
                                    } else "IDE Internal (${it.name})"
                                } ?: "No SQLite database selected",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = { dbRefreshTick++ }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan DBs", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            DonzyxButton(
                                text = "+ New DB",
                                variant = ButtonVariant.Secondary,
                                onClick = { showCreateDbDialog = true }
                            )
                        }
                    }

                    if (dbFiles.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            dbFiles.forEach { f ->
                                val isInternal = f.absolutePath == ideInternalDb.absolutePath
                                val label = if (isInternal) "donzyx.db (IDE)" else f.name
                                FilterChip(
                                    selected = selectedDb?.absolutePath == f.absolutePath,
                                    onClick = { selectedDb = f },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = c.accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }
                }

                // Tables & Schema Bar
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Tables (${tables.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedTable != null) {
                            TextButton(onClick = { showSchema = !showSchema }) {
                                Text(if (showSchema) "Hide Schema" else "View Schema (${schemaCols.size} cols)", color = c.info)
                            }
                        }
                    }

                    if (tables.isEmpty()) {
                        Text(
                            "No tables yet. Use the SQL editor below to run CREATE TABLE.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            tables.forEach { tbl ->
                                FilterChip(
                                    selected = selectedTable == tbl,
                                    onClick = {
                                        selectedTable = tbl
                                        val q = "SELECT * FROM ${SqliteInspector.quoteIdentifier(tbl)} LIMIT 100;"
                                        sql = q
                                        val db = selectedDb ?: return@FilterChip
                                        scope.launch {
                                            val pair = withContext(Dispatchers.IO) {
                                                SqliteInspector.inspectTableSchema(db, tbl).getOrDefault(emptyList()) to
                                                    SqliteInspector.executeQuery(db, q).getOrNull()
                                            }
                                            schemaCols = pair.first
                                            result = pair.second
                                            sqlError = null
                                        }
                                    },
                                    label = { Text(tbl) }
                                )
                            }
                        }
                    }

                    if (showSchema && schemaCols.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = c.borderSubtle)
                        Spacer(Modifier.height(6.dp))
                        schemaCols.forEach { col ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(vertical = 2.dp)
                            ) {
                                Text(col.name, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                                DonzyxBadge(col.type, color = c.info)
                                if (col.primaryKey) DonzyxBadge("PK", color = c.accent)
                                if (col.notNull) DonzyxBadge("NOT NULL", color = c.warning)
                            }
                        }
                    }
                }

                // SQL Runner + Quick Templates
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tblName = selectedTable ?: "items"
                        listOf(
                            "SELECT *" to "SELECT * FROM ${SqliteInspector.quoteIdentifier(tblName)} LIMIT 100;",
                            "COUNT" to "SELECT COUNT(*) AS total FROM ${SqliteInspector.quoteIdentifier(tblName)};",
                            "CREATE TABLE" to "CREATE TABLE IF NOT EXISTS users (\n  id INTEGER PRIMARY KEY AUTOINCREMENT,\n  name TEXT NOT NULL,\n  email TEXT UNIQUE\n);",
                            "INSERT" to "INSERT INTO ${SqliteInspector.quoteIdentifier(tblName)} DEFAULT VALUES;"
                        ).forEach { (chip, tpl) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = c.surfaceElevated,
                                border = BorderStroke(1.dp, c.border),
                                modifier = Modifier.clickable { sql = tpl }
                            ) {
                                Text(chip, style = MaterialTheme.typography.labelSmall, color = c.info, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DonzyxTextField(
                        value = sql,
                        onValueChange = { sql = it },
                        label = "SQL Query (SELECT / INSERT / UPDATE / DELETE / CREATE)",
                        singleLine = false,
                        maxLines = 5
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DonzyxButton(
                            text = "Run SQL",
                            leadingIcon = Icons.Rounded.PlayArrow,
                            enabled = selectedDb != null && sql.isNotBlank(),
                            onClick = {
                                val db = selectedDb ?: return@DonzyxButton
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { SqliteInspector.executeQuery(db, sql) }
                                    res.onSuccess { r ->
                                        result = r
                                        sqlError = null
                                        // Refresh table list if DDL ran
                                        val refreshed = withContext(Dispatchers.IO) { SqliteInspector.listTables(db).getOrDefault(tables) }
                                        tables = refreshed
                                        onToast(r.message ?: "Executed", false)
                                    }.onFailure { err ->
                                        sqlError = err.message
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (result != null && result!!.columns.isNotEmpty()) {
                            DonzyxButton(
                                text = "Export CSV",
                                variant = ButtonVariant.Secondary,
                                onClick = {
                                    val r = result ?: return@DonzyxButton
                                    scope.launch {
                                        val outDir = projectDir ?: context.cacheDir
                                        val csvFile = File(outDir, "${selectedTable ?: "query"}_export.csv")
                                        withContext(Dispatchers.IO) {
                                            csvFile.writeText(SqliteInspector.exportToCsv(r), Charsets.UTF_8)
                                        }
                                        onToast("Exported ${csvFile.name}", false)
                                    }
                                }
                            )
                        }
                    }
                    sqlError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = c.error, style = MaterialTheme.typography.bodySmall)
                    }
                }

                // 2D Scrollable Data Grid
                result?.let { r ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF0B101B),
                        border = BorderStroke(1.dp, Color(0xFF1F2A40)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF151E30))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = r.message ?: "Query Result",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF34D399),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (r.columns.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    // Header Row
                                    Row(
                                        modifier = Modifier
                                            .background(Color(0xFF1A253B))
                                            .padding(vertical = 7.dp, horizontal = 8.dp)
                                    ) {
                                        Text(
                                            "#",
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color(0xFF64748B),
                                            modifier = Modifier.width(38.dp)
                                        )
                                        r.columns.forEach { colName ->
                                            Text(
                                                text = colName,
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = Color(0xFF93C5FD),
                                                maxLines = 1,
                                                modifier = Modifier.width(145.dp).padding(end = 8.dp)
                                            )
                                        }
                                    }
                                    // Data Rows
                                    r.rows.forEachIndexed { rIdx, row ->
                                        Row(
                                            modifier = Modifier
                                                .background(if (rIdx % 2 == 0) Color(0xFF0B101B) else Color(0xFF101726))
                                                .padding(vertical = 6.dp, horizontal = 8.dp)
                                        ) {
                                            Text(
                                                "${rIdx + 1}",
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF64748B),
                                                modifier = Modifier.width(38.dp)
                                            )
                                            row.forEach { cell ->
                                                val isNull = cell == "NULL"
                                                Text(
                                                    text = cell,
                                                    fontFamily = FontFamily.Monospace,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isNull) Color(0xFF64748B) else Color(0xFFE2E8F0),
                                                    maxLines = 2,
                                                    modifier = Modifier
                                                        .width(145.dp)
                                                        .padding(end = 8.dp)
                                                        .clickable {
                                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                            cm.setPrimaryClip(ClipData.newPlainText("SQL Cell", cell))
                                                            onToast("Copied cell", false)
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // ==================== GIT SOURCE CONTROL ====================
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
            ) {
                // Repository Status & Branch Card
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = activeProject?.name ?: "donzyxideprojects",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = c.textPrimary
                            )
                            Text(
                                text = if (gitRemoteUrl.isNotBlank()) "origin: $gitRemoteUrl" else "No remote origin configured",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textSecondary,
                                maxLines = 1
                            )
                        }
                        DonzyxBadge(
                            text = gitBranch,
                            color = if (gitBranch == "not initialized") c.warning else c.info
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DonzyxButton(
                            text = "Clone Repo",
                            variant = ButtonVariant.Secondary,
                            enabled = !gitBusy,
                            onClick = { showCloneDialog = true }
                        )
                        if (gitBranch == "not initialized") {
                            DonzyxButton(
                                text = "Git Init",
                                enabled = !gitBusy,
                                onClick = { runGit("git init -b main 2>/dev/null || git init") }
                            )
                        } else {
                            DonzyxButton(
                                text = "Branch",
                                variant = ButtonVariant.Secondary,
                                enabled = !gitBusy,
                                onClick = {
                                    newBranchName = gitBranch
                                    showBranchDialog = true
                                }
                            )
                            DonzyxButton(
                                text = "Remote URL",
                                variant = ButtonVariant.Secondary,
                                enabled = !gitBusy,
                                onClick = {
                                    remoteUrlInput = gitRemoteUrl
                                    showRemoteDialog = true
                                }
                            )
                            DonzyxButton(
                                text = "Pull",
                                variant = ButtonVariant.Secondary,
                                enabled = !gitBusy,
                                onClick = { runGit("git pull --rebase origin $gitBranch", usePatAuth = true) }
                            )
                            DonzyxButton(
                                text = "Push",
                                enabled = !gitBusy,
                                onClick = { runGit("git push -u origin $gitBranch", usePatAuth = true) }
                            )
                        }
                    }

                    if (verifiedDistro != null) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Runtime: $verifiedDistro • GitHub PAT ${if (!container.keystore.getString(KeystoreManager.KEY_GITHUB_TOKEN).isNullOrBlank()) "ready" else "not set"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textMuted
                            )
                            TextButton(
                                enabled = !gitBusy,
                                onClick = {
                                    val installGit = if (container.prootRuntime.isMuslDistro(verifiedDistro)) {
                                        "which git || (apk update && apk add --no-cache git openssh-client ca-certificates)"
                                    } else {
                                        "which git || (DEBIAN_FRONTEND=noninteractive apt-get update && apt-get install -y --no-install-recommends git ca-certificates)"
                                    }
                                    runGit(installGit)
                                }
                            ) {
                                Text("Ensure Git Installed", style = MaterialTheme.typography.labelSmall, color = c.accent)
                            }
                        }
                    }
                }

                // Changed Files + Stage + Commit Card
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Working Tree Changes (${gitStatusRows.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(enabled = !gitBusy, onClick = { refreshGitState() }) {
                            Text("Refresh", color = c.info)
                        }
                        if (gitStatusRows.isNotEmpty()) {
                            TextButton(enabled = !gitBusy, onClick = { runGit("git add -A && git status -sb") }) {
                                Text("Stage All", color = c.accent)
                            }
                        }
                    }

                    if (gitStatusRows.isEmpty()) {
                        Text(
                            if (gitBranch == "not initialized") "Initialize or clone a Git repository above."
                            else "Working tree clean — no uncommitted changes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            gitStatusRows.take(25).forEach { (code, filePath) ->
                                val badgeColor = when {
                                    code.contains("?") || code.contains("A") -> c.success
                                    code.contains("D") -> c.error
                                    else -> c.warning
                                }
                                val safePath = "'" + filePath.replace("'", "'\\''") + "'"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    DonzyxBadge(code, color = badgeColor)
                                    Text(
                                        filePath,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Stage",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.accent,
                                        modifier = Modifier.clickable(enabled = !gitBusy) {
                                            runGit("git add -- $safePath && git status -sb")
                                        }
                                    )
                                    Text(
                                        text = "Diff",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.info,
                                        modifier = Modifier.clickable(enabled = !gitBusy) {
                                            runGit("git diff -- $safePath")
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DonzyxTextField(
                            value = commitMsg,
                            onValueChange = { commitMsg = it },
                            label = "Commit Message",
                            placeholder = "feat: update project files",
                            modifier = Modifier.weight(1f)
                        )
                        DonzyxButton(
                            text = "Commit",
                            enabled = !gitBusy && gitBranch != "not initialized",
                            onClick = {
                                val msgSafe = commitMsg.trim().ifBlank { "Update project files" }.replace("'", "'\\''")
                                val userEmail = container.keystore.getString(KeystoreManager.KEY_AUTH_EMAIL)?.takeIf { it.isNotBlank() } ?: "dev@donzyx.local"
                                val userName = appSettings.displayName.ifBlank { "Donzyx Developer" }.replace("'", "")
                                runGit(
                                    "git config user.name '$userName'; git config user.email '$userEmail'; git add -A && git commit -m '$msgSafe'",
                                    onDone = { commitMsg = "" }
                                )
                            }
                        )
                    }
                }

                // Quick Git Inspection Actions + Output Console
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DonzyxButton("Status", variant = ButtonVariant.Secondary, enabled = !gitBusy, onClick = { runGit("git status -sb") })
                        DonzyxButton("Full Diff", variant = ButtonVariant.Secondary, enabled = !gitBusy, onClick = { runGit("git diff") })
                        DonzyxButton("Commit Log", variant = ButtonVariant.Secondary, enabled = !gitBusy, onClick = { runGit("git log -n 15 --oneline --graph --decorate") })
                        DonzyxButton("Branches", variant = ButtonVariant.Secondary, enabled = !gitBusy, onClick = { runGit("git branch -a") })
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0A0E17))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = if (gitBusy) "Running git command..." else gitOutput,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE5E7EB)
                        )
                    }
                }
            }
        }
    }

    // Create SQLite DB Dialog
    if (showCreateDbDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDbDialog = false },
            title = { Text("Create SQLite Database") },
            text = {
                DonzyxTextField(
                    value = newDbName,
                    onValueChange = { newDbName = it },
                    label = "Database Filename (.db)",
                    placeholder = "app.db"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newDbName.trim().let { if (it.contains('.')) it else "$it.db" }
                    val base = projectDir ?: context.filesDir
                    val target = File(base, clean)
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { SqliteInspector.createDatabase(target) }
                        res.onSuccess { created ->
                            showCreateDbDialog = false
                            dbRefreshTick++
                            selectedDb = created
                            onToast("Created ${created.name}", false)
                        }.onFailure { err ->
                            onToast("Create DB failed: ${err.message}", true)
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateDbDialog = false }) { Text("Cancel") } }
        )
    }

    // Clone Git Repo Dialog
    if (showCloneDialog) {
        AlertDialog(
            onDismissRequest = { showCloneDialog = false },
            title = { Text("Clone Git Repository") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Clones directly into Phone Storage/donzyxideprojects/ and opens as an active project.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary
                    )
                    DonzyxTextField(
                        value = cloneUrl,
                        onValueChange = { cloneUrl = it },
                        label = "HTTPS Repository URL",
                        placeholder = "https://github.com/owner/repo.git"
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = cloneUrl.trim().startsWith("http"),
                    onClick = {
                        val urlClean = cloneUrl.trim()
                        val repoSlug = ProjectStorageManager.sanitizeFolderName(
                            urlClean.removeSuffix(".git").substringAfterLast('/')
                        ).ifBlank { "cloned-repo-${System.currentTimeMillis() % 1000}" }
                        showCloneDialog = false
                        val distro = verifiedDistro
                        if (distro == null) {
                            onToast("Install Linux RootFS first to clone repositories", true)
                            return@TextButton
                        }
                        gitBusy = true
                        scope.launch {
                            val rootDir = container.projectStorageManager.rootProjectsDir.apply { mkdirs() }
                            val destDir = File(rootDir, repoSlug)
                            val guestRoot = container.prootRuntime.hostToGuestDir(rootDir)
                            val safeUrl = "'" + urlClean.replace("'", "'\\''") + "'"
                            val cmd = buildPatAuthGitCommand("git clone --depth 50 $safeUrl '$repoSlug'")
                            val (exit, out) = container.prootRuntime.execCapture(distro, cmd, guestRoot, maxLines = 120)
                            gitBusy = false
                            gitOutput = SecretRedactor.redact(out.ifBlank { "Clone finished (exit $exit)" })
                            if (exit == 0 && destDir.exists()) {
                                val target = ProjectStorageManager.detectProjectTarget(destDir)
                                val stack = when (target) {
                                    ProjectStorageManager.ProjectTarget.ANDROID_APP -> "APK"
                                    ProjectStorageManager.ProjectTarget.PYTHON -> "PYTHON"
                                    ProjectStorageManager.ProjectTarget.CPP -> "CPP"
                                    else -> "WEB"
                                }
                                val count = withContext(Dispatchers.IO) { ProjectScaffolder.countFiles(destDir) }
                                val pid = "proj-${System.currentTimeMillis()}"
                                container.database.projectDao().upsert(
                                    ProjectEntity(
                                        id = pid,
                                        name = repoSlug,
                                        stack = stack,
                                        template = "Git Clone",
                                        rootPath = destDir.absolutePath,
                                        entryFile = "",
                                        fileCount = count
                                    )
                                )
                                container.settingsStore.setActiveProject(pid)
                                cloneUrl = ""
                                onToast("Cloned $repoSlug ($count files)", false)
                            } else {
                                onToast("Clone failed (exit $exit)", true)
                            }
                        }
                    }
                ) { Text("Clone") }
            },
            dismissButton = { TextButton(onClick = { showCloneDialog = false }) { Text("Cancel") } }
        )
    }

    // Switch / Create Branch Dialog
    if (showBranchDialog) {
        AlertDialog(
            onDismissRequest = { showBranchDialog = false },
            title = { Text("Create or Switch Branch") },
            text = {
                DonzyxTextField(
                    value = newBranchName,
                    onValueChange = { newBranchName = it },
                    label = "Branch Name",
                    placeholder = "feature/my-update"
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newBranchName.isNotBlank(),
                    onClick = {
                        val b = newBranchName.trim().replace(Regex("[^A-Za-z0-9._/-]"), "-")
                        showBranchDialog = false
                        runGit("git checkout '$b' 2>/dev/null || git checkout -b '$b'")
                    }
                ) { Text("Checkout") }
            },
            dismissButton = { TextButton(onClick = { showBranchDialog = false }) { Text("Cancel") } }
        )
    }

    // Configure Remote Origin Dialog
    if (showRemoteDialog) {
        AlertDialog(
            onDismissRequest = { showRemoteDialog = false },
            title = { Text("Configure Remote Origin") },
            text = {
                DonzyxTextField(
                    value = remoteUrlInput,
                    onValueChange = { remoteUrlInput = it },
                    label = "Origin HTTPS URL",
                    placeholder = "https://github.com/owner/repo.git"
                )
            },
            confirmButton = {
                TextButton(
                    enabled = remoteUrlInput.isNotBlank(),
                    onClick = {
                        val u = remoteUrlInput.trim().replace("'", "'\\''")
                        showRemoteDialog = false
                        runGit("git remote set-url origin '$u' 2>/dev/null || git remote add origin '$u'")
                    }
                ) { Text("Save Remote") }
            },
            dismissButton = { TextButton(onClick = { showRemoteDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun AboutUpdatesScreen(
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    val snap = remember { DeviceDiagnostics.scan(context, container.prootRuntime.isRootFsVerified(settings.activeDistroId), container.deviceId) }
    var updates by remember { mutableStateOf<UpdatesManifest?>(null) }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        updates = container.manifestRepo.loadBundledUpdates()
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "About & Updates", onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    DonzyxLogoMark(size = 64.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("Donzyx IDE", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                    Text("v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Spacer(Modifier.height(8.dp))
                    val hasUpdate = updates != null && updates!!.latestVersionCode > BuildConfig.VERSION_CODE
                    DonzyxBadge(
                        if (hasUpdate) "UPDATE AVAILABLE: v${updates!!.latestVersion}" else "UP TO DATE",
                        color = if (hasUpdate) c.warning else c.success
                    )
                    if (hasUpdate) {
                        Spacer(Modifier.height(8.dp))
                        DonzyxButton(
                            text = "Download Update APK",
                            leadingIcon = Icons.Rounded.Download,
                            onClick = {
                                val url = updates?.downloadUrl.orEmpty()
                                if (url.startsWith("https://")) {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                        .onFailure { onToast("Unable to open link: ${it.message}", true) }
                                }
                            }
                        )
                    }
                }
            }
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                InfoRow("Unique Device ID", container.deviceId) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Device ID", container.deviceId))
                    onToast("Copied Device ID", false)
                }
                HorizontalDivider(color = c.borderSubtle, modifier = Modifier.padding(vertical = 8.dp))
                InfoRow("Environment", settings.activeDistroId)
                HorizontalDivider(color = c.borderSubtle, modifier = Modifier.padding(vertical = 8.dp))
                InfoRow("CPU Architecture", "${snap.primaryAbi} (${snap.cpuCores} cores)")
                HorizontalDivider(color = c.borderSubtle, modifier = Modifier.padding(vertical = 8.dp))
                InfoRow("Storage", String.format(Locale.US, "%.1f GB Free / %.1f GB Total", snap.freeStorageGb, snap.totalStorageGb))
                HorizontalDivider(color = c.borderSubtle, modifier = Modifier.padding(vertical = 8.dp))
                InfoRow("Active AI Model", settings.activeModelName)
            }
            updates?.let { u ->
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Text("What's New in v${u.latestVersion}", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    u.changelog.forEach { item ->
                        Text("• $item", style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Box(modifier = Modifier.padding(DonzyxSpacing.lg)) {
                DonzyxButton(
                    text = "Check for Updates",
                    loading = checking,
                    onClick = {
                        checking = true
                        scope.launch {
                            val remoteUrl = "${BuildConfig.AUTH_API_URL.trimEnd('/')}/manifests/updates_manifest.json"
                            val res = container.manifestRepo.checkForUpdates(remoteUrl)
                            res.onSuccess {
                                updates = it
                                if (it.latestVersionCode > BuildConfig.VERSION_CODE) {
                                    onToast("Update available: v${it.latestVersion} (${it.latestVersionCode})", false)
                                } else {
                                    onToast("Up to date: v${BuildConfig.VERSION_NAME}", false)
                                }
                            }.onFailure { onToast("Update check failed: ${it.message}", true) }
                            checking = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, onCopy: (() -> Unit)? = null) {
    val c = DonzyxThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
        if (onCopy != null) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = c.accent, modifier = Modifier.size(16.dp).clickable(onClick = onCopy))
        }
    }
}
