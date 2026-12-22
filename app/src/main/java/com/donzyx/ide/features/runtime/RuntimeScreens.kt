package com.donzyx.ide.features.runtime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.ui.animations.PulsingStatusDot
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxErrorBanner
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.core.ui.theme.StackColors
import com.donzyx.ide.engine.proot.PRootRuntime
import com.donzyx.ide.engine.terminal.TerminalLineKind
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ApkBuilderScreen(
    projectId: String,
    onBack: () -> Unit,
    onViewLogs: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val project = allProjects.firstOrNull { it.id == projectId } ?: allProjects.firstOrNull { it.stack == "APK" }
    val ghToken = container.keystore.getString(KeystoreManager.KEY_GITHUB_TOKEN)
    var buildMode by remember { mutableStateOf("On-Device") }
    val apkOutput = remember(project) {
        project?.let { File(container.prootRuntime.buildOutputsDir, "${it.name}-debug.apk") }
    }
    val rootFsReady = container.prootRuntime.isRootFsVerified("ubuntu-24.04") ||
        container.prootRuntime.isRootFsVerified("debian-12") ||
        container.prootRuntime.isRootFsVerified("alpine-3.20")
    val scope = rememberCoroutineScope()
    var cloudRepo by remember { mutableStateOf("") }
    var triggeringCloud by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "APK Builder & Compiler", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                    Icon(Icons.Rounded.Android, contentDescription = null, tint = StackColors.Apk, modifier = Modifier.size(38.dp))
                    Column(Modifier.weight(1f)) {
                        Text(project?.name ?: "No APK Project Selected", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(
                            if (project != null) "Package: ${project.packageId} • ${project.language}" else "Create an Android APK project first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                listOf("On-Device", "Cloud Build").forEach { mode ->
                    FilterChip(
                        selected = buildMode == mode,
                        onClick = { buildMode = mode },
                        label = { Text(mode) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.accentSoft,
                            selectedLabelColor = c.accent
                        )
                    )
                }
            }

            if (buildMode == "On-Device" && !rootFsReady) {
                DonzyxErrorBanner(
                    message = "On-Device Gradle/AAPT2 Toolchain Not Installed",
                    detail = "PRoot Linux RootFS with OpenJDK 17 & Android SDK CLI tools is not installed yet. Switch to Cloud Build (GitHub Actions) or install the RootFS from Setup/About."
                )
            }
            if (buildMode == "Cloud Build") {
                if (ghToken.isNullOrBlank()) {
                    DonzyxErrorBanner(
                        message = "GitHub Token Not Configured",
                        detail = "Cloud APK Build uses GitHub Actions workflow dispatch. Add a GitHub PAT in Settings > API Keys to trigger remote builds."
                    )
                } else {
                    DonzyxTextField(value = cloudRepo, onValueChange = { cloudRepo = it }, label = "GitHub Repo (owner/repo)", placeholder = "username/my-android-app")
                    DonzyxButton(
                        text = "Dispatch GitHub Actions Build",
                        loading = triggeringCloud,
                        onClick = {
                            triggeringCloud = true
                            scope.launch {
                                val res = container.cloudBuild.triggerWorkflowDispatch(ghToken, cloudRepo.trim())
                                triggeringCloud = false
                                onToast(res.getOrElse { it.message ?: "Failed" }, res.isFailure)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("Build Pipeline Stages", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(8.dp))
                listOf(
                    "1. Scan dependencies & AndroidManifest.xml",
                    "2. Resource compilation (AAPT2)",
                    "3. Compile Java/Kotlin source code",
                    "4. D8 dexing (classes.dex)",
                    "5. Package, Sign & Zipalign APK"
                ).forEach { stage ->
                    Text(stage, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                DonzyxButton("View Logs", variant = ButtonVariant.Secondary, onClick = onViewLogs, modifier = Modifier.weight(1f))
                DonzyxButton(
                    text = "Install APK",
                    variant = ButtonVariant.Success,
                    enabled = apkOutput?.exists() == true,
                    onClick = {
                        val file = apkOutput ?: return@DonzyxButton
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                            return@DonzyxButton
                        }
                        runCatching {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, "application/vnd.android.package-archive")
                                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(installIntent)
                        }.onFailure { onToast("Install failed: ${it.message}", true) }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun LocalWebServerScreen(
    projectId: String,
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val status by container.webServer.status.collectAsState()
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val project: ProjectEntity? = allProjects.firstOrNull { it.id == projectId } ?: allProjects.firstOrNull { it.stack == "WEB" }

    var portText by remember(project) { mutableStateOf((project?.port ?: status.port).toString()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showQr by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    fun startOrRestart() {
        val dir = project?.let { File(it.rootPath) } ?: container.prootRuntime.projectsDir
        val port = portText.toIntOrNull() ?: 8080
        val res = container.webServer.start(dir, port)
        if (res.isSuccess) {
            webViewRef?.loadUrl("http://127.0.0.1:$port/")
            onToast("Serving on http://127.0.0.1:$port", false)
        } else {
            onToast(res.exceptionOrNull()?.message ?: "Failed to start", true)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Local Web Server",
            subtitle = project?.name ?: "Embedded HTTP/1.1",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showQr = true }) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = "LAN QR Code", tint = c.textPrimary)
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
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PulsingStatusDot(color = if (status.running) c.success else c.textMuted, active = status.running)
                    DonzyxBadge(
                        if (status.running) "SERVER RUNNING" else "STOPPED",
                        color = if (status.running) c.success else c.textSecondary
                    )
                    Spacer(Modifier.weight(1f))
                    Text("${status.requestCount} reqs", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                }
                Spacer(Modifier.height(DonzyxSpacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(status.loopbackUrl, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text("${status.lanUrl} (Wi-Fi LAN)", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Local Server URL", status.loopbackUrl))
                        onToast("Copied ${status.loopbackUrl}", false)
                    }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL", tint = c.textSecondary) }
                    IconButton(onClick = {
                        if (status.running) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(status.loopbackUrl))) }
                        }
                    }) { Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open Browser", tint = c.accent) }
                }
                status.lastError?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = c.error)
                }
            }

            // Service toggles matching Reference (19)
            DonzyxCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm)) {
                ServerToggleRow("Embedded HTTP Preview Server", "Port ${status.port}", status.running) { on ->
                    if (on) startOrRestart() else container.webServer.stop()
                }
                ServerToggleRow("PHP Built-in Server (PRoot)", "Requires PRoot php-cli", status.phpEnabled) { container.webServer.togglePhp(it) }
                ServerToggleRow("SQLite Database / Inspector", "Built-in Android SQLite", status.sqliteEnabled) { container.webServer.toggleSqlite(it) }
                ServerToggleRow("Node.js / Vite Server (PRoot)", "Requires PRoot nodejs", status.nodeEnabled) { container.webServer.toggleNode(it) }
            }

            // Embedded live WebView Preview
            DonzyxCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(c.surfaceElevated).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(status.loopbackUrl, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f))
                    IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reload Preview", tint = c.textPrimary, modifier = Modifier.size(16.dp))
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                    if (status.running) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = WebViewClient()
                                    loadUrl(status.loopbackUrl)
                                    webViewRef = this
                                }
                            }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize().background(c.terminalBackground), contentAlignment = Alignment.Center) {
                            Text("Start the server to preview live HTML/CSS/JS", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        }
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                DonzyxButton(
                    text = if (status.running) "Stop Server" else "Start Server",
                    variant = if (status.running) ButtonVariant.Destructive else ButtonVariant.Primary,
                    leadingIcon = if (status.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    onClick = { if (status.running) container.webServer.stop() else startOrRestart() },
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = "Restart",
                    variant = ButtonVariant.Secondary,
                    onClick = ::startOrRestart,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showQr) {
        val qrBitmap = remember(status.lanUrl) { container.webServer.generateQrBitmap(status.lanUrl) }
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text("LAN Wi-Fi Preview QR") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    qrBitmap?.let {
                        Image(bitmap = it.asImageBitmap(), contentDescription = "QR Code", modifier = Modifier.size(200.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(status.lanUrl, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showQr = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun ServerToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = DonzyxThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        }
        DonzyxSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun StackConsoleScreen(
    mode: String, // "PYTHON" | "CPP"
    projectId: String,
    onBack: () -> Unit,
    onAskAi: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val tabId = if (mode == "PYTHON") "python" else "cpp"
    val tabs by container.terminalManager.tabs.collectAsState()
    val tab = tabs.firstOrNull { it.id == tabId }
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val project = allProjects.firstOrNull { it.id == projectId } ?: allProjects.firstOrNull { it.stack == mode }
    val listState = rememberLazyListState()

    LaunchedEffect(tab?.lines?.size) {
        val sz = tab?.lines?.size ?: 0
        if (sz > 0) listState.animateScrollToItem(sz - 1)
    }

    val quickCmds = if (mode == "PYTHON") {
        listOf("python3 --version", "ls -la", "cat main.py", "clear")
    } else {
        listOf("ls -la", "cat CMakeLists.txt", "cat src/main.cpp", "clear")
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = if (mode == "PYTHON") "Python Interpreter" else "C++ Build & Run",
            subtitle = project?.name ?: "Local Shell",
            onBack = onBack
        )
        Column(modifier = Modifier.padding(DonzyxSpacing.lg), verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(project?.name ?: "No $mode Project", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Text(
                            if (mode == "PYTHON") "Interpreter: python3 (requires PRoot for full pip/venv)"
                            else "Compiler: gcc/clang + cmake (requires PRoot RootFS)",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                    tab?.lastExitCode?.let { code ->
                        DonzyxBadge("Exit $code", color = if (code == 0) c.success else c.error)
                    }
                }
            }
        }
        DonzyxCard(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = DonzyxSpacing.lg),
            backgroundColor = c.terminalBackground,
            contentPadding = PaddingValues(DonzyxSpacing.md)
        ) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(tab?.lines.orEmpty(), key = { it.id }) { line ->
                    val fg = when (line.kind) {
                        TerminalLineKind.PROMPT -> c.success
                        TerminalLineKind.ERROR -> c.error
                        TerminalLineKind.WARNING -> c.warning
                        TerminalLineKind.INFO -> c.info
                        TerminalLineKind.SUCCESS -> c.success
                        TerminalLineKind.OUTPUT -> c.textPrimary
                    }
                    Text(line.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = fg, modifier = Modifier.padding(vertical = 1.dp))
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickCmds.forEach { cmd ->
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = c.surfaceElevated,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.clickable {
                        val cwd = project?.let { File(it.rootPath) }
                        scope.launch { container.terminalManager.executeCommand(tabId, cmd, cwd) }
                    }
                ) {
                    Text(cmd, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                DonzyxButton("Ask AI", variant = ButtonVariant.Secondary, leadingIcon = Icons.Rounded.AutoAwesome, onClick = onAskAi)
                DonzyxButton(
                    text = if (mode == "PYTHON") "Run Script" else "Build & Run",
                    leadingIcon = Icons.Rounded.PlayArrow,
                    onClick = {
                        val cwd = project?.let { File(it.rootPath) }
                        val cmd = if (mode == "PYTHON") "python3 main.py" else "cmake -B build && cmake --build build"
                        scope.launch { container.terminalManager.executeCommand(tabId, cmd, cwd) }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun TerminalScreen(
    onNavigate: (String) -> Unit,
    onAskAi: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tabs by container.terminalManager.tabs.collectAsState()
    val activeTabId by container.terminalManager.activeTabId.collectAsState()
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(activeTab.lines.size, activeTabId) {
        if (activeTab.lines.isNotEmpty()) listState.animateScrollToItem(activeTab.lines.size - 1)
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Terminal: ${activeTab.title}",
            subtitle = if (activeTab.running) "Running..." else "online",
            actions = {
                IconButton(onClick = { container.terminalManager.clearTab(activeTab.id) }) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear", tint = c.textSecondary)
                }
                IconButton(onClick = { container.terminalManager.addTab() }) {
                    Icon(Icons.Rounded.Add, contentDescription = "New Tab", tint = c.accent)
                }
            }
        )

        // Pill tab strip matching Reference (22)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.md, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEach { t ->
                val selected = t.id == activeTab.id
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = if (selected) c.accentSoft else c.surface,
                    border = BorderStroke(1.dp, if (selected) c.accent else c.border),
                    modifier = Modifier.clickable { container.terminalManager.selectTab(t.id) }
                ) {
                    Text(
                        t.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) c.accent else c.textSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (activeTab.phantomKilled) {
            DonzyxErrorBanner(
                message = "Phantom Process Killer Detected (exit 137)",
                detail = "Android 12+ may terminate background shells. Run via ADB:\n${PRootRuntime.PHANTOM_KILLER_ADB_FIX}",
                retryLabel = "Copy ADB Fix",
                onRetry = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("ADB Fix", PRootRuntime.PHANTOM_KILLER_ADB_FIX))
                    onToast("Copied ADB remediation commands", false)
                },
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 4.dp)
            )
        }

        DonzyxCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = DonzyxSpacing.md),
            backgroundColor = c.terminalBackground,
            contentPadding = PaddingValues(DonzyxSpacing.md)
        ) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(activeTab.lines, key = { it.id }) { line ->
                    val fg = when (line.kind) {
                        TerminalLineKind.PROMPT -> c.success
                        TerminalLineKind.ERROR -> c.error
                        TerminalLineKind.WARNING -> c.warning
                        TerminalLineKind.INFO -> c.info
                        TerminalLineKind.SUCCESS -> c.success
                        TerminalLineKind.OUTPUT -> c.textPrimary
                    }
                    Text(
                        text = line.text,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }
        }

        // Shortcut bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.md, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ls -la", "pwd", "uname -a", "clear").forEach { cmd ->
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = c.surfaceElevated,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.clickable {
                        scope.launch { container.terminalManager.executeCommand(activeTab.id, cmd) }
                    }
                ) {
                    Text(cmd, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            if (activeTab.running) {
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = c.errorContainer,
                    border = BorderStroke(1.dp, c.error),
                    modifier = Modifier.clickable { container.terminalManager.cancelRunning(activeTab.id) }
                ) {
                    Text("Ctrl+C", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.error, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            if (activeTab.id == "errors") {
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = c.accentSoft,
                    border = BorderStroke(1.dp, c.accent),
                    modifier = Modifier.clickable { onAskAi() }
                ) {
                    Text("Explain w/ AI", style = MaterialTheme.typography.labelSmall, color = c.accent, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DonzyxSpacing.md, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DonzyxTextField(
                value = input,
                onValueChange = { input = it },
                label = "$ Command",
                placeholder = "Type shell command...",
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    val cmd = input.trim()
                    if (cmd.isNotEmpty()) {
                        input = ""
                        scope.launch { container.terminalManager.executeCommand(activeTab.id, cmd) }
                    }
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Execute", tint = c.accent)
            }
        }

        DonzyxBottomNav(currentRoute = Routes.TERMINAL, onNavigate = onNavigate)
    }
}
