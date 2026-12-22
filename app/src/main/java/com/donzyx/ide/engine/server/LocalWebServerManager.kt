package com.donzyx.ide.engine.server

import android.graphics.Bitmap
import android.graphics.Color
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.core.security.PathSandbox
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
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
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
    val phpEnabled: Boolean = false,
    val sqliteEnabled: Boolean = true,
    val nodeEnabled: Boolean = false,
    val openCodeEnabled: Boolean = false
) {
    val loopbackUrl: String get() = "http://127.0.0.1:$port"
    val lanUrl: String get() = "http://$lanIp:$port"
}

/**
 * Real embedded HTTP/1.1 preview server serving files from a project root on
 * 127.0.0.1:<port> (and local Wi-Fi interfaces) with PathSandbox protection,
 * request telemetry, and ZXing LAN QR code generation.
 */
class LocalWebServerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val reqCounter = AtomicInteger(0)

    private val _status = MutableStateFlow(LocalServerStatus(lanIp = detectLanIp()))
    val status: StateFlow<LocalServerStatus> = _status.asStateFlow()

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
                lastError = null
            )
            DonzyxLogger.info("SRV", "Local HTTP server started on http://127.0.0.1:$port (root=${rootDir.name})")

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
            _status.value = _status.value.copy(running = false, lastError = err.message ?: "Failed to bind port $port")
            DonzyxLogger.error("SRV", "Failed to start server on port $port", err)
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        if (_status.value.running) {
            DonzyxLogger.info("SRV", "Local HTTP server stopped")
        }
        _status.value = _status.value.copy(running = false)
    }

    fun togglePhp(enabled: Boolean) { _status.value = _status.value.copy(phpEnabled = enabled) }
    fun toggleSqlite(enabled: Boolean) { _status.value = _status.value.copy(sqliteEnabled = enabled) }
    fun toggleNode(enabled: Boolean) { _status.value = _status.value.copy(nodeEnabled = enabled) }
    fun toggleOpenCode(enabled: Boolean) { _status.value = _status.value.copy(openCodeEnabled = enabled) }

    fun restart(): Result<Unit> {
        val current = _status.value
        val dir = File(current.rootDir)
        return if (current.rootDir.isNotBlank() && dir.exists()) {
            start(dir, current.port)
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

                // Consume headers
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
                    // Strip simple <?php ... ?> blocks for safe static preview when PRoot PHP binary is absent
                    val raw = target.readText()
                    val previewNote = "<!-- Rendered by Donzyx embedded HTTP server; enable PRoot PHP for dynamic PHP execution -->\n"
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
