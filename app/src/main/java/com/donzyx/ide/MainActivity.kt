package com.donzyx.ide

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import kotlinx.coroutines.delay
import java.net.URLDecoder

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as DonzyxApplication).container
        captureOAuthIntent(intent, appContainer)

        setContent {
            CompositionLocalProvider(LocalAppContainer provides appContainer) {
                // Wait for real DataStore read before mounting NavHost to prevent auto-back on recreation
                val settingsOrNull by appContainer.settingsStore.settings.collectAsState(initial = null)
                val settings = settingsOrNull

                DonzyxTheme(
                    themeMode = (settings ?: AppSettings()).themeMode,
                    accentPreset = (settings ?: AppSettings()).accentPreset,
                    editorFont = (settings ?: AppSettings()).editorFont,
                    userReduceMotion = (settings ?: AppSettings()).reduceMotion
                ) {
                    if (settings == null) {
                        Box(
                            modifier = Modifier.fillMaxSize().background(DonzyxThemeTokens.colors.background),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = DonzyxThemeTokens.colors.accent)
                        }
                    } else {
                        val hasSession = appContainer.keystore.hasActiveSession()
                        val startDest = remember {
                            when {
                                !hasSession -> Routes.SPLASH
                                settings.onboardingCompleted -> Routes.HOME
                                else -> settings.currentOnboardingStep.route
                            }
                        }
                        DonzyxAppRoot(startDestination = startDest)
                    }
                }
            }
        }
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
    val reduced = DonzyxThemeTokens.reduceMotion
    var toast by remember { mutableStateOf<ToastMessage?>(null) }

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
                    onSelectStack = { route -> navController.navigate(route) }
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
