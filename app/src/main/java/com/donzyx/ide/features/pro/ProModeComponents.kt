package com.donzyx.ide.features.pro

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.ai.pro.CheckpointManager
import com.donzyx.ide.engine.ai.pro.ProProjectScaffoldManager
import com.donzyx.ide.engine.ai.pro.ProSlotRouter
import com.donzyx.ide.engine.ai.pro.ProjectTypeDetector
import com.donzyx.ide.engine.ai.pro.VisualDiffBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PRO_FEATURES = listOf(
    "Full Web & Android App AI Project Generator",
    "Multi-File Agent (up to 5 files/edit, 8 files/scaffold)",
    "5 Role-Based AI Slots (Architect, Coder, Reviewer, Debugger, Failover)",
    "Smart Symbol/DOM Context + .donzyx/rules.md",
    "Visual Diff Review (Apply All / Selected / Cancel)",
    "1-Tap Checkpoint Rollback",
    "5x Anti-Loop Auto-Fix (Android builds + Web console/PHP)",
    "Pro Golden Templates (MVVM, BottomNav, SaaS, PHP PDO)"
)

@Composable
fun ProModeSwitchPill(
    unlocked: Boolean,
    enabled: Boolean,
    target: ProjectTypeDetector.ProjectTarget?,
    onToggle: (Boolean) -> Unit,
    onLockedTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    val active = unlocked && enabled
    val label = when {
        !unlocked -> "LOCKED"
        active -> "PRO MODE: ON • ${target?.shortBadge() ?: "WEB"}"
        else -> "OFF"
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = when {
            active -> c.accentSoft
            !unlocked -> c.surfaceElevated.copy(alpha = 0.7f)
            else -> c.surfaceElevated
        },
        border = BorderStroke(
            1.dp,
            when {
                active -> c.accent
                !unlocked -> c.warning.copy(alpha = 0.55f)
                else -> c.border
            }
        ),
        modifier = modifier
            .alpha(if (unlocked) 1f else 0.85f)
            .clickable {
                if (!unlocked) onLockedTap() else onToggle(!enabled)
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = if (unlocked) Icons.Rounded.AutoAwesome else Icons.Rounded.Lock,
                contentDescription = if (unlocked) "Pro Mode" else "Pro Mode Locked",
                tint = when {
                    active -> c.accent
                    !unlocked -> c.warning
                    else -> c.textSecondary
                },
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (active) label else "Pro Mode",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (active) c.accent else c.textPrimary
            )
            if (!active) {
                DonzyxBadge(label, color = if (!unlocked) c.warning else c.textMuted)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProModeLockedSheet(
    onDismiss: () -> Unit,
    onUpgradeClicked: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.md),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = c.warning.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, c.warning.copy(alpha = 0.4f))
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = c.warning,
                        modifier = Modifier.padding(10.dp).size(22.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Unlock Pro Mode", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text("Pro Mode is Locked — Free Built-In Pipeline stays active", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    PRO_FEATURES.forEach { feat ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
                            Text(feat, style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
                        }
                    }
                }
            }

            DonzyxButton(
                text = "Unlock Pro Mode",
                leadingIcon = Icons.Rounded.AutoAwesome,
                onClick = {
                    onUpgradeClicked()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Continue with Free Mode", color = c.textSecondary)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun ProModeProgressBar(
    targetBadge: String,
    phase: String,
    activeSlot: String,
    detail: String,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    Surface(
        shape = RoundedCornerShape(DonzyxRadii.sm),
        color = c.accentSoft.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, c.accent.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = c.accent)
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    DonzyxBadge(targetBadge, color = c.info)
                    Text(phase, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = c.textPrimary)
                    Text("• $activeSlot", style = MaterialTheme.typography.labelSmall, color = c.accent)
                }
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1)
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = c.errorContainer,
                border = BorderStroke(1.dp, c.error),
                modifier = Modifier.clickable(onClick = onStop)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = c.error, modifier = Modifier.size(12.dp))
                    Text("Stop", style = MaterialTheme.typography.labelSmall, color = c.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProDiffPreviewSheet(
    diffs: List<VisualDiffBuilder.FileDiff>,
    reviewNotes: List<String>,
    onApply: (List<VisualDiffBuilder.FileDiff>) -> Unit,
    onDismiss: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val selectedMap = remember(diffs) {
        mutableStateMapOf<String, Boolean>().apply {
            diffs.forEach { put(it.path, true) }
        }
    }
    var expandedPath by remember(diffs) { mutableStateOf(diffs.firstOrNull()?.path) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Pro Mode Diff Review (${diffs.size} file${if (diffs.size == 1) "" else "s"})", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            if (reviewNotes.isNotEmpty()) {
                DonzyxCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
                    reviewNotes.forEach { note ->
                        Text("• $note", style = MaterialTheme.typography.labelSmall, color = c.info)
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(diffs, key = { it.path }) { diff ->
                    val expanded = expandedPath == diff.path
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.background,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    expandedPath = if (expanded) null else diff.path
                                }
                            ) {
                                Checkbox(
                                    checked = selectedMap[diff.path] == true,
                                    onCheckedChange = { selectedMap[diff.path] = it }
                                )
                                Icon(Icons.Rounded.Description, contentDescription = null, tint = c.info, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(diff.path, style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                    if (diff.summary.isNotBlank()) {
                                        Text(diff.summary, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                    }
                                }
                                DonzyxBadge(diff.badgeLabel(), color = if (diff.isNewFile) c.success else c.accent)
                                Icon(
                                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = c.textSecondary
                                )
                            }
                            if (expanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF0A0E17), RoundedCornerShape(6.dp))
                                        .horizontalScroll(rememberScrollState())
                                        .padding(8.dp)
                                ) {
                                    diff.lines.take(120).forEach { dl ->
                                        val prefix = when (dl.kind) {
                                            VisualDiffBuilder.DiffKind.ADDED -> "+ "
                                            VisualDiffBuilder.DiffKind.REMOVED -> "- "
                                            VisualDiffBuilder.DiffKind.UNCHANGED -> "  "
                                        }
                                        val fg = when (dl.kind) {
                                            VisualDiffBuilder.DiffKind.ADDED -> Color(0xFF4ADE80)
                                            VisualDiffBuilder.DiffKind.REMOVED -> Color(0xFFF87171)
                                            VisualDiffBuilder.DiffKind.UNCHANGED -> Color(0xFF94A3B8)
                                        }
                                        Text(
                                            text = prefix + dl.text,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = fg
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                DonzyxButton("Cancel", variant = ButtonVariant.Secondary, onClick = onDismiss)
                DonzyxButton(
                    text = "Apply Selected",
                    variant = ButtonVariant.Secondary,
                    onClick = { onApply(diffs.filter { selectedMap[it.path] == true }) },
                    modifier = Modifier.weight(1f)
                )
                DonzyxButton(
                    text = "Apply All",
                    onClick = { onApply(diffs) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProCheckpointsSheet(
    projectId: String,
    projectRoot: File,
    onRestored: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<CheckpointManager.CheckpointInfo>>(emptyList()) }
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }

    LaunchedEffect(projectId) {
        list = withContext(Dispatchers.IO) { container.checkpointManager.listCheckpoints(projectId) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = c.accent)
                Text("Checkpoints / Rollback History", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            }
            if (list.isEmpty()) {
                Text("No Pro Mode checkpoints recorded for this project yet.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.id }) { cp ->
                        DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(cp.label, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                    Text("${fmt.format(Date(cp.createdAtMs))} • ${cp.fileCount} file(s)", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                }
                                DonzyxButton(
                                    text = "Restore",
                                    variant = ButtonVariant.Secondary,
                                    leadingIcon = Icons.Rounded.Restore,
                                    onClick = {
                                        scope.launch {
                                            val count = withContext(Dispatchers.IO) {
                                                container.checkpointManager.restoreCheckpoint(projectId, projectRoot, cp.id)
                                            }
                                            onRestored(count)
                                            onDismiss()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun ProRulesEditorDialog(
    projectRoot: File,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val container = LocalAppContainer.current
    var text by remember { mutableStateOf("") }
    LaunchedEffect(projectRoot) {
        text = withContext(Dispatchers.IO) { container.proContextEngine.readProjectRules(projectRoot) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit .donzyx/rules.md") },
        text = {
            DonzyxTextField(
                value = text,
                onValueChange = { text = it },
                label = "High-Priority Pro Mode Project Rules",
                placeholder = "Example: Use Tailwind dark slate palette and prepared PDO statements.",
                singleLine = false,
                modifier = Modifier.fillMaxWidth().height(180.dp)
            )
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching { container.proContextEngine.saveProjectRules(projectRoot, text) }
                onSaved()
                onDismiss()
            }) { Text("Save Rules") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProScaffoldSheet(
    onCreated: (ProjectEntity) -> Unit,
    onBlocked: (String) -> Unit,
    onToast: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()

    var category by remember { mutableStateOf("Web Project") }
    val webPresets = listOf("HTML/Tailwind/JS", "PHP + MySQL Full-Stack")
    val appPresets = listOf("Android Java Material App", "Android Java MVVM App")
    var preset by remember { mutableStateOf(webPresets.first()) }
    var projectName by remember { mutableStateOf("pro-starter-app") }
    var description by remember { mutableStateOf("") }

    var running by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var activeSlot by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = { if (!running) onDismiss() }, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent)
                Text("Generate with Pro Mode AI", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            }
            Text("Batched 3-phase generation: Architect blueprint → Template seed + Sequential Coder → Cross-File Reviewer.", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Web Project", "Android App").forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = {
                            category = cat
                            preset = if (cat == "Web Project") webPresets.first() else appPresets.first()
                        },
                        label = { Text(cat) }
                    )
                }
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (category == "Web Project") webPresets else appPresets).forEach { p ->
                    FilterChip(selected = preset == p, onClick = { preset = p }, label = { Text(p, style = MaterialTheme.typography.labelSmall) })
                }
            }

            DonzyxTextField(value = projectName, onValueChange = { projectName = it }, label = "Project Name", modifier = Modifier.fillMaxWidth())
            DonzyxTextField(
                value = description,
                onValueChange = { description = it },
                label = "Describe your app/site",
                placeholder = "e.g. Responsive task manager with modal forms and SQLite/PDO API",
                singleLine = false,
                modifier = Modifier.fillMaxWidth().height(92.dp)
            )

            if (running) {
                ProModeProgressBar(
                    targetBadge = if (category == "Android App") "APP" else "WEB",
                    phase = phase,
                    activeSlot = activeSlot,
                    detail = detail,
                    onStop = { container.proScaffoldManager.cancel() }
                )
            }

            DonzyxButton(
                text = if (running) "Building Project..." else "Build Project with Pro Mode",
                loading = running,
                enabled = !running && projectName.isNotBlank() && description.isNotBlank(),
                onClick = {
                    if (!container.proModeLockManager.canRunProMode()) {
                        onBlocked("Pro Mode is locked or turned OFF.")
                        return@DonzyxButton
                    }
                    if (!com.donzyx.ide.core.storage.ProjectStorageManager.hasStoragePermission(container.context)) {
                        onToast("Grant Storage Access to Phone Storage/donzyxideprojects first", true)
                        return@DonzyxButton
                    }
                    container.projectStorageManager.ensureRootDirectoryExists(container.context)
                    running = true
                    container.proScaffoldManager.scaffoldProject(
                        container.projectStorageManager.rootProjectsDir,
                        projectName,
                        category,
                        preset,
                        description,
                        object : ProProjectScaffoldManager.Callback {
                            override fun onProgress(phaseLabel: String, detailText: String, completed: Int, total: Int, slotName: String) {
                                phase = phaseLabel
                                detail = detailText
                                activeSlot = slotName
                            }

                            override fun onComplete(
                                projectRoot: File,
                                target: ProjectTypeDetector.ProjectTarget,
                                entryFile: String,
                                fileCount: Int,
                                reviewNotes: MutableList<String>
                            ) {
                                running = false
                                val stackCode = if (target == ProjectTypeDetector.ProjectTarget.ANDROID_APP) "APK" else "WEB"
                                val entity = ProjectEntity(
                                    id = java.util.UUID.randomUUID().toString(),
                                    name = projectRoot.name,
                                    stack = stackCode,
                                    template = "Pro Mode • $preset",
                                    rootPath = projectRoot.absolutePath,
                                    entryFile = entryFile,
                                    language = if (stackCode == "APK") "Java" else "Web",
                                    statusText = "Pro Scaffolded ($fileCount files)",
                                    fileCount = fileCount
                                )
                                scope.launch {
                                    container.database.projectDao().upsert(entity)
                                    container.settingsStore.setActiveProject(entity.id)
                                    onToast("Pro Mode created ${entity.name} ($fileCount files)", false)
                                    onCreated(entity)
                                    onDismiss()
                                }
                            }

                            override fun onBlocked(reason: String) {
                                running = false
                                onBlocked(reason)
                            }

                            override fun onError(message: String) {
                                running = false
                                onToast(message, true)
                            }
                        }
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun ProModeSettingsSection(
    activeProjectRoot: File?,
    activeProjectId: String?,
    onLockedTap: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val lockMgr = container.proModeLockManager
    val router = container.proSlotRouter

    val unlocked by container.proUnlockedFlow.collectAsState()
    val enabled by container.proEnabledFlow.collectAsState()
    var autoApply by remember { mutableStateOf(lockMgr.isAutoApplyApprovedEdits) }
    var slots by remember { mutableStateOf(router.allSlots) }
    var showRulesDialog by remember { mutableStateOf(false) }
    var showCheckpoints by remember { mutableStateOf(false) }

    val target = remember(activeProjectRoot) { ProjectTypeDetector.detect(activeProjectRoot) }

    DonzyxCard(
        modifier = Modifier.fillMaxWidth().alpha(if (unlocked) 1f else 0.88f),
        borderColor = if (unlocked && enabled) c.accent else c.warning.copy(alpha = 0.45f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                if (unlocked) Icons.Rounded.AutoAwesome else Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (unlocked) c.accent else c.warning,
                modifier = Modifier.size(18.dp)
            )
            Column(Modifier.weight(1f)) {
                Text("Pro Mode (Dual-Target Agentic Engine)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(
                    if (unlocked) "Unlocked • 5 Role Slots, Diff Preview, Checkpoints & 5x Auto-Fix"
                    else "Locked by default • Built-in Free Pipeline remains active",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textMuted
                )
            }
            DonzyxBadge(
                lockMgr.getStatusPillText(target),
                color = if (!unlocked) c.warning else if (enabled) c.accent else c.textMuted
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Enable Pro Mode", style = MaterialTheme.typography.bodySmall, color = c.textPrimary, modifier = Modifier.weight(1f))
            DonzyxSwitch(
                checked = enabled && unlocked,
                onCheckedChange = { want ->
                    if (!unlocked) {
                        onLockedTap()
                    } else {
                        val applied = lockMgr.setProModeEnabled(want)
                        onToast(if (applied) "Pro Mode ON (${target.shortBadge()})" else "Pro Mode OFF", false)
                    }
                }
            )
        }

        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Auto-Apply Approved Edits", style = MaterialTheme.typography.bodySmall, color = c.textPrimary, modifier = Modifier.weight(1f))
            DonzyxSwitch(
                checked = autoApply && unlocked,
                onCheckedChange = { want ->
                    if (!unlocked) onLockedTap()
                    else {
                        autoApply = want
                        lockMgr.isAutoApplyApprovedEdits = want
                    }
                }
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DonzyxButton(
                text = if (unlocked) "Rules (.md)" else "Rules (Locked)",
                variant = ButtonVariant.Secondary,
                leadingIcon = if (unlocked) Icons.Rounded.Description else Icons.Rounded.Lock,
                onClick = {
                    if (!unlocked) onLockedTap()
                    else if (activeProjectRoot == null) onToast("Open a project first", true)
                    else showRulesDialog = true
                },
                modifier = Modifier.weight(1f)
            )
            DonzyxButton(
                text = if (unlocked) "Checkpoints" else "History (Locked)",
                variant = ButtonVariant.Secondary,
                leadingIcon = if (unlocked) Icons.Rounded.History else Icons.Rounded.Lock,
                onClick = {
                    if (!unlocked) onLockedTap()
                    else if (activeProjectRoot == null) onToast("Open a project first", true)
                    else showCheckpoints = true
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(10.dp))
        Text("Pro Golden Templates", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Android MVVM", "Android BottomNav", "Web SaaS Dashboard", "PHP PDO Full-Stack").forEach { tpl ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = c.background,
                    border = BorderStroke(1.dp, if (unlocked) c.border else c.warning.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable { if (!unlocked) onLockedTap() else onToast("Available inside Pro Mode Project Generator", false) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Icon(if (unlocked) Icons.Rounded.CheckCircle else Icons.Rounded.Lock, contentDescription = null, tint = if (unlocked) c.success else c.warning, modifier = Modifier.size(12.dp))
                        Text(tpl, style = MaterialTheme.typography.labelSmall, color = c.textPrimary)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("5 Role-Based AI Slots", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            slots.forEach { slot ->
                var baseUrl by remember(slot.role, slot.baseUrl) { mutableStateOf(slot.baseUrl) }
                var model by remember(slot.role, slot.model) { mutableStateOf(slot.model) }
                var key by remember(slot.role, slot.apiKey) { mutableStateOf(slot.apiKey) }
                var slotEnabled by remember(slot.role, slot.enabled) { mutableStateOf(slot.enabled) }
                val health = router.getHealth(slot.role)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = c.background,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !unlocked) { onLockedTap() }
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(slot.label, style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DonzyxBadge(slot.role, color = c.info)
                                    DonzyxBadge("temp ${slot.temperature}", color = c.success)
                                    if (health.totalCalls > 0) {
                                        DonzyxBadge("${health.avgLatencyMs}ms", color = if (health.isUnhealthy) c.error else c.textMuted)
                                    }
                                }
                            }
                            if (!unlocked) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = c.warning, modifier = Modifier.size(16.dp))
                            } else {
                                DonzyxSwitch(checked = slotEnabled, onCheckedChange = { slotEnabled = it })
                            }
                        }
                        if (unlocked) {
                            DonzyxTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = "Base URL")
                            DonzyxTextField(value = model, onValueChange = { model = it }, label = "Model ID")
                            DonzyxTextField(
                                value = key,
                                onValueChange = { key = it },
                                label = "API Key (blank = Free Relay)",
                                visualTransformation = PasswordVisualTransformation()
                            )
                            DonzyxButton(
                                text = "Save ${slot.role}",
                                variant = ButtonVariant.Secondary,
                                onClick = {
                                    router.saveSlot(
                                        ProSlotRouter.ProSlot(
                                            slot.role, slot.label, slot.provider, baseUrl, model, key,
                                            slot.temperature, slot.maxTokens, slot.contextLimitTokens, slotEnabled
                                        )
                                    )
                                    slots = router.allSlots
                                    onToast("Saved Pro ${slot.role} slot", false)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    com.donzyx.ide.features.phonecontrol.PhoneControlSettingsCard(
        onLockedTap = onLockedTap,
        onToast = onToast
    )

    if (showRulesDialog && activeProjectRoot != null) {
        ProRulesEditorDialog(
            projectRoot = activeProjectRoot,
            onSaved = { onToast("Saved .donzyx/rules.md", false) },
            onDismiss = { showRulesDialog = false }
        )
    }
    if (showCheckpoints && activeProjectRoot != null && activeProjectId != null) {
        ProCheckpointsSheet(
            projectId = activeProjectId,
            projectRoot = activeProjectRoot,
            onRestored = { count -> onToast("Restored $count file(s) from checkpoint", false) },
            onDismiss = { showCheckpoints = false }
        )
    }
}
