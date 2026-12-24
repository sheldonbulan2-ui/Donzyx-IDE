package com.donzyx.ide.features.projects

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.security.PathSandbox
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxEmptyState
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.core.ui.theme.StackColors
import com.donzyx.ide.engine.builders.ApkScaffoldConfig
import com.donzyx.ide.engine.builders.CppScaffoldConfig
import com.donzyx.ide.engine.builders.ProjectScaffolder
import com.donzyx.ide.engine.builders.PythonScaffoldConfig
import com.donzyx.ide.engine.builders.WebScaffoldConfig
import com.donzyx.ide.engine.explorer.FileWorkspaceManager
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import com.donzyx.ide.features.pro.ProModeLockedSheet
import com.donzyx.ide.features.pro.ProScaffoldSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ChooseProjectTypeScreen(
    onBack: () -> Unit,
    onSelectStack: (String) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    var selected by remember { mutableStateOf("WEB") }
    val proUnlocked = container.proModeLockManager.isProUnlocked
    var proEnabled by remember { mutableStateOf(container.proModeLockManager.isProModeEnabled) }
    var showProLockedSheet by remember { mutableStateOf(false) }
    var showProScaffoldSheet by remember { mutableStateOf(false) }

    val stacks = listOf(
        Triple("WEB", "FULL WEB PROJECT", "Web Application / Site" to "HTML5 • CSS3 • JS • PHP 8.2 • Node.js • SQLite"),
        Triple("APK", "ANDROID APK", "Native Android APK Package" to "Java/Kotlin • Gradle • AAPT2 • Keystore Sign"),
        Triple("PYTHON", "PYTHON PROJECT", "Python Application & Scripts" to "Python 3.11+ • pip • VirtualEnv • Flask/FastAPI"),
        Triple("CPP", "C++ NATIVE PROJECT", "C++ Native Application" to "C++17/20/23 • GCC/Clang • CMake • GDB")
    )

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "New Project", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            Text("Choose Project Type", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
            Text("Select language or platform for your on-device workspace", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)

            DonzyxCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (proUnlocked && proEnabled) c.accent else c.warning.copy(alpha = 0.55f),
                onClick = {
                    if (!proUnlocked || !proEnabled) {
                        if (!proUnlocked) showProLockedSheet = true
                        else {
                            val ok = container.proModeLockManager.setProModeEnabled(true)
                            proEnabled = ok
                            if (ok) showProScaffoldSheet = true else showProLockedSheet = true
                        }
                    } else {
                        showProScaffoldSheet = true
                    }
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        imageVector = if (proUnlocked) Icons.Rounded.AutoAwesome else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (proUnlocked) c.accent else c.warning,
                        modifier = Modifier.size(30.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Generate with Pro Mode AI", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            DonzyxBadge(
                                if (proUnlocked) (if (proEnabled) "ON" else "UNLOCKED") else "LOCKED",
                                color = if (proUnlocked) c.accent else c.warning
                            )
                        }
                        Text(
                            "Batched AI Architect + Golden Templates + Reviewer for Web & Android App projects",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                }
            }

            stacks.forEach { (key, pill, pair) ->
                val color = StackColors.colorFor(key)
                val icon = when (key) {
                    "WEB" -> Icons.Rounded.Language
                    "APK" -> Icons.Rounded.Android
                    "PYTHON" -> Icons.Rounded.Code
                    else -> Icons.Rounded.Settings
                }
                DonzyxCard(
                    modifier = Modifier.fillMaxWidth(),
                    highlighted = selected == key,
                    borderColor = if (selected == key) color else color.copy(alpha = 0.35f),
                    onClick = { selected = key }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.lg)) {
                        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(44.dp))
                        Column(Modifier.weight(1f)) {
                            DonzyxBadge(pill, color = color)
                            Spacer(Modifier.height(6.dp))
                            Text(pair.first, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            Spacer(Modifier.height(2.dp))
                            Text(pair.second, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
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
                Text("Each template initializes a working workspace with AI context.", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f))
                DonzyxButton(
                    text = "Continue",
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        val route = when (selected) {
                            "WEB" -> Routes.CONFIG_WEB
                            "APK" -> Routes.CONFIG_APK
                            "PYTHON" -> Routes.CONFIG_PYTHON
                            else -> Routes.CONFIG_CPP
                        }
                        onSelectStack(route)
                    }
                )
            }
        }
    }

    if (showProLockedSheet) {
        ProModeLockedSheet(
            onDismiss = { showProLockedSheet = false },
            onUpgradeClicked = { container.proModeLockManager.triggerUpgrade() }
        )
    }

    if (showProScaffoldSheet) {
        ProScaffoldSheet(
            onCreated = { onSelectStack(Routes.PROJECTS) },
            onBlocked = { showProLockedSheet = true },
            onToast = { _, _ -> },
            onDismiss = { showProScaffoldSheet = false }
        )
    }
}

@Composable
fun ConfigureWebProjectScreen(
    onBack: () -> Unit,
    onCreated: (ProjectEntity) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("donzyx-web-app") }
    var template by remember { mutableStateOf("PHP 8.2 + SQLite Fullstack") }
    var port by remember { mutableStateOf("8080") }
    var initGit by remember { mutableStateOf(true) }
    var samples by remember { mutableStateOf(true) }
    var sqlite by remember { mutableStateOf(true) }
    var aiCtx by remember { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }

    val templates = listOf("PHP 8.2 + SQLite Fullstack", "HTML/CSS/JS Static", "Node.js + Express", "Node.js + Vite/React")
    val portError = if (!PathSandbox.isValidPort(port)) "Enter port 1024–65535" else null

    ScaffoldConfigFrame(
        title = "Configure Web Project",
        pillText = "Full Web Project (PHP, Node, HTML/CSS)",
        pillColor = StackColors.Web,
        ctaText = "Create Web Project",
        loading = creating,
        onBack = onBack,
        onSubmit = {
            if (portError != null || name.isBlank()) {
                onToast(portError ?: "Enter a project name", true)
                return@ScaffoldConfigFrame
            }
            creating = true
            scope.launch {
                val entity = withContext(Dispatchers.IO) {
                    ProjectScaffolder.createWebProject(
                        container.prootRuntime.projectsDir,
                        WebScaffoldConfig(name, template, port.toInt(), initGit, samples, sqlite, aiCtx)
                    )
                }
                if (initGit) {
                    val distro = container.terminalManager.resolvedDistroId()
                    if (distro != null) {
                        val guestDir = container.prootRuntime.hostToGuestDir(File(entity.rootPath))
                        container.prootRuntime.execCapture(distro, "git init", guestDir)
                    }
                }
                container.database.projectDao().upsert(entity)
                container.settingsStore.setActiveProject(entity.id)
                creating = false
                onCreated(entity)
            }
        }
    ) {
        DonzyxTextField(value = name, onValueChange = { name = it }, label = "Project Name", modifier = Modifier.fillMaxWidth())
        ChipSelectorRow("Stack / Template", templates, template) { template = it }
        DonzyxTextField(
            value = port,
            onValueChange = { port = it.filter(Char::isDigit).take(5) },
            label = "Local Dev Server Port",
            errorText = portError,
            helperText = "Access via http://127.0.0.1:${port.ifEmpty { "8080" }}",
            modifier = Modifier.fillMaxWidth()
        )
        ToggleRow("Initialize Git Repository", initGit) { initGit = it }
        ToggleRow("Include Sample files", samples) { samples = it }
        ToggleRow("Configure SQLite local database", sqlite) { sqlite = it }
        ToggleRow("Enable AI agent context", aiCtx) { aiCtx = it }
        TreePreviewBox(ProjectScaffolder.previewWebTree(name, template, sqlite))
    }
}

@Composable
fun ConfigureApkProjectScreen(
    onBack: () -> Unit,
    onCreated: (ProjectEntity) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("DonzyxMobileApp") }
    var packageId by remember { mutableStateOf("com.donzyx.sample") }
    var targetSdk by remember { mutableStateOf("35") }
    var minSdk by remember { mutableStateOf("28") }
    var language by remember { mutableStateOf("Kotlin") }
    var buildMode by remember { mutableStateOf("On-Device Gradle/AAPT2") }
    var keystoreMode by remember { mutableStateOf("Debug Keystore (auto-generated)") }
    var genMain by remember { mutableStateOf(true) }
    var incManifest by remember { mutableStateOf(true) }
    var incXml by remember { mutableStateOf(true) }
    var autoInstall by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }

    val pkgError = if (!PathSandbox.isValidPackageId(packageId)) "Use lowercase reverse-DNS (e.g. com.example.app)" else null

    ScaffoldConfigFrame(
        title = "Configure APK Project",
        pillText = "Android APK Project (Java/Kotlin, Gradle, AAPT2)",
        pillColor = StackColors.Apk,
        ctaText = "Create APK Project",
        loading = creating,
        onBack = onBack,
        onSubmit = {
            if (pkgError != null || name.isBlank()) {
                onToast(pkgError ?: "Enter a project name", true)
                return@ScaffoldConfigFrame
            }
            creating = true
            scope.launch {
                val entity = withContext(Dispatchers.IO) {
                    ProjectScaffolder.createApkProject(
                        container.prootRuntime.projectsDir,
                        ApkScaffoldConfig(
                            name, packageId, targetSdk.toIntOrNull() ?: 35, minSdk.toIntOrNull() ?: 28,
                            language, buildMode, keystoreMode, genMain, incManifest, incXml, autoInstall
                        )
                    )
                }
                container.database.projectDao().upsert(entity)
                container.settingsStore.setActiveProject(entity.id)
                creating = false
                onCreated(entity)
            }
        }
    ) {
        DonzyxTextField(value = name, onValueChange = { name = it }, label = "Project Name", modifier = Modifier.fillMaxWidth())
        DonzyxTextField(value = packageId, onValueChange = { packageId = it }, label = "Package Name", errorText = pkgError, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
            DonzyxTextField(value = targetSdk, onValueChange = { targetSdk = it.filter(Char::isDigit).take(2) }, label = "Target SDK", modifier = Modifier.weight(1f))
            DonzyxTextField(value = minSdk, onValueChange = { minSdk = it.filter(Char::isDigit).take(2) }, label = "Min SDK", modifier = Modifier.weight(1f))
        }
        ChipSelectorRow("Programming Language", listOf("Kotlin", "Java"), language) { language = it }
        ChipSelectorRow("Build Mode", listOf("On-Device Gradle/AAPT2", "Cloud Build Fallback"), buildMode) { buildMode = it }
        ToggleRow("Generate MainActivity template", genMain) { genMain = it }
        ToggleRow("Include AndroidManifest.xml", incManifest) { incManifest = it }
        ToggleRow("Pre-configure XML assets", incXml) { incXml = it }
        ToggleRow("Auto-install APK after build", autoInstall) { autoInstall = it }
        TreePreviewBox(ProjectScaffolder.previewApkTree(name, packageId, language))
    }
}

@Composable
fun ConfigurePythonProjectScreen(
    onBack: () -> Unit,
    onCreated: (ProjectEntity) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("donzyx-python-app") }
    var template by remember { mutableStateOf("Console Script") }
    var deps by remember { mutableStateOf("requests, fastapi, uvicorn") }
    var createVenv by remember { mutableStateOf(true) }
    var genMain by remember { mutableStateOf(true) }
    var addGitignore by remember { mutableStateOf(true) }
    var enableAi by remember { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }

    ScaffoldConfigFrame(
        title = "Configure Python Project",
        pillText = "Python Project (Python 3.11+, pip, venv)",
        pillColor = StackColors.Python,
        ctaText = "Create Python Project",
        loading = creating,
        onBack = onBack,
        onSubmit = {
            if (name.isBlank()) {
                onToast("Enter a project name", true)
                return@ScaffoldConfigFrame
            }
            creating = true
            scope.launch {
                val entity = withContext(Dispatchers.IO) {
                    ProjectScaffolder.createPythonProject(
                        container.prootRuntime.projectsDir,
                        PythonScaffoldConfig(name, template, "Python 3.11+ (PRoot)", createVenv, deps, genMain, addGitignore, enableAi)
                    )
                }
                container.database.projectDao().upsert(entity)
                container.settingsStore.setActiveProject(entity.id)
                creating = false
                onCreated(entity)
            }
        }
    ) {
        DonzyxTextField(value = name, onValueChange = { name = it }, label = "Project Name", modifier = Modifier.fillMaxWidth())
        ChipSelectorRow("Template", listOf("Console Script", "Web API (FastAPI)", "Flask App", "AI / Data Script"), template) { template = it }
        DonzyxTextField(value = deps, onValueChange = { deps = it }, label = "Dependencies (requirements.txt)", modifier = Modifier.fillMaxWidth())
        ToggleRow("Create isolated .venv marker", createVenv) { createVenv = it }
        ToggleRow("Generate main.py starter script", genMain) { genMain = it }
        ToggleRow("Add .gitignore for venv & cache", addGitignore) { addGitignore = it }
        ToggleRow("Enable AI autocomplete context", enableAi) { enableAi = it }
        TreePreviewBox(ProjectScaffolder.previewPythonTree(name, template, createVenv))
    }
}

@Composable
fun ConfigureCppProjectScreen(
    onBack: () -> Unit,
    onCreated: (ProjectEntity) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("donzyx-cpp-app") }
    var buildSystem by remember { mutableStateOf("CMake") }
    var standard by remember { mutableStateOf("C++20") }
    var compiler by remember { mutableStateOf("GCC") }
    var template by remember { mutableStateOf("Console Application") }
    var genStarter by remember { mutableStateOf(true) }
    var warnings by remember { mutableStateOf(true) }
    var debugSym by remember { mutableStateOf(true) }
    var enableAi by remember { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }

    ScaffoldConfigFrame(
        title = "Configure C++ Project",
        pillText = "C++ Native Project (C++20, GCC/Clang, CMake)",
        pillColor = StackColors.Cpp,
        ctaText = "Create C++ Project",
        loading = creating,
        onBack = onBack,
        onSubmit = {
            if (name.isBlank()) {
                onToast("Enter a project name", true)
                return@ScaffoldConfigFrame
            }
            creating = true
            scope.launch {
                val entity = withContext(Dispatchers.IO) {
                    ProjectScaffolder.createCppProject(
                        container.prootRuntime.projectsDir,
                        CppScaffoldConfig(name, buildSystem, standard, compiler, template, genStarter, warnings, debugSym, enableAi)
                    )
                }
                container.database.projectDao().upsert(entity)
                container.settingsStore.setActiveProject(entity.id)
                creating = false
                onCreated(entity)
            }
        }
    ) {
        DonzyxTextField(value = name, onValueChange = { name = it }, label = "Project Name", modifier = Modifier.fillMaxWidth())
        ChipSelectorRow("Build System", listOf("CMake", "Makefile", "Direct GCC Script", "Ninja"), buildSystem) { buildSystem = it }
        ChipSelectorRow("C++ Standard", listOf("C++17", "C++20", "C++23"), standard) { standard = it }
        ChipSelectorRow("Compiler", listOf("GCC", "Clang"), compiler) { compiler = it }
        ChipSelectorRow("Template", listOf("Console Application", "Shared Library (.so)", "Static Library (.a)", "CMake Multi-file"), template) { template = it }
        ToggleRow("Generate main.cpp & build file", genStarter) { genStarter = it }
        ToggleRow("Enable warnings (-Wall -Wextra)", warnings) { warnings = it }
        ToggleRow("Generate debug symbols (-g)", debugSym) { debugSym = it }
        ToggleRow("Enable AI static analyzer context", enableAi) { enableAi = it }
        TreePreviewBox(ProjectScaffolder.previewCppTree(name, buildSystem))
    }
}

@Composable
private fun ScaffoldConfigFrame(
    title: String,
    pillText: String,
    pillColor: Color,
    ctaText: String,
    loading: Boolean,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    content: @Composable () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = title, onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxBadge(pillText, color = pillColor)
            content()
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Box(modifier = Modifier.padding(DonzyxSpacing.lg)) {
                DonzyxButton(text = ctaText, loading = loading, onClick = onSubmit, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ChipSelectorRow(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { opt ->
                FilterChip(
                    selected = opt == selected,
                    onClick = { onSelect(opt) },
                    label = { Text(opt, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = c.accentSoft,
                        selectedLabelColor = c.accent
                    )
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = DonzyxThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
        DonzyxSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TreePreviewBox(tree: String) {
    val c = DonzyxThemeTokens.colors
    DonzyxCard(
        backgroundColor = c.terminalBackground,
        contentPadding = PaddingValues(DonzyxSpacing.md),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(tree, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
    }
}

@Composable
fun ProjectsHubScreen(
    onNavigate: (String) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    var deleteCandidate by remember { mutableStateOf<ProjectEntity?>(null) }

    val filtered = remember(allProjects, search, filter) {
        allProjects.filter { p ->
            val matchStack = filter == "ALL" || p.stack.equals(filter, true)
            val matchQ = search.isBlank() || p.name.contains(search, true) || p.template.contains(search, true)
            matchStack && matchQ
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Projects Workspace",
            actions = {
                IconButton(onClick = { onNavigate(Routes.PROJECT_TYPE) }) {
                    Icon(Icons.Rounded.Add, contentDescription = "New Project", tint = c.accent)
                }
            }
        )
        Column(modifier = Modifier.padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm)) {
            DonzyxTextField(value = search, onValueChange = { search = it }, label = "Search projects", placeholder = "Filter by name or stack...")
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All (${allProjects.size})", "WEB" to "Web", "APK" to "APK", "PYTHON" to "Python", "CPP" to "C++").forEach { (k, label) ->
                    FilterChip(
                        selected = filter == k,
                        onClick = { filter = k },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.accentSoft,
                            selectedLabelColor = c.accent
                        )
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                DonzyxEmptyState(
                    title = "No projects yet",
                    description = "Create a Web, Android APK, Python, or C++ workspace to start building.",
                    actionLabel = "Create New Project",
                    onAction = { onNavigate(Routes.PROJECT_TYPE) }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).padding(horizontal = DonzyxSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md),
                contentPadding = PaddingValues(vertical = DonzyxSpacing.sm)
            ) {
                items(filtered, key = { it.id }) { p ->
                    val isActive = p.id == settings.activeProjectId
                    val tint = StackColors.colorFor(p.stack)
                    var menuOpen by remember { mutableStateOf(false) }

                    DonzyxCard(
                        highlighted = isActive,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch { container.settingsStore.setActiveProject(p.id) }
                            onNavigate(Routes.explorer(p.id))
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isActive) {
                                DonzyxBadge("ACTIVE PROJECT", color = c.success)
                            } else {
                                DonzyxBadge(p.stack, color = tint)
                            }
                            Spacer(Modifier.weight(1f))
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "Actions", tint = c.textSecondary)
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(text = { Text("Open Explorer") }, onClick = { menuOpen = false; onNavigate(Routes.explorer(p.id)) })
                                    DropdownMenuItem(text = { Text("Open Editor") }, onClick = { menuOpen = false; onNavigate(Routes.editor(p.id, p.entryFile)) })
                                    DropdownMenuItem(text = { Text("Export ZIP") }, onClick = {
                                        menuOpen = false
                                        scope.launch {
                                            val outZip = File(container.prootRuntime.buildOutputsDir, "${p.name}.zip")
                                            val res = withContext(Dispatchers.IO) { FileWorkspaceManager.exportZip(File(p.rootPath), outZip) }
                                            onToast(if (res.isSuccess) "Exported ${outZip.name}" else "Export failed", res.isFailure)
                                        }
                                    })
                                    DropdownMenuItem(text = { Text("Delete", color = c.error) }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = c.error) }, onClick = {
                                        menuOpen = false
                                        deleteCandidate = p
                                    })
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(p.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("${p.template} • ${p.fileCount} files", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                            DonzyxButton(
                                text = "Open Workspace",
                                leadingIcon = Icons.Rounded.FolderOpen,
                                onClick = {
                                    scope.launch { container.settingsStore.setActiveProject(p.id) }
                                    onNavigate(Routes.editor(p.id, p.entryFile))
                                },
                                modifier = Modifier.weight(1f)
                            )
                            DonzyxButton(
                                text = "Terminal",
                                variant = ButtonVariant.Secondary,
                                leadingIcon = Icons.Rounded.Terminal,
                                onClick = { onNavigate(Routes.TERMINAL) }
                            )
                        }
                    }
                }
            }
        }
        DonzyxBottomNav(currentRoute = Routes.PROJECTS, onNavigate = onNavigate)
    }

    deleteCandidate?.let { victim ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete ${victim.name}?") },
            text = { Text("This permanently removes the project files from your device workspace.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteCandidate = null
                    scope.launch {
                        withContext(Dispatchers.IO) { File(victim.rootPath).deleteRecursively() }
                        container.database.projectDao().delete(victim)
                        onToast("Deleted ${victim.name}", false)
                    }
                }) { Text("Delete", color = c.error) }
            },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") } }
        )
    }
}
