package com.donzyx.ide

import android.content.Context
import android.provider.Settings
import com.donzyx.ide.core.auth.AuthService
import com.donzyx.ide.core.data.database.AppDatabase
import com.donzyx.ide.core.data.datastore.SettingsDataStore
import com.donzyx.ide.core.data.manifests.ManifestRepository
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.security.DeviceIdService
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.service.ResumableDownloader
import com.donzyx.ide.engine.ai.AiRouter
import com.donzyx.ide.engine.ai.LocalLlamaEngine
import com.donzyx.ide.engine.builders.CloudBuildClient
import com.donzyx.ide.engine.proot.PRootRuntime
import com.donzyx.ide.engine.server.LocalWebServerManager
import com.donzyx.ide.engine.terminal.PtySessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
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
    val prootRuntime = PRootRuntime(context, downloader)
    val webServer = LocalWebServerManager()
    val aiRouter = AiRouter(okHttpClient)
    val cloudBuild = CloudBuildClient(okHttpClient)
    val localLlama = LocalLlamaEngine(
        modelsDir = prootRuntime.localModelsDir,
        nativeLibDir = File(context.applicationInfo.nativeLibraryDir),
        downloader = downloader
    )
    val terminalManager = PtySessionManager(prootRuntime.projectsDir, prootRuntime)
    val pendingOAuthUri = MutableStateFlow<Uri?>(null)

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

        appScope.launch {
            runCatching {
                val activeDistro = settingsStore.settings.first().activeDistroId
                terminalManager.activeDistroId = activeDistro
            }
            seedDefaultsIfEmpty()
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
