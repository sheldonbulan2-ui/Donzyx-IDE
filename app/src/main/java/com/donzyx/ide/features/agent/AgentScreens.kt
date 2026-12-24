package com.donzyx.ide.features.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import com.donzyx.ide.core.platform.LocalActivityBridge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableStateListOf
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
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.datastore.AppSettings
import com.donzyx.ide.core.data.database.ChatMessageEntity
import com.donzyx.ide.core.data.database.CustomApiProviderEntity
import com.donzyx.ide.core.data.database.DiffSnapshotEntity
import com.donzyx.ide.core.data.manifests.FreeModelEntry
import com.donzyx.ide.core.data.manifests.LocalModelEntry
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.security.PathSandbox
import com.donzyx.ide.core.ui.animations.VoiceWaveformCanvas
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxErrorBanner
import com.donzyx.ide.core.ui.components.DonzyxLogoMark
import com.donzyx.ide.core.ui.components.DonzyxSwitch
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.engine.ai.AiAgentOrchestrator
import com.donzyx.ide.engine.ai.AiRequestConfig
import com.donzyx.ide.engine.ai.DiffEngine
import com.donzyx.ide.engine.ai.DiffLineKind
import com.donzyx.ide.engine.ai.ImageAttachment
import com.donzyx.ide.engine.ai.ResolvedTurnConfig
import com.donzyx.ide.engine.ai.pipeline.AiSlotManager
import com.donzyx.ide.engine.ai.pipeline.StrictOutputParser
import com.donzyx.ide.engine.ai.pro.ProAgenticRunner
import com.donzyx.ide.engine.ai.pro.ProjectTypeDetector
import com.donzyx.ide.engine.ai.pro.VisualDiffBuilder
import com.donzyx.ide.features.pro.ProCheckpointsSheet
import com.donzyx.ide.features.pro.ProDiffPreviewSheet
import com.donzyx.ide.features.pro.ProModeLockedSheet
import com.donzyx.ide.features.pro.ProModeProgressBar
import com.donzyx.ide.features.pro.ProModeSettingsSection
import com.donzyx.ide.features.pro.ProModeSwitchPill
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())
    val turnState by container.chatTurnController.state.collectAsState()
    val activeThreads by container.database.chatDao().observeActiveThreads().collectAsState(initial = emptyList())
    val threadId = turnState.activeThreadId
    val messages by remember(threadId) {
        if (threadId != null) container.database.chatDao().observeMessages(threadId) else flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val displayMessages = remember(messages, turnState.optimisticMessages, turnState.activeThreadId, turnState.draftTurnId) {
        val seenIds = messages.map { it.id }.toHashSet()
        val extra = turnState.optimisticMessages
            .filter { opt -> opt.id !in seenIds }
            .map { opt ->
                ChatMessageEntity(
                    id = opt.id,
                    threadId = opt.threadId,
                    role = opt.role,
                    content = opt.content,
                    createdAtMs = opt.createdAtMs
                )
            }
        (messages + extra).sortedBy { it.createdAtMs }
    }
    val sending = turnState.sending
    val streamingText = turnState.streamingText
    val errorBanner = turnState.turnError
    var showThreadsDialog by remember { mutableStateOf(false) }

    val customProviders by container.database.customApiProviderDao().observeAll().collectAsState(initial = emptyList())
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val allDiffs by container.database.diffSnapshotDao().observeAll().collectAsState(initial = emptyList())
    val llamaState by container.localLlama.state.collectAsState()
    val activeProject = remember(allProjects, settings.activeProjectId) {
        allProjects.firstOrNull { it.id == settings.activeProjectId } ?: allProjects.firstOrNull()
    }
    var showProjectPicker by remember { mutableStateOf(false) }

    var freeModels by remember { mutableStateOf<List<FreeModelEntry>>(emptyList()) }
    var localModels by remember { mutableStateOf<List<LocalModelEntry>>(emptyList()) }
    var prompt by remember { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var chatMode by remember {
        mutableStateOf(
            container.keystore.getString("donzyx_local_perm_mode")
                ?.takeIf { it in setOf("Request Review", "Default", "Auto", "Turbo") }
                ?: "Turbo"
        )
    }
    var showModeMenu by remember { mutableStateOf(false) }
    val pendingImages = remember { mutableStateListOf<ImageAttachment>() }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val projectFiles = remember(activeProject) {
        activeProject?.let { AiAgentOrchestrator.buildTreeSummary(File(it.rootPath), 20) }.orEmpty()
    }

    val pendingAiPrompt by container.pendingAiPrompt.collectAsState()
    val proUnlocked = container.proModeLockManager.isProUnlocked
    var proEnabled by remember { mutableStateOf(container.proModeLockManager.isProModeEnabled) }
    var showProLockedSheet by remember { mutableStateOf(false) }
    var showProCheckpoints by remember { mutableStateOf(false) }
    var proRunning by remember { mutableStateOf(false) }
    var proBadge by remember { mutableStateOf("WEB") }
    var proPhase by remember { mutableStateOf("") }
    var proSlot by remember { mutableStateOf("") }
    var proDetail by remember { mutableStateOf("") }
    var proPendingDiffs by remember { mutableStateOf<List<VisualDiffBuilder.FileDiff>?>(null) }
    var proReviewNotes by remember { mutableStateOf<List<String>>(emptyList()) }
    var proRestoreCpId by remember { mutableStateOf("") }
    val detectedTarget = remember(activeProject) {
        activeProject?.let { ProjectTypeDetector.detect(File(it.rootPath)) }
    }
    LaunchedEffect(Unit) {
        freeModels = container.manifestRepo.loadFreeModels().models
        localModels = container.manifestRepo.loadLocalModels().models
    }
    LaunchedEffect(pendingAiPrompt) {
        val incoming = pendingAiPrompt
        if (!incoming.isNullOrBlank()) {
            prompt = incoming
            container.pendingAiPrompt.value = null
        }
    }

    // OOM-safe 2-pass bitmap decoding (handles 12MP-108MP photos on <=4GB RAM devices!)
    fun attachFromUri(uri: Uri, label: String) {
        scope.launch {
            val encoded = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                    var sample = 1
                    val maxDim = 1024
                    while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    }
                    val decoded = context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    } ?: return@runCatching null
                    val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                        val scale = maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
                        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                        android.graphics.Bitmap.createScaledBitmap(decoded, w, h, true).also {
                            if (it !== decoded) decoded.recycle()
                        }
                    } else decoded
                    val out = ByteArrayOutputStream()
                    scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 76, out)
                    scaled.recycle()
                    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }.getOrNull()
            }
            if (encoded != null) {
                pendingImages.add(ImageAttachment("image/jpeg", encoded, label))
                onToast("Attached image ($label)", false)
            } else {
                onToast("Could not decode image — try a smaller screenshot or photo", true)
            }
        }
    }

    val bridge = LocalActivityBridge.current
    val pickedChatImage by container.pickedChatImageUri.collectAsState()
    val capturedCamUri by container.capturedCameraUri.collectAsState()

    LaunchedEffect(pickedChatImage) {
        val uri = pickedChatImage ?: return@LaunchedEffect
        container.pickedChatImageUri.value = null
        attachFromUri(uri, "gallery")
    }
    LaunchedEffect(capturedCamUri) {
        val uri = capturedCamUri ?: return@LaunchedEffect
        container.capturedCameraUri.value = null
        attachFromUri(uri, "camera")
    }

    fun openCameraSafe() {
        Handler(Looper.getMainLooper()).postDelayed({ bridge.capturePhotoForChat() }, 120L)
    }

    fun openGallerySafe() {
        Handler(Looper.getMainLooper()).postDelayed({ bridge.pickImageForChat() }, 120L)
    }

    fun sendMessage(retryText: String? = null) {
        val text = (retryText ?: prompt).trim()
        val imagesSnapshot = if (retryText != null) emptyList() else pendingImages.toList()
        if (text.isEmpty() && imagesSnapshot.isEmpty()) return
        if (retryText == null) {
            prompt = ""
            pendingImages.clear()
        }
        val effectiveText = text.ifEmpty { "Describe and analyze the attached image." }
        val projectRoot = activeProject?.let { File(it.rootPath) }

        // Route ONLY when Pro Mode is unlocked AND toggled ON; otherwise keep built-in pipeline intact
        if (container.proModeLockManager.canRunProMode() && activeProject != null && projectRoot != null && imagesSnapshot.isEmpty()) {
            proRunning = true
            proBadge = (detectedTarget ?: ProjectTypeDetector.ProjectTarget.WEB_STATIC).shortBadge()
            proPhase = "Planning"
            proSlot = "Architect"
            proDetail = "Preparing multi-file Pro Mode run..."
            container.proAgenticRunner.runMultiFileEdit(
                activeProject.id,
                projectRoot,
                activeProject.entryFile,
                effectiveText,
                object : ProAgenticRunner.AgentCallback {
                    override fun onProgress(targetBadge: String, phase: String, activeSlot: String, detail: String) {
                        proBadge = targetBadge
                        proPhase = phase
                        proSlot = activeSlot
                        proDetail = detail
                    }

                    override fun onDiffReady(
                        diffs: MutableList<VisualDiffBuilder.FileDiff>,
                        checkpointId: String,
                        reviewNotes: MutableList<String>,
                        autoApplied: Boolean
                    ) {
                        proRunning = false
                        proRestoreCpId = checkpointId
                        if (autoApplied) {
                            onToast("Pro Mode auto-applied ${diffs.size} file(s) (checkpoint saved)", false)
                        } else {
                            proReviewNotes = reviewNotes.toList()
                            proPendingDiffs = diffs.toList()
                        }
                    }

                    override fun onBlocked(reason: String) {
                        proRunning = false
                        showProLockedSheet = true
                    }

                    override fun onError(message: String, restoreCheckpointId: String) {
                        proRunning = false
                        proRestoreCpId = restoreCheckpointId
                        onToast(message, true)
                    }
                }
            )
            return
        }

        val historyLimit = if (chatMode == "Turbo") 6 else 10
        val desiredOpenCodeJson = org.json.JSONObject()
            .put("model", settings.activeModelId)
            .put("permissionMode", chatMode)
            .put("project", activeProject?.name.orEmpty())
            .toString(2)

        container.chatTurnController.dispatchPrompt(
            promptText = effectiveText,
            projectId = activeProject?.id,
            modelId = settings.activeModelId,
            imagesCount = imagesSnapshot.size,
            prepareAttachments = { imagesSnapshot },
            syncProvidersAndPermissions = {
                val relayUrl = container.keystore.getString(KeystoreManager.KEY_FREE_RELAY_URL)?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: com.donzyx.ide.BuildConfig.FREE_RELAY_URL
                val freeMatch = freeModels.firstOrNull { it.id == settings.activeModelId }
                val customMatch = customProviders.firstOrNull { it.modelId == settings.activeModelId || it.id == settings.activeModelId }

                val activeSlot = container.aiSlotManager.activeSlot
                val slotProtocol = when (activeSlot.provider.lowercase()) {
                    "gemini", "gemini_rest" -> "GEMINI_REST"
                    "anthropic" -> "ANTHROPIC"
                    else -> "OPENAI_COMPAT"
                }

                val endpoint: String
                val modelId: String
                val protocol: String
                val apiKey: String?
                val temperature: Double
                when {
                    llamaState.serverRunning && settings.activeModelId.startsWith("qwen2.5-coder") -> {
                        endpoint = llamaState.endpointUrl
                        modelId = settings.activeModelId
                        protocol = "OPENAI_COMPAT"
                        apiKey = null
                        temperature = activeSlot.temperature
                    }
                    customMatch != null -> {
                        endpoint = customMatch.baseUrl
                        modelId = customMatch.modelId
                        protocol = customMatch.protocol
                        apiKey = container.keystore.getApiKey(customMatch.id)
                        temperature = activeSlot.temperature
                    }
                    activeSlot.isConfigured && activeSlot.apiKey.isNotBlank() -> {
                        endpoint = activeSlot.baseUrl
                        modelId = activeSlot.model.ifBlank { settings.activeModelId }
                        protocol = slotProtocol
                        apiKey = activeSlot.apiKey
                        temperature = activeSlot.temperature
                    }
                    relayUrl.isNotBlank() -> {
                        endpoint = relayUrl
                        modelId = settings.activeModelId
                        protocol = "OPENAI_COMPAT"
                        apiKey = container.keystore.getString(KeystoreManager.KEY_SESSION_TOKEN)?.trim()?.takeIf { it.isNotBlank() }
                        temperature = activeSlot.temperature
                    }
                    else -> {
                        endpoint = freeMatch?.endpoint ?: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
                        modelId = settings.activeModelId
                        protocol = "OPENAI_COMPAT"
                        apiKey = container.keystore.getApiKey(settings.activeModelId)
                            ?: container.keystore.getApiKey(freeMatch?.provider?.lowercase().orEmpty())
                        temperature = activeSlot.temperature
                    }
                }
                val injected = container.projectContextInjector.buildPayload(
                    projectRoot,
                    activeProject?.entryFile,
                    effectiveText,
                    false
                )
                val contextSection = injected.userPrompt.substringBefore("### TASK").trim()
                val legacyContext = AiAgentOrchestrator.buildChatContextPrompt(
                    projectName = activeProject?.name,
                    stack = activeProject?.stack,
                    projectRoot = projectRoot,
                    entryFile = if (chatMode == "Request Review" || chatMode == "Default") activeProject?.entryFile else null
                )
                val systemPrompt = buildString {
                    if (injected.systemPrompt.isNotBlank()) {
                        append(injected.systemPrompt.trim())
                        append("\n\n")
                    }
                    if (contextSection.isNotBlank()) {
                        append(contextSection)
                        append("\n\n")
                    }
                    append(legacyContext)
                }
                ResolvedTurnConfig(endpoint, modelId, apiKey, protocol, systemPrompt, temperature)
            },
            historyProvider = { realThreadId ->
                val stored = container.database.chatDao().getMessagesOnce(realThreadId)
                stored.takeLast(historyLimit).map { it.role to it.content }
            },
            desiredOpenCodeJson = desiredOpenCodeJson,
            executeStream = { config, history, images, onToken ->
                container.aiRouter.sendChat(
                    config = AiRequestConfig(
                        endpoint = config.endpoint,
                        modelId = config.modelId,
                        apiKey = config.apiKey,
                        protocol = config.protocol,
                        systemPrompt = config.systemPrompt,
                        temperature = config.temperature
                    ),
                    history = history,
                    images = images,
                    onStreamToken = onToken
                )
            },
            onCompleted = { realThreadId, reply, rawStream ->
                val rawReply = reply.content.ifBlank { rawStream }
                val toolNotes = mutableListOf<String>()
                var pendingDiffCount = 0
                if (activeProject != null && projectRoot != null) {
                    val calls = AiAgentOrchestrator.parseToolCalls(rawReply)
                    calls.forEach { call ->
                        val isSafeCmd = call.command.trim().let { cmd ->
                            val hasChaining = cmd.contains(";") || cmd.contains("&&") || cmd.contains("||") ||
                                cmd.contains("|") || cmd.contains("`") || cmd.contains("$(") || cmd.contains(">") || cmd.contains("\n")
                            !hasChaining && (
                                cmd == "ls" || cmd.startsWith("ls ") ||
                                cmd == "pwd" ||
                                cmd.startsWith("cat ") ||
                                cmd == "git status" || cmd.startsWith("git status ") ||
                                cmd == "python3 --version"
                            )
                        }
                        when (call.tool) {
                            "list_directory", "read_file" -> {
                                if (chatMode == "Request Review") {
                                    toolNotes.add("[${call.tool} awaiting review]: ${call.path.ifBlank { "." }}")
                                } else {
                                    val out = AiAgentOrchestrator.executeReadOnlyTool(projectRoot, call)
                                    out.onSuccess { body ->
                                        toolNotes.add("[${call.tool} ${call.path.ifBlank { "." }}]\n${body.take(1500)}")
                                    }.onFailure { err ->
                                        toolNotes.add("[${call.tool} ERROR]: ${err.message}")
                                    }
                                }
                            }
                            "write_file", "replace_in_file" -> {
                                runCatching {
                                    val targetFile = PathSandbox.resolveSafe(projectRoot, call.path)
                                    val original = if (targetFile.exists()) targetFile.readText(Charsets.UTF_8) else ""
                                    val proposed = if (call.tool == "write_file") call.content
                                    else original.replace(call.target, call.replacement)
                                    if (chatMode == "Turbo") {
                                        val writeRes = AiAgentOrchestrator.applyFileWrite(projectRoot, call.path, proposed)
                                        writeRes.onSuccess { count ->
                                            container.database.diffSnapshotDao().upsert(
                                                DiffSnapshotEntity(
                                                    id = UUID.randomUUID().toString(),
                                                    projectId = activeProject.id,
                                                    filePath = call.path,
                                                    originalContent = original,
                                                    proposedContent = proposed,
                                                    status = "APPLIED",
                                                    summary = call.summary
                                                )
                                            )
                                            container.database.projectDao().upsert(activeProject.copy(fileCount = count, lastOpenedMs = System.currentTimeMillis()))
                                            toolNotes.add("[Turbo applied] ${call.path}")
                                        }.onFailure { err ->
                                            toolNotes.add("[write ERROR] ${err.message}")
                                        }
                                    } else {
                                        container.database.diffSnapshotDao().upsert(
                                            DiffSnapshotEntity(
                                                id = UUID.randomUUID().toString(),
                                                projectId = activeProject.id,
                                                filePath = call.path,
                                                originalContent = original,
                                                proposedContent = proposed,
                                                status = "PENDING",
                                                summary = call.summary
                                            )
                                        )
                                        pendingDiffCount++
                                    }
                                }
                            }
                            "execute_shell" -> {
                                if (call.command.isNotBlank()) {
                                    val allowAutoRun = chatMode == "Turbo" || (chatMode == "Auto" && isSafeCmd)
                                    if (allowAutoRun) {
                                        val exit = container.terminalManager.executeCommand("bash", call.command, projectRoot)
                                        toolNotes.add("[shell `${call.command}`] exit=$exit (see Terminal tab)")
                                    } else {
                                        toolNotes.add("[shell awaiting approval (${chatMode})]: `${call.command}`")
                                    }
                                }
                            }
                        }
                    }
                    // Also handle strict <file_edit path="...">...</file_edit> Quality Output Pipeline blocks
                    if (calls.isEmpty() && rawReply.contains("<file_edit", ignoreCase = true)) {
                        val parsed = StrictOutputParser.parseAndValidate(rawReply)
                        if (parsed.valid) {
                            runCatching {
                                val targetFile = PathSandbox.resolveSafe(projectRoot, parsed.path)
                                val original = if (targetFile.exists()) targetFile.readText(Charsets.UTF_8) else ""
                                if (chatMode == "Turbo") {
                                    val writeRes = AiAgentOrchestrator.applyFileWrite(projectRoot, parsed.path, parsed.code)
                                    writeRes.onSuccess { count ->
                                        container.database.diffSnapshotDao().upsert(
                                            DiffSnapshotEntity(
                                                id = UUID.randomUUID().toString(),
                                                projectId = activeProject.id,
                                                filePath = parsed.path,
                                                originalContent = original,
                                                proposedContent = parsed.code,
                                                status = "APPLIED",
                                                summary = parsed.summary
                                            )
                                        )
                                        container.database.projectDao().upsert(activeProject.copy(fileCount = count, lastOpenedMs = System.currentTimeMillis()))
                                        toolNotes.add("[Quality Gate applied] ${parsed.path} — ${parsed.summary}")
                                    }.onFailure { err ->
                                        toolNotes.add("[write ERROR] ${err.message}")
                                    }
                                } else {
                                    container.database.diffSnapshotDao().upsert(
                                        DiffSnapshotEntity(
                                            id = UUID.randomUUID().toString(),
                                            projectId = activeProject.id,
                                            filePath = parsed.path,
                                            originalContent = original,
                                            proposedContent = parsed.code,
                                            status = "PENDING",
                                            summary = parsed.summary
                                        )
                                    )
                                    pendingDiffCount++
                                }
                            }
                        } else {
                            toolNotes.add("[Quality Gate blocked overwrite] ${parsed.failureReason}")
                        }
                    }
                }
                val finalContent = buildString {
                    append(rawReply)
                    if (toolNotes.isNotEmpty()) {
                        append("\n\n--- Workspace Tool Output ---\n")
                        append(toolNotes.joinToString("\n\n"))
                    }
                    if (pendingDiffCount > 0) {
                        append("\n\nQueued $pendingDiffCount file edit(s) below for approval.")
                    }
                }
                container.database.chatDao().upsertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        threadId = realThreadId,
                        role = "assistant",
                        content = finalContent,
                        thinking = reply.thinking
                    )
                )
                if (pendingDiffCount > 0) {
                    onToast("AI proposed $pendingDiffCount file edit(s) for ${activeProject?.name}", false)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Donzyx AI",
            subtitle = if (turnState.isDraft) "New draft • ${settings.activeModelName}" else settings.activeModelName,
            actions = {
                IconButton(onClick = { showThreadsDialog = true }) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = "Chats", tint = c.textSecondary)
                }
                IconButton(onClick = { container.chatTurnController.startFreshChat() }) {
                    Icon(Icons.Rounded.Add, contentDescription = "New Chat", tint = c.accent)
                }
                if (!turnState.isDraft && threadId != null) {
                    IconButton(onClick = {
                        scope.launch {
                            container.database.chatDao().setArchived(threadId, true)
                            container.chatTurnController.startFreshChat()
                            onToast("Chat archived — view in Profile", false)
                        }
                    }) {
                        Icon(Icons.Rounded.Archive, contentDescription = "Archive Chat", tint = c.textSecondary)
                    }
                }
                IconButton(onClick = { onNavigate(Routes.AI_AGENT) }) {
                    Icon(Icons.Rounded.Code, contentDescription = "Agent Mode", tint = c.info)
                }
                IconButton(onClick = {
                    if (!proUnlocked) showProLockedSheet = true
                    else if (activeProject == null) onToast("Open a project first", true)
                    else showProCheckpoints = true
                }) {
                    Icon(
                        imageVector = if (proUnlocked) Icons.Rounded.History else Icons.Rounded.Lock,
                        contentDescription = if (proUnlocked) "Pro Checkpoints" else "Checkpoints (Locked)",
                        tint = if (proUnlocked) c.textSecondary else c.warning
                    )
                }
            }
        )

        // Connected Project Folder Strip so Ask AI always knows the active folder!
        Surface(
            color = c.surface,
            border = BorderStroke(1.dp, c.borderSubtle),
            modifier = Modifier.fillMaxWidth().clickable { showProjectPicker = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Code, contentDescription = null, tint = if (activeProject != null) c.success else c.warning, modifier = Modifier.size(16.dp))
                Text(
                    text = if (activeProject != null) "Connected Folder: ${activeProject.name} (${activeProject.stack} • ${activeProject.fileCount} files)"
                    else "No project connected — tap to select or create a project",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text("Switch", style = MaterialTheme.typography.labelSmall, color = c.accent)
                ProModeSwitchPill(
                    unlocked = proUnlocked,
                    enabled = proEnabled,
                    target = detectedTarget,
                    onToggle = { want ->
                        val ok = container.proModeLockManager.setProModeEnabled(want)
                        proEnabled = ok
                        if (!ok && want) showProLockedSheet = true
                    },
                    onLockedTap = {
                        proEnabled = false
                        showProLockedSheet = true
                    }
                )
            }
        }

        if (proRunning) {
            Box(modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 6.dp)) {
                ProModeProgressBar(
                    targetBadge = proBadge,
                    phase = proPhase,
                    activeSlot = proSlot,
                    detail = proDetail,
                    onStop = { container.proAgenticRunner.cancel() }
                )
            }
        }

        if (showProLockedSheet) {
            ProModeLockedSheet(
                onDismiss = { showProLockedSheet = false },
                onUpgradeClicked = {
                    container.proModeLockManager.triggerUpgrade()
                    onToast("Pro Mode billing verification not connected yet", false)
                }
            )
        }

        if (showProCheckpoints && activeProject != null) {
            ProCheckpointsSheet(
                projectId = activeProject.id,
                projectRoot = File(activeProject.rootPath),
                onRestored = { count -> onToast("Restored $count file(s) from checkpoint", false) },
                onDismiss = { showProCheckpoints = false }
            )
        }

        proPendingDiffs?.let { diffs ->
            ProDiffPreviewSheet(
                diffs = diffs,
                reviewNotes = proReviewNotes,
                onApply = { chosen ->
                    val projRoot = activeProject?.let { File(it.rootPath) }
                    if (projRoot != null && chosen.isNotEmpty()) {
                        runCatching {
                            val count = container.proAgenticRunner.applySelectedDiffs(projRoot, chosen)
                            onToast("Pro Mode applied $count file(s) (checkpoint $proRestoreCpId)", false)
                        }.onFailure { err ->
                            onToast("Apply failed: ${err.message}", true)
                        }
                    }
                    proPendingDiffs = null
                },
                onDismiss = { proPendingDiffs = null }
            )
        }

        val pendingForActive = remember(allDiffs, activeProject) {
            allDiffs.filter { it.status == "PENDING" && (activeProject == null || it.projectId == activeProject.id) }.take(3)
        }
        if (pendingForActive.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = DonzyxSpacing.md, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pendingForActive.forEach { snap ->
                    val proj = allProjects.firstOrNull { it.id == snap.projectId } ?: activeProject
                    DonzyxCard(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Proposed edit: ${snap.filePath}", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                if (snap.summary.isNotBlank()) Text(snap.summary, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                            TextButton(onClick = { onNavigate(Routes.diffViewer(snap.id)) }) { Text("Diff", color = c.info) }
                            TextButton(onClick = {
                                if (proj != null) {
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            AiAgentOrchestrator.applyFileWrite(File(proj.rootPath), snap.filePath, snap.proposedContent)
                                        }
                                        res.onSuccess { count ->
                                            container.database.diffSnapshotDao().updateStatus(snap.id, "APPLIED")
                                            container.database.projectDao().upsert(proj.copy(fileCount = count, lastOpenedMs = System.currentTimeMillis()))
                                            onToast("Applied ${snap.filePath} to ${proj.name}", false)
                                        }.onFailure { err ->
                                            onToast("Apply failed: ${err.message}", true)
                                        }
                                    }
                                }
                            }) { Text("Apply", color = c.success) }
                        }
                    }
                }
            }
        }

        if (showProjectPicker) {
            AlertDialog(
                onDismissRequest = { showProjectPicker = false },
                title = { Text("Connect Project Folder") },
                text = {
                    if (allProjects.isEmpty()) {
                        Text("No projects yet. Create a Web, APK, Python, or C++ project first.")
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            allProjects.forEach { p ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        scope.launch { container.settingsStore.setActiveProject(p.id) }
                                        showProjectPicker = false
                                        onToast("AI connected to ${p.name}", false)
                                    }.padding(vertical = 8.dp)
                                ) {
                                    RadioButton(selected = p.id == activeProject?.id, onClick = null)
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(p.name, style = MaterialTheme.typography.titleSmall)
                                        Text("${p.stack} • ${p.fileCount} files", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showProjectPicker = false }) { Text("Close") } }
            )
        }

        errorBanner?.let {
            DonzyxErrorBanner(
                message = "AI Request Failed",
                detail = it,
                retryLabel = if (!turnState.lastFailedPrompt.isNullOrBlank()) "Retry" else "API Keys",
                onRetry = {
                    val retry = turnState.lastFailedPrompt
                    if (!retry.isNullOrBlank()) sendMessage(retry) else onNavigate(Routes.API_KEYS)
                },
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 6.dp)
            )
        }

        if (showThreadsDialog) {
            AlertDialog(
                onDismissRequest = { showThreadsDialog = false },
                title = { Text("Chats (${activeThreads.size})") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (activeThreads.isEmpty()) {
                            Text("No active chats yet.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        } else {
                            activeThreads.take(15).forEach { t ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        container.chatTurnController.openThread(t.id)
                                        showThreadsDialog = false
                                    }.padding(vertical = 6.dp)
                                ) {
                                    Text(
                                        t.title.ifBlank { "Untitled Chat" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (t.id == threadId) c.accent else c.textPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1
                                    )
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                container.database.chatDao().setArchived(t.id, true)
                                                if (t.id == threadId) container.chatTurnController.startFreshChat()
                                                onToast("Archived chat", false)
                                            }
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Rounded.Archive, contentDescription = "Archive", tint = c.textMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        showThreadsDialog = false
                        onNavigate(Routes.PROFILE)
                    }) { Text("Archived (Profile)") }
                },
                dismissButton = {
                    TextButton(onClick = { showThreadsDialog = false }) { Text("Close") }
                }
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = DonzyxSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md),
            contentPadding = PaddingValues(vertical = DonzyxSpacing.md)
        ) {
            if (displayMessages.isEmpty() && !sending) {
                item {
                    DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent)
                            Text("Donzyx AI Assistant", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Supports OpenAI-compatible (OpenRouter, Groq, Cerebras, DeepSeek, Ollama), Google Gemini REST, Anthropic Messages API, Donzyx Free Relay Worker, and local .gguf models.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                        Spacer(Modifier.height(DonzyxSpacing.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DonzyxButton("Select Model", variant = ButtonVariant.Secondary, onClick = { showModelSheet = true })
                            DonzyxButton("API Keys & Relay", onClick = { onNavigate(Routes.API_KEYS) })
                        }
                    }
                }
            }

            items(displayMessages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DonzyxCard(
                        backgroundColor = if (isUser) c.surfaceElevated else c.surface,
                        borderColor = if (isUser) c.accent.copy(alpha = 0.45f) else c.border,
                        modifier = Modifier.fillMaxWidth(0.94f)
                    ) {
                        if (!isUser) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent, modifier = Modifier.size(13.dp))
                                Text("Donzyx AI • ${settings.activeModelName}", style = MaterialTheme.typography.labelSmall, color = c.accent)
                            }
                            Spacer(Modifier.height(6.dp))
                            FormattedAiMessage(rawContent = msg.content, onToast = onToast)
                        } else {
                            Text(msg.content, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        }
                    }
                    if (isUser) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = c.surface,
                                border = BorderStroke(1.dp, c.borderSubtle),
                                modifier = Modifier.clickable {
                                    prompt = msg.content
                                    onToast("Loaded prompt for editing", false)
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit prompt", tint = c.textSecondary, modifier = Modifier.size(11.dp))
                                    Text("Edit", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = c.surface,
                                border = BorderStroke(1.dp, c.borderSubtle),
                                modifier = Modifier.clickable(enabled = !sending) {
                                    sendMessage(msg.content)
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Retry prompt", tint = if (sending) c.textMuted else c.accent, modifier = Modifier.size(11.dp))
                                    Text("Retry", style = MaterialTheme.typography.labelSmall, color = if (sending) c.textMuted else c.accent)
                                }
                            }
                        }
                    }
                }
            }

            if (sending) {
                item {
                    val phase = turnState.phaseLabel.lowercase()
                    val activeStep = when {
                        streamingText.isNotBlank() || phase.contains("stream") -> 2
                        phase.contains("endpoint") || phase.contains("session") || phase.contains("bind") -> 1
                        phase.contains("quality") || phase.contains("apply") -> 3
                        else -> 0
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(0.94f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TaskChecklistCard(
                            title = "Running AI Quality Pipeline",
                            steps = listOf(
                                "Inject project context & RAG snippets",
                                "Sync AI Slot & provider endpoint",
                                "Stream AI response",
                                "Validate Quality Gate & apply edits"
                            ),
                            activeStepIndex = activeStep,
                            statusDetail = turnState.phaseLabel.ifBlank { "Working..." }
                        )
                        if (streamingText.isNotBlank()) {
                            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                                FormattedAiMessage(rawContent = streamingText, onToast = onToast)
                            }
                        }
                    }
                }
            }
        }

        if (pendingImages.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pendingImages.forEachIndexed { idx, img ->
                    DonzyxBadge("${img.label} #${idx + 1}", color = c.info)
                }
                TextButton(onClick = { pendingImages.clear() }) { Text("Clear", color = c.error, style = MaterialTheme.typography.labelSmall) }
            }
        }

        // Live @ file mentions and / quick action suggestions
        val showMentions = prompt.endsWith("@") || (prompt.contains("@") && prompt.substringAfterLast('@').none { it.isWhitespace() })
        val showActions = prompt.startsWith("/") && !prompt.contains(' ')
        if (showMentions && projectFiles.isNotEmpty()) {
            val query = prompt.substringAfterLast('@').lowercase()
            val matches = projectFiles.filter { query.isEmpty() || it.lowercase().contains(query) }.take(6)
            if (matches.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    matches.forEach { file ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = c.surfaceElevated,
                            border = BorderStroke(1.dp, c.border),
                            modifier = Modifier.clickable {
                                prompt = prompt.substringBeforeLast('@') + "@$file "
                            }
                        ) {
                            Text("@$file", style = MaterialTheme.typography.labelSmall, color = c.info, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        } else if (showActions) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("/explain ", "/fix ", "/run ", "/build ", "/diff ").forEach { act ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.surfaceElevated,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.clickable { prompt = act }
                    ) {
                        Text(act.trim(), style = MaterialTheme.typography.labelSmall, color = c.accent, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
        }

        // Sleek rounded AI message box matching reference layout
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (c.isDark) Color(0xFF13151B) else c.surface,
            border = BorderStroke(1.dp, if (c.isDark) Color(0xFF282C38) else c.border),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (prompt.isEmpty()) {
                        Text(
                            "Ask anything, @ to mention, / for actions",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textMuted
                        )
                    }
                    BasicTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.textPrimary),
                        cursorBrush = Brush.linearGradient(listOf(c.accent, c.info)),
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Bottom composer toolbar: + | Model v   ...   Shield Mode v | Mic | (Send / Voice / Stop)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left: + Attach and Model Picker pill
                    IconButton(
                        onClick = { showAttachSheet = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Attach", tint = c.textSecondary, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showModelSheet = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.info, modifier = Modifier.size(15.dp))
                        Text(
                            text = settings.activeModelName.take(18),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textPrimary,
                            maxLines = 1
                        )
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Select Model", tint = c.textSecondary, modifier = Modifier.size(16.dp))
                    }

                    Spacer(Modifier.weight(1f))

                    // Right: Local Permissions dropdown (Request Review / Default / Auto / Turbo)
                    Box {
                        val chipIcon = when (chatMode) {
                            "Request Review" -> Icons.Rounded.Visibility
                            "Default" -> Icons.Rounded.Lock
                            "Auto" -> Icons.Rounded.Shield
                            else -> Icons.Rounded.Security
                        }
                        val chipLabel = if (chatMode == "Request Review") "Review" else chatMode
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showModeMenu = true }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(chipIcon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(14.dp))
                            Text(chipLabel, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Local Permissions", tint = c.textSecondary, modifier = Modifier.size(14.dp))
                        }
                        DropdownMenu(
                            expanded = showModeMenu,
                            onDismissRequest = { showModeMenu = false },
                            containerColor = if (c.isDark) Color(0xFF16181F) else c.surface,
                            modifier = Modifier.width(300.dp)
                        ) {
                            Text(
                                "Local Permissions",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textMuted,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                            val modes = listOf(
                                Triple("Request Review", "Every command requires approval.", Icons.Rounded.Visibility),
                                Triple("Default", "Ask before sensitive operations.", Icons.Rounded.Lock),
                                Triple("Auto", "Automatically decide if commands run.", Icons.Rounded.Shield),
                                Triple("Turbo", "Run all commands without restrictions.", Icons.Rounded.Security)
                            )
                            modes.forEach { (mode, desc, icon) ->
                                val selected = chatMode == mode
                                DropdownMenuItem(
                                    onClick = {
                                        chatMode = mode
                                        container.keystore.putString("donzyx_local_perm_mode", mode)
                                        showModeMenu = false
                                    },
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                        ) {
                                            Icon(icon, contentDescription = null, tint = if (selected) c.textPrimary else c.textSecondary, modifier = Modifier.size(18.dp))
                                            Column(Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(mode, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                                    if (mode == "Turbo") {
                                                        Surface(
                                                            shape = RoundedCornerShape(999.dp),
                                                            color = if (c.isDark) Color(0xFF232630) else c.surfaceElevated,
                                                            border = BorderStroke(1.dp, c.borderSubtle)
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                Text("From settings", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                                                Icon(Icons.Rounded.Info, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(11.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                                Text(desc, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                                            }
                                            if (selected) {
                                                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = c.textPrimary, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { onNavigate(Routes.VOICE_MODE) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Voice Mode", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(4.dp))

                    val hasContent = prompt.isNotBlank() || pendingImages.isNotEmpty()
                    val circleBg = if (c.isDark) Color.White else c.textPrimary
                    val circleFg = if (c.isDark) Color(0xFF0A0E17) else Color.White
                    Surface(
                        shape = CircleShape,
                        color = if (sending) c.error else circleBg,
                        modifier = Modifier
                            .size(36.dp)
                            .clickable {
                                when {
                                    sending -> container.chatTurnController.stopActiveTurn()
                                    hasContent -> sendMessage()
                                    else -> onNavigate(Routes.VOICE_MODE)
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Crossfade(targetState = if (sending) 2 else if (hasContent) 1 else 0, label = "composer_cta") { state ->
                                when (state) {
                                    2 -> Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = Color.White, modifier = Modifier.size(18.dp))
                                    1 -> Icon(Icons.Rounded.ArrowUpward, contentDescription = "Send", tint = circleFg, modifier = Modifier.size(18.dp))
                                    else -> Icon(Icons.Rounded.GraphicEq, contentDescription = "Voice", tint = circleFg, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        DonzyxBottomNav(currentRoute = Routes.AI_CHAT, onNavigate = onNavigate)
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }, containerColor = c.surface) {
            Column(modifier = Modifier.padding(DonzyxSpacing.lg), verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                Text("Attach to Chat", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                val tiles = listOf(
                    Triple("Take Photo", "Capture UI or sketch", Icons.Rounded.CameraAlt to Color(0xFF38BDF8)),
                    Triple("Upload Images", "Screenshots or wireframes", Icons.Rounded.Image to Color(0xFF60A5FA)),
                    Triple("Project File", "Pick from workspace", Icons.Rounded.Code to Color(0xFFA78BFA)),
                    Triple("Voice Coding", "Live speech input", Icons.Rounded.Mic to Color(0xFFFBBF24)),
                    Triple("Attach File", "Source or JSON", Icons.Rounded.AttachFile to Color(0xFF34D399)),
                    Triple("MCP Tools", "Inspect tool servers", Icons.Rounded.Extension to Color(0xFFF472B6))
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
                                        "Take Photo" -> openCameraSafe()
                                        "Upload Images" -> openGallerySafe()
                                        "Voice Coding" -> onNavigate(Routes.VOICE_MODE)
                                        "Project File", "Attach File" -> onNavigate(Routes.explorer("active"))
                                        "MCP Tools" -> onNavigate(Routes.MCP_SERVERS)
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
                Text("CLOUD MODELS (FREE RELAY OR BYOK KEY)", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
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
                            RadioButton(selected = selected, onClick = {
                                scope.launch { container.settingsStore.setActiveModel(m.id, m.name) }
                                showModelSheet = false
                            }, colors = RadioButtonDefaults.colors(selectedColor = c.accent))
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text(m.description, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("LOCAL GGUF MODELS (HUGGING FACE DOWNLOAD)", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                localModels.forEach { lm ->
                    val downloaded = container.localLlama.isDownloaded(lm)
                    val isDl = llamaState.downloadingModelId == lm.id
                    DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(lm.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text("${lm.sizeMb} MB • ${lm.recommendedRamGb} GB RAM rec.", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                            if (downloaded) {
                                IconButton(onClick = {
                                    container.localLlama.deleteModel(lm)
                                    onToast("Deleted ${lm.id}.gguf", false)
                                }) { Icon(Icons.Rounded.Delete, "Delete GGUF", tint = c.error) }
                            }
                        }
                        if (isDl) {
                            val frac = llamaState.downloadProgress?.let {
                                if (it.totalBytes > 0) it.bytesRead.toFloat() / it.totalBytes else 0f
                            } ?: 0f
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(progress = { frac }, color = c.accent, modifier = Modifier.fillMaxWidth())
                            Text(
                                "${(llamaState.downloadProgress?.bytesRead ?: 0L) / (1024 * 1024)} MB / ${lm.sizeMb} MB",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textMuted
                            )
                        } else {
                            Spacer(Modifier.height(6.dp))
                            DonzyxButton(
                                text = if (downloaded) "Start Local Server" else "Download .gguf (${lm.sizeMb} MB)",
                                variant = ButtonVariant.Secondary,
                                leadingIcon = Icons.Rounded.Download,
                                onClick = {
                                    scope.launch {
                                        if (downloaded) {
                                            val res = container.localLlama.startServer(lm)
                                            if (res.isSuccess) container.settingsStore.setActiveModel(lm.id, lm.name)
                                            onToast(res.getOrElse { it.message ?: "Failed" }, res.isFailure)
                                        } else {
                                            val res = container.localLlama.downloadModel(lm)
                                            onToast(if (res.isSuccess) "Downloaded ${lm.name}" else "Download failed: ${res.exceptionOrNull()?.message}", res.isFailure)
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(DonzyxSpacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                    DonzyxButton("API Keys & Relay", variant = ButtonVariant.Secondary, onClick = {
                        showModelSheet = false
                        onNavigate(Routes.API_KEYS)
                    }, modifier = Modifier.weight(1f))
                    DonzyxButton("Close", onClick = { showModelSheet = false }, modifier = Modifier.weight(1f))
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
    val scope = rememberCoroutineScope()
    val snapshots by container.database.diffSnapshotDao().observeAll().collectAsState(initial = emptyList())
    val projects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val customProviders by container.database.customApiProviderDao().observeAll().collectAsState(initial = emptyList())
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())

    var thinkingExpanded by remember { mutableStateOf(false) }
    var goalPrompt by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var agentLog by remember { mutableStateOf("") }

    fun runAgent() {
        val proj = projects.firstOrNull { it.id == settings.activeProjectId } ?: projects.firstOrNull()
        if (proj == null) {
            onToast("Create a project first", true)
            return
        }
        val task = goalPrompt.trim()
        if (task.isEmpty() || running) return
        running = true
        agentLog = "Dispatching autonomous prompt to ${settings.activeModelName}..."

        scope.launch {
            val relayUrl = container.keystore.getString(KeystoreManager.KEY_FREE_RELAY_URL)?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: com.donzyx.ide.BuildConfig.FREE_RELAY_URL
            val customMatch = customProviders.firstOrNull { it.modelId == settings.activeModelId || it.id == settings.activeModelId }
            val endpoint = customMatch?.baseUrl ?: relayUrl
            val apiKey = customMatch?.let { container.keystore.getApiKey(it.id) }
                ?: container.keystore.getString(KeystoreManager.KEY_SESSION_TOKEN)?.trim()?.takeIf { it.isNotBlank() }
                ?: container.keystore.getApiKey(settings.activeModelId)
            val root = File(proj.rootPath)
            val fileList = root.walkTopDown().maxDepth(2).filter { it.isFile }.map { it.relativeTo(root).path }.take(30).joinToString(", ")

            val res = container.aiRouter.sendChat(
                config = AiRequestConfig(
                    endpoint = endpoint,
                    modelId = settings.activeModelId,
                    apiKey = apiKey,
                    protocol = customMatch?.protocol ?: "OPENAI_COMPAT",
                    systemPrompt = AiAgentOrchestrator.buildAgentSystemPrompt(proj.name, proj.stack)
                ),
                history = listOf("user" to "Project files: $fileList\nTask: $task")
            )
            running = false
            res.onSuccess { reply ->
                val calls = AiAgentOrchestrator.parseToolCalls(reply.content)
                var createdDiffs = 0
                val toolOutputs = mutableListOf<String>()
                calls.forEach { call ->
                    when (call.tool) {
                        "list_directory", "read_file" -> {
                            AiAgentOrchestrator.executeReadOnlyTool(root, call)
                                .onSuccess { toolOutputs.add("[${call.tool} ${call.path}]\n${it.take(800)}") }
                                .onFailure { toolOutputs.add("[${call.tool} ERROR] ${it.message}") }
                        }
                        "write_file", "replace_in_file" -> {
                            runCatching {
                                val targetFile = PathSandbox.resolveSafe(root, call.path)
                                val original = if (targetFile.exists()) targetFile.readText(Charsets.UTF_8) else ""
                                val proposed = if (call.tool == "write_file") call.content else original.replace(call.target, call.replacement)
                                container.database.diffSnapshotDao().upsert(
                                    DiffSnapshotEntity(
                                        id = UUID.randomUUID().toString(),
                                        projectId = proj.id,
                                        filePath = call.path,
                                        originalContent = original,
                                        proposedContent = proposed,
                                        status = "PENDING",
                                        summary = call.summary
                                    )
                                )
                                createdDiffs++
                            }
                        }
                        "execute_shell" -> {
                            if (call.command.isNotBlank()) {
                                val exit = container.terminalManager.executeCommand("bash", call.command, root)
                                toolOutputs.add("[shell `${call.command}`] exit=$exit")
                            }
                        }
                    }
                }
                agentLog = buildString {
                    appendLine("Parsed ${calls.size} tool call(s); created $createdDiffs pending diff snapshot(s).")
                    if (toolOutputs.isNotEmpty()) {
                        appendLine()
                        appendLine(toolOutputs.joinToString("\n\n"))
                    }
                    appendLine()
                    append(reply.content.take(500))
                }
                if (createdDiffs > 0) onToast("Generated $createdDiffs diff snapshot(s) for review", false)
            }.onFailure { err ->
                agentLog = "Agent error: ${err.message}"
                onToast(err.message ?: "Agent failed", true)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(title = "AI Autonomous Agent", subtitle = settings.activeModelName, onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            DonzyxCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = c.info.copy(alpha = 0.45f),
                onClick = { thinkingExpanded = !thinkingExpanded }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.info, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Tool Calling Protocol", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
                    Icon(if (thinkingExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = c.textSecondary)
                }
                AnimatedVisibility(visible = thinkingExpanded) {
                    Text(
                        "Supported sandboxed tools: list_directory, read_file, write_file, replace_in_file, execute_shell. Every write creates a Room rollback snapshot requiring explicit Approve & Apply.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            DonzyxTextField(
                value = goalPrompt,
                onValueChange = { goalPrompt = it },
                label = "Agent Task",
                placeholder = "e.g., Add a dark status footer to index.php",
                singleLine = false,
                maxLines = 3
            )
            DonzyxButton("Run Autonomous Agent", loading = running, onClick = ::runAgent, modifier = Modifier.fillMaxWidth())

            if (agentLog.isNotBlank()) {
                DonzyxCard(backgroundColor = c.terminalBackground, modifier = Modifier.fillMaxWidth()) {
                    Text(agentLog, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = c.textPrimary)
                }
            }

            Text("Workspace Diff Snapshots (${snapshots.size})", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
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
                    Text("Run AI Autonomous Agent to propose file edits with Approve/Reject and atomic rollback snapshots.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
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
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())
    var listening by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("Ready") }
    var transcript by remember { mutableStateOf("Tap the microphone button to speak a coding prompt.") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val bridge = LocalActivityBridge.current
    val micPermEvent by container.micPermissionEvent.collectAsState()
    val voiceTranscriptEvent by container.voiceTranscriptEvent.collectAsState()

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    fun launchSystemVoiceDialog() {
        bridge.launchSystemVoiceInput()
    }

    fun friendlySpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Direct speech unavailable — tap Use System Voice Input below"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected — try speaking closer"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy — tap again"
        SpeechRecognizer.ERROR_SERVER -> "Speech service error — tap Use System Voice Input"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Timed out waiting for speech"
        else -> "Speech error ($code)"
    }

    fun startSpeechInternal() {
        val hasService = runCatching {
            SpeechRecognizer.isRecognitionAvailable(context) &&
                context.packageManager.resolveService(Intent(RecognitionService.SERVICE_INTERFACE), 0) != null
        }.getOrDefault(false)
        if (!hasService) {
            listening = false
            statusText = "Ready (System Voice)"
            onToast("Direct speech service unavailable on this device — opening System Voice Input", false)
            launchSystemVoiceDialog()
            return
        }
        Handler(Looper.getMainLooper()).post {
            runCatching {
                recognizer?.cancel()
                recognizer?.destroy()
                val sr = SpeechRecognizer.createSpeechRecognizer(context)
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                        statusText = "Listening..."
                    }
                    override fun onBeginningOfSpeech() { statusText = "Hearing speech..." }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        listening = false
                        statusText = "Processing..."
                    }
                    override fun onError(error: Int) {
                        listening = false
                        statusText = "Ready"
                        // Never auto-launch an external Activity in a loop; let user tap System Voice Input cleanly
                        onToast(friendlySpeechError(error), error != SpeechRecognizer.ERROR_NO_MATCH)
                    }
                    override fun onResults(results: Bundle?) {
                        listening = false
                        statusText = "Ready"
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
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                }
                recognizer = sr
                listening = true
                statusText = "Listening..."
                sr.startListening(intent)
            }.onFailure { err ->
                listening = false
                statusText = "Ready"
                onToast("Direct mic unavailable (${err.message ?: "error"}). Tap Use System Voice Input below.", true)
            }
        }
    }

    LaunchedEffect(micPermEvent) {
        val evt = micPermEvent ?: return@LaunchedEffect
        container.micPermissionEvent.value = null
        if (evt.second) {
            startSpeechInternal()
        } else {
            val activity = context as? androidx.fragment.app.FragmentActivity
            val canAskAgain = activity != null &&
                androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (!canAskAgain) {
                showSettingsDialog = true
            } else {
                onToast("Microphone permission denied", true)
            }
        }
    }

    LaunchedEffect(voiceTranscriptEvent) {
        val evt = voiceTranscriptEvent ?: return@LaunchedEffect
        container.voiceTranscriptEvent.value = null
        listening = false
        statusText = "Ready"
        transcript = evt.second
        onToast("Captured voice prompt", false)
    }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startSpeechInternal()
        } else {
            bridge.requestMicPermission()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background), horizontalAlignment = Alignment.CenterHorizontally) {
        DonzyxTopBar(title = "Voice Coding Mode", subtitle = settings.activeModelName, onBack = onBack)
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(164.dp)
                .clip(CircleShape)
                .border(3.dp, Brush.linearGradient(listOf(c.accent, Color(0xFF06B6D4))), CircleShape)
                .background(c.surface),
            contentAlignment = Alignment.Center
        ) { DonzyxLogoMark(size = 76.dp) }
        Spacer(Modifier.height(DonzyxSpacing.md))
        Text(statusText, style = MaterialTheme.typography.headlineSmall, color = c.info)
        Spacer(Modifier.height(DonzyxSpacing.md))
        VoiceWaveformCanvas(isActive = listening && !muted, modifier = Modifier.fillMaxWidth().height(92.dp).padding(horizontal = DonzyxSpacing.lg))
        Spacer(Modifier.height(DonzyxSpacing.md))
        DonzyxCard(modifier = Modifier.fillMaxWidth().padding(horizontal = DonzyxSpacing.lg)) {
            Text("\"$transcript\"", style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic), color = c.textPrimary)
            if (transcript.isNotBlank() && !transcript.startsWith("Tap the microphone button")) {
                Spacer(Modifier.height(8.dp))
                DonzyxButton(
                    text = "Use in AI Chat",
                    onClick = {
                        container.pendingAiPrompt.value = transcript
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Spacer(Modifier.height(DonzyxSpacing.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = c.surfaceElevated, border = BorderStroke(1.dp, c.border), modifier = Modifier.size(52.dp).clickable { muted = !muted }) {
                Box(contentAlignment = Alignment.Center) { Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", tint = c.textPrimary) }
            }
            Surface(shape = CircleShape, color = c.accent, modifier = Modifier.size(64.dp).clickable {
                if (listening) {
                    runCatching { recognizer?.stopListening() }
                    listening = false
                    statusText = "Ready"
                } else {
                    startListening()
                }
            }) {
                Box(contentAlignment = Alignment.Center) { Icon(if (listening) Icons.Rounded.Pause else Icons.Rounded.Mic, "Toggle Listen", tint = Color.White, modifier = Modifier.size(28.dp)) }
            }
            Surface(shape = CircleShape, color = c.surfaceElevated, border = BorderStroke(1.dp, c.border), modifier = Modifier.size(52.dp).clickable(onClick = onBack)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Keyboard, "Keyboard", tint = c.textPrimary) }
            }
        }
        Spacer(Modifier.height(DonzyxSpacing.md))
        TextButton(onClick = ::launchSystemVoiceDialog) {
            Text("Use System Voice Input", color = c.accent, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.weight(1f))
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Microphone Permission Required") },
            text = { Text("Microphone access was permanently denied. Open App Settings to enable Microphone for Voice Coding Mode.") },
            confirmButton = {
                TextButton(onClick = {
                    showSettingsDialog = false
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        )
                    }
                }) { Text("Open App Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsDialog = false }) { Text("Close") }
            }
        )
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
    var name by remember { mutableStateOf("Google Gemini Free") }
    var baseUrl by remember { mutableStateOf("https://generativelanguage.googleapis.com") }
    var modelId by remember { mutableStateOf("gemini-3.5-flash-lite") }
    var protocol by remember { mutableStateOf("GEMINI_REST") }
    var apiKeyInput by remember { mutableStateOf("") }
    var relayUrl by remember {
        mutableStateOf(
            container.keystore.getString(KeystoreManager.KEY_FREE_RELAY_URL)?.takeIf { it.isNotBlank() }
                ?: com.donzyx.ide.BuildConfig.FREE_RELAY_URL
        )
    }
    var githubPat by remember { mutableStateOf(container.keystore.getString(KeystoreManager.KEY_GITHUB_TOKEN).orEmpty()) }
    var testingId by remember { mutableStateOf<String?>(null) }
    var showProLockedSheet by remember { mutableStateOf(false) }
    val allProjectsForPro by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val settingsForPro by container.settingsStore.settings.collectAsState(initial = AppSettings())
    val activeProjectForPro = remember(allProjectsForPro, settingsForPro.activeProjectId) {
        allProjectsForPro.firstOrNull { it.id == settingsForPro.activeProjectId } ?: allProjectsForPro.firstOrNull()
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "API Keys, Relay & Git",
            subtitle = "Encrypted via Android Keystore (AES-256-GCM)",
            onBack = onBack,
            actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, "Add Provider", tint = c.accent) } }
        )
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            AiSlotsSection(onToast = onToast)
            ProModeSettingsSection(
                activeProjectRoot = activeProjectForPro?.let { File(it.rootPath) },
                activeProjectId = activeProjectForPro?.id,
                onLockedTap = { showProLockedSheet = true },
                onToast = onToast
            )

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("Donzyx Free Relay Proxy URL", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Pre-configured with Cloudflare Workers (Gemini • 100k tokens/day per logged-in user). Override only if self-hosting.", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                Spacer(Modifier.height(6.dp))
                DonzyxTextField(value = relayUrl, onValueChange = { relayUrl = it }, label = "Relay Endpoint URL", placeholder = com.donzyx.ide.BuildConfig.FREE_RELAY_URL)
                Spacer(Modifier.height(8.dp))
                DonzyxButton("Save Relay URL", variant = ButtonVariant.Secondary, onClick = {
                    container.keystore.putString(KeystoreManager.KEY_FREE_RELAY_URL, relayUrl.trim())
                    onToast("Relay URL saved", false)
                })
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("GitHub PAT (Cloud APK Build & Git)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(6.dp))
                DonzyxTextField(value = githubPat, onValueChange = { githubPat = it }, label = "GitHub PAT", visualTransformation = PasswordVisualTransformation())
                Spacer(Modifier.height(8.dp))
                DonzyxButton("Save GitHub PAT", onClick = {
                    container.keystore.putString(KeystoreManager.KEY_GITHUB_TOKEN, githubPat.trim())
                    onToast("GitHub token saved encrypted", false)
                })
            }

            Text("One-Tap Provider Presets", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("Gemini Free", "https://generativelanguage.googleapis.com", "gemini-3.5-flash-lite" to "GEMINI_REST"),
                    Triple("Groq Free", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile" to "OPENAI_COMPAT"),
                    Triple("OpenRouter", "https://openrouter.ai/api/v1", "deepseek/deepseek-r1:free" to "OPENAI_COMPAT"),
                    Triple("Anthropic", "https://api.anthropic.com", "claude-3-5-sonnet-latest" to "ANTHROPIC"),
                    Triple("LAN Ollama", "http://192.168.1.100:11434/v1", "qwen2.5-coder:7b" to "OPENAI_COMPAT")
                ).forEach { (pName, pUrl, pair) ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = pName; baseUrl = pUrl; modelId = pair.first; protocol = pair.second; showAdd = true
                        },
                        label = { Text(pName) }
                    )
                }
            }

            providers.forEach { p ->
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text("${p.protocol} • ${p.modelId}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Text("Status: ${p.lastTestStatus}", style = MaterialTheme.typography.labelSmall, color = if (p.lastTestStatus.startsWith("HTTP 2")) c.success else c.textMuted)
                        }
                        IconButton(onClick = { scope.launch { container.database.customApiProviderDao().deleteById(p.id) } }) {
                            Icon(Icons.Rounded.Delete, "Delete", tint = c.error)
                        }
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
                                    val res = container.aiRouter.testConnection(
                                        AiRequestConfig(p.baseUrl, p.modelId, container.keystore.getApiKey(p.id), p.protocol)
                                    )
                                    val status = res.getOrElse { "Failed: ${it.message?.take(80)}" }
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
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add AI Provider ($protocol)") },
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
                            CustomApiProviderEntity(id, name.trim(), baseUrl.trim(), modelId.trim(), protocol)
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
    if (showProLockedSheet) {
        ProModeLockedSheet(
            onDismiss = { showProLockedSheet = false },
            onUpgradeClicked = {
                container.proModeLockManager.triggerUpgrade()
                onToast("Pro Mode billing verification not connected yet", false)
            }
        )
    }
}

@Composable
private fun AiSlotsSection(onToast: (String, Boolean) -> Unit) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val mgr = container.aiSlotManager
    var slots by remember { mutableStateOf(mgr.allSlots) }
    var activeSlotId by remember { mutableStateOf(mgr.activeSlotId) }
    var autoFallback by remember { mutableStateOf(mgr.isAutoFallbackEnabled) }

    DonzyxCard(modifier = Modifier.fillMaxWidth(), highlighted = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                Text("AI Slots (Quality Output Pipeline)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text("Hidden system prompt + RAG snippets + Quality Gate auto-enabled", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.weight(1f)) {
                Text("Auto-Fallback to Slot 2", style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
                Text("Switches to Fallback / Auto-Fix slot if Quality Gate fails", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            }
            DonzyxSwitch(
                checked = autoFallback,
                onCheckedChange = {
                    autoFallback = it
                    mgr.isAutoFallbackEnabled = it
                    onToast(if (it) "Auto-Fallback enabled" else "Auto-Fallback disabled", false)
                }
            )
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            slots.forEach { slot ->
                var slotBaseUrl by remember(slot.id, slot.baseUrl) { mutableStateOf(slot.baseUrl) }
                var slotModel by remember(slot.id, slot.model) { mutableStateOf(slot.model) }
                var slotKey by remember(slot.id, slot.apiKey) { mutableStateOf(slot.apiKey) }
                var slotEnabled by remember(slot.id, slot.enabled) { mutableStateOf(slot.enabled) }
                var slotProvider by remember(slot.id, slot.provider) { mutableStateOf(slot.provider) }
                val isSelected = activeSlotId == slot.id
                val lockedTemp = AiSlotManager.AiSlot.enforceTemperature(slot.role, slot.temperature)

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) c.accentSoft.copy(alpha = 0.25f) else c.background,
                    border = BorderStroke(1.dp, if (isSelected) c.accent else c.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    activeSlotId = slot.id
                                    mgr.setActiveSlot(slot.id)
                                    onToast("Active slot: ${slot.name}", false)
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = c.accent)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(slot.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DonzyxBadge(slot.role, color = if (slot.role == "auto_fix") c.warning else c.info)
                                    DonzyxBadge("temp $lockedTemp", color = c.success)
                                }
                            }
                            DonzyxSwitch(
                                checked = slotEnabled,
                                onCheckedChange = {
                                    slotEnabled = it
                                    mgr.saveSlot(
                                        AiSlotManager.AiSlot(
                                            slot.id, slot.name, slot.role, slotProvider,
                                            slotBaseUrl, slotModel, slotKey, lockedTemp, slot.maxTokens, it
                                        )
                                    )
                                    slots = mgr.allSlots
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("openai_compatible" to "OpenAI", "gemini_rest" to "Gemini", "anthropic" to "Anthropic").forEach { (id, label) ->
                                FilterChip(
                                    selected = slotProvider.equals(id, ignoreCase = true),
                                    onClick = { slotProvider = id },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        DonzyxTextField(value = slotBaseUrl, onValueChange = { slotBaseUrl = it }, label = "Base URL")
                        DonzyxTextField(value = slotModel, onValueChange = { slotModel = it }, label = "Model ID")
                        DonzyxTextField(
                            value = slotKey,
                            onValueChange = { slotKey = it },
                            label = "API Key (leave blank to use Free Relay)",
                            visualTransformation = PasswordVisualTransformation()
                        )
                        DonzyxButton(
                            text = "Save ${slot.name.substringBefore(" (")}",
                            variant = ButtonVariant.Secondary,
                            onClick = {
                                mgr.saveSlot(
                                    AiSlotManager.AiSlot(
                                        slot.id, slot.name, slot.role, slotProvider,
                                        slotBaseUrl, slotModel, slotKey, lockedTemp, slot.maxTokens, slotEnabled
                                    )
                                )
                                slots = mgr.allSlots
                                onToast("Saved ${slot.name}", false)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
