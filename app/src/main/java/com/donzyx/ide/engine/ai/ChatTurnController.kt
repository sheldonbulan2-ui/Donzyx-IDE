package com.donzyx.ide.engine.ai

import com.donzyx.ide.core.data.database.ChatDao
import com.donzyx.ide.core.data.database.ChatMessageEntity
import com.donzyx.ide.core.data.database.ChatThreadEntity
import com.donzyx.ide.core.logging.DonzyxLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest
import java.util.UUID

data class OptimisticChatMessage(
    val id: String,
    val threadId: String,
    val role: String,
    val content: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ResolvedTurnConfig(
    val endpoint: String,
    val modelId: String,
    val apiKey: String?,
    val protocol: String,
    val systemPrompt: String,
    val temperature: Double = 0.1
)

data class ChatTurnState(
    val activeThreadId: String? = null,
    val draftTurnId: String = newDraftTurnId(),
    val activeTurnId: String? = null,
    val isDraft: Boolean = true,
    val sending: Boolean = false,
    val phaseLabel: String = "",
    val streamingText: String = "",
    val turnError: String? = null,
    val lastFailedPrompt: String? = null,
    val optimisticMessages: List<OptimisticChatMessage> = emptyList(),
    val lastOpenCodeConfigHash: String = ""
) {
    val hasActiveStream: Boolean get() = sending && activeTurnId != null
}

fun newDraftTurnId(): String = "draft-${UUID.randomUUID().toString().take(12)}"

/**
 * Self-healing, bounded-latency AI chat turn orchestrator:
 * - Every fresh chat starts with an explicit draft turn identity (`draft-<id>`).
 * - `dispatchPrompt()` self-heals any missing draft/turn identity and inserts the user message optimistically immediately.
 * - `launchTurn()` NEVER silently bails; every pre-stream wait is bounded with timeouts, and failures clear streaming state with actionable retry.
 * - Draft turns bind cleanly to their newly created real Room `chat_threads` row without losing UI updates or Stop handling.
 * - Skips redundant `opencode.json` writes / restarts when configuration content is already current.
 */
class ChatTurnController(
    private val chatDao: ChatDao,
    private val openCodeConfigDir: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val _state = MutableStateFlow(ChatTurnState())
    val state: StateFlow<ChatTurnState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    fun startFreshChat(): String {
        stopActiveTurn()
        val draft = newDraftTurnId()
        _state.value = ChatTurnState(
            activeThreadId = null,
            draftTurnId = draft,
            activeTurnId = null,
            isDraft = true,
            sending = false,
            phaseLabel = "",
            streamingText = "",
            turnError = null,
            lastFailedPrompt = null,
            optimisticMessages = emptyList(),
            lastOpenCodeConfigHash = _state.value.lastOpenCodeConfigHash
        )
        return draft
    }

    fun openThread(threadId: String) {
        if (_state.value.activeThreadId == threadId && !_state.value.isDraft) return
        stopActiveTurn()
        _state.value = _state.value.copy(
            activeThreadId = threadId,
            draftTurnId = newDraftTurnId(),
            activeTurnId = null,
            isDraft = false,
            sending = false,
            phaseLabel = "",
            streamingText = "",
            turnError = null,
            lastFailedPrompt = null,
            optimisticMessages = emptyList()
        )
    }

    fun clearError() {
        _state.value = _state.value.copy(turnError = null)
    }

    fun stopActiveTurn() {
        val job = activeJob
        activeJob = null
        job?.cancel()
        val cur = _state.value
        if (cur.sending || cur.activeTurnId != null) {
            _state.value = cur.copy(
                sending = false,
                activeTurnId = null,
                phaseLabel = ""
            )
        }
    }

    /**
     * Checks whether `opencode.json` already matches [desiredContent] using SHA-256.
     * Returns `true` ONLY if the file was actually written (restart warranted), `false` if already current.
     */
    fun syncOpenCodeConfigIfChanged(desiredContent: String): Boolean {
        val digest = sha256(desiredContent)
        val cfgFile = File(openCodeConfigDir, "opencode.json")
        if (_state.value.lastOpenCodeConfigHash == digest && cfgFile.exists()) {
            DonzyxLogger.info("AI", "opencode.json already current; skipping write/restart")
            return false
        }
        val existingDigest = if (cfgFile.exists()) {
            runCatching { sha256(cfgFile.readText(Charsets.UTF_8)) }.getOrNull()
        } else null
        if (existingDigest == digest) {
            _state.value = _state.value.copy(lastOpenCodeConfigHash = digest)
            DonzyxLogger.info("AI", "opencode.json already matches on disk; skipping restart")
            return false
        }
        runCatching {
            openCodeConfigDir.mkdirs()
            cfgFile.writeText(desiredContent, Charsets.UTF_8)
            _state.value = _state.value.copy(lastOpenCodeConfigHash = digest)
            DonzyxLogger.info("AI", "Updated opencode.json (${digest.take(8)})")
        }
        return true
    }

    /**
     * Self-healing entry point for sending a prompt.
     * Immediately displays the user message optimistically (in both fresh drafts and existing chats)
     * and dispatches `launchTurn()` with an explicit turn identity.
     */
    fun dispatchPrompt(
        promptText: String,
        projectId: String?,
        modelId: String,
        imagesCount: Int,
        prepareAttachments: suspend () -> List<ImageAttachment>,
        syncProvidersAndPermissions: suspend () -> ResolvedTurnConfig,
        historyProvider: suspend (realThreadId: String) -> List<Pair<String, String>>,
        desiredOpenCodeJson: String?,
        executeStream: suspend (
            config: ResolvedTurnConfig,
            history: List<Pair<String, String>>,
            images: List<ImageAttachment>,
            onToken: (String) -> Unit
        ) -> Result<AiReply>,
        onCompleted: suspend (realThreadId: String, reply: AiReply, rawStream: String) -> Unit
    ) {
        val cleanText = promptText.trim()
        if (cleanText.isEmpty() && imagesCount == 0) {
            _state.value = _state.value.copy(turnError = "Enter a message or attach an image before sending.")
            return
        }
        val effectiveText = cleanText.ifEmpty { "Describe and analyze the attached image." }

        // Self-heal missing draft/turn identity
        val cur = _state.value
        val healedDraftId = cur.draftTurnId.ifBlank {
            newDraftTurnId().also { DonzyxLogger.warn("AI", "Self-healed missing draftTurnId -> $it") }
        }
        val turnId = "turn-${UUID.randomUUID().toString().take(12)}"
        val displayThreadKey = cur.activeThreadId?.takeIf { it.isNotBlank() } ?: healedDraftId
        val userMsgId = UUID.randomUUID().toString()

        // Immediately show user message in UI (both fresh draft & existing chats!)
        val optimisticMsg = OptimisticChatMessage(
            id = userMsgId,
            threadId = displayThreadKey,
            role = "user",
            content = effectiveText
        )

        stopActiveTurn()
        _state.value = cur.copy(
            draftTurnId = healedDraftId,
            activeTurnId = turnId,
            sending = true,
            phaseLabel = "Preparing...",
            streamingText = "",
            turnError = null,
            lastFailedPrompt = null,
            optimisticMessages = cur.optimisticMessages + optimisticMsg
        )

        launchTurn(
            turnId = turnId,
            draftId = healedDraftId,
            userMsgId = userMsgId,
            effectiveText = effectiveText,
            projectId = projectId,
            modelId = modelId,
            prepareAttachments = prepareAttachments,
            syncProvidersAndPermissions = syncProvidersAndPermissions,
            historyProvider = historyProvider,
            desiredOpenCodeJson = desiredOpenCodeJson,
            executeStream = executeStream,
            onCompleted = onCompleted
        )
    }

    private fun launchTurn(
        turnId: String,
        draftId: String,
        userMsgId: String,
        effectiveText: String,
        projectId: String?,
        modelId: String,
        prepareAttachments: suspend () -> List<ImageAttachment>,
        syncProvidersAndPermissions: suspend () -> ResolvedTurnConfig,
        historyProvider: suspend (realThreadId: String) -> List<Pair<String, String>>,
        desiredOpenCodeJson: String?,
        executeStream: suspend (
            config: ResolvedTurnConfig,
            history: List<Pair<String, String>>,
            images: List<ImageAttachment>,
            onToken: (String) -> Unit
        ) -> Result<AiReply>,
        onCompleted: suspend (realThreadId: String, reply: AiReply, rawStream: String) -> Unit
    ) {
        activeJob = scope.launch(mainDispatcher) {
            try {
                // 1. Bounded attachment reading (4s max)
                _state.value = _state.value.copy(phaseLabel = "Reading attachments...")
                val images = withTimeout(ATTACHMENT_TIMEOUT_MS) {
                    withContext(ioDispatcher) { prepareAttachments() }
                }

                // 2. Bounded included/saved provider & permission sync (2.5s max)
                _state.value = _state.value.copy(phaseLabel = "Syncing provider...")
                val config = withTimeout(PROVIDER_SYNC_TIMEOUT_MS) {
                    withContext(ioDispatcher) { syncProvidersAndPermissions() }
                }

                // 3. Avoid unnecessary OpenCode config write / restart when already current
                if (!desiredOpenCodeJson.isNullOrBlank()) {
                    withContext(ioDispatcher) { syncOpenCodeConfigIfChanged(desiredOpenCodeJson) }
                }

                // 4. Bounded DNS check for remote endpoints (3.5s max, non-fatal fallback)
                _state.value = _state.value.copy(phaseLabel = "Checking endpoint...")
                val host = runCatching { URI(config.endpoint).host }.getOrNull().orEmpty()
                val isLocal = host.isBlank() || host == "127.0.0.1" || host == "localhost" || host.startsWith("192.168.")
                if (!isLocal) {
                    val resolved = withTimeoutOrNull(DNS_TIMEOUT_MS) {
                        withContext(ioDispatcher) {
                            runCatching { InetAddress.getByName(host) }.isSuccess
                        }
                    } ?: true
                    if (!resolved) {
                        throw IllegalStateException("Cannot resolve $host. Check internet connection or DNS and tap Retry.")
                    }
                }

                // 5. Bounded session creation / draft-to-real thread binding (2.5s max)
                _state.value = _state.value.copy(phaseLabel = "Binding session...")
                val realThreadId = withTimeout(SESSION_TIMEOUT_MS) {
                    withContext(ioDispatcher) {
                        val existingId = _state.value.activeThreadId?.takeIf { it.isNotBlank() && !it.startsWith("draft-") }
                        val targetId = existingId ?: "thread-${UUID.randomUUID().toString().take(12)}"
                        val title = effectiveText.take(48).ifBlank { "New Chat" }
                        val existing = chatDao.getThreadById(targetId)
                        chatDao.upsertThread(
                            ChatThreadEntity(
                                id = targetId,
                                title = existing?.title?.takeIf { it.isNotBlank() } ?: title,
                                projectId = projectId ?: existing?.projectId,
                                modelId = modelId,
                                archived = false,
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                        chatDao.upsertMessage(
                            ChatMessageEntity(
                                id = userMsgId,
                                threadId = targetId,
                                role = "user",
                                content = effectiveText
                            )
                        )
                        targetId
                    }
                }

                // Bind draft -> real chat thread cleanly without interrupting streaming or Stop!
                if (_state.value.activeTurnId != turnId) return@launch
                _state.value = _state.value.copy(
                    activeThreadId = realThreadId,
                    isDraft = false,
                    phaseLabel = "Thinking...",
                    optimisticMessages = _state.value.optimisticMessages.filterNot { it.id == userMsgId }
                )

                val history = withTimeoutOrNull(SESSION_TIMEOUT_MS) {
                    withContext(ioDispatcher) { historyProvider(realThreadId) }
                } ?: listOf("user" to effectiveText)

                // 6. Execute live streaming call
                val streamResult = executeStream(config, history, images) { token ->
                    val now = _state.value
                    if (now.activeTurnId == turnId) {
                        _state.value = now.copy(
                            phaseLabel = "Streaming...",
                            streamingText = now.streamingText + token
                        )
                    }
                }

                if (_state.value.activeTurnId != turnId) return@launch

                streamResult.onSuccess { reply ->
                    val rawStream = _state.value.streamingText
                    onCompleted(realThreadId, reply, rawStream)
                    _state.value = _state.value.copy(
                        sending = false,
                        activeTurnId = null,
                        phaseLabel = "",
                        streamingText = "",
                        turnError = null,
                        lastFailedPrompt = null
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    failTurn(turnId, userMsgId, effectiveText, err.message ?: "AI request failed")
                }
            } catch (cancel: CancellationException) {
                if (_state.value.activeTurnId == turnId) {
                    _state.value = _state.value.copy(
                        sending = false,
                        activeTurnId = null,
                        phaseLabel = "",
                        optimisticMessages = _state.value.optimisticMessages.filterNot { it.id == userMsgId }
                    )
                }
                throw cancel
            } catch (e: Exception) {
                failTurn(turnId, userMsgId, effectiveText, e.message ?: "Setup failed — please retry.")
            } finally {
                if (activeJob?.isActive == false) activeJob = null
            }
        }
    }

    private fun failTurn(turnId: String, userMsgId: String, failedPrompt: String, message: String) {
        DonzyxLogger.warn("AI", "Turn $turnId failed: $message")
        val now = _state.value
        if (now.activeTurnId == turnId || now.sending) {
            _state.value = now.copy(
                sending = false,
                activeTurnId = null,
                phaseLabel = "",
                streamingText = "",
                turnError = message,
                lastFailedPrompt = failedPrompt,
                optimisticMessages = now.optimisticMessages.filterNot { it.id == userMsgId }
            )
        }
    }

    private fun sha256(text: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DNS_TIMEOUT_MS = 3_500L
        const val PROVIDER_SYNC_TIMEOUT_MS = 2_500L
        const val ATTACHMENT_TIMEOUT_MS = 4_000L
        const val SESSION_TIMEOUT_MS = 2_500L
    }
}
