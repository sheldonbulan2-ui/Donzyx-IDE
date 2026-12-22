package com.donzyx.ide.features.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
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
import com.donzyx.ide.core.data.database.SkillEntity
import com.donzyx.ide.core.data.datastore.AccentPreset
import com.donzyx.ide.core.data.datastore.EditorFont
import com.donzyx.ide.core.data.datastore.ThemeMode
import com.donzyx.ide.core.data.manifests.UpdatesManifest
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
import java.io.File
import java.util.Locale
import java.util.UUID

@Composable
fun SettingsHubScreen(onNavigate: (String) -> Unit) {
    val c = DonzyxThemeTokens.colors
    val rows = listOf(
        Triple("Appearance & Theme", "Dark, OLED, Light, accents & editor fonts", Icons.Rounded.Palette to Routes.APPEARANCE),
        Triple("API Keys & AI Endpoints", "Gemini, OpenRouter, Groq, Ollama, GitHub PAT", Icons.Rounded.Key to Routes.API_KEYS),
        Triple("MCP Servers", "Local stdio, OpenCode CLI, SSE & HTTP servers", Icons.Rounded.Hub to Routes.MCP_SERVERS),
        Triple("Skills & Plugins", "Installed packs, Marketplace & custom SKILL.md", Icons.Rounded.Extension to Routes.SKILLS_PLUGINS),
        Triple("SQLite Viewer & Git", "Inspect app/project DBs & run SQL queries", Icons.Rounded.Storage to Routes.DB_GIT),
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
                                val nextConnected = on && !s.authRequired && s.endpoint.startsWith("builtin://")
                                container.database.mcpServerDao().upsert(
                                    s.copy(
                                        enabled = on,
                                        connected = nextConnected,
                                        lastStatus = when {
                                            !on -> "Disabled"
                                            nextConnected -> "Built-in Ready"
                                            s.authRequired -> "Auth Required"
                                            else -> "Enabled — awaiting runtime"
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
                DonzyxButton("Export JSON", variant = ButtonVariant.Secondary, onClick = {
                    onToast("MCP config stored in ~/.donzyx/mcp", false)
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
                        scope.launch {
                            container.database.skillDao().upsert(
                                SkillEntity(UUID.randomUUID().toString(), skillName.trim(), "Custom", skillInstructions.take(80), "v1.0.0", "User", true, true, skillInstructions)
                            )
                            showAddSkill = false; skillName = ""; skillInstructions = ""
                            onToast("Custom skill registered", false)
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dbFile = remember { context.getDatabasePath("donzyx.db") }
    var tables by remember { mutableStateOf<List<String>>(emptyList()) }
    var sql by remember { mutableStateOf("SELECT id, name, stack, template FROM projects LIMIT 20;") }
    var result by remember { mutableStateOf<SqlResult?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            SqliteInspector.listTables(dbFile).onSuccess { tables = it }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "SQLite Viewer & Git", subtitle = dbFile.name, onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("Tables (${tables.size})", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(tables.joinToString(", ").ifEmpty { "No user tables found yet" }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            DonzyxTextField(value = sql, onValueChange = { sql = it }, label = "SQL Query", singleLine = false, maxLines = 4)
            DonzyxButton("Execute Query", onClick = {
                scope.launch {
                    val res = withContext(Dispatchers.IO) { SqliteInspector.executeQuery(dbFile, sql) }
                    res.onSuccess { result = it; errorMsg = null; onToast(it.message ?: "OK", false) }
                        .onFailure { errorMsg = it.message; result = null }
                }
            }, modifier = Modifier.fillMaxWidth())
            errorMsg?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
            result?.let { r ->
                DonzyxCard(backgroundColor = c.terminalBackground, modifier = Modifier.fillMaxWidth()) {
                    Text(r.message ?: "", style = MaterialTheme.typography.labelSmall, color = c.success)
                    Spacer(Modifier.height(6.dp))
                    if (r.columns.isNotEmpty()) {
                        Text(r.columns.joinToString(" | "), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.info)
                        r.rows.forEach { row ->
                            Text(row.joinToString(" | "), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textPrimary)
                        }
                    }
                }
            }
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                val container = LocalAppContainer.current
                val gitScope = rememberCoroutineScope()
                var gitOutput by remember { mutableStateOf("Tap \"Run git status\" to inspect the active workspace.") }
                Text("Git Source Control", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(gitOutput, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                DonzyxButton("Run git status", variant = ButtonVariant.Secondary, onClick = {
                    gitScope.launch {
                        val buf = StringBuilder()
                        val exit = container.terminalManager.executeCommand("bash", "git status -s || git --version")
                        val lines = container.terminalManager.tabs.value.firstOrNull { it.id == "bash" }?.lines?.takeLast(6).orEmpty()
                        lines.forEach { buf.appendLine(it.text) }
                        gitOutput = buf.toString().ifBlank { "Exit code $exit" }
                    }
                })
            }
        }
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
                    DonzyxBadge("UP TO DATE", color = c.success)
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
                            val res = container.manifestRepo.checkForUpdates()
                            res.onSuccess { updates = it; onToast("Up to date: v${it.latestVersion}", false) }
                                .onFailure { onToast("Update check failed: ${it.message}", true) }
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
