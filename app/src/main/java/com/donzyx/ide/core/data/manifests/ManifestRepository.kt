package com.donzyx.ide.core.data.manifests

import android.content.Context
import com.donzyx.ide.core.logging.DonzyxLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

class ManifestRepository(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun loadFreeModels(): FreeModelsManifest = withContext(Dispatchers.IO) {
        readAssetJson("manifests/free_models_manifest.json", FreeModelsManifest.serializer())
            ?: FreeModelsManifest()
    }

    suspend fun loadDistros(): DistrosManifest = withContext(Dispatchers.IO) {
        readAssetJson("manifests/distros_manifest.json", DistrosManifest.serializer())
            ?: DistrosManifest()
    }

    suspend fun loadLocalModels(): LocalModelsManifest = withContext(Dispatchers.IO) {
        readAssetJson("manifests/local_models_manifest.json", LocalModelsManifest.serializer())
            ?: LocalModelsManifest()
    }

    suspend fun loadBundledUpdates(): UpdatesManifest = withContext(Dispatchers.IO) {
        readAssetJson("manifests/updates_manifest.json", UpdatesManifest.serializer())
            ?: UpdatesManifest()
    }

    /** Attempts remote manifest fetch when [remoteUrl] is configured, else returns bundled info. */
    suspend fun checkForUpdates(remoteUrl: String? = null): Result<UpdatesManifest> = withContext(Dispatchers.IO) {
        val target = remoteUrl?.takeIf { it.startsWith("https://") }
        if (target == null) {
            return@withContext Result.success(loadBundledUpdates())
        }
        runCatching {
            val request = Request.Builder().url(target).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                val body = response.body?.string().orEmpty()
                json.decodeFromString(UpdatesManifest.serializer(), body)
            }
        }.onFailure {
            DonzyxLogger.warn("OTA", "Update manifest fetch failed: ${it.message}")
        }
    }

    private fun <T> readAssetJson(path: String, serializer: kotlinx.serialization.DeserializationStrategy<T>): T? =
        runCatching {
            context.assets.open(path).bufferedReader().use { reader ->
                json.decodeFromString(serializer, reader.readText())
            }
        }.onFailure {
            DonzyxLogger.error("DATA", "Failed reading asset manifest $path", it)
        }.getOrNull()
}
