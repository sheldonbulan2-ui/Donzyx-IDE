package com.donzyx.ide.engine.server

import android.graphics.Bitmap
import android.graphics.Color
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.security.PathSandbox
import com.donzyx.ide.engine.proot.PRootRuntime
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicInteger

data class LocalServerStatus(
    val running: Boolean = false,
    val port: Int = 8080,
    val rootDir: String = "",
    val lanIp: String = "127.0.0.1",
    val requestCount: Int = 0,
    val lastError: String? = null,
    val modeLabel: String = "Stopped",
    val phpEnabled: Boolean = false,
    val sqliteEnabled: Boolean = true,
    val nodeEnabled: Boolean = false,
    val openCodeEnabled: Boolean = false
) {
    val loopbackUrl: String get() = "http://127.0.0.1:$port"
    val lanUrl: String get() = "http://$lanIp:$port"
}

/**
 * Real Local Web Server supporting:
 * 1) Real PHP Built-in Server (`php -S 0.0.0.0:<port>`) inside PRoot when enabled & installed
 * 2) Real Node.js HTTP Server (`node server.js`) inside PRoot when enabled & installed
 * 3) Real embedded HTTP/1.1 preview server (`ServerSocket`) with PathSandbox protection & QR LAN sharing
 */
class LocalWebServerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var runtimeProcess: Process? = null
    private var runtimeLogJob: Job? = null
    private val reqCounter = AtomicInteger(0)

    private val _status = MutableStateFlow(LocalServerStatus(lanIp = detectLanIp()))
    val status: StateFlow<LocalServerStatus> = _status.asStateFlow()

    private var lastProotRuntime: PRootRuntime? = null
    private var lastDistroId: String? = null
    private val _recentLogs = MutableStateFlow<List<String>>(emptyList())
    val recentLogs: StateFlow<List<String>> = _recentLogs.asStateFlow()

    private fun pushLog(line: String) {
        val clean = line.trimEnd()
        if (clean.isEmpty()) return
        DonzyxLogger.info("SRV", clean)
        _recentLogs.value = (_recentLogs.value + clean).takeLast(30)
    }

    suspend fun startWithRuntime(
        prootRuntime: PRootRuntime,
        rootDir: File,
        port: Int,
        preferredDistroId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        stop()
        lastProotRuntime = prootRuntime
        lastDistroId = preferredDistroId
        _recentLogs.value = emptyList()
        if (port !in 1024..65535) {
            return@withContext Result.failure(IllegalArgumentException("Port must be between 1024 and 65535"))
        }
        if (!rootDir.exists()) rootDir.mkdirs()

        val current = _status.value
        val distro = prootRuntime.takeIf { it.isProotBinaryReady() }?.findVerifiedDistroId(preferredDistroId)

        // 1. Real PHP Built-in Server inside PRoot
        if (current.phpEnabled && distro != null && (prootRuntime.hasGuestBinary(distro, "php") || prootRuntime.hasGuestBinary(distro, "php82"))) {
            val phpBin = if (prootRuntime.hasGuestBinary(distro, "php")) "php" else "php82"
            val guestDir = hostToGuestDir(prootRuntime, rootDir)
            val cmd = "$phpBin -S 0.0.0.0:$port -t \"$guestDir\""
            val started = startPRootProcess(prootRuntime, distro, guestDir, cmd, port, rootDir, "PHP 8 (PRoot • $distro)")
            if (started.isSuccess) return@withContext started
            DonzyxLogger.warn("SRV", "PRoot PHP server failed (${started.exceptionOrNull()?.message}); falling back to embedded HTTP")
        }

        // 2. Real Node.js HTTP server inside PRoot
        if (current.nodeEnabled && distro != null && prootRuntime.hasGuestBinary(distro, "node") && File(rootDir, "server.js").exists()) {
            val guestDir = hostToGuestDir(prootRuntime, rootDir)
            val cmd = "PORT=$port node server.js"
            val started = startPRootProcess(prootRuntime, distro, guestDir, cmd, port, rootDir, "Node.js (PRoot • $distro)")
            if (started.isSuccess) return@withContext started
            DonzyxLogger.warn("SRV", "PRoot Node server failed (${started.exceptionOrNull()?.message}); falling back to embedded HTTP")
        }

        // 3. Real embedded HTTP/1.1 preview server
        start(rootDir, port)
    }

    private fun startPRootProcess(
        prootRuntime: PRootRuntime,
        distro: String,
        guestDir: String,
        command: String,
        port: Int,
        rootDir: File,
        label: String
    ): Result<Unit> = runCatching {
        val pb = prootRuntime.buildPRootProcess(distro, command, guestDir)
        val proc = pb.start()
        runtimeProcess = proc
        runtimeLogJob = scope.launch {
            runCatching {
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        pushLog(line)
                        if (line.contains("GET ") || line.contains("POST ")) {
                            val c = reqCounter.incrementAndGet()
                            _status.value = _status.value.copy(requestCount = c)
                        }
                    }
                }
            }
        }
        // Verify port actually binds on 127.0.0.1:<port> (up to 4s)
        var bound = false
        for (attempt in 0 until 20) {
            if (!proc.isAlive) break
            val ok = runCatching {
                Socket().use { s -> s.connect(InetSocketAddress("127.0.0.1", port), 150) }
                true
            }.getOrDefault(false)
            if (ok) {
                bound = true
                break
            }
            Thread.sleep(200L)
        }
        check(bound) { "$label did not bind port $port within 4s" }
        _status.value = _status.value.copy(
            running = true,
            port = port,
            rootDir = rootDir.absolutePath,
            lanIp = detectLanIp(),
            requestCount = 0,
            lastError = null,
            modeLabel = label
        )
        DonzyxLogger.info("SRV", "$label listening on http://127.0.0.1:$port")
    }.onFailure {
        runCatching { runtimeProcess?.destroyForcibly() }
        runtimeProcess = null
        runtimeLogJob?.cancel()
        runtimeLogJob = null
    }

    private fun hostToGuestDir(prootRuntime: PRootRuntime, hostDir: File): String {
        val rel = runCatching {
            hostDir.canonicalFile.relativeTo(prootRuntime.workspaceRoot.canonicalFile).path.replace('\\', '/')
        }.getOrDefault("projects")
        return when {
            rel.isEmpty() || rel == "." -> "/workspace"
            rel.startsWith("..") -> "/workspace/projects"
            else -> "/workspace/$rel"
        }
    }

    fun start(rootDir: File, port: Int): Result<Unit> {
        stop()
        return runCatching {
            require(port in 1024..65535) { "Port must be between 1024 and 65535" }
            if (!rootDir.exists()) rootDir.mkdirs()
            val socket = ServerSocket(port)
            socket.reuseAddress = true
            serverSocket = socket
            reqCounter.set(0)
            val lan = detectLanIp()
            _status.value = _status.value.copy(
                running = true,
                port = port,
                rootDir = rootDir.absolutePath,
                lanIp = lan,
                requestCount = 0,
                lastError = null,
                modeLabel = "Embedded HTTP/1.1 (Static)"
            )
            pushLog("Embedded HTTP/1.1 (Static) listening on http://127.0.0.1:$port (root=${rootDir.name})")

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch { handleClient(client, rootDir) }
                    } catch (e: Exception) {
                        if (!socket.isClosed) {
                            DonzyxLogger.warn("SRV", "Accept error: ${e.message}")
                        }
                        break
                    }
                }
            }
        }.onFailure { err ->
            _status.value = _status.value.copy(
                running = false,
                modeLabel = "Stopped",
                lastError = err.message ?: "Failed to bind port $port"
            )
            DonzyxLogger.error("SRV", "Failed to start server on port $port", err)
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runtimeLogJob?.cancel()
        runtimeLogJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { runtimeProcess?.destroyForcibly() }
        runtimeProcess = null
        if (_status.value.running) {
            DonzyxLogger.info("SRV", "Local server stopped")
        }
        _status.value = _status.value.copy(running = false, modeLabel = "Stopped")
    }

    fun togglePhp(enabled: Boolean) { _status.value = _status.value.copy(phpEnabled = enabled) }
    fun toggleSqlite(enabled: Boolean) { _status.value = _status.value.copy(sqliteEnabled = enabled) }
    fun toggleNode(enabled: Boolean) { _status.value = _status.value.copy(nodeEnabled = enabled) }
    fun toggleOpenCode(enabled: Boolean) { _status.value = _status.value.copy(openCodeEnabled = enabled) }

    suspend fun restart(): Result<Unit> {
        val current = _status.value
        val dir = File(current.rootDir)
        val rt = lastProotRuntime
        return if (current.rootDir.isNotBlank() && dir.exists()) {
            if (rt != null) startWithRuntime(rt, dir, current.port, lastDistroId)
            else start(dir, current.port)
        } else {
            Result.failure(IllegalStateException("Select a Web project root first"))
        }
    }

    private fun handleClient(socket: Socket, rootDir: File) {
        socket.use { s ->
            try {
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                val rawPath = if (parts.size >= 2) parts[1] else "/"
                val cleanPath = URLDecoder.decode(rawPath.substringBefore("?"), "UTF-8")
                    .removePrefix("/")
                    .ifEmpty {
                        when {
                            File(rootDir, "index.html").exists() -> "index.html"
                            File(rootDir, "index.php").exists() -> "index.php"
                            else -> "index.html"
                        }
                    }

                while (true) {
                    val line = reader.readLine()
                    if (line.isNullOrEmpty()) break
                }

                val count = reqCounter.incrementAndGet()
                _status.value = _status.value.copy(requestCount = count)

                val target = runCatching { PathSandbox.resolveSafe(rootDir, cleanPath) }.getOrNull()
                val out = s.getOutputStream()

                if (target == null) {
                    writeResponse(out, "403 Forbidden", "text/plain; charset=utf-8", "Forbidden".toByteArray())
                    return
                }
                if (!target.exists() || target.isDirectory) {
                    val listing = buildDirectoryFallback(rootDir, cleanPath)
                    writeResponse(out, "404 Not Found", "text/html; charset=utf-8", listing.toByteArray())
                    return
                }

                val bytes = if (target.extension.equals("php", ignoreCase = true)) {
                    val raw = target.readText()
                    val previewNote = "<!-- Static preview: toggle PHP Built-in Server (PRoot) for live PHP execution -->\n"
                    val cleaned = raw.replace(Regex("""<\?php[\s\S]*?\?>"""), "")
                    (previewNote + cleaned).toByteArray(Charsets.UTF_8)
                } else {
                    target.readBytes()
                }
                writeResponse(out, "200 OK", mimeType(target.extension), bytes)
            } catch (_: Exception) {
                // Client disconnected
            }
        }
    }

    private fun writeResponse(out: java.io.OutputStream, status: String, contentType: String, body: ByteArray) {
        val headers = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun buildDirectoryFallback(root: File, missing: String): String {
        val links = root.listFiles().orEmpty()
            .filter { it.isFile }
            .joinToString("") { "<li><a style='color:#38BDF8' href='/${it.name}'>${it.name}</a></li>" }
        return """
            <!doctype html><html><body style="font-family:sans-serif;background:#0B0D14;color:#F4F6FB;padding:24px;">
            <h2>404 — /$missing not found</h2><ul>$links</ul></body></html>
        """.trimIndent()
    }

    private fun mimeType(ext: String): String = when (ext.lowercase()) {
        "html", "htm", "php" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "txt", "md", "log" -> "text/plain; charset=utf-8"
        else -> "application/octet-stream"
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        bmp
    }.getOrNull()

    fun detectLanIp(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress ?: "127.0.0.1"
    }.getOrDefault("127.0.0.1")
}
