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
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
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
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ChatMessageEntity
import com.donzyx.ide.core.data.database.CustomApiProviderEntity
import com.donzyx.ide.core.data.database.DiffSnapshotEntity
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.data.datastore.AppSettings
import com.donzyx.ide.core.platform.LocalActivityBridge
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.security.PathSandbox
import com.donzyx.ide.core.storage.ProjectStorageManager
import com.donzyx.ide.core.ui.animations.PulsingStatusDot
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
import com.donzyx.ide.engine.ai.AiAgentOrchestrator
import com.donzyx.ide.engine.ai.AiRequestConfig
import com.donzyx.ide.engine.ai.DiffEngine
import com.donzyx.ide.engine.ai.DiffLineKind
import com.donzyx.ide.engine.ai.ImageAttachment
import com.donzyx.ide.engine.ai.ResolvedTurnConfig
import com.donzyx.ide.engine.builders.ProjectScaffolder
import com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop
import com.donzyx.ide.engine.phonecontrol.PhoneControlForegroundService
import com.donzyx.ide.engine.phonecontrol.PhoneControlOverlayManager
import com.donzyx.ide.features.dashboard.DonzyxBottomNav
import com.donzyx.ide.features.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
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
    val bridge = LocalActivityBridge.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())
    val turnState by container.chatTurnController.state.collectAsState()
    val threadId = turnState.activeThreadId
    val pcRunning by container.phoneControlRunning.collectAsState()
    val pcStatus by container.phoneControlStatus.collectAsState()
    val pcResultEvent by container.phoneControlResultEvent.collectAsState()

    val customProviders by container.database.customApiProviderDao().observeAll().collectAsState(initial = emptyList())
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val allDiffs by container.database.diffSnapshotDao().observeAll().collectAsState(initial = emptyList())

    val isNoProjectSelected = settings.activeProjectId == "__none__"
    val activeProject = remember(allProjects, settings.activeProjectId) {
        if (settings.activeProjectId == "__none__") null
        else allProjects.firstOrNull { it.id == settings.activeProjectId } ?: allProjects.firstOrNull()
    }
    val chatProjectScopeKey = activeProject?.id ?: "__none__"

    val activeThreads by remember(chatProjectScopeKey) {
        container.database.chatDao().observeActiveThreadsForProject(chatProjectScopeKey)
    }.collectAsState(initial = emptyList())

    // Strict per-project (and No Project) AI chat binding: conversations never mix.
    LaunchedEffect(chatProjectScopeKey) {
        val curThreadId = turnState.activeThreadId
        if (curThreadId != null) {
            val thread = container.database.chatDao().getThreadById(curThreadId)
            val threadKey = thread?.projectId ?: "__none__"
            if (thread == null || threadKey != chatProjectScopeKey) {
                container.chatTurnController.startFreshChat()
            }
        }
    }

    LaunchedEffect(chatProjectScopeKey, activeThreads) {
        if (turnState.activeThreadId == null && turnState.isDraft && !turnState.sending && turnState.optimisticMessages.isEmpty()) {
            val matching = activeThreads.firstOrNull { (it.projectId ?: "__none__") == chatProjectScopeKey }
            if (matching != null) {
                container.chatTurnController.openThread(matching.id)
            }
        }
    }

    val threadMatchesProject = remember(threadId, activeThreads, chatProjectScopeKey, turnState.isDraft) {
        when {
            threadId == null -> true
            turnState.isDraft -> true
            activeThreads.any { it.id == threadId && (it.projectId ?: "__none__") == chatProjectScopeKey } -> true
            else -> false
        }
    }

    val messages by remember(threadId, threadMatchesProject) {
        if (threadId != null && threadMatchesProject) container.database.chatDao().observeMessages(threadId)
        else flowOf(emptyList())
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
    var showFolderChooser by remember { mutableStateOf(false) }
    var showFolderTree by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("") }

    var chatMode by remember {
        mutableStateOf(
            container.keystore.getString("donzyx_local_perm_mode")
                ?.takeIf { it in setOf("Request Review", "Default", "Auto", "Turbo") }
                ?: "Turbo"
        )
    }
    var showModeMenu by remember { mutableStateOf(false) }
    val pendingImages = remember { mutableStateListOf<ImageAttachment>() }
    val projectFiles = remember(activeProject, activeProject?.fileCount) {
        activeProject?.let { AiAgentOrchestrator.buildTreeSummary(File(it.rootPath), 30) }.orEmpty()
    }

    // Active provider label shown cleanly in top bar & composer
    val resolvedActiveProvider = remember(customProviders, settings.activeModelId) {
        customProviders.firstOrNull { it.id == settings.activeModelId }
            ?: customProviders.firstOrNull { it.modelId == settings.activeModelId }
            ?: customProviders.firstOrNull { it.enabled }
    }
    val activeProviderLabel = resolvedActiveProvider?.let { "${it.name} (${it.modelId})" }
        ?: "No API Key Configured"

    // Inline Real-Time Streaming Voice Dictation state
    var liveListening by remember { mutableStateOf(false) }
    var liveVoiceStatus by remember { mutableStateOf("") }
    var voiceBaseText by remember { mutableStateOf("") }
    var inlineRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val pendingAiPrompt by container.pendingAiPrompt.collectAsState()
    val pickedChatImage by container.pickedChatImageUri.collectAsState()
    val capturedCamUri by container.capturedCameraUri.collectAsState()
    val micPermEvent by container.micPermissionEvent.collectAsState()
    val voiceTranscriptEvent by container.voiceTranscriptEvent.collectAsState()
    val safTreeUri by container.safTreeUri.collectAsState()

    DisposableEffect(Unit) {
        onDispose {
            liveListening = false
            runCatching { inlineRecognizer?.cancel() }
            runCatching { inlineRecognizer?.destroy() }
            inlineRecognizer = null
        }
    }

    // When user picks an external SAF directory, register/sync it into donzyxideprojects if resolvable
    LaunchedEffect(safTreeUri) {
        val raw = safTreeUri.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val parsed = runCatching { Uri.parse(raw) }.getOrNull() ?: return@LaunchedEffect
        val seg = parsed.lastPathSegment.orEmpty()
        if (seg.contains("primary:")) {
            val rel = seg.substringAfter("primary:").trim('/')
            val externalDir = File(android.os.Environment.getExternalStorageDirectory(), rel)
            if (externalDir.exists() && externalDir.isDirectory) {
                val existing = allProjects.firstOrNull { it.rootPath == externalDir.absolutePath }
                if (existing != null) {
                    container.settingsStore.setActiveProject(existing.id)
                } else {
                    val target = ProjectStorageManager.detectProjectTarget(externalDir)
                    val stack = when (target) {
                        ProjectStorageManager.ProjectTarget.ANDROID_APP -> "APK"
                        ProjectStorageManager.ProjectTarget.PYTHON -> "PYTHON"
                        ProjectStorageManager.ProjectTarget.CPP -> "CPP"
                        else -> "WEB"
                    }
                    val count = withContext(Dispatchers.IO) { ProjectScaffolder.countFiles(externalDir) }
                    val newProj = ProjectEntity(
                        id = "proj-${UUID.nameUUIDFromBytes(externalDir.absolutePath.toByteArray())}",
                        name = externalDir.name,
                        stack = stack,
                        template = "Connected Folder",
                        rootPath = externalDir.absolutePath,
                        entryFile = "",
                        fileCount = count
                    )
                    container.database.projectDao().upsert(newProj)
                    container.settingsStore.setActiveProject(newProj.id)
                    onToast("Connected folder: ${externalDir.name}", false)
                }
            }
        }
    }

    LaunchedEffect(pendingAiPrompt) {
        val incoming = pendingAiPrompt
        if (!incoming.isNullOrBlank()) {
            prompt = incoming
            container.pendingAiPrompt.value = null
        }
    }

    fun stopInlineVoice() {
        liveListening = false
        liveVoiceStatus = ""
        mainHandler.post {
            runCatching { inlineRecognizer?.stopListening() }
            runCatching { inlineRecognizer?.cancel() }
            runCatching { inlineRecognizer?.destroy() }
            inlineRecognizer = null
        }
    }

    fun startInlineVoiceInternal() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            liveListening = false
            bridge.launchSystemVoiceInput()
            return
        }
        mainHandler.post {
            runCatching {
                inlineRecognizer?.cancel()
                inlineRecognizer?.destroy()

                voiceBaseText = prompt.trimEnd()
                val sr = SpeechRecognizer.createSpeechRecognizer(context)

                fun buildSpeechIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                }

                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        liveListening = true
                        liveVoiceStatus = "Listening — words appear live as you speak..."
                    }

                    override fun onBeginningOfSpeech() {
                        liveVoiceStatus = "Transcribing live..."
                    }

                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        liveVoiceStatus = "Finalizing phrase..."
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotEmpty() && liveListening) {
                            prompt = if (voiceBaseText.isEmpty()) partial else "$voiceBaseText $partial"
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val finalPhrase = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (finalPhrase.isNotEmpty()) {
                            val combined = if (voiceBaseText.isEmpty()) finalPhrase else "$voiceBaseText $finalPhrase"
                            prompt = combined
                            voiceBaseText = combined
                        }
                        // Seamlessly chain continuous dictation while liveListening remains true
                        if (liveListening) {
                            mainHandler.postDelayed({
                                if (liveListening && inlineRecognizer === sr) {
                                    runCatching { sr.startListening(buildSpeechIntent()) }
                                        .onFailure { stopInlineVoice() }
                                }
                            }, 150L)
                        }
                    }

                    override fun onError(error: Int) {
                        if (!liveListening) return
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                                // Silence pause — keep listening smoothly while active
                                mainHandler.postDelayed({
                                    if (liveListening && inlineRecognizer === sr) {
                                        runCatching { sr.startListening(buildSpeechIntent()) }
                                            .onFailure { stopInlineVoice() }
                                    }
                                }, 180L)
                            }
                            SpeechRecognizer.ERROR_CLIENT -> {
                                stopInlineVoice()
                                bridge.launchSystemVoiceInput()
                            }
                            else -> {
                                stopInlineVoice()
                                onToast("Voice input stopped (code $error)", false)
                            }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                inlineRecognizer = sr
                liveListening = true
                liveVoiceStatus = "Starting microphone..."
                sr.startListening(buildSpeechIntent())
            }.onFailure {
                stopInlineVoice()
                bridge.launchSystemVoiceInput()
            }
        }
    }

    fun toggleInlineVoice() {
        if (liveListening) {
            stopInlineVoice()
        } else {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startInlineVoiceInternal()
            } else {
                bridge.requestMicPermission()
            }
        }
    }

    LaunchedEffect(micPermEvent) {
        val evt = micPermEvent ?: return@LaunchedEffect
        container.micPermissionEvent.value = null
        if (evt.second) {
            startInlineVoiceInternal()
        } else {
            onToast("Microphone permission required for voice input", true)
        }
    }

    LaunchedEffect(voiceTranscriptEvent) {
        val evt = voiceTranscriptEvent ?: return@LaunchedEffect
        container.voiceTranscriptEvent.value = null
        val spoken = evt.second.trim()
        if (spoken.isNotEmpty()) {
            prompt = if (prompt.isBlank()) spoken else "${prompt.trimEnd()} $spoken"
        }
    }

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
                    scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, out)
                    scaled.recycle()
                    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }.getOrNull()
            }
            if (encoded != null) {
                pendingImages.add(ImageAttachment("image/jpeg", encoded, label))
                onToast("Attached image ($label)", false)
            } else {
                onToast("Could not decode image — try a smaller screenshot", true)
            }
        }
    }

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

    // Post Phone Control completion summary right back into the active AI Chat thread
    LaunchedEffect(pcResultEvent) {
        val evt = pcResultEvent ?: return@LaunchedEffect
        container.phoneControlResultEvent.value = null
        val (_, goal, summary) = evt
        val activeTid = turnState.activeThreadId ?: run {
            val newTid = UUID.randomUUID().toString()
            container.database.chatDao().upsertThread(
                com.donzyx.ide.core.data.database.ChatThreadEntity(
                    id = newTid,
                    projectId = chatProjectScopeKey,
                    title = "Phone: ${goal.take(36)}",
                    modelId = resolvedActiveProvider?.modelId ?: settings.activeModelId
                )
            )
            container.chatTurnController.openThread(newTid)
            newTid
        }
        container.database.chatDao().upsertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                threadId = activeTid,
                role = "assistant",
                content = "**Phone Control Result** — *$goal*\n\n$summary"
            )
        )
    }

    fun openCameraSafe() {
        mainHandler.postDelayed({ bridge.capturePhotoForChat() }, 120L)
    }

    fun openGallerySafe() {
        mainHandler.postDelayed({ bridge.pickImageForChat() }, 120L)
    }

    fun launchPhoneControlGoal(rawGoal: String) {
        val goal = rawGoal.trim()
        if (goal.isEmpty()) {
            onNavigate(Routes.PHONE_CONTROL)
            return
        }
        if (!PhoneControlOverlayManager.canDrawOverlays(context)) {
            onToast("Grant 'Display over other apps' in Phone Control first", true)
            onNavigate(Routes.PHONE_CONTROL)
            return
        }
        if (!container.overlayThemePrefs.isPhoneControlEnabled) {
            container.overlayThemePrefs.setPhoneControlEnabled(true)
        }
        scope.launch {
            val activeTid = turnState.activeThreadId ?: run {
                val newTid = UUID.randomUUID().toString()
                container.database.chatDao().upsertThread(
                    com.donzyx.ide.core.data.database.ChatThreadEntity(
                        id = newTid,
                        projectId = chatProjectScopeKey,
                        title = "Phone: ${goal.take(36)}",
                        modelId = resolvedActiveProvider?.modelId ?: settings.activeModelId
                    )
                )
                container.chatTurnController.openThread(newTid)
                newTid
            }
            container.database.chatDao().upsertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    threadId = activeTid,
                    role = "user",
                    content = goal
                )
            )
        }
        PhoneControlForegroundService.startSession(context, goal)
        onToast("Phone Control executing: $goal", false)
    }

    fun sendMessage(retryText: String? = null) {
        if (liveListening) stopInlineVoice()
        val text = (retryText ?: prompt).trim()
        val imagesSnapshot = if (retryText != null) emptyList() else pendingImages.toList()
        if (text.isEmpty() && imagesSnapshot.isEmpty()) return

        // Automatic Phone Control routing when enabled in Phone Control Settings (no floating icon or Phone button needed)
        val isSlashPhone = text.startsWith("/phone", ignoreCase = true)
        val pcEnabledAuto = container.overlayThemePrefs.isPhoneControlEnabled
        if (isSlashPhone || (pcEnabledAuto && imagesSnapshot.isEmpty() && PhoneControlAgentLoop.isLikelyPhoneCommand(text))) {
            val goal = if (isSlashPhone) text.replaceFirst(Regex("(?i)^/phone\\s*"), "").trim() else text
            if (retryText == null) {
                prompt = ""
                voiceBaseText = ""
            }
            launchPhoneControlGoal(goal)
            return
        }

        if (retryText == null) {
            prompt = ""
            voiceBaseText = ""
            pendingImages.clear()
        }
        val effectiveText = text.ifEmpty { "Describe and analyze the attached image thoroughly." }
        val projectRoot = activeProject?.let { File(it.rootPath) }

        val historyLimit = 12
        val desiredOpenCodeJson = org.json.JSONObject()
            .put("model", resolvedActiveProvider?.modelId ?: settings.activeModelId)
            .put("permissionMode", chatMode)
            .put("project", activeProject?.name.orEmpty())
            .toString(2)

        container.chatTurnController.dispatchPrompt(
            promptText = effectiveText,
            projectId = chatProjectScopeKey,
            modelId = resolvedActiveProvider?.modelId ?: settings.activeModelId,
            imagesCount = imagesSnapshot.size,
            prepareAttachments = { imagesSnapshot },
            syncProvidersAndPermissions = {
                val allCustom = container.database.customApiProviderDao().getAllOnce()
                val customMatch = allCustom.firstOrNull { it.id == settings.activeModelId }
                    ?: allCustom.firstOrNull { it.modelId == settings.activeModelId }
                    ?: allCustom.firstOrNull { it.enabled }
                    ?: allCustom.firstOrNull()
                    ?: throw IllegalStateException("No AI API key configured yet. Tap the Key icon at the top right to add your Gemini, OpenRouter, OpenAI, Groq, or Claude API key.")

                val apiKey = container.keystore.getApiKey(customMatch.id)?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Missing API key for '${customMatch.name}'. Tap the Key icon to paste your API key.")

                val systemPrompt = AiAgentOrchestrator.buildDeepThinkingSystemPrompt(
                    projectName = activeProject?.name,
                    stack = activeProject?.stack,
                    projectRoot = projectRoot,
                    entryFile = activeProject?.entryFile,
                    userPrompt = effectiveText
                )

                ResolvedTurnConfig(
                    endpoint = customMatch.baseUrl,
                    modelId = customMatch.modelId,
                    apiKey = apiKey,
                    protocol = customMatch.protocol,
                    systemPrompt = systemPrompt,
                    temperature = 0.45
                )
            },
            historyProvider = { realThreadId ->
                val rawHist = container.database.chatDao().getMessagesOnce(realThreadId)
                    .takeLast(historyLimit)
                    .map { (if (it.role == "assistant") "assistant" else "user") to it.content }
                if (rawHist.isEmpty()) listOf("user" to effectiveText) else rawHist
            },
            desiredOpenCodeJson = desiredOpenCodeJson,
            executeStream = { cfg, history, imgs, onToken ->
                container.aiRouter.sendChat(
                    config = AiRequestConfig(
                        endpoint = cfg.endpoint,
                        modelId = cfg.modelId,
                        apiKey = cfg.apiKey,
                        protocol = cfg.protocol,
                        systemPrompt = cfg.systemPrompt,
                        temperature = cfg.temperature,
                        maxTokens = 12288
                    ),
                    history = history,
                    images = imgs,
                    onStreamToken = onToken
                )
            },
            onCompleted = { realThreadId, reply, rawStream ->
                val rawReply = reply.content.ifBlank { rawStream }
                var pendingDiffCount = 0
                var appliedFileCount = 0
                val writtenPaths = mutableListOf<String>()

                if (activeProject != null && projectRoot != null) {
                    projectRoot.mkdirs()

                    // 1. Multi-file <file_edit path="...">...</file_edit> handler
                    val fileEdits = AiAgentOrchestrator.extractAllFileEdits(rawReply)
                    for (edit in fileEdits) {
                        runCatching {
                            val targetFile = PathSandbox.resolveSafe(projectRoot, edit.path)
                            val original = if (targetFile.exists()) targetFile.readText(Charsets.UTF_8) else ""
                            if (chatMode == "Turbo" || chatMode == "Auto") {
                                val writeRes = AiAgentOrchestrator.applyFileWrite(projectRoot, edit.path, edit.code)
                                writeRes.onSuccess { count ->
                                    appliedFileCount++
                                    writtenPaths.add(edit.path)
                                    container.database.diffSnapshotDao().upsert(
                                        DiffSnapshotEntity(
                                            id = UUID.randomUUID().toString(),
                                            projectId = activeProject.id,
                                            filePath = edit.path,
                                            originalContent = original,
                                            proposedContent = edit.code,
                                            status = "APPLIED",
                                            summary = edit.summary
                                        )
                                    )
                                    val updatedEntry = AiAgentOrchestrator.pickBestEntryFile(activeProject.entryFile, writtenPaths)
                                    container.database.projectDao().upsert(
                                        activeProject.copy(
                                            fileCount = count,
                                            entryFile = updatedEntry,
                                            lastOpenedMs = System.currentTimeMillis()
                                        )
                                    )
                                }
                            } else {
                                container.database.diffSnapshotDao().upsert(
                                    DiffSnapshotEntity(
                                        id = UUID.randomUUID().toString(),
                                        projectId = activeProject.id,
                                        filePath = edit.path,
                                        originalContent = original,
                                        proposedContent = edit.code,
                                        status = "PENDING",
                                        summary = edit.summary
                                    )
                                )
                                pendingDiffCount++
                            }
                        }
                    }

                    // 2. Fallback support for ```donzyx_tool``` blocks if emitted
                    val calls = AiAgentOrchestrator.parseToolCalls(rawReply)
                    if (fileEdits.isEmpty() && calls.isNotEmpty()) {
                        for (call in calls) {
                            if (call.tool == "write_file") {
                                runCatching {
                                    val targetFile = PathSandbox.resolveSafe(projectRoot, call.path)
                                    val original = if (targetFile.exists()) targetFile.readText(Charsets.UTF_8) else ""
                                    if (chatMode == "Turbo" || chatMode == "Auto") {
                                        AiAgentOrchestrator.applyFileWrite(projectRoot, call.path, call.content).onSuccess { count ->
                                            appliedFileCount++
                                            writtenPaths.add(call.path)
                                            val updatedEntry = AiAgentOrchestrator.pickBestEntryFile(activeProject.entryFile, writtenPaths)
                                            container.database.projectDao().upsert(
                                                activeProject.copy(fileCount = count, entryFile = updatedEntry, lastOpenedMs = System.currentTimeMillis())
                                            )
                                        }
                                    } else {
                                        container.database.diffSnapshotDao().upsert(
                                            DiffSnapshotEntity(
                                                id = UUID.randomUUID().toString(),
                                                projectId = activeProject.id,
                                                filePath = call.path,
                                                originalContent = original,
                                                proposedContent = call.content,
                                                status = "PENDING",
                                                summary = call.summary
                                            )
                                        )
                                        pendingDiffCount++
                                    }
                                }
                            }
                        }
                    }
                }

                container.database.chatDao().upsertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        threadId = realThreadId,
                        role = "assistant",
                        content = rawReply,
                        thinking = reply.thinking,
                        generatedFilesCsv = writtenPaths.joinToString(",")
                    )
                )

                if (appliedFileCount > 0) {
                    onToast("Saved $appliedFileCount file(s) to ${activeProject?.name}", false)
                } else if (pendingDiffCount > 0) {
                    onToast("Proposed $pendingDiffCount file edit(s) below", false)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "Donzyx AI",
            subtitle = activeProviderLabel,
            actions = {
                IconButton(onClick = { showThreadsDialog = true }) {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = "Project Chats", tint = c.textSecondary)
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
                IconButton(onClick = { onNavigate(Routes.API_KEYS) }) {
                    Icon(
                        Icons.Rounded.Key,
                        contentDescription = "API Keys",
                        tint = if (resolvedActiveProvider != null) c.textSecondary else c.warning
                    )
                }
            }
        )

        // Clean Connected Folder Strip + Toggleable Live Folder Structure Tree
        Surface(
            color = c.surface,
            border = BorderStroke(1.dp, c.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            if (activeProject != null) showFolderTree = !showFolderTree
                            else showFolderChooser = true
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (activeProject != null) c.success else c.warning)
                    )
                    Icon(
                        Icons.Rounded.Folder,
                        contentDescription = "Toggle folder tree",
                        tint = if (showFolderTree) c.accent else c.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = when {
                            activeProject != null -> "${activeProject.name}  •  ${projectFiles.size} file${if (projectFiles.size == 1) "" else "s"}"
                            isNoProjectSelected -> "No Project  •  General Chat"
                            else -> "No folder connected — tap to choose"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    if (activeProject != null) {
                        Text(
                            text = if (showFolderTree) "Hide Tree ▴" else "Tree ▾",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.info
                        )
                    }
                }
                Text(
                    text = "Choose Folder",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = c.accent,
                    modifier = Modifier
                        .clickable { showFolderChooser = true }
                        .padding(start = 6.dp)
                )
            }
        }

        if (showFolderTree && activeProject != null) {
            WorkspaceFolderTreePanel(
                projectName = activeProject.name,
                filePaths = projectFiles,
                onInsertMention = { rel ->
                    prompt = if (prompt.isBlank() || prompt.endsWith(" ")) "$prompt@$rel " else "$prompt @$rel "
                    showFolderTree = false
                    onToast("Referenced @$rel", false)
                },
                onOpenFile = { rel ->
                    showFolderTree = false
                    onNavigate(Routes.editor(activeProject.id, rel))
                },
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 6.dp)
            )
        }

        // Pending Diff Approvals (when permission mode is Default or Request Review)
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
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = c.surface,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Proposed edit: ${snap.filePath}", style = MaterialTheme.typography.labelLarge, color = c.textPrimary)
                                if (snap.summary.isNotBlank()) {
                                    Text(snap.summary, style = MaterialTheme.typography.labelSmall, color = c.textSecondary, maxLines = 1)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = c.background,
                                border = BorderStroke(1.dp, c.border),
                                modifier = Modifier.clickable { onNavigate(Routes.diffViewer(snap.id)) }
                            ) {
                                Text("View Diff", style = MaterialTheme.typography.labelMedium, color = c.textPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = c.accent,
                                modifier = Modifier.clickable {
                                    if (proj != null) {
                                        scope.launch {
                                            val res = withContext(Dispatchers.IO) {
                                                AiAgentOrchestrator.applyFileWrite(File(proj.rootPath), snap.filePath, snap.proposedContent)
                                            }
                                            res.onSuccess { count ->
                                                container.database.diffSnapshotDao().updateStatus(snap.id, "APPLIED")
                                                container.database.projectDao().upsert(proj.copy(fileCount = count, lastOpenedMs = System.currentTimeMillis()))
                                                onToast("Applied ${snap.filePath}", false)
                                            }.onFailure { err ->
                                                onToast("Apply failed: ${err.message}", true)
                                            }
                                        }
                                    }
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Text("Apply Edit", style = MaterialTheme.typography.labelMedium, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }

        errorBanner?.let {
            DonzyxErrorBanner(
                message = "AI Request Error",
                detail = it,
                retryLabel = if (!turnState.lastFailedPrompt.isNullOrBlank() && resolvedActiveProvider != null) "Retry" else "Configure API Key",
                onRetry = {
                    val retry = turnState.lastFailedPrompt
                    if (!retry.isNullOrBlank() && resolvedActiveProvider != null) sendMessage(retry)
                    else onNavigate(Routes.API_KEYS)
                },
                modifier = Modifier.padding(horizontal = DonzyxSpacing.md, vertical = 6.dp)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = DonzyxSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md),
            contentPadding = PaddingValues(vertical = DonzyxSpacing.md)
        ) {
            if (displayMessages.isEmpty() && !sending) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = c.surface,
                        border = BorderStroke(1.dp, c.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(DonzyxSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent)
                                Text(
                                    text = if (activeProject != null) "AI Workspace • ${activeProject.name}" else "Donzyx AI",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = c.textPrimary
                                )
                            }
                            Text(
                                text = if (resolvedActiveProvider != null) {
                                    "Deep Thinking is active using ${resolvedActiveProvider.name}. Describe what you want to build, debug, or refactor — Donzyx AI thinks through the architecture first and generates complete files directly inside your connected folder."
                                } else {
                                    "Add your API key (Google Gemini, OpenRouter, DeepSeek, OpenAI, Groq, or Anthropic Claude) to unlock Deep Thinking and automatic multi-file project generation."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (resolvedActiveProvider == null) {
                                    DonzyxButton("Add API Key", leadingIcon = Icons.Rounded.Key, onClick = { onNavigate(Routes.API_KEYS) })
                                } else {
                                    DonzyxButton("Switch Model", variant = ButtonVariant.Secondary, onClick = { showModelSheet = true })
                                }
                                DonzyxButton("Choose Folder", variant = ButtonVariant.Secondary, leadingIcon = Icons.Rounded.FolderOpen, onClick = { showFolderChooser = true })
                            }
                        }
                    }
                }
            }

            items(displayMessages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isUser) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = c.surface,
                            border = BorderStroke(1.dp, c.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                                Text(msg.content, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = c.accent,
                                    modifier = Modifier.size(34.dp).clickable(enabled = !sending) { sendMessage(msg.content) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Resend", tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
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
                                    onToast("Loaded prompt into composer", false)
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = c.textSecondary, modifier = Modifier.size(11.dp))
                                    Text("Edit", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = c.surface,
                                border = BorderStroke(1.dp, c.borderSubtle),
                                modifier = Modifier.clickable(enabled = !sending) { sendMessage(msg.content) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Retry", tint = if (sending) c.textMuted else c.accent, modifier = Modifier.size(11.dp))
                                    Text("Retry", style = MaterialTheme.typography.labelSmall, color = if (sending) c.textMuted else c.accent)
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Donzyx AI • ${resolvedActiveProvider?.modelId ?: settings.activeModelName}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = c.accent
                                )
                                if (msg.generatedFilesCsv.isNotBlank()) {
                                    val count = msg.generatedFilesCsv.split(",").count { it.isNotBlank() }
                                    DonzyxBadge("$count file${if (count == 1) "" else "s"} saved", color = c.success)
                                }
                            }
                            FormattedAiMessage(
                                rawContent = msg.content,
                                externalThinking = msg.thinking,
                                onToast = onToast
                            )
                            val savedFiles = remember(msg.generatedFilesCsv) {
                                msg.generatedFilesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            }
                            if (savedFiles.isNotEmpty() && activeProject != null) {
                                AntigravityFileChangesCard(
                                    filePaths = savedFiles,
                                    onOpenFile = { rel -> onNavigate(Routes.editor(activeProject.id, rel)) }
                                )
                            }
                        }
                    }
                }
            }

            if (sending) {
                item {
                    val phase = turnState.phaseLabel.lowercase()
                    val activeStep = when {
                        streamingText.contains("</thinking>", true) || streamingText.contains("</think>", true) -> 2
                        streamingText.isNotBlank() || phase.contains("stream") || phase.contains("think") -> 1
                        else -> 0
                    }
                    val streamHasOwnTaskUi = streamingText.contains("[TASK_BOX]", true) || streamingText.contains("[STATUS]", true)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!streamHasOwnTaskUi) {
                            TaskChecklistCard(
                                title = if (activeProject != null) "Donzyx AI • ${activeProject.name}" else "Donzyx AI • Working",
                                steps = listOf(
                                    if (activeProject != null) "Inspect ${activeProject.name} (${projectFiles.size} files)" else "Analyze prompt",
                                    "Deep reasoning & architecture planning",
                                    "Stream response & workspace edits"
                                ),
                                activeStepIndex = activeStep,
                                statusDetail = turnState.phaseLabel.ifBlank { "Thinking..." }
                            )
                        }
                        if (streamingText.isNotBlank()) {
                            FormattedAiMessage(rawContent = streamingText, onToast = onToast)
                        }
                    }
                }
            }
        }

        // Live Phone Control progress bar synced inside AI Chat
        if (pcRunning) {
            Surface(
                color = c.info.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, c.info.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    PulsingStatusDot(color = c.info, size = 8.dp)
                    Text(
                        text = pcStatus.ifBlank { "Phone Control active..." },
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Text(
                        text = "Stop",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.error,
                        modifier = Modifier.clickable {
                            PhoneControlForegroundService.stopSession(context)
                            onToast("Stopped Phone Control", false)
                        }
                    )
                }
            }
        }

        // Live inline voice status banner when microphone is actively transcribing
        if (liveListening) {
            Surface(
                color = c.error.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, c.error.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    PulsingStatusDot(color = c.error, size = 8.dp)
                    Text(
                        text = liveVoiceStatus.ifBlank { "Listening — speak naturally..." },
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.error,
                        modifier = Modifier.clickable { stopInlineVoice() }
                    )
                }
            }
        }

        if (pendingImages.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pendingImages.forEachIndexed { idx, img ->
                    DonzyxBadge("${img.label} #${idx + 1}", color = c.info)
                }
                TextButton(onClick = { pendingImages.clear() }) {
                    Text("Clear", color = c.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Live @ file mentions and / quick action chips
        val showMentions = prompt.endsWith("@") || (prompt.contains("@") && prompt.substringAfterLast('@').none { it.isWhitespace() })
        val showActions = prompt.startsWith("/") && !prompt.contains(' ')
        if (showMentions && projectFiles.isNotEmpty()) {
            val query = prompt.substringAfterLast('@').lowercase()
            val matches = projectFiles.filter { query.isEmpty() || it.lowercase().contains(query) }.take(8)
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
                listOf("/phone ", "/architect ", "/explain ", "/fix ", "/refactor ", "/test ").forEach { act ->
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

        // Sleek Composer Box
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (c.isDark) Color(0xFF13151B) else c.surface,
            border = BorderStroke(
                1.dp,
                if (liveListening) c.error.copy(alpha = 0.7f) else if (c.isDark) Color(0xFF282C38) else c.border
            ),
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
                            if (liveListening) "Speak now — words stream here live..."
                            else "Ask anything, @ to mention files, / for actions",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (liveListening) c.error else c.textMuted
                        )
                    }
                    BasicTextField(
                        value = prompt,
                        onValueChange = {
                            prompt = it
                            if (liveListening) voiceBaseText = it
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.textPrimary),
                        cursorBrush = Brush.linearGradient(listOf(c.accent, c.info)),
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { showAttachSheet = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Attach or Choose Folder", tint = c.textSecondary, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (customProviders.isEmpty()) onNavigate(Routes.API_KEYS) else showModelSheet = true
                            }
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.info, modifier = Modifier.size(15.dp))
                        Text(
                            text = (resolvedActiveProvider?.name ?: "Add API Key").take(18),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (resolvedActiveProvider != null) c.textPrimary else c.warning,
                            maxLines = 1
                        )
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Select Model", tint = c.textSecondary, modifier = Modifier.size(16.dp))
                    }

                    Spacer(Modifier.weight(1f))

                    // File write mode selector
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
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                        ) {
                            Icon(chipIcon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(14.dp))
                            Text(chipLabel, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Write Mode", tint = c.textSecondary, modifier = Modifier.size(14.dp))
                        }
                        DropdownMenu(
                            expanded = showModeMenu,
                            onDismissRequest = { showModeMenu = false },
                            containerColor = if (c.isDark) Color(0xFF16181F) else c.surface,
                            modifier = Modifier.width(285.dp)
                        ) {
                            val modes = listOf(
                                Triple("Request Review", "Queue every file edit for manual diff review.", Icons.Rounded.Visibility),
                                Triple("Default", "Show View Diff / Apply Edit card before writing.", Icons.Rounded.Lock),
                                Triple("Auto", "Automatically write generated files to connected folder.", Icons.Rounded.Shield),
                                Triple("Turbo", "Auto-create & update all project files immediately.", Icons.Rounded.Security)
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
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                        ) {
                                            Icon(icon, contentDescription = null, tint = if (selected) c.accent else c.textSecondary, modifier = Modifier.size(18.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(mode, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                                Text(desc, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                            }
                                            if (selected) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Inline Live Voice Microphone toggle
                    IconButton(
                        onClick = ::toggleInlineVoice,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (liveListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (liveListening) "Stop Dictation" else "Live Voice Input",
                            tint = if (liveListening) c.error else c.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))

                    val hasContent = prompt.isNotBlank() || pendingImages.isNotEmpty()
                    Surface(
                        shape = CircleShape,
                        color = when {
                            sending -> c.error
                            hasContent -> c.accent
                            liveListening -> c.error
                            else -> if (c.isDark) Color.White else c.textPrimary
                        },
                        modifier = Modifier
                            .size(38.dp)
                            .clickable {
                                when {
                                    sending -> container.chatTurnController.stopActiveTurn()
                                    hasContent -> sendMessage()
                                    else -> toggleInlineVoice()
                                }
                            }
                    ) {
                        val fg = if (!sending && !hasContent && !liveListening && c.isDark) Color(0xFF0A0E17) else Color.White
                        Box(contentAlignment = Alignment.Center) {
                            Crossfade(targetState = if (sending) 2 else if (hasContent) 1 else 0, label = "composer_cta") { state ->
                                when (state) {
                                    2 -> Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = Color.White, modifier = Modifier.size(18.dp))
                                    1 -> Icon(Icons.Rounded.ArrowUpward, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(19.dp))
                                    else -> Icon(
                                        if (liveListening) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                                        contentDescription = "Voice",
                                        tint = fg,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        DonzyxBottomNav(currentRoute = Routes.AI_CHAT, onNavigate = onNavigate)
    }

    // '+' Sheet with Choose Folder first!
    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }, containerColor = c.surface) {
            Column(modifier = Modifier.padding(DonzyxSpacing.lg), verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)) {
                Text("Add to Chat", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = c.textPrimary)
                val tiles = listOf(
                    Triple("Choose Folder", "Project or No Project", Icons.Rounded.FolderOpen to c.accent),
                    Triple("Phone Control", "Control any app on phone", Icons.Rounded.GraphicEq to Color(0xFF06B6D4)),
                    Triple("Project Files", "Browse connected files", Icons.Rounded.Code to c.info),
                    Triple("Upload Image", "Screenshot or wireframe", Icons.Rounded.Image to Color(0xFF60A5FA)),
                    Triple("Take Photo", "Camera capture", Icons.Rounded.CameraAlt to Color(0xFF34D399)),
                    Triple("Live Voice", "Speak into composer", Icons.Rounded.Mic to Color(0xFFF59E0B)),
                    Triple("MCP Servers", "Configure tool servers", Icons.Rounded.Extension to Color(0xFFA78BFA))
                )
                tiles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.md), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (title, sub, pair) ->
                            DonzyxCard(
                                modifier = Modifier.weight(1f),
                                borderColor = c.borderSubtle,
                                onClick = {
                                    showAttachSheet = false
                                    when (title) {
                                        "Choose Folder" -> showFolderChooser = true
                                        "Phone Control" -> onNavigate(Routes.PHONE_CONTROL)
                                        "Project Files" -> onNavigate(Routes.explorer(activeProject?.id ?: "active"))
                                        "Upload Image" -> openGallerySafe()
                                        "Take Photo" -> openCameraSafe()
                                        "Live Voice" -> toggleInlineVoice()
                                        "MCP Servers" -> onNavigate(Routes.MCP_SERVERS)
                                    }
                                }
                            ) {
                                Icon(pair.first, contentDescription = null, tint = pair.second, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text(sub, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(DonzyxSpacing.md))
            }
        }
    }

    // Choose Folder Dialog (Select existing folder, create new folder inline, or pick external folder via SAF)
    if (showFolderChooser) {
        AlertDialog(
            onDismissRequest = { showFolderChooser = false },
            title = { Text("Choose Project Folder") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DonzyxTextField(
                            value = newFolderName,
                            onValueChange = { newFolderName = it },
                            label = "New Folder Name",
                            placeholder = "my-new-project",
                            modifier = Modifier.weight(1f)
                        )
                        DonzyxButton(
                            text = "Create",
                            leadingIcon = Icons.Rounded.CreateNewFolder,
                            enabled = newFolderName.isNotBlank(),
                            onClick = {
                                val slug = ProjectStorageManager.sanitizeFolderName(newFolderName)
                                if (slug.isNotEmpty()) {
                                    scope.launch {
                                        val dir = withContext(Dispatchers.IO) {
                                            container.projectStorageManager.ensureRootDirectoryExists(context)
                                            File(container.projectStorageManager.rootProjectsDir, slug).apply { mkdirs() }
                                        }
                                        val pid = "proj-${System.currentTimeMillis()}"
                                        val entity = ProjectEntity(
                                            id = pid,
                                            name = newFolderName.trim(),
                                            stack = "WEB",
                                            template = "AI Custom",
                                            rootPath = dir.absolutePath,
                                            entryFile = "",
                                            fileCount = 0
                                        )
                                        container.database.projectDao().upsert(entity)
                                        container.settingsStore.setActiveProject(pid)
                                        container.chatTurnController.startFreshChat()
                                        newFolderName = ""
                                        showFolderChooser = false
                                        onToast("Connected new folder: ${dir.name}", false)
                                    }
                                }
                            }
                        )
                    }

                    DonzyxButton(
                        text = "Browse Phone Storage Folder...",
                        leadingIcon = Icons.Rounded.FolderOpen,
                        variant = ButtonVariant.Secondary,
                        onClick = {
                            showFolderChooser = false
                            bridge.pickProjectTreeFolder()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider(color = c.borderSubtle)

                    // No Project (General AI Chat) option
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                container.chatTurnController.startFreshChat()
                                showFolderTree = false
                                scope.launch { container.settingsStore.setActiveProject("__none__") }
                                showFolderChooser = false
                                onToast("Switched to No Project (General Chat)", false)
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                    ) {
                        RadioButton(selected = activeProject == null, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("No Project (General Chat)", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text("Chat freely without connecting a folder", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                        }
                    }

                    if (allProjects.isEmpty()) {
                        Text(
                            "No project folders in Phone Storage/donzyxideprojects yet. Create one above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    } else {
                        allProjects.forEach { p ->
                            val isSel = p.id == activeProject?.id
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        container.chatTurnController.startFreshChat()
                                        showFolderTree = false
                                        scope.launch { container.settingsStore.setActiveProject(p.id) }
                                        showFolderChooser = false
                                        onToast("Switched to ${p.name} (separate chat)", false)
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                            ) {
                                RadioButton(selected = isSel, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                    Text("${p.fileCount} files • donzyxideprojects/${File(p.rootPath).name}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderChooser = false }) { Text("Close") }
            }
        )
    }

    // Per-project Chat Threads Dialog
    if (showThreadsDialog) {
        AlertDialog(
            onDismissRequest = { showThreadsDialog = false },
            title = { Text("${activeProject?.name ?: "General Chat"} Chats (${activeThreads.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (activeThreads.isEmpty()) {
                        Text("No saved chats for this project yet.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    } else {
                        activeThreads.take(20).forEach { t ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        container.chatTurnController.openThread(t.id)
                                        showThreadsDialog = false
                                    }
                                    .padding(vertical = 6.dp)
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
                }) { Text("Archived Chats") }
            },
            dismissButton = {
                TextButton(onClick = { showThreadsDialog = false }) { Text("Close") }
            }
        )
    }

    if (showModelSheet) {
        ModalBottomSheet(onDismissRequest = { showModelSheet = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
            ) {
                Text("Select AI Provider", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = c.textPrimary)
                customProviders.forEach { p ->
                    val selected = p.id == resolvedActiveProvider?.id
                    DonzyxCard(
                        highlighted = selected,
                        onClick = {
                            scope.launch { container.settingsStore.setActiveModel(p.id, p.name) }
                            showModelSheet = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    scope.launch { container.settingsStore.setActiveModel(p.id, p.name) }
                                    showModelSheet = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = c.accent)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text("${p.protocol} • ${p.modelId}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(DonzyxSpacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                    DonzyxButton("Manage API Keys", variant = ButtonVariant.Secondary, onClick = {
                        showModelSheet = false
                        onNavigate(Routes.API_KEYS)
                    }, modifier = Modifier.weight(1f))
                    DonzyxButton("Close", onClick = { showModelSheet = false }, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(DonzyxSpacing.md))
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
                    Text("Switch AI Chat mode to Default or Review to inspect unified diffs before applying file edits.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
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
                        DonzyxButton("Revert Edit", variant = ButtonVariant.Destructive, onClick = {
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
    var baseTranscript by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val bridge = LocalActivityBridge.current
    val micPermEvent by container.micPermissionEvent.collectAsState()
    val voiceTranscriptEvent by container.voiceTranscriptEvent.collectAsState()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(Unit) {
        onDispose {
            listening = false
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    fun startSpeechInternal() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            bridge.launchSystemVoiceInput()
            return
        }
        mainHandler.post {
            runCatching {
                recognizer?.cancel()
                recognizer?.destroy()
                baseTranscript = transcript.trimEnd()
                val sr = SpeechRecognizer.createSpeechRecognizer(context)

                fun buildIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                }

                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                        statusText = "Listening live..."
                    }
                    override fun onBeginningOfSpeech() { statusText = "Detecting words..." }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { statusText = "Updating..." }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val p = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                        if (p.isNotEmpty()) {
                            transcript = if (baseTranscript.isEmpty()) p else "$baseTranscript $p"
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        val r = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                        if (r.isNotEmpty()) {
                            val combined = if (baseTranscript.isEmpty()) r else "$baseTranscript $r"
                            transcript = combined
                            baseTranscript = combined
                        }
                        if (listening) {
                            mainHandler.postDelayed({
                                if (listening && recognizer === sr) runCatching { sr.startListening(buildIntent()) }
                            }, 160L)
                        }
                    }
                    override fun onError(error: Int) {
                        if (!listening) return
                        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            mainHandler.postDelayed({
                                if (listening && recognizer === sr) runCatching { sr.startListening(buildIntent()) }
                            }, 180L)
                        } else {
                            listening = false
                            statusText = "Ready"
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                recognizer = sr
                listening = true
                sr.startListening(buildIntent())
            }.onFailure {
                listening = false
                bridge.launchSystemVoiceInput()
            }
        }
    }

    LaunchedEffect(micPermEvent) {
        val evt = micPermEvent ?: return@LaunchedEffect
        container.micPermissionEvent.value = null
        if (evt.second) startSpeechInternal()
        else onToast("Microphone permission denied", true)
    }

    LaunchedEffect(voiceTranscriptEvent) {
        val evt = voiceTranscriptEvent ?: return@LaunchedEffect
        container.voiceTranscriptEvent.value = null
        transcript = if (transcript.isBlank()) evt.second else "$transcript ${evt.second}"
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background), horizontalAlignment = Alignment.CenterHorizontally) {
        DonzyxTopBar(title = "Voice Coding Mode", subtitle = settings.activeModelName, onBack = onBack)
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(156.dp)
                .clip(CircleShape)
                .border(2.dp, c.accent, CircleShape)
                .background(c.surface),
            contentAlignment = Alignment.Center
        ) { DonzyxLogoMark(size = 72.dp) }
        Spacer(Modifier.height(DonzyxSpacing.md))
        Text(statusText, style = MaterialTheme.typography.headlineSmall, color = c.info)
        Spacer(Modifier.height(DonzyxSpacing.md))
        VoiceWaveformCanvas(isActive = listening && !muted, modifier = Modifier.fillMaxWidth().height(88.dp).padding(horizontal = DonzyxSpacing.lg))
        Spacer(Modifier.height(DonzyxSpacing.md))
        DonzyxCard(modifier = Modifier.fillMaxWidth().padding(horizontal = DonzyxSpacing.lg)) {
            Text(
                text = transcript.ifBlank { "Tap the microphone below — words stream here live while you speak." },
                style = MaterialTheme.typography.bodyMedium.copy(fontStyle = if (transcript.isBlank()) FontStyle.Italic else FontStyle.Normal),
                color = if (transcript.isBlank()) c.textSecondary else c.textPrimary
            )
            if (transcript.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DonzyxButton(
                        text = "Clear",
                        variant = ButtonVariant.Secondary,
                        onClick = { transcript = ""; baseTranscript = "" }
                    )
                    DonzyxButton(
                        text = "Send to AI Chat",
                        onClick = {
                            container.pendingAiPrompt.value = transcript
                            onBack()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(Modifier.height(DonzyxSpacing.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = c.surfaceElevated, border = BorderStroke(1.dp, c.border), modifier = Modifier.size(52.dp).clickable { muted = !muted }) {
                Box(contentAlignment = Alignment.Center) { Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", tint = c.textPrimary) }
            }
            Surface(shape = CircleShape, color = if (listening) c.error else c.accent, modifier = Modifier.size(64.dp).clickable {
                if (listening) {
                    listening = false
                    statusText = "Ready"
                    runCatching { recognizer?.stopListening() }
                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    startSpeechInternal()
                } else {
                    bridge.requestMicPermission()
                }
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
    val settings by container.settingsStore.settings.collectAsState(initial = AppSettings())

    var showDialog by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("Google Gemini") }
    var baseUrl by remember { mutableStateOf("https://generativelanguage.googleapis.com") }
    var modelId by remember { mutableStateOf("gemini-3.5-flash-lite") }
    var protocol by remember { mutableStateOf("GEMINI_REST") }
    var apiKeyInput by remember { mutableStateOf("") }

    var githubPat by remember { mutableStateOf(container.keystore.getString(KeystoreManager.KEY_GITHUB_TOKEN).orEmpty()) }
    var testingId by remember { mutableStateOf<String?>(null) }

    fun openAddPreset(pName: String, pUrl: String, pModel: String, pProto: String) {
        editingId = null
        name = pName
        baseUrl = pUrl
        modelId = pModel
        protocol = pProto
        apiKeyInput = ""
        showDialog = true
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "API Keys & Git Token",
            subtitle = "Encrypted via Android Keystore (AES-256-GCM)",
            onBack = onBack,
            actions = {
                IconButton(onClick = { openAddPreset("Custom Provider", "https://openrouter.ai/api/v1", "deepseek/deepseek-chat", "OPENAI_COMPAT") }) {
                    Icon(Icons.Rounded.Add, "Add Provider", tint = c.accent)
                }
            }
        )
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(DonzyxSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DonzyxSpacing.md)
        ) {
            Text("Quick Add Provider Presets", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    listOf("Google Gemini", "https://generativelanguage.googleapis.com", "gemini-3.5-flash-lite", "GEMINI_REST"),
                    listOf("DeepSeek R1 (OpenRouter)", "https://openrouter.ai/api/v1", "deepseek/deepseek-r1", "OPENAI_COMPAT"),
                    listOf("DeepSeek V3 (OpenRouter)", "https://openrouter.ai/api/v1", "deepseek/deepseek-chat", "OPENAI_COMPAT"),
                    listOf("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", "OPENAI_COMPAT"),
                    listOf("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", "OPENAI_COMPAT"),
                    listOf("Anthropic Claude", "https://api.anthropic.com", "claude-3-7-sonnet-latest", "ANTHROPIC")
                ).forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = { openAddPreset(preset[0], preset[1], preset[2], preset[3]) },
                        label = { Text(preset[0]) }
                    )
                }
            }

            if (providers.isEmpty()) {
                DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No AI API Keys Saved Yet", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Tap any preset chip above (or the + button) and paste your API key. Your newly saved provider becomes active in AI Chat immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary
                    )
                }
            }

            providers.forEach { p ->
                val isActive = p.id == settings.activeModelId || p.modelId == settings.activeModelId
                val hasKey = remember(p.id, showDialog) { !container.keystore.getApiKey(p.id).isNullOrBlank() }
                DonzyxCard(
                    modifier = Modifier.fillMaxWidth(),
                    highlighted = isActive
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                if (isActive) DonzyxBadge("ACTIVE", color = c.success)
                                if (!hasKey) DonzyxBadge("KEY MISSING", color = c.error)
                            }
                            Text("${p.protocol} • ${p.modelId}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Text(
                                "Status: ${p.lastTestStatus}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (p.lastTestStatus.startsWith("HTTP 2")) c.success else c.textMuted
                            )
                        }
                        IconButton(onClick = {
                            editingId = p.id
                            name = p.name
                            baseUrl = p.baseUrl
                            modelId = p.modelId
                            protocol = p.protocol
                            apiKeyInput = container.keystore.getApiKey(p.id).orEmpty()
                            showDialog = true
                        }) {
                            Icon(Icons.Rounded.Edit, "Edit", tint = c.textSecondary)
                        }
                        IconButton(onClick = { scope.launch { container.database.customApiProviderDao().deleteById(p.id) } }) {
                            Icon(Icons.Rounded.Delete, "Delete", tint = c.error)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DonzyxButton(
                            text = "Test Key",
                            variant = ButtonVariant.Secondary,
                            loading = testingId == p.id,
                            onClick = {
                                testingId = p.id
                                scope.launch {
                                    val res = container.aiRouter.testConnection(
                                        AiRequestConfig(p.baseUrl, p.modelId, container.keystore.getApiKey(p.id), p.protocol)
                                    )
                                    val status = res.getOrElse { "Failed: ${it.message?.take(90)}" }
                                    container.database.customApiProviderDao().upsert(p.copy(lastTestStatus = status))
                                    testingId = null
                                    onToast(status, res.isFailure)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DonzyxButton(
                            text = if (isActive) "Active" else "Set Active",
                            enabled = !isActive,
                            onClick = {
                                scope.launch { container.settingsStore.setActiveModel(p.id, p.name) }
                                onToast("Active AI provider: ${p.name}", false)
                            }
                        )
                    }
                }
            }

            DonzyxCard(modifier = Modifier.fillMaxWidth()) {
                Text("GitHub Personal Access Token", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Used for Git Pull / Push authentication and GitHub Actions APK Cloud Builds.", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                DonzyxTextField(value = githubPat, onValueChange = { githubPat = it }, label = "GitHub PAT (ghp_...)", visualTransformation = PasswordVisualTransformation())
                Spacer(Modifier.height(8.dp))
                DonzyxButton("Save GitHub Token", variant = ButtonVariant.Secondary, onClick = {
                    container.keystore.putString(KeystoreManager.KEY_GITHUB_TOKEN, githubPat.trim())
                    onToast("GitHub token saved encrypted", false)
                })
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingId == null) "Add AI Provider" else "Edit AI Provider") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("OPENAI_COMPAT", "GEMINI_REST", "ANTHROPIC").forEach { proto ->
                            FilterChip(
                                selected = protocol == proto,
                                onClick = { protocol = proto },
                                label = { Text(proto, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    DonzyxTextField(value = name, onValueChange = { name = it }, label = "Display Name")
                    DonzyxTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = "Base URL")
                    DonzyxTextField(value = modelId, onValueChange = { modelId = it }, label = "Model ID")
                    DonzyxTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = "API Key",
                        placeholder = "Paste your API key here",
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && modelId.isNotBlank() && apiKeyInput.isNotBlank(),
                    onClick = {
                        val id = editingId ?: UUID.randomUUID().toString()
                        container.keystore.putApiKey(id, apiKeyInput.trim())
                        val cleanName = name.trim()
                        val cleanModel = modelId.trim()
                        scope.launch {
                            container.database.customApiProviderDao().upsert(
                                CustomApiProviderEntity(
                                    id = id,
                                    name = cleanName,
                                    baseUrl = baseUrl.trim(),
                                    modelId = cleanModel,
                                    protocol = protocol,
                                    enabled = true
                                )
                            )
                            // Auto-activate immediately so AI Chat works right away!
                            container.settingsStore.setActiveModel(id, cleanName)
                            showDialog = false
                            apiKeyInput = ""
                            onToast("Saved & activated $cleanName", false)
                        }
                    }
                ) { Text("Save & Activate") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } }
        )
    }
}
