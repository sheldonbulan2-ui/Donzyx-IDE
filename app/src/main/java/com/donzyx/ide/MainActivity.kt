package com.donzyx.ide

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.donzyx.ide.core.platform.ActivityBridge
import com.donzyx.ide.core.platform.LocalActivityBridge
import com.donzyx.ide.core.storage.ProjectStorageManager
import com.donzyx.ide.engine.phonecontrol.PhoneControlForegroundService
import com.donzyx.ide.engine.phonecontrol.SafetyGuard
import java.io.File
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.donzyx.ide.core.data.datastore.AppSettings
import com.donzyx.ide.core.ui.animations.MotionDurations
import com.donzyx.ide.core.ui.components.DonzyxToastOverlay
import com.donzyx.ide.core.ui.components.ToastMessage
import com.donzyx.ide.core.ui.theme.DonzyxTheme
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.features.agent.AiAgentScreen
import com.donzyx.ide.features.agent.AiChatScreen
import com.donzyx.ide.features.agent.ApiKeysScreen
import com.donzyx.ide.features.agent.DiffViewerScreen
import com.donzyx.ide.features.agent.VoiceCodingScreen
import com.donzyx.ide.features.dashboard.HomeDashboardScreen
import com.donzyx.ide.features.editor.CodeEditorScreen
import com.donzyx.ide.features.explorer.FileExplorerScreen
import com.donzyx.ide.features.navigation.Routes
import com.donzyx.ide.features.onboarding.AiSetupScreen
import com.donzyx.ide.features.onboarding.AuthScreen
import com.donzyx.ide.features.onboarding.DiagnosticsScreen
import com.donzyx.ide.features.onboarding.DistroPickerScreen
import com.donzyx.ide.features.onboarding.InstallEnvironmentScreen
import com.donzyx.ide.features.onboarding.InstallLogsScreen
import com.donzyx.ide.features.onboarding.PermissionsScreen
import com.donzyx.ide.features.onboarding.SplashScreen
import com.donzyx.ide.features.projects.ChooseProjectTypeScreen
import com.donzyx.ide.features.projects.ConfigureApkProjectScreen
import com.donzyx.ide.features.projects.ConfigureCppProjectScreen
import com.donzyx.ide.features.projects.ConfigurePythonProjectScreen
import com.donzyx.ide.features.projects.ConfigureWebProjectScreen
import com.donzyx.ide.features.projects.ProjectsHubScreen
import com.donzyx.ide.features.profile.ProfileScreen
import com.donzyx.ide.features.runtime.ApkBuilderScreen
import com.donzyx.ide.features.runtime.LocalWebServerScreen
import com.donzyx.ide.features.runtime.StackConsoleScreen
import com.donzyx.ide.features.runtime.TerminalScreen
import com.donzyx.ide.features.settings.AboutUpdatesScreen
import com.donzyx.ide.features.settings.AppearanceScreen
import com.donzyx.ide.features.settings.DbAndGitScreen
import com.donzyx.ide.features.settings.McpServersScreen
import com.donzyx.ide.features.settings.SettingsHubScreen
import com.donzyx.ide.features.settings.SkillsPluginsScreen
import com.donzyx.ide.features.subscription.SubscriptionScreen
import kotlinx.coroutines.delay
import java.net.URLDecoder

class MainActivity : FragmentActivity() {
    private var pendingImageTarget: String = "chat"
    private var pendingCameraFileUri: Uri? = null

    private lateinit var photoPickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>
    private lateinit var getContentImageLauncher: ActivityResultLauncher<String>
    private lateinit var openDocImageLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var takePictureLauncher: ActivityResultLauncher<Uri>
    private lateinit var cameraPermLauncher: ActivityResultLauncher<String>
    private lateinit var micPermLauncher: ActivityResultLauncher<String>
    private lateinit var systemVoiceLauncher: ActivityResultLauncher<Intent>
    private lateinit var legacyStoragePermLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var mediaProjectionLauncher: ActivityResultLauncher<Intent>
    private lateinit var safTreeLauncher: ActivityResultLauncher<Uri?>

    private lateinit var appContainer: AppContainer
    private val killSwitchTracker = SafetyGuard.KillSwitchTracker()

    private fun deliverPickedImage(uri: Uri?) {
        if (uri == null) return
        if (pendingImageTarget == "profile") {
            appContainer.pickedProfileAvatarUri.value = uri
        } else {
            appContainer.pickedChatImageUri.value = uri
        }
    }

    private fun launchImagePicker(target: String) {
        pendingImageTarget = target
        appContainer.keystore.putString(KEY_PENDING_IMG_TARGET, target)
        // Prefer Android Photo Picker; fall back cleanly to GetContent, then OpenDocument
        val okPhotoPicker = runCatching {
            photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.isSuccess
        if (okPhotoPicker) return
        val okGetContent = runCatching {
            getContentImageLauncher.launch("image/*")
        }.isSuccess
        if (okGetContent) return
        runCatching {
            openDocImageLauncher.launch(arrayOf("image/*"))
        }.onFailure { err ->
            appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to
                "No image picker available on this device (${err.message ?: "error"})."
        }
    }

    private fun launchCameraInternal() {
        runCatching {
            val photoDir = File(cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(photoDir, "capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", photoFile)
            pendingCameraFileUri = uri
            appContainer.keystore.putString(KEY_PENDING_CAM_URI, uri.toString())
            takePictureLauncher.launch(uri)
        }.onFailure { err ->
            appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to
                "Camera unavailable: ${err.message ?: "no camera app found"}."
        }
    }

    private val activityBridge = object : ActivityBridge {
        override fun pickImageForChat() {
            launchImagePicker("chat")
        }

        override fun pickImageForProfile() {
            launchImagePicker("profile")
        }

        override fun capturePhotoForChat() {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                launchCameraInternal()
            } else {
                runCatching { cameraPermLauncher.launch(Manifest.permission.CAMERA) }
                    .onFailure { err ->
                        appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to
                            "Unable to request camera permission: ${err.message}"
                    }
            }
        }

        override fun requestMicPermission() {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                appContainer.micPermissionEvent.value = System.currentTimeMillis() to true
            } else {
                runCatching { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    .onFailure { err ->
                        appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to
                            "Unable to request microphone permission: ${err.message}"
                    }
            }
        }

        override fun launchSystemVoiceInput() {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your coding prompt...")
            }
            runCatching {
                systemVoiceLauncher.launch(intent)
            }.onFailure {
                appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to
                    "No speech recognition app found. Install Google app or Speech Services by Google."
            }
        }

        override fun requestStoragePermission() {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                ProjectStorageManager.requestStoragePermission(this@MainActivity)
            } else {
                legacyStoragePermLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
            }
        }

        override fun requestMediaProjection() {
            val mpm = getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as? android.media.projection.MediaProjectionManager
            if (mpm == null) {
                appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to "MediaProjection unavailable on this device."
                return
            }
            runCatching {
                mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
            }.onFailure { err ->
                appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to "Screen capture request failed: ${err.message}"
            }
        }

        override fun pickProjectTreeFolder() {
            runCatching {
                safTreeLauncher.launch(null)
            }.onFailure { err ->
                appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to "Folder picker unavailable: ${err.message}"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        appContainer = (application as DonzyxApplication).container
        pendingImageTarget = savedInstanceState?.getString(KEY_PENDING_IMG_TARGET)
            ?: appContainer.keystore.getString(KEY_PENDING_IMG_TARGET)
            ?: "chat"
        pendingCameraFileUri = savedInstanceState?.getString(KEY_PENDING_CAM_URI)?.let { Uri.parse(it) }
            ?: appContainer.keystore.getString(KEY_PENDING_CAM_URI)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }

        // Frame-0 ActivityResult registration BEFORE setContent so results survive low-RAM recreation!
        photoPickerLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            deliverPickedImage(uri)
        }
        getContentImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            deliverPickedImage(uri)
        }
        openDocImageLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                deliverPickedImage(uri)
            }
        }
        takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val uri = pendingCameraFileUri
            pendingCameraFileUri = null
            appContainer.keystore.remove(KEY_PENDING_CAM_URI)
            if (ok && uri != null) {
                appContainer.capturedCameraUri.value = uri
            }
        }
        cameraPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchCameraInternal()
            } else {
                appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to
                    "Camera permission denied. Enable Camera in App Settings."
            }
        }
        micPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            appContainer.micPermissionEvent.value = System.currentTimeMillis() to granted
        }
        systemVoiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                appContainer.voiceTranscriptEvent.value = System.currentTimeMillis() to spoken
            }
        }
        legacyStoragePermLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val granted = ProjectStorageManager.hasStoragePermission(this)
            appContainer.storagePermissionGranted.value = granted
            if (granted) {
                appContainer.projectStorageManager.ensureRootDirectoryExists(this)
            }
        }
        mediaProjectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode == RESULT_OK && res.data != null) {
                appContainer.screenVisionCaptureManager.setMediaProjectionConsent(this, res.resultCode, res.data)
            } else {
                appContainer.mediaLaunchErrorEvent.value = System.currentTimeMillis() to "Screen capture consent cancelled."
            }
        }
        safTreeLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }
                appContainer.keystore.putString("donzyx_saf_tree_uri", uri.toString())
                appContainer.safTreeUri.value = uri.toString()
            }
        }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureOAuthIntent(intent, appContainer)

        val savedRoute = savedInstanceState?.getString(KEY_LAST_ROUTE)
            ?.takeIf { it.isNotBlank() }
            ?: appContainer.lastActiveRoute.value

        setContent {
            CompositionLocalProvider(
                LocalAppContainer provides appContainer,
                LocalActivityBridge provides activityBridge
            ) {
                // Mount NavHost immediately using warm snapshot / savedRoute so Activity recreation
                // returning from Photo Picker, Camera, or Mic permission NEVER resets back to Home!
                val initialSnap = remember { appContainer.settingsSnapshot.value ?: AppSettings() }
                val settings by appContainer.settingsStore.settings.collectAsState(initial = initialSnap)
                val hasSession = remember { appContainer.keystore.hasActiveSession() }
                val startDest = remember {
                    when {
                        !hasSession -> Routes.SPLASH
                        !savedRoute.isNullOrBlank() && savedRoute != Routes.SPLASH -> savedRoute
                        settings.onboardingCompleted -> Routes.HOME
                        else -> settings.currentOnboardingStep.route
                    }
                }

                DonzyxTheme(
                    themeMode = settings.themeMode,
                    accentPreset = settings.accentPreset,
                    editorFont = settings.editorFont,
                    userReduceMotion = settings.reduceMotion
                ) {
                    DonzyxAppRoot(startDestination = startDest)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        appContainer.lastActiveRoute.value?.let { outState.putString(KEY_LAST_ROUTE, it) }
        outState.putString(KEY_PENDING_IMG_TARGET, pendingImageTarget)
        pendingCameraFileUri?.toString()?.let { outState.putString(KEY_PENDING_CAM_URI, it) }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN && ::appContainer.isInitialized) {
            val now = System.currentTimeMillis()
            val hit = when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> killSwitchTracker.onVolumeDownPress(now)
                android.view.KeyEvent.KEYCODE_ESCAPE -> killSwitchTracker.onEscapePress(now)
                else -> false
            }
            if (hit && appContainer.phoneControlAgentLoop.isRunning) {
                PhoneControlForegroundService.stopSession(this)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        val granted = ProjectStorageManager.hasStoragePermission(this)
        appContainer.storagePermissionGranted.value = granted
        if (granted) {
            appContainer.projectStorageManager.ensureRootDirectoryExists(this)
        }
    }

    companion object {
        private const val KEY_LAST_ROUTE = "donzyx_last_active_route"
        private const val KEY_PENDING_IMG_TARGET = "donzyx_pending_img_target"
        private const val KEY_PENDING_CAM_URI = "donzyx_pending_cam_uri"
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureOAuthIntent(intent, (application as DonzyxApplication).container)
    }

    private fun captureOAuthIntent(intent: Intent?, container: AppContainer) {
        val data = intent?.data ?: return
        if (data.scheme == "donzyxide" && data.host == "auth") {
            container.pendingOAuthUri.value = data
        }
    }
}

@Composable
private fun DonzyxAppRoot(startDestination: String) {
    val container = LocalAppContainer.current
    val navController = rememberNavController()
    val pendingOAuth by container.pendingOAuthUri.collectAsState()
    val mediaErrorEvent by container.mediaLaunchErrorEvent.collectAsState()
    val reduced = DonzyxThemeTokens.reduceMotion
    var toast by remember { mutableStateOf<ToastMessage?>(null) }

    androidx.compose.runtime.DisposableEffect(navController) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, dest, _ ->
            dest.route?.takeIf { it.isNotBlank() && !it.contains("{") }?.let { r ->
                container.lastActiveRoute.value = r
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    LaunchedEffect(mediaErrorEvent) {
        val evt = mediaErrorEvent ?: return@LaunchedEffect
        toast = ToastMessage(text = evt.second, isError = true, isSuccess = false)
        container.mediaLaunchErrorEvent.value = null
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2800)
            toast = null
        }
    }

    val showToast: (String, Boolean) -> Unit = { text, isError ->
        toast = ToastMessage(text = text, isError = isError, isSuccess = !isError)
    }

    LaunchedEffect(pendingOAuth) {
        val uri = pendingOAuth ?: return@LaunchedEffect
        container.pendingOAuthUri.value = null
        showToast("Verifying Google sign-in...", false)
        val res = container.authService.completeOAuthCallback(uri)
        when (res) {
            is com.donzyx.ide.core.auth.AuthResult.Success -> {
                container.settingsStore.setDisplayName(res.session.displayName)
                container.settingsStore.setHasRegisteredAccount(true)
                container.settingsStore.setOnboardingStep(com.donzyx.ide.core.data.datastore.OnboardingStep.DEVICE_CHECK)
                showToast("Signed in as ${res.session.email}", false)
                navController.navigate(Routes.DIAGNOSTICS) {
                    popUpTo(0) { inclusive = true }
                }
            }
            is com.donzyx.ide.core.auth.AuthResult.OtpRequired -> {
                showToast(res.message, false)
            }
            is com.donzyx.ide.core.auth.AuthResult.Failure -> {
                showToast(res.message, true)
            }
        }
    }

    val animMs = if (reduced) 0 else MotionDurations.NORMAL

    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = { fadeIn(tween(animMs)) + slideInHorizontally(tween(animMs)) { it / 14 } },
            exitTransition = { fadeOut(tween(animMs / 2)) },
            popEnterTransition = { fadeIn(tween(animMs)) },
            popExitTransition = { fadeOut(tween(animMs / 2)) + slideOutHorizontally(tween(animMs)) { it / 14 } }
        ) {
            // Group A — Onboarding (NO offline bypass!)
            composable(Routes.SPLASH) {
                SplashScreen(
                    onGetStarted = { navController.navigate(Routes.auth("register")) },
                    onSignIn = { navController.navigate(Routes.auth("signin")) }
                )
            }
            composable(
                route = Routes.AUTH,
                arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "register" })
            ) { backStack ->
                val mode = backStack.arguments?.getString("mode") ?: "register"
                AuthScreen(
                    initialMode = mode,
                    onBack = { navController.popBackStack() },
                    onAuthenticated = {
                        navController.navigate(Routes.DIAGNOSTICS) {
                            popUpTo(Routes.SPLASH) { inclusive = true }
                        }
                    },
                    onToast = showToast
                )
            }
            composable(Routes.DIAGNOSTICS) {
                DiagnosticsScreen(
                    onBack = { navController.popBackStack() },
                    onContinue = { navController.navigate(Routes.DISTRO) }
                )
            }
            composable(Routes.DISTRO) {
                DistroPickerScreen(
                    onBack = { navController.popBackStack() },
                    onInstallDistro = { navController.navigate(Routes.INSTALL) }
                )
            }
            composable(Routes.INSTALL) {
                InstallEnvironmentScreen(
                    onBack = { navController.popBackStack() },
                    onViewLogs = { navController.navigate(Routes.INSTALL_LOGS) },
                    onComplete = { navController.navigate(Routes.PERMISSIONS) }
                )
            }
            composable(Routes.INSTALL_LOGS) {
                InstallLogsScreen(
                    onBack = { navController.popBackStack() },
                    onContinue = { navController.popBackStack() },
                    onToast = showToast
                )
            }
            composable(Routes.PERMISSIONS) {
                PermissionsScreen(
                    onBack = { navController.popBackStack() },
                    onContinue = { navController.navigate(Routes.AI_SETUP) }
                )
            }
            composable(Routes.AI_SETUP) {
                AiSetupScreen(
                    onBack = { navController.popBackStack() },
                    onEnterWorkspace = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    onConfigureKeys = { navController.navigate(Routes.API_KEYS) }
                )
            }

            // Group B — Dashboard, Wizards & Explorer
            composable(Routes.HOME) {
                HomeDashboardScreen(
                    onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
                    onToast = showToast
                )
            }
            composable(Routes.PROJECT_TYPE) {
                ChooseProjectTypeScreen(
                    onBack = { navController.popBackStack() },
                    onSelectStack = { route -> navController.navigate(route) },
                    onToast = showToast
                )
            }
            composable(Routes.CONFIG_WEB) {
                ConfigureWebProjectScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { p ->
                        showToast("Created ${p.name}", false)
                        navController.navigate(Routes.editor(p.id, p.entryFile)) { popUpTo(Routes.HOME) }
                    },
                    onToast = showToast
                )
            }
            composable(Routes.CONFIG_APK) {
                ConfigureApkProjectScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { p ->
                        showToast("Created ${p.name}", false)
                        navController.navigate(Routes.editor(p.id, p.entryFile)) { popUpTo(Routes.HOME) }
                    },
                    onToast = showToast
                )
            }
            composable(Routes.CONFIG_PYTHON) {
                ConfigurePythonProjectScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { p ->
                        showToast("Created ${p.name}", false)
                        navController.navigate(Routes.editor(p.id, p.entryFile)) { popUpTo(Routes.HOME) }
                    },
                    onToast = showToast
                )
            }
            composable(Routes.CONFIG_CPP) {
                ConfigureCppProjectScreen(
                    onBack = { navController.popBackStack() },
                    onCreated = { p ->
                        showToast("Created ${p.name}", false)
                        navController.navigate(Routes.editor(p.id, p.entryFile)) { popUpTo(Routes.HOME) }
                    },
                    onToast = showToast
                )
            }
            composable(Routes.PROJECTS) {
                ProjectsHubScreen(
                    onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
                    onToast = showToast
                )
            }
            composable(
                route = Routes.EXPLORER,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType; defaultValue = "active" })
            ) { backStack ->
                FileExplorerScreen(
                    projectId = backStack.arguments?.getString("projectId") ?: "active",
                    onBack = { navController.popBackStack() },
                    onOpenFile = { pid, file -> navController.navigate(Routes.editor(pid, file)) },
                    onToast = showToast
                )
            }

            // Group C — Editor, Server & Builders
            composable(
                route = Routes.EDITOR,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType; defaultValue = "active" },
                    navArgument("file") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStack ->
                val pid = backStack.arguments?.getString("projectId") ?: "active"
                val fileRaw = backStack.arguments?.getString("file").orEmpty()
                val file = runCatching { URLDecoder.decode(fileRaw, "UTF-8") }.getOrDefault(fileRaw)
                CodeEditorScreen(
                    projectId = pid,
                    initialFile = file,
                    onBack = { navController.popBackStack() },
                    onOpenExplorer = { id -> navController.navigate(Routes.explorer(id)) },
                    onRunStack = { p, file ->
                        val dest = when (p.stack) {
                            "WEB" -> Routes.webServer(p.id)
                            "APK" -> Routes.apkBuilder(p.id)
                            "PYTHON" -> Routes.pythonConsole(p.id, file)
                            else -> Routes.cppConsole(p.id, file)
                        }
                        navController.navigate(dest)
                    },
                    onAskAi = { navController.navigate(Routes.AI_CHAT) },
                    onToast = showToast
                )
            }
            composable(
                route = Routes.APK_BUILDER,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType; defaultValue = "active" })
            ) { backStack ->
                ApkBuilderScreen(
                    projectId = backStack.arguments?.getString("projectId") ?: "active",
                    onBack = { navController.popBackStack() },
                    onViewLogs = { navController.navigate(Routes.INSTALL_LOGS) },
                    onOpenTerminal = {
                        container.terminalManager.selectTab("bash")
                        navController.navigate(Routes.TERMINAL) { launchSingleTop = true }
                    },
                    onToast = showToast
                )
            }
            composable(
                route = Routes.WEB_SERVER,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType; defaultValue = "active" })
            ) { backStack ->
                LocalWebServerScreen(
                    projectId = backStack.arguments?.getString("projectId") ?: "active",
                    onBack = { navController.popBackStack() },
                    onToast = showToast
                )
            }
            composable(
                route = Routes.PYTHON_CONSOLE,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType; defaultValue = "active" },
                    navArgument("file") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStack ->
                val rawFile = backStack.arguments?.getString("file").orEmpty()
                val decoded = runCatching { URLDecoder.decode(rawFile, "UTF-8") }.getOrDefault(rawFile)
                StackConsoleScreen(
                    mode = "PYTHON",
                    projectId = backStack.arguments?.getString("projectId") ?: "active",
                    targetFile = decoded,
                    onBack = { navController.popBackStack() },
                    onOpenTerminal = { tabId ->
                        container.terminalManager.selectTab(tabId)
                        navController.navigate(Routes.TERMINAL) { launchSingleTop = true }
                    },
                    onAskAi = { navController.navigate(Routes.AI_CHAT) }
                )
            }
            composable(
                route = Routes.CPP_CONSOLE,
                arguments = listOf(
                    navArgument("projectId") { type = NavType.StringType; defaultValue = "active" },
                    navArgument("file") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStack ->
                val rawFile = backStack.arguments?.getString("file").orEmpty()
                val decoded = runCatching { URLDecoder.decode(rawFile, "UTF-8") }.getOrDefault(rawFile)
                StackConsoleScreen(
                    mode = "CPP",
                    projectId = backStack.arguments?.getString("projectId") ?: "active",
                    targetFile = decoded,
                    onBack = { navController.popBackStack() },
                    onOpenTerminal = { tabId ->
                        container.terminalManager.selectTab(tabId)
                        navController.navigate(Routes.TERMINAL) { launchSingleTop = true }
                    },
                    onAskAi = { navController.navigate(Routes.AI_CHAT) }
                )
            }

            // Group D — Terminal, AI Chat, Agent, Diff, Voice & Keys
            composable(Routes.TERMINAL) {
                TerminalScreen(
                    onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
                    onAskAi = { navController.navigate(Routes.AI_CHAT) },
                    onToast = showToast
                )
            }
            composable(Routes.AI_CHAT) {
                AiChatScreen(
                    onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
                    onToast = showToast
                )
            }
            composable(Routes.SUBSCRIPTION) {
                SubscriptionScreen(
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
                    onToast = showToast
                )
            }
            composable(Routes.AI_AGENT) {
                AiAgentScreen(
                    onBack = { navController.popBackStack() },
                    onOpenDiff = { id -> navController.navigate(Routes.diffViewer(id)) },
                    onViewLogs = { navController.navigate(Routes.INSTALL_LOGS) },
                    onToast = showToast
                )
            }
            composable(
                route = Routes.DIFF_VIEWER,
                arguments = listOf(navArgument("snapshotId") { type = NavType.StringType; defaultValue = "latest" })
            ) { backStack ->
                DiffViewerScreen(
                    snapshotId = backStack.arguments?.getString("snapshotId") ?: "latest",
                    onBack = { navController.popBackStack() },
                    onToast = showToast
                )
            }
            composable(Routes.VOICE_MODE) {
                VoiceCodingScreen(
                    onBack = { navController.popBackStack() },
                    onToast = showToast
                )
            }
            composable(Routes.API_KEYS) {
                ApiKeysScreen(
                    onBack = { navController.popBackStack() },
                    onToast = showToast
                )
            }

            // Group E — MCP, Skills, Appearance, DB/Git, About & Settings
            composable(Routes.SETTINGS_HUB) {
                SettingsHubScreen(onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } })
            }
            composable(Routes.MCP_SERVERS) {
                McpServersScreen(onBack = { navController.popBackStack() }, onToast = showToast)
            }
            composable(Routes.SKILLS_PLUGINS) {
                SkillsPluginsScreen(onBack = { navController.popBackStack() }, onToast = showToast)
            }
            composable(Routes.APPEARANCE) {
                AppearanceScreen(onBack = { navController.popBackStack() }, onToast = showToast)
            }
            composable(Routes.DB_GIT) {
                DbAndGitScreen(onBack = { navController.popBackStack() }, onToast = showToast)
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    onBack = { navController.popBackStack() },
                    onOpenChat = {
                        navController.navigate(Routes.AI_CHAT) { launchSingleTop = true }
                    },
                    onSignedOut = {
                        navController.navigate(Routes.SPLASH) { popUpTo(0) { inclusive = true } }
                    },
                    onToast = showToast
                )
            }
            composable(Routes.ABOUT) {
                AboutUpdatesScreen(onBack = { navController.popBackStack() }, onToast = showToast)
            }
        }

        DonzyxToastOverlay(
            toast = toast,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}
