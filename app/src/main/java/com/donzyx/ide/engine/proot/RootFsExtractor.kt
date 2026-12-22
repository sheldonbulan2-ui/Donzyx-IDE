package com.donzyx.ide.engine.proot

import android.system.Os
import com.donzyx.ide.core.security.PathSandbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/**
 * Real streaming RootFS archive extractor (.tar.gz / .tar.xz) using Apache Commons Compress.
 * - Rejects ZipSlip / path-traversal entries strictly
 * - Recreates directories, regular files, executable/POSIX mode bits, and symbolic/hard links
 * - Emits real entry counts for UI progress
 */
object RootFsExtractor {

    fun isValidArchiveHeader(archiveFile: File): Boolean {
        if (!archiveFile.exists() || archiveFile.length() < 64L) return false
        val magic = ByteArray(6)
        FileInputStream(archiveFile).use { input ->
            if (input.read(magic) < 6) return false
        }
        val isGzip = magic[0] == 0x1F.toByte() && magic[1] == 0x8B.toByte()
        val isXz = magic[0] == 0xFD.toByte() && magic[1] == 0x37.toByte() &&
            magic[2] == 0x7A.toByte() && magic[3] == 0x58.toByte() &&
            magic[4] == 0x5A.toByte() && magic[5] == 0x00.toByte()
        return isGzip || isXz
    }

    suspend fun extract(
        archiveFile: File,
        targetDir: File,
        onProgress: (entriesExtracted: Int, currentEntry: String) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(isValidArchiveHeader(archiveFile)) {
                "Invalid or corrupted RootFS archive header: ${archiveFile.name}"
            }
            if (!targetDir.exists()) targetDir.mkdirs()
            val canonicalRoot = targetDir.canonicalFile

            val raw = BufferedInputStream(FileInputStream(archiveFile), 64 * 1024)
            val decompressed = when {
                archiveFile.name.endsWith(".tar.xz", true) || archiveFile.name.endsWith(".txz", true) ->
                    XZCompressorInputStream(raw)
                else -> GzipCompressorInputStream(raw)
            }

            var count = 0
            TarArchiveInputStream(BufferedInputStream(decompressed, 64 * 1024)).use { tis ->
                var entry: TarArchiveEntry?
                val buf = ByteArray(32 * 1024)
                while (tis.nextEntry.also { entry = it } != null) {
                    coroutineContext.ensureActive()
                    val e = entry ?: break
                    val cleanName = e.name.removePrefix("./").trimStart('/')
                    if (cleanName.isEmpty() || cleanName == ".") continue

                    val dest = resolveEntrySafe(canonicalRoot, cleanName)
                        ?: throw SecurityException("Blocked ZipSlip archive entry: ${e.name}")

                    when {
                        e.isDirectory -> {
                            dest.mkdirs()
                            applyMode(dest, e.mode)
                        }
                        e.isSymbolicLink -> {
                            dest.parentFile?.mkdirs()
                            if (dest.exists() || isSymlink(dest)) dest.delete()
                            runCatching { Os.symlink(e.linkName, dest.absolutePath) }
                        }
                        e.isLink -> {
                            val linkTarget = resolveEntrySafe(canonicalRoot, e.linkName.removePrefix("./").trimStart('/'))
                            if (linkTarget != null && linkTarget.exists()) {
                                dest.parentFile?.mkdirs()
                                if (dest.exists()) dest.delete()
                                runCatching { Os.link(linkTarget.absolutePath, dest.absolutePath) }
                                    .onFailure { linkTarget.copyTo(dest, overwrite = true) }
                            }
                        }
                        e.isFile -> {
                            dest.parentFile?.mkdirs()
                            FileOutputStream(dest).use { out ->
                                var n: Int
                                while (tis.read(buf).also { n = it } != -1) {
                                    out.write(buf, 0, n)
                                }
                            }
                            applyMode(dest, e.mode)
                        }
                    }
                    count++
                    if (count % 120 == 0 || count <= 5) {
                        onProgress(count, cleanName)
                    }
                }
            }
            check(count > 20) { "Extracted archive appears incomplete ($count entries)" }
            onProgress(count, "Extraction finished ($count entries)")
            count
        }
    }

    private fun resolveEntrySafe(canonicalRoot: File, relativeName: String): File? {
        if (relativeName.contains('\u0000')) return null
        val norm = relativeName.replace('\\', '/')
        if (norm.split('/').any { it == ".." }) return null
        val rootPath = canonicalRoot.path
        val candidate = File(canonicalRoot, norm)
        // Use parent canonicalization so symlinks themselves aren't followed outside root
        val parent = candidate.parentFile?.canonicalFile ?: canonicalRoot
        val parentPath = parent.path
        val inside = parentPath == rootPath ||
            parentPath.startsWith(if (rootPath.endsWith(File.separator)) rootPath else rootPath + File.separator)
        return if (inside) File(parent, candidate.name) else null
    }

    private fun applyMode(file: File, mode: Int) {
        val permBits = mode and 0x1FF // rwxrwxrwx
        runCatching { Os.chmod(file.absolutePath, permBits) }
            .onFailure {
                file.setReadable((permBits and 0x100) != 0, false)
                file.setWritable((permBits and 0x80) != 0, false)
                file.setExecutable((permBits and 0x40) != 0, false)
            }
    }

    private fun isSymlink(file: File): Boolean = runCatching {
        val stat = Os.lstat(file.absolutePath)
        android.system.OsConstants.S_ISLNK(stat.st_mode)
    }.getOrDefault(false)
}
