package com.donzyx.ide.features.onboarding

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.datastore.AppSettings
import com.donzyx.ide.core.data.datastore.OnboardingStep
import com.donzyx.ide.core.data.manifests.DistroEntry
import com.donzyx.ide.core.data.manifests.FreeModelEntry
import com.donzyx.ide.core.data.manifests.LocalModelEntry
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.logging.LogLevel
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxErrorBanner
import com.donzyx.ide.core.ui.components.DonzyxProgressRing
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.proot.BootstrapUpdate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun InstallEnvironmentScreen(
    onBack: () -> Unit,
    onViewLogs: () -> Unit,
    onComplete: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val logs by DonzyxLogger.entries.collectAsState()

    var update by remember {
        mutableStateOf(
            BootstrapUpdate(
                stepIndex = 0,
                overallProgress = 0f,
                headline = "Ready to download & install real Linux RootFS",
                subText = "Requires active internet and 1.2 GB+ free space.",
                steps = container.prootRuntime.defaultSteps()
            )
        )
    }
    var started by remember { mutableStateOf(false) }
    var runningJob by remember { mutableStateOf<Job?>(null) }

    fun runInstall(startFromStep: Int) {
        runningJob?.cancel()
        started = true
        runningJob = scope.launch {
            val settings = container.settingsStore.settings.first()
            val distros = container.manifestRepo.loadDistros().distros
            val distro = distros.firstOrNull { it.id == settings.activeDistroId }
                ?: distros.firstOrNull()
                ?: DistroEntry(id = "ubuntu-24.04", name = "Ubuntu 24.04.5 LTS")
            val result = container.prootRuntime.installDistro(
                distro = distro,
                deviceId = container.deviceId,
                startFromStep = startFromStep,
                onUpdate = { update = it }
            )
            if (result.isSuccess) {
                container.terminalManager.activeDistroId = distro.id
                container.settingsStore.setEnvironmentInstalled(true)
            } else {
                container.settingsStore.setEnvironmentInstalled(false)
            }
        }
    }

    LaunchedEffect(Unit) {
        container.settingsStore.setOnboardingStep(OnboardingStep.INSTALL)
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = when {
                update.completed -> "Environment Verified"
                update.failed -> "Installation Failed"
                started -> "Installing Linux RootFS..."
                else -> "Linux Environment Setup"
            },
            onBack = if (runningJob?.isActive == true) null else onBack,
            actions = {
                IconButton(onClick = onViewLogs, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Terminal, contentDescription = "View Logs", tint = c.textPrimary)
                }
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxProgressRing(
                progress = update.overallProgress,
                size = 160.dp,
                startColor = if (update.failed) c.error else c.accent,
                endColor = if (update.failed) c.error else if (update.completed) c.success else Color(0xFF06B6D4),
                centerLabel = "${(update.overallProgress * 100).toInt()}%",
                subtitle = when {
                    update.completed -> "Verified"
                    update.failed -> "Failed"
                    started -> "Installing"
                    else -> "Ready"
                }
            )
            Text(update.headline, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            Text(update.subText, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)

            if (update.failed && update.error != null) {
                DonzyxErrorBanner(
                    message = "Step ${(update.failedStepIndex ?: 0) + 1} Failed",
                    detail = update.error,
                    retryLabel = "Retry Failed Step",
                    onRetry = { runInstall(update.failedStepIndex ?: 0) }
                )
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    update.steps.forEach { step ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
                        ) {
                            when {
                                step.failed -> Icon(Icons.Rounded.ErrorOutline, contentDescription = "Failed", tint = c.error, modifier = Modifier.size(18.dp))
                                step.completed -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", tint = c.success, modifier = Modifier.size(18.dp))
                                step.active -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = c.info)
                                else -> Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = "Pending", tint = c.textMuted, modifier = Modifier.size(18.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    step.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        step.failed -> c.error
                                        step.completed || step.active -> c.textPrimary
                                        else -> c.textSecondary
                                    }
                                )
                                if (step.detail.isNotBlank()) {
                                    Text(step.detail, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                }
                            }
                        }
                    }
                }
            }

            DonzyxCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = c.terminalBackground,
                contentPadding = PaddingValues(DonzyxSpacing.md)
            ) {
                val tail = logs.takeLast(6)
                if (tail.isEmpty()) {
                    Text("[SYS] Waiting for bootstrap to begin...", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                } else {
                    tail.forEach { entry ->
                        Text(
                            entry.formatLine(),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (entry.level) {
                                LogLevel.ERROR, LogLevel.FATAL -> c.error
                                LogLevel.WARNING -> c.warning
                                else -> c.textSecondary
                            }
                        )
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
            ) {
                when {
                    update.completed -> {
                        DonzyxButton("View Logs", variant = ButtonVariant.Secondary, onClick = onViewLogs, modifier = Modifier.weight(1f))
                        DonzyxButton("Continue", trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward, onClick = {
                            scope.launch { container.settingsStore.setOnboardingStep(OnboardingStep.PERMISSIONS) }
                            onComplete()
                        }, modifier = Modifier.weight(1f))
                    }
                    runningJob?.isActive == true -> {
                        DonzyxButton("Cancel", variant = ButtonVariant.Destructive, onClick = { runningJob?.cancel() }, modifier = Modifier.weight(1f))
                        DonzyxButton("View Logs", variant = ButtonVariant.Secondary, onClick = onViewLogs, modifier = Modifier.weight(1f))
                    }
                    else -> {
                        DonzyxButton("View Logs", variant = ButtonVariant.Secondary, onClick = onViewLogs, modifier = Modifier.weight(1f))
                        DonzyxButton(
                            text = if (update.failed) "Retry Step" else "Start Real Install",
                            onClick = { runInstall(update.failedStepIndex ?: 0) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InstallLogsScreen(
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val context = LocalContext.current
    val allLogs by DonzyxLogger.entries.collectAsState()
    var filter by remember { mutableStateOf("ALL") }
    var query by remember { mutableStateOf("") }

    val filtered = remember(allLogs, filter, query) {
        allLogs.filter { entry ->
            val matchFilter = filter == "ALL" ||
                (filter == "ERR" && (entry.level == LogLevel.ERROR || entry.level == LogLevel.FATAL)) ||
                (filter == "WARN" && entry.level == LogLevel.WARNING) ||
                entry.category == filter
            val matchQuery = query.isBlank() || entry.message.contains(query, ignoreCase = true)
            matchFilter && matchQuery
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Installation Logs",
            subtitle = "setup_install.log",
            onBack = onBack,
            actions = {
                IconButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Donzyx Logs", DonzyxLogger.exportText()))
                    onToast("Copied ${allLogs.size} log lines", false)
                }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy All", tint = c.textPrimary)
                }
            }
        )
        Column(modifier = Modifier.padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm)) {
            DonzyxTextField(value = query, onValueChange = { query = it }, label = "Search logs", placeholder = "Filter messages...")
            Spacer(Modifier.height(DonzyxSpacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "SYS", "NET", "APT", "WARN", "ERR").forEach { tag ->
                    FilterChip(
                        selected = filter == tag,
                        onClick = { filter = tag },
                        label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accentSoft, selectedLabelColor = c.accent)
                    )
                }
            }
        }
        DonzyxCard(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = DonzyxSpacing.lg),
            backgroundColor = c.terminalBackground,
            contentPadding = PaddingValues(DonzyxSpacing.md)
        ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.id }) { entry ->
                    val fg = when (entry.level) {
                        LogLevel.ERROR, LogLevel.FATAL -> c.error
                        LogLevel.WARNING -> c.warning
                        LogLevel.INFO -> if (entry.category == "OK") c.success else Color(0xFF93C5FD)
                        LogLevel.DEBUG -> c.textMuted
                    }
                    Text(
                        text = entry.formatLine(),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(DonzyxSpacing.lg)) {
            DonzyxButton("Back to Setup", onClick = onContinue, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
    onContinue: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    var permanentlyDeniedMessage by remember { mutableStateOf<String?>(null) }

    fun checkGranted(): Map<String, Boolean> {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val storageOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        val mediaPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val cameraOk = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, mediaPerm) == PackageManager.PERMISSION_GRANTED
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val installOk = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        val bgOk = runCatching { pm?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(false)
        return mapOf(
            "storage" to storageOk,
            "bg" to bgOk,
            "notif" to notifOk,
            "install" to installOk,
            "camera" to cameraOk,
            "mic" to micOk
        )
    }

    var statuses by remember { mutableStateOf(checkGranted()) }

    LaunchedEffect(Unit) {
        container.settingsStore.setOnboardingStep(OnboardingStep.PERMISSIONS)
    }

    // Refresh toggles on ON_RESUME without ever navigating backwards
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                statuses = checkGranted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openAppDetails() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        }
    }

    fun handleDenied(label: String, permissions: List<String>) {
        val activity = context as? FragmentActivity
        val showRationale = activity != null && permissions.any {
            ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
        }
        if (!showRationale) {
            permanentlyDeniedMessage = "$label permission was denied permanently. Open App Settings to enable it manually."
        }
    }

    val multiLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        statuses = checkGranted()
        val denied = result.filterValues { !it }.keys.toList()
        if (denied.isNotEmpty()) {
            handleDenied("Requested", denied)
        }
    }

    val items: List<Triple<String, Triple<String, String, ImageVector>, Pair<Color, () -> Unit>>> = listOf(
        Triple(
            "storage",
            Triple(
                "Storage Access",
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All files access (optional; app workspace always works)"
                else "Read/write project files on external storage",
                Icons.Rounded.Folder
            ),
            c.accent to {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val launched = runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
                    }.isSuccess
                    if (!launched) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                    }
                } else {
                    multiLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
            }
        ),
        Triple(
            "bg",
            Triple("Run in Background", "Exempt from battery optimization for builds & Linux installs", Icons.Rounded.BatteryChargingFull),
            c.info to {
                val ok = runCatching {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
                }.isSuccess
                if (!ok) {
                    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            }
        ),
        Triple(
            "notif",
            Triple("Notifications", "Progress alerts for downloads, builds, and errors", Icons.Rounded.Notifications),
            Color(0xFFA78BFA) to {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    multiLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    runCatching {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    }.onFailure { openAppDetails() }
                }
            }
        ),
        Triple(
            "install",
            Triple("Install Unknown Apps", "Allow installing APKs built from your projects", Icons.Rounded.SystemUpdateAlt),
            c.success to {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                }.onFailure { openAppDetails() }
            }
        ),
        Triple(
            "camera",
            Triple("Camera & Photos", "Capture UI sketches or attach images to AI chat", Icons.Rounded.CameraAlt),
            Color(0xFF38BDF8) to {
                val mediaPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_IMAGES
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                multiLauncher.launch(arrayOf(Manifest.permission.CAMERA, mediaPerm))
            }
        ),
        Triple(
            "mic",
            Triple("Microphone", "Hands-free voice coding prompts", Icons.Rounded.Mic),
            Color(0xFFF43F5E) to {
                multiLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
        )
    )

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "Permissions Required", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Permissions (Android 8–15 Safe)", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
            Text(
                "Toggle each permission you want to grant. Returning from Android Settings refreshes statuses automatically without losing your place.",
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary
            )
            items.forEach { (key, info, extra) ->
                val (title, desc, icon) = info
                val (tint, action) = extra
                val granted = statuses[key] == true
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                        Box(
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(DonzyxRadii.sm)).background(tint.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                        DonzyxSwitch(
                            checked = granted,
                            onCheckedChange = {
                                if (!granted) action() else openAppDetails()
                            },
                            contentDescription = title
                        )
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
            ) {
                DonzyxButton(
                    text = "Grant Runtime",
                    variant = ButtonVariant.Secondary,
                    onClick = {
                        val runtimePerms = buildList {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                                add(Manifest.permission.READ_MEDIA_IMAGES)
                            } else {
                                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                            }
                            add(Manifest.permission.CAMERA)
                            add(Manifest.permission.RECORD_AUDIO)
                        }.toTypedArray()
                        multiLauncher.launch(runtimePerms)
                    },
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = "Continue",
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        scope.launch { container.settingsStore.setOnboardingStep(OnboardingStep.AI_SETUP) }
                        onContinue()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    permanentlyDeniedMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { permanentlyDeniedMessage = null },
            title = { Text("Permission Needed") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = {
                    permanentlyDeniedMessage = null
                    openAppDetails()
                }) { Text("Open App Settings") }
            },
            dismissButton = {
                TextButton(onClick = { permanentlyDeniedMessage = null }) { Text("Close") }
            }
        )
    }
}

@Composable
fun AiSetupScreen(
    onBack: () -> Unit,
    onEnterWorkspace: () -> Unit,
    onConfigureKeys: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var freeModels by remember { mutableStateOf<List<FreeModelEntry>>(emptyList()) }
    var localModels by remember { mutableStateOf<List<LocalModelEntry>>(emptyList()) }
    var selectedId by remember { mutableStateOf("gemini-2.5-flash") }
    var selectedName by remember { mutableStateOf("Gemini 2.5 Flash") }

    LaunchedEffect(Unit) {
        container.settingsStore.setOnboardingStep(OnboardingStep.AI_SETUP)
        freeModels = container.manifestRepo.loadFreeModels().models
        localModels = container.manifestRepo.loadLocalModels().models
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "AI Engine Setup", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            Text("Choose Default AI Engine", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                listOf("Free Relay/Tier", "Local .gguf", "Custom BYOK").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = tab == idx,
                        onClick = { tab = idx },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent, selectedLabelColor = Color.White)
                    )
                }
            }
            when (tab) {
                0 -> freeModels.forEach { m ->
                    DonzyxCard(
                        highlighted = selectedId == m.id,
                        onClick = { selectedId = m.id; selectedName = m.name },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(m.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DonzyxBadge(m.provider, color = c.info)
                            DonzyxBadge("Relay or Free Key", color = c.warning)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(m.description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                1 -> localModels.forEach { m ->
                    DonzyxCard(
                        highlighted = selectedId == m.id,
                        onClick = { selectedId = m.id; selectedName = m.name },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(m.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DonzyxBadge("${m.sizeMb} MB", color = c.info)
                            DonzyxBadge("${m.recommendedRamGb} GB RAM", color = c.warning)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(m.description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                else -> DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Custom Endpoints (BYOK)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Connect OpenAI, Gemini REST, Anthropic Messages, OpenRouter, Groq, or a LAN Ollama server. Stored encrypted via Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary
                    )
                    Spacer(Modifier.height(DonzyxSpacing.md))
                    DonzyxButton("Configure API Keys", variant = ButtonVariant.Secondary, onClick = onConfigureKeys)
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Column(modifier = Modifier.padding(DonzyxSpacing.lg)) {
                DonzyxButton(
                    text = "Enter Workspace",
                    trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                    onClick = {
                        scope.launch {
                            container.settingsStore.setActiveModel(selectedId, selectedName)
                            container.settingsStore.setOnboardingCompleted(true)
                            onEnterWorkspace()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
