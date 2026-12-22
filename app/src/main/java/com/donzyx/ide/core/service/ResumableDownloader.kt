package com.donzyx.ide.core.service

import com.donzyx.ide.core.logging.DonzyxLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class DownloadProgress(
    val bytesRead: Long,
    val totalBytes: Long,
    val speedBps: Long,
    val etaSec: Long?
)

/**
 * Resumable HTTP Range downloader with optional SHA-256 verification and atomic rename.
 */
class ResumableDownloader(private val client: OkHttpClient) {

    suspend fun download(
        url: String,
        destination: File,
        expectedSha256: String = "",
        onProgress: (DownloadProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destination.parentFile?.mkdirs()
            val partFile = File(destination.parentFile, "${destination.name}.part")
            val existingBytes = if (partFile.exists()) partFile.length() else 0L

            val reqBuilder = Request.Builder().url(url).get()
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            DonzyxLogger.info("NET", "Downloading ${destination.name} (resume offset: $existingBytes bytes)")

            client.newCall(reqBuilder.build()).execute().use { response ->
                val isPartial = response.code == 206
                check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }

                val body = response.body ?: error("Empty HTTP response body")
                val contentLength = body.contentLength()
                val startOffset = if (isPartial) existingBytes else 0L
                val totalBytes = if (contentLength > 0L) startOffset + contentLength else -1L

                RandomAccessFile(partFile, "rw").use { raf ->
                    if (isPartial) raf.seek(startOffset) else raf.setLength(0L)
                    val buffer = ByteArray(16 * 1024)
                    var bytesReadTotal = startOffset
                    val startTime = System.currentTimeMillis()
                    var lastEmit = 0L

                    body.byteStream().use { input ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n == -1) break
                            raf.write(buffer, 0, n)
                            bytesReadTotal += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L) {
                                val elapsedSec = ((now - startTime) / 1000.0).coerceAtLeast(0.1)
                                val speed = ((bytesReadTotal - startOffset) / elapsedSec).toLong()
                                val eta = if (totalBytes > 0L && speed > 0L) {
                                    ((totalBytes - bytesReadTotal).coerceAtLeast(0L)) / speed
                                } else null
                                onProgress(DownloadProgress(bytesReadTotal, totalBytes, speed, eta))
                                lastEmit = now
                            }
                        }
                    }
                    onProgress(DownloadProgress(bytesReadTotal, if (totalBytes > 0L) totalBytes else bytesReadTotal, 0L, 0L))
                }
            }

            if (expectedSha256.isNotBlank()) {
                val actual = sha256File(partFile)
                if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                    partFile.delete()
                    error("SHA-256 verification failed for ${destination.name}")
                }
                DonzyxLogger.info("SEC", "SHA-256 verified for ${destination.name}")
            }

            if (destination.exists()) destination.delete()
            check(partFile.renameTo(destination)) { "Failed finalizing downloaded file ${destination.name}" }
            destination
        }
    }

    companion object {
        fun sha256File(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(Locale.US, it) }
        }
    }
}
