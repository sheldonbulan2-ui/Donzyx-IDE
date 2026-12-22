package com.donzyx.ide

import android.content.Context
import android.provider.Settings
import com.donzyx.ide.core.data.database.AppDatabase
import com.donzyx.ide.core.data.datastore.SettingsDataStore
import com.donzyx.ide.core.data.manifests.ManifestRepository
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.security.DeviceIdService
import com.donzyx.ide.core.security.KeystoreManager
import com.donzyx.ide.core.service.ResumableDownloader
import com.donzyx.ide.engine.ai.AiRouter
import com.donzyx.ide.engine.proot.PRootRuntime
import com.donzyx.ide.engine.server.LocalWebServerManager
import com.donzyx.ide.engine.terminal.PtySessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    val keystore = KeystoreManager(context)
    val settingsStore = SettingsDataStore(context)
    val database = AppDatabase.getInstance(context)
    val manifestRepo = ManifestRepository(context, okHttpClient)
    val downloader = ResumableDownloader(okHttpClient)
    val prootRuntime = PRootRuntime(context, downloader)
    val webServer = LocalWebServerManager()
    val aiRouter = AiRouter(okHttpClient)
    val terminalManager = PtySessionManager(prootRuntime.projectsDir)

    val deviceId: String by lazy {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        }.getOrDefault("")
        DeviceIdService(keystore, androidId).getOrCreateDeviceId()
    }

    init {
        prootRuntime.ensureDirectories()
        DonzyxLogger.init(prootRuntime.logsDir)
        DonzyxLogger.info("SYS", "Donzyx IDE initialized (device=$deviceId)")

        appScope.launch {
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
