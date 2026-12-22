package com.donzyx.ide.features.agent

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ChatMessageEntity
import com.donzyx.ide.core.data.database.CustomApiProviderEntity
import com.donzyx.ide.core.data.manifests.FreeModelEntry
import com.donzyx.ide.core.data.manifests.LocalModelEntry
import com.donzyx.ide.core.ui.animations.VoiceWaveformCanvas
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxErrorBanner
import com.donzyx.ide.core.ui.components.DonzyxLogoMark
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.ai.AiRequestConfig
import com.donzyx.ide.engine.ai.DiffEngine
import com.donzyx.ide.engine.ai.DiffLineKind
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(
    onNavigate: (String) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    val threadId = "default-thread"
    val messages by container.database.chatDao().observeMessages(threadId).collectAsState(initial = emptyList())
    val customProviders by container.database.customApiProviderDao().observeAll().collectAsState(initial = emptyList())
    var freeModels by remember { mutableStateOf<List<FreeModelEntry>>(emptyList()) }
    var localModels by remember { mutableStateOf<List<LocalModelEntry>>(emptyList()) }

    var prompt by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var streamingText by remember { mutableStateOf("") }
    var errorBanner by remember { mutableStateOf<String?>(null) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        freeModels = container.manifestRepo.loadFreeModels().models
        localModels = container.manifestRepo.loadLocalModels().models
    }

    fun sendMessage() {
        val text = prompt.trim()
        if (text.isEmpty() || sending) return
        prompt = ""
        errorBanner = null
        sending = true
        streamingText = ""

        scope.launch {
            container.database.chatDao().upsertMessage(
                ChatMessageEntity(UUID.randomUUID().toString(), threadId, "user", text)
            )
            val freeMatch = freeModels.firstOrNull { it.id == settings.activeModelId }
            val customMatch = customProviders.firstOrNull { it.modelId == settings.activeModelId || it.id == settings.activeModelId }
            val endpoint = customMatch?.baseUrl?.let { if (it.endsWith("/chat/completions")) it else "${it.trimEnd('/')}/chat/completions" }
                ?: freeMatch?.endpoint
                ?: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
            val apiKey = customMatch?.let { container.keystore.getApiKey(it.id) }
                ?: container.keystore.getApiKey(settings.activeModelId)
                ?: container.keystore.getApiKey(freeMatch?.provider?.lowercase().orEmpty())

            val history = messages.takeLast(10).map { it.role to it.content } + ("user" to text)
            val res = container.aiRouter.sendChat(
                config = AiRequestConfig(endpoint = endpoint, modelId = settings.activeModelId, apiKey = apiKey),
                history = history,
                onStreamToken = { tok -> streamingText += tok }
            )
            sending = false
            res.onSuccess { reply ->
                container.database.chatDao().upsertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        threadId = threadId,
                        role = "assistant",
                        content = reply.content.ifBlank { streamingText },
                        thinking = reply.thinking
                    )
                )
                streamingText = ""
            }.onFailure { err ->
                errorBanner = err.message ?: "Request failed"
                streamingText = ""
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Donzyx AI",
            subtitle = settings.activeModelName,
            actions = {
                TextButton(onClick = { showModelSheet = true }) {
                    Text("Model", color = c.accent, style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = { onNavigate(Routes.AI_AGENT) }) {
                    Icon(Icons.Rounded.Code, contentDescription = "Agent Mode", tint = c.info)
                }
                IconButton(onClick = { onNavigate(Routes.diffViewer("latest")) }) {
                    Icon(Icons.Rounded.History, contentDescription = "Diff Review", tint = c.textSecondary)
                }
            }
        )

        errorBanner?.let {
            DonzyxErrorBanner(
                message = "AI Provider Not Ready",
                detail = it,
                retryLabel = "Configure API Keys",
                onRetry = { onNavigate(Routes.API_KEYS) },
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 6.dp)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = DonzyxSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md),
            contentPadding = PaddingValues(vertical = DonzyxSpacing.md)
        ) {
            if (messages.isEmpty() && !sending) {
                item {
                    DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent)
                            Text("Donzyx AI Assistant", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ask to scaffold code, explain errors, or generate edits. Configure a free-tier API key (Gemini, OpenRouter, Groq, Cerebras) or local LAN Ollama server in Model Picker > Configure API Keys.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DonzyxButton("Select Model", variant = ButtonVariant.Secondary, onClick = { showModelSheet = true })
                            DonzyxButton("API Keys", onClick = { onNavigate(Routes.API_KEYS) })
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart) {
                    DonzyxCard(
                        backgroundColor = if (isUser) c.surfaceElevated else c.surface,
                        borderColor = if (isUser) c.accent.copy(alpha = 0.45f) else c.border,
                        modifier = Modifier.fillMaxWidth(0.92f)
                    ) {
                        if (!isUser) {
                            Text("Donzyx AI • ${settings.activeModelName}", style = MaterialTheme.typography.labelSmall, color = c.accent)
                            Spacer(Modifier.height(4.dp))
                        }
                        Text(msg.content, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                    }
                }
            }

            if (sending) {
                item {
                    DonzyxCard(modifier = Modifier.fillMaxWidth(0.92f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = c.accent)
                            Text("Streaming response...", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        if (streamingText.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(streamingText, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        }
                    }
                }
            }
        }

        // Floating input bar matching Reference (23)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = { showAttachSheet = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Attach", tint = c.textPrimary)
            }
            DonzyxTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = "Ask Donzyx AI",
                placeholder = "Type your coding request...",
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onNavigate(Routes.VOICE_MODE) }) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice Mode", tint = c.textSecondary)
            }
            Surface(
                shape = CircleShape,
                color = c.accent,
                modifier = Modifier.size(44.dp).clickable { sendMessage() }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
        DonzyxBottomNav(currentRoute = Routes.AI_CHAT, onNavigate = onNavigate)
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }, containerColor = c.surface) {
            Column(modifier = Modifier.padding(DonzyxSpacing.lg), verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                Text("Attach to Chat", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text("Share context, code, or media with Donzyx AI", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                val tiles = listOf(
                    Triple("Take Photo", "Capture UI or whiteboard", Icons.Rounded.CameraAlt to Color(0xFF38BDF8)),
                    Triple("Upload Images", "Screenshots or wireframes", Icons.Rounded.Image to Color(0xFF60A5FA)),
                    Triple("Attach File", "Source, script, or JSON", Icons.Rounded.AttachFile to Color(0xFF34D399)),
                    Triple("Project File", "Pick from active project", Icons.Rounded.Code to Color(0xFFA78BFA)),
                    Triple("Voice Note", "Hands-free spoken prompt", Icons.Rounded.Mic to Color(0xFFFBBF24)),
                    Triple("MCP Tool / Skill", "Invoke registered tool", Icons.Rounded.Extension to Color(0xFFF472B6))
                )
                tiles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (title, sub, pair) ->
                            DonzyxCard(
                                modifier = Modifier.weight(1f),
                                borderColor = pair.second.copy(alpha = 0.35f),
                                backgroundColor = pair.second.copy(alpha = 0.08f),
                                onClick = {
                                    showAttachSheet = false
                                    when (title) {
                                        "Voice Note" -> onNavigate(Routes.VOICE_MODE)
                                        "Project File" -> onNavigate(Routes.explorer("active"))
                                        "MCP Tool / Skill" -> onNavigate(Routes.MCP_SERVERS)
                                        else -> onToast("$title picker ready — select file in Explorer", false)
                                    }
                                }
                            ) {
                                Icon(pair.first, contentDescription = null, tint = pair.second, modifier = Modifier.size(26.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text(sub, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(DonzyxSpacing.lg))
            }
        }
    }

    if (showModelSheet) {
        ModalBottomSheet(onDismissRequest = { showModelSheet = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
            ) {
                Text("Select AI Model", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text("CLOUD AI MODELS (FREE-TIER KEY REQUIRED)", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                freeModels.forEach { m ->
                    val selected = m.id == settings.activeModelId
                    DonzyxCard(
                        highlighted = selected,
                        onClick = {
                            scope.launch { container.settingsStore.setActiveModel(m.id, m.name) }
                            showModelSheet = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    scope.launch { container.settingsStore.setActiveModel(m.id, m.name) }
                                    showModelSheet = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = c.accent)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text(m.description, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("LOCAL OFFLINE MODELS (.GGUF)", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                localModels.forEach { lm ->
                    DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(lm.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text("${lm.sizeMb} MB • ${lm.recommendedRamGb} GB RAM recommended", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                            DonzyxBadge("Offline", color = c.info)
                        }
                    }
                }
                Spacer(Modifier.height(DonzyxSpacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                    DonzyxButton("Configure API Keys", variant = ButtonVariant.Secondary, onClick = {
                        showModelSheet = false
                        onNavigate(Routes.API_KEYS)
                    }, modifier = Modifier.weight(1f))
                    DonzyxButton("Done", onClick = { showModelSheet = false }, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(DonzyxSpacing.lg))
            }
        }
    }
}

@Composable
fun AiAgentScreen(
    onBack: () -> Unit,
    onOpenDiff: (String) -> Unit,
    onViewLogs: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val snapshots by container.database.diffSnapshotDao().observeAll().collectAsState(initial = emptyList())
    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    var thinkingExpanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "AI Autonomous Agent", subtitle = settings.activeModelName, onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            // Collapsible Thinking block
            DonzyxCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = c.info.copy(alpha = 0.45f),
                onClick = { thinkingExpanded = !thinkingExpanded }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.info, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Agent Thinking & Planning", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                    Icon(if (thinkingExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = c.textSecondary)
                }
                AnimatedVisibility(visible = thinkingExpanded) {
                    Text(
                        "Tool registry ready: list_directory, read_file, write_file, replace_in_file, delete_file, grep_search, execute_shell, invoke_mcp_tool, trigger_build. Every write generates a rollback snapshot in Room and requires human approval unless Auto-Approve is enabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("Execution Status", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Connect an API key (Gemini, OpenRouter, Groq, or LAN Ollama) to dispatch live multi-step autonomous plans. Pending diffs appear below for Approve & Apply / Reject.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
            }

            Text("Workspace Diff Snapshots (${snapshots.size})", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            if (snapshots.isEmpty()) {
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No pending diffs yet. Ask Donzyx AI to modify a project file or create a diff review snapshot.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                }
            } else {
                snapshots.forEach { snap ->
                    val statusColor = when (snap.status) {
                        "APPLIED" -> c.success
                        "REJECTED" -> c.error
                        "REVERTED" -> c.warning
                        else -> c.info
                    }
                    DonzyxCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenDiff(snap.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(snap.filePath, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                            DonzyxBadge(snap.status, color = statusColor)
                        }
                        if (snap.summary.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(snap.summary, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                DonzyxButton("View Logs", variant = ButtonVariant.Secondary, onClick = onViewLogs, modifier = Modifier.weight(1f))
                DonzyxButton("Diff Review", onClick = { onOpenDiff(snapshots.firstOrNull()?.id ?: "latest") }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun DiffViewerScreen(
    snapshotId: String,
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val snapshots by container.database.diffSnapshotDao().observeAll().collectAsState(initial = emptyList())
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val snap = snapshots.firstOrNull { it.id == snapshotId } ?: snapshots.firstOrNull()

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "AI Code Review", subtitle = snap?.filePath ?: "Unified Diff Viewer", onBack = onBack)
        if (snap == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(DonzyxSpacing.xl), contentAlignment = Alignment.Center) {
                DonzyxCard {
                    Text("No diff snapshots recorded yet.", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text("Proposed edits from Donzyx AI will show line-numbered additions (+) and removals (-) here with Approve & Apply and rollback support.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        } else {
            val diff = remember(snap.originalContent, snap.proposedContent) {
                DiffEngine.computeDiff(snap.originalContent, snap.proposedContent)
            }
            Column(modifier = Modifier.padding(DonzyxSpacing.md)) {
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DonzyxBadge("+${diff.addedCount}", color = c.diffAddedFg, backgroundColor = c.diffAddedBg)
                        DonzyxBadge("-${diff.removedCount}", color = c.diffRemovedFg, backgroundColor = c.diffRemovedBg)
                        Spacer(Modifier.weight(1f))
                        DonzyxBadge(snap.status, color = c.info)
                    }
                    if (snap.summary.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(snap.summary, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }
            DonzyxCard(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = DonzyxSpacing.md),
                backgroundColor = c.terminalBackground,
                contentPadding = PaddingValues(0.dp)
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(diff.lines) { line ->
                        val bg = when (line.kind) {
                            DiffLineKind.ADDED -> c.diffAddedBg
                            DiffLineKind.REMOVED -> c.diffRemovedBg
                            DiffLineKind.CONTEXT -> Color.Transparent
                        }
                        val fg = when (line.kind) {
                            DiffLineKind.ADDED -> c.diffAddedFg
                            DiffLineKind.REMOVED -> c.diffRemovedFg
                            DiffLineKind.CONTEXT -> c.textSecondary
                        }
                        val prefix = when (line.kind) {
                            DiffLineKind.ADDED -> "+"
                            DiffLineKind.REMOVED -> "-"
                            DiffLineKind.CONTEXT -> " "
                        }
                        Row(modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 8.dp, vertical = 2.dp)) {
                            Text(
                                "${(line.newLine ?: line.oldLine ?: 0).toString().padStart(3)} $prefix ",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = fg
                            )
                            Text(line.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = fg)
                        }
                    }
                }
            }
            Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
                Row(modifier = Modifier.fillMaxWidth().padding(DonzyxSpacing.lg), horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                    if (snap.status == "APPLIED") {
                        DonzyxButton("Revert Snapshot", variant = ButtonVariant.Destructive, onClick = {
                            val proj = allProjects.firstOrNull { it.id == snap.projectId } ?: return@DonzyxButton
                            scope.launch {
                                val res = DiffEngine.revertAtomic(File(proj.rootPath), snap.filePath, snap.originalContent)
                                if (res.isSuccess) {
                                    container.database.diffSnapshotDao().updateStatus(snap.id, "REVERTED")
                                    onToast("Reverted ${snap.filePath}", false)
                                } else onToast("Revert failed: ${res.exceptionOrNull()?.message}", true)
                            }
                        }, modifier = Modifier.fillMaxWidth())
                    } else {
                        DonzyxButton("Reject", variant = ButtonVariant.Destructive, leadingIcon = Icons.Rounded.Close, onClick = {
                            scope.launch {
                                container.database.diffSnapshotDao().updateStatus(snap.id, "REJECTED")
                                onToast("Rejected diff", false)
                            }
                        }, modifier = Modifier.weight(1f))
                        DonzyxButton("Approve & Apply", variant = ButtonVariant.Success, leadingIcon = Icons.Rounded.Check, onClick = {
                            val proj = allProjects.firstOrNull { it.id == snap.projectId } ?: return@DonzyxButton
                            scope.launch {
                                val res = DiffEngine.applyAtomic(File(proj.rootPath), snap.filePath, snap.proposedContent)
                                if (res.isSuccess) {
                                    container.database.diffSnapshotDao().updateStatus(snap.id, "APPLIED")
                                    onToast("Applied to ${snap.filePath}", false)
                                } else onToast("Apply failed: ${res.exceptionOrNull()?.message}", true)
                            }
                        }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceCodingScreen(
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    var listening by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf("Tap the microphone button to start speaking a coding prompt.") }
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }

    DisposableEffect(Unit) {
        onDispose { recognizer?.destroy() }
    }

    fun startListening() {
        if (recognizer == null) {
            onToast("Speech recognition not available on this device", true)
            return
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) { listening = false; onToast("Speech error code $error", true) }
            override fun onResults(results: Bundle?) {
                listening = false
                transcript = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: transcript
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!p.isNullOrBlank()) transcript = p
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { recognizer.startListening(intent) }.onFailure { onToast("Grant Microphone permission first", true) }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(c.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DonzyxTopBar(title = "Voice Coding Mode", subtitle = settings.activeModelName, onBack = onBack)
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(168.dp)
                .clip(CircleShape)
                .border(
                    width = 3.dp,
                    brush = Brush.linearGradient(listOf(c.accent, Color(0xFF06B6D4))),
                    shape = CircleShape
                )
                .background(c.surface),
            contentAlignment = Alignment.Center
        ) {
            DonzyxLogoMark(size = 76.dp)
        }
        Spacer(Modifier.height(DonzyxSpacing.md))
        Text(if (listening) "Listening..." else "Ready", style = MaterialTheme.typography.headlineSmall, color = c.info)
        Spacer(Modifier.height(DonzyxSpacing.md))
        VoiceWaveformCanvas(
            isActive = listening && !muted,
            modifier = Modifier.fillMaxWidth().height(92.dp).padding(horizontal = DonzyxSpacing.lg)
        )
        Spacer(Modifier.height(DonzyxSpacing.md))
        DonzyxCard(modifier = Modifier.fillMaxWidth().padding(horizontal = DonzyxSpacing.lg)) {
            Text("\"$transcript\"", style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic), color = c.textPrimary)
        }
        Spacer(Modifier.height(DonzyxSpacing.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = c.surfaceElevated, border = BorderStroke(1.dp, c.border), modifier = Modifier.size(52.dp).clickable { muted = !muted }) {
                Box(contentAlignment = Alignment.Center) { Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", tint = c.textPrimary) }
            }
            Surface(shape = CircleShape, color = c.accent, modifier = Modifier.size(64.dp).clickable {
                if (listening) { recognizer?.stopListening(); listening = false } else startListening()
            }) {
                Box(contentAlignment = Alignment.Center) { Icon(if (listening) Icons.Rounded.Pause else Icons.Rounded.Mic, "Toggle Listen", tint = Color.White, modifier = Modifier.size(28.dp)) }
            }
            Surface(shape = CircleShape, color = c.surfaceElevated, border = BorderStroke(1.dp, c.border), modifier = Modifier.size(52.dp).clickable(onClick = onBack)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Keyboard, "Keyboard", tint = c.textPrimary) }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
fun ApiKeysScreen(
    onBack: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val providers by container.database.customApiProviderDao().observeAll().collectAsState(initial = emptyList())

    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("OpenRouter Free") }
    var baseUrl by remember { mutableStateOf("https://openrouter.ai/api/v1") }
    var modelId by remember { mutableStateOf("deepseek/deepseek-r1:free") }
    var apiKeyInput by remember { mutableStateOf("") }
    var githubPat by remember { mutableStateOf(container.keystore.getString(com.donzyx.ide.core.security.KeystoreManager.KEY_GITHUB_TOKEN).orEmpty()) }
    var testingId by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "API Keys & Endpoints",
            subtitle = "Encrypted via Android Keystore (AES-256-GCM)",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Provider", tint = c.accent)
                }
            }
        )
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("GitHub PAT (Cloud APK Build & Git)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(6.dp))
                DonzyxTextField(
                    value = githubPat,
                    onValueChange = { githubPat = it },
                    label = "GitHub Personal Access Token",
                    visualTransformation = PasswordVisualTransformation()
                )
                Spacer(Modifier.height(8.dp))
                DonzyxButton("Save Token", onClick = {
                    container.keystore.putString(com.donzyx.ide.core.security.KeystoreManager.KEY_GITHUB_TOKEN, githubPat.trim())
                    onToast("GitHub token saved encrypted", false)
                })
            }

            providers.forEach { p ->
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text("${p.modelId} • ${p.baseUrl}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Text("Status: ${p.lastTestStatus}", style = MaterialTheme.typography.labelSmall, color = if (p.lastTestStatus.startsWith("Connected")) c.success else c.textMuted)
                        }
                        IconButton(onClick = {
                            scope.launch { container.database.customApiProviderDao().deleteById(p.id) }
                        }) { Icon(Icons.Rounded.Delete, "Delete", tint = c.error) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DonzyxButton(
                            text = "Test Connection",
                            variant = ButtonVariant.Secondary,
                            loading = testingId == p.id,
                            onClick = {
                                testingId = p.id
                                scope.launch {
                                    val ep = if (p.baseUrl.endsWith("/chat/completions")) p.baseUrl else "${p.baseUrl.trimEnd('/')}/chat/completions"
                                    val res = container.aiRouter.testConnection(
                                        AiRequestConfig(ep, p.modelId, container.keystore.getApiKey(p.id))
                                    )
                                    val status = res.getOrElse { "Failed: ${it.message?.take(60)}" }
                                    container.database.customApiProviderDao().upsert(p.copy(lastTestStatus = status))
                                    testingId = null
                                    onToast(status, res.isFailure)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DonzyxButton("Use Model", onClick = {
                            scope.launch { container.settingsStore.setActiveModel(p.modelId, p.name) }
                            onToast("Active model: ${p.name}", false)
                        })
                    }
                }
            }
            if (providers.isEmpty()) {
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No custom BYOK endpoints yet. Tap + above to add OpenAI, Gemini, OpenRouter, Groq, Anthropic, or LAN Ollama.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add API Provider") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DonzyxTextField(value = name, onValueChange = { name = it }, label = "Provider Name")
                    DonzyxTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = "Base URL")
                    DonzyxTextField(value = modelId, onValueChange = { modelId = it }, label = "Model ID")
                    DonzyxTextField(value = apiKeyInput, onValueChange = { apiKeyInput = it }, label = "API Key (encrypted)", visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = UUID.randomUUID().toString()
                    if (apiKeyInput.isNotBlank()) container.keystore.putApiKey(id, apiKeyInput)
                    scope.launch {
                        container.database.customApiProviderDao().upsert(
                            CustomApiProviderEntity(id, name.trim(), baseUrl.trim(), modelId.trim())
                        )
                        showAdd = false
                        apiKeyInput = ""
                        onToast("Provider saved", false)
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}
