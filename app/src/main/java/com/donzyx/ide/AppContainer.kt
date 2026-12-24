package com.donzyx.ide

import android.content.Context
import android.provider.Settings
import com.donzyx.ide.core.auth.AuthService
import com.donzyx.ide.core.data.database.AppDatabase
import com.donzyx.ide.core.data.datastore.AppSettings
import com.donzyx.ide.core.data.datastore.SettingsDataStore
import com.donzyx.ide.core.data.manifests.ManifestRepository
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.security.DeviceIdService
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.service.ResumableDownloader
import com.donzyx.ide.core.storage.ProjectStorageManager
import com.donzyx.ide.engine.ai.AiRouter
import com.donzyx.ide.engine.ai.ChatTurnController
import com.donzyx.ide.engine.ai.LocalLlamaEngine
import com.donzyx.ide.engine.ai.pipeline.AiAutoFixRunner
import com.donzyx.ide.engine.ai.pipeline.AiSlotManager
import com.donzyx.ide.engine.ai.pipeline.ProjectContextInjector
import com.donzyx.ide.engine.ai.pro.CheckpointManager
import com.donzyx.ide.engine.ai.pro.ProAgenticRunner
import com.donzyx.ide.engine.ai.pro.ProContextEngine
import com.donzyx.ide.engine.ai.pro.ProModeLockManager
import com.donzyx.ide.engine.ai.pro.ProProjectScaffoldManager
import com.donzyx.ide.engine.ai.pro.ProSlotRouter
import com.donzyx.ide.engine.phonecontrol.OverlayThemePrefs
import com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop
import com.donzyx.ide.engine.phonecontrol.PhoneControlOverlayManager
import com.donzyx.ide.engine.phonecontrol.RealTouchEngine
import com.donzyx.ide.engine.phonecontrol.ScreenVisionCaptureManager
import com.donzyx.ide.engine.phonecontrol.ShizukuSetupManager
import com.donzyx.ide.engine.phonecontrol.VoiceTextControlManager
import com.donzyx.ide.engine.builders.CloudBuildClient
import com.donzyx.ide.core.data.manifests.DistroEntry
import com.donzyx.ide.engine.proot.BootstrapUpdate
import com.donzyx.ide.engine.proot.PRootRuntime
import com.donzyx.ide.engine.server.LocalWebServerManager
import com.donzyx.ide.engine.terminal.PtySessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import android.net.Uri
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    val keystore = KeystoreManager(context)
    val settingsStore = SettingsDataStore(context)
    val database = AppDatabase.getInstance(context)
    val manifestRepo = ManifestRepository(context, okHttpClient)
    val downloader = ResumableDownloader(okHttpClient)
    val authService = AuthService(context, keystore, okHttpClient)
    val projectStorageManager = ProjectStorageManager()
    val prootRuntime = PRootRuntime(context, downloader, projectStorageManager)
    val webServer = LocalWebServerManager()
    val aiRouter = AiRouter(okHttpClient)
    val aiSlotManager = AiSlotManager(context, keystore)
    val projectContextInjector = ProjectContextInjector(context)
    val aiAutoFixRunner = AiAutoFixRunner(context, aiSlotManager, projectContextInjector, keystore, okHttpClient)
    val proModeLockManager = ProModeLockManager(context)
    val proSlotRouter = ProSlotRouter(context, keystore, okHttpClient)
    val proContextEngine = ProContextEngine()
    val checkpointManager = CheckpointManager(context.filesDir)
    val proScaffoldManager = ProProjectScaffoldManager(context, proModeLockManager, proSlotRouter)
    val proAgenticRunner = ProAgenticRunner(context, proModeLockManager, proSlotRouter, proContextEngine, checkpointManager)
    val overlayThemePrefs = OverlayThemePrefs(context)
    val shizukuSetupManager = ShizukuSetupManager(context)
    val realTouchEngine = RealTouchEngine(context, shizukuSetupManager)
    val screenVisionCaptureManager = ScreenVisionCaptureManager(shizukuSetupManager, realTouchEngine)
    val voiceTextControlManager = VoiceTextControlManager(context)
    val phoneControlOverlayManager = PhoneControlOverlayManager(context, overlayThemePrefs)
    val phoneControlAgentLoop = PhoneControlAgentLoop(
        context, proModeLockManager, overlayThemePrefs, proSlotRouter, keystore, okHttpClient,
        realTouchEngine, screenVisionCaptureManager, voiceTextControlManager, phoneControlOverlayManager
    )
    val cloudBuild = CloudBuildClient(okHttpClient)
    val localLlama = LocalLlamaEngine(
        modelsDir = prootRuntime.localModelsDir,
        nativeLibDir = File(context.applicationInfo.nativeLibraryDir),
        downloader = downloader
    )
    val terminalManager = PtySessionManager(projectStorageManager.rootProjectsDir, prootRuntime)
    val pendingOAuthUri = MutableStateFlow<Uri?>(null)
    val storagePermissionGranted = MutableStateFlow(ProjectStorageManager.hasStoragePermission(context))
    val safTreeUri = MutableStateFlow(keystore.getString("donzyx_saf_tree_uri").orEmpty())
    val proUnlockedFlow = MutableStateFlow(proModeLockManager.isProUnlocked)
    val proEnabledFlow = MutableStateFlow(proModeLockManager.isProModeEnabled)
    val pendingAiPrompt = MutableStateFlow<String?>(null)
    val lastActiveRoute = MutableStateFlow<String?>(null)
    val pickedChatImageUri = MutableStateFlow<Uri?>(null)
    val pickedProfileAvatarUri = MutableStateFlow<Uri?>(null)
    val capturedCameraUri = MutableStateFlow<Uri?>(null)
    val micPermissionEvent = MutableStateFlow<Pair<Long, Boolean>?>(null)
    val voiceTranscriptEvent = MutableStateFlow<Pair<Long, String>?>(null)
    val mediaLaunchErrorEvent = MutableStateFlow<Pair<Long, String>?>(null)
    val settingsSnapshot = MutableStateFlow<AppSettings?>(null)
    val chatTurnController = ChatTurnController(
        chatDao = database.chatDao(),
        openCodeConfigDir = prootRuntime.donzyxConfigDir,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    // Process-lifetime Linux installation state so navigating to View Logs never resets progress
    private val _installState = MutableStateFlow(
        BootstrapUpdate(
            stepIndex = 0,
            overallProgress = 0f,
            headline = "Ready to download & install real Linux RootFS",
            subText = "Requires active internet and 1.2 GB+ free space.",
            steps = prootRuntime.defaultSteps()
        )
    )
    val installState: StateFlow<BootstrapUpdate> = _installState.asStateFlow()

    private val _isInstalling = MutableStateFlow(false)
    val isInstalling: StateFlow<Boolean> = _isInstalling.asStateFlow()

    private val _installStarted = MutableStateFlow(false)
    val installStarted: StateFlow<Boolean> = _installStarted.asStateFlow()

    private var installJob: Job? = null

    fun startInstall(startFromStep: Int = 0) {
        if (_isInstalling.value && installJob?.isActive == true) return
        installJob?.cancel()
        _installStarted.value = true
        _isInstalling.value = true
        installJob = appScope.launch {
            try {
                val settings = settingsStore.settings.first()
                val distros = manifestRepo.loadDistros().distros
                val distro = distros.firstOrNull { it.id == settings.activeDistroId }
                    ?: distros.firstOrNull()
                    ?: DistroEntry(id = "ubuntu-24.04", name = "Ubuntu 24.04.5 LTS")
                val result = prootRuntime.installDistro(
                    distro = distro,
                    deviceId = deviceId,
                    startFromStep = startFromStep,
                    onUpdate = { _installState.value = it }
                )
                if (result.isSuccess) {
                    terminalManager.activeDistroId = distro.id
                    settingsStore.setEnvironmentInstalled(true)
                } else {
                    settingsStore.setEnvironmentInstalled(false)
                }
            } finally {
                _isInstalling.value = false
            }
        }
    }

    fun cancelInstall() {
        installJob?.cancel()
        installJob = null
        _isInstalling.value = false
        val current = _installState.value
        if (!current.completed) {
            _installState.value = current.copy(
                headline = "Installation paused",
                subText = "Tap Retry Step to continue from step ${current.stepIndex + 1}."
            )
        }
    }

    val deviceId: String by lazy {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        }.getOrDefault("")
        DeviceIdService(keystore, androidId).getOrCreateDeviceId()
    }

    init {
        prootRuntime.ensureDirectories()
        DonzyxLogger.init(prootRuntime.logsDir)
        DonzyxLogger.info("SYS", "Donzyx IDE initialized (device=$deviceId, API=${android.os.Build.VERSION.SDK_INT}, prootReady=${prootRuntime.isProotBinaryReady()})")

        proModeLockManager.addStateListener {
            proUnlockedFlow.value = proModeLockManager.isProUnlocked
            proEnabledFlow.value = proModeLockManager.isProModeEnabled
        }

        // Real auto-recompile / syntax verification hook inside PRoot for Pro Mode 5-cycle Auto-Fix
        proAgenticRunner.setVerificationRunner { projectRoot, entryFile, errorOut ->
            val distro = terminalManager.resolvedDistroId() ?: return@setVerificationRunner true
            val guestDir = prootRuntime.hostToGuestDir(projectRoot)
            val safeEntry = "'" + entryFile.replace("'", "'\\''") + "'"
            val checkCmd = when {
                entryFile.endsWith(".py", true) -> "python3 -m py_compile $safeEntry"
                entryFile.endsWith(".php", true) -> "php -l $safeEntry"
                entryFile.endsWith(".cpp", true) || entryFile.endsWith(".cc", true) -> "g++ -fsyntax-only -Iinclude $safeEntry"
                entryFile.endsWith(".c", true) -> "gcc -fsyntax-only -Iinclude $safeEntry"
                entryFile.endsWith(".js", true) -> "node --check $safeEntry"
                entryFile.endsWith(".java", true) -> "javac -d /tmp/donzyx_javac_check $safeEntry"
                else -> return@setVerificationRunner true
            }
            val (exit, output) = kotlinx.coroutines.runBlocking {
                prootRuntime.execCapture(distro, checkCmd, guestDir, maxLines = 60)
            }
            if (exit != 0) {
                errorOut.append(output.ifBlank { "Verification exited with code $exit" })
                false
            } else {
                true
            }
        }

        appScope.launch {
            runCatching {
                val activeDistro = settingsStore.settings.first().activeDistroId
                terminalManager.activeDistroId = activeDistro
            }
            seedDefaultsIfEmpty()
        }
        appScope.launch {
            settingsStore.settings.collect { settingsSnapshot.value = it }
        }
    }

    private suspend fun seedDefaultsIfEmpty() {
        runCatching {
            if (database.mcpServerDao().observeAll().first().isEmpty()) {
                database.mcpServerDao().upsertAll(AppDatabase.defaultMcpServers)
            }
            if (database.pluginDao().observeAll().first().isEmpty()) {
                database.pluginDao().upsertAll(AppDatabase.defaultPlugins)
            }
            if (database.skillDao().observeAll().first().isEmpty()) {
                database.skillDao().upsertAll(AppDatabase.defaultSkills)
            }
        }
    }
}
