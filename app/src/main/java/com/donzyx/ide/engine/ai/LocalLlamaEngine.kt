package com.donzyx.ide.engine.ai

import com.donzyx.ide.core.data.manifests.LocalModelEntry
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.service.DownloadProgress
import com.donzyx.ide.core.service.ResumableDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class LocalLlamaState(
    val serverRunning: Boolean = false,
    val activeModelFile: String? = null,
    val port: Int = 11434,
    val downloadingModelId: String? = null,
    val downloadProgress: DownloadProgress? = null,
    val lastError: String? = null
) {
    val endpointUrl: String get() = "http://127.0.0.1:$port/v1/chat/completions"
}

/**
 * Manages real Hugging Face .gguf model downloads (resumable + cancel + delete)
 * and launches llama-server / libllama.so when bundled on-device.
 */
class LocalLlamaEngine(
    private val modelsDir: File,
    private val nativeLibDir: File,
    private val downloader: ResumableDownloader
) {
    private val _state = MutableStateFlow(LocalLlamaState())
    val state: StateFlow<LocalLlamaState> = _state.asStateFlow()

    @Volatile
    private var serverProcess: Process? = null

    fun modelFileFor(entry: LocalModelEntry): File = File(modelsDir, "${entry.id}.gguf")

    fun isDownloaded(entry: LocalModelEntry): Boolean {
        val f = modelFileFor(entry)
        return f.exists() && f.length() > 10L * 1024L * 1024L
    }

    fun isLlamaRuntimeInstalled(): Boolean =
        File(nativeLibDir, "libllama-server.so").exists() || File(modelsDir.parentFile, "bin/llama-server").exists()

    /**
     * On-demand downloader for a user-supplied or hosted Android ARM64 llama-server binary
     * so offline .gguf inference can run without bloating the base APK by 10-15 MB.
     */
    suspend fun downloadLlamaServerBinary(downloadUrl: String, expectedSha256: String? = null): Result<File> {
        val binDir = File(modelsDir.parentFile, "bin").apply { mkdirs() }
        val dest = File(binDir, "llama-server")
        val res = downloader.download(
            url = downloadUrl.trim(),
            destination = dest,
            expectedSha256 = expectedSha256.orEmpty()
        ) { p ->
            _state.value = _state.value.copy(downloadingModelId = "llama-server", downloadProgress = p)
        }
        res.onSuccess { file ->
            file.setExecutable(true, false)
        }
        _state.value = _state.value.copy(
            downloadingModelId = null,
            downloadProgress = null,
            lastError = res.exceptionOrNull()?.message
        )
        return res
    }

    suspend fun downloadModel(entry: LocalModelEntry): Result<File> {
        modelsDir.mkdirs()
        _state.value = _state.value.copy(downloadingModelId = entry.id, downloadProgress = null, lastError = null)
        val res = downloader.download(
            url = entry.downloadUrl,
            destination = modelFileFor(entry),
            expectedSha256 = entry.sha256
        ) { p ->
            _state.value = _state.value.copy(downloadProgress = p)
        }
        _state.value = _state.value.copy(
            downloadingModelId = null,
            downloadProgress = null,
            lastError = res.exceptionOrNull()?.message
        )
        return res
    }

    fun deleteModel(entry: LocalModelEntry): Boolean {
        val f = modelFileFor(entry)
        val part = File(modelsDir, "${entry.id}.gguf.part")
        if (part.exists()) part.delete()
        return if (f.exists()) f.delete() else false
    }

    suspend fun startServer(entry: LocalModelEntry, port: Int = 11434): Result<String> = withContext(Dispatchers.IO) {
        stopServer()
        runCatching {
            val modelFile = modelFileFor(entry)
            check(isDownloaded(entry)) { "Model not downloaded yet: ${entry.name}" }
            val bin = listOf(
                File(nativeLibDir, "libllama-server.so"),
                File(modelsDir.parentFile, "bin/llama-server")
            ).firstOrNull { it.exists() }
                ?: error("llama-server binary is not bundled yet. Add libllama-server.so to jniLibs/arm64-v8a/ or point Custom API to a LAN Ollama server.")

            val proc = ProcessBuilder(
                bin.absolutePath,
                "-m", modelFile.absolutePath,
                "--host", "127.0.0.1",
                "--port", port.toString(),
                "-c", "4096"
            ).redirectErrorStream(true).start()
            serverProcess = proc
            _state.value = _state.value.copy(serverRunning = true, activeModelFile = modelFile.name, port = port, lastError = null)
            DonzyxLogger.info("AI", "Started llama-server on http://127.0.0.1:$port with ${modelFile.name}")
            "http://127.0.0.1:$port/v1/chat/completions"
        }.onFailure { err ->
            _state.value = _state.value.copy(serverRunning = false, lastError = err.message)
        }
    }

    fun stopServer() {
        serverProcess?.let { runCatching { it.destroyForcibly() } }
        serverProcess = null
        _state.value = _state.value.copy(serverRunning = false, activeModelFile = null)
    }
}
