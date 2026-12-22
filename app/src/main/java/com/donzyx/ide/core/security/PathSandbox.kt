package com.donzyx.ide.core.security

import java.io.File

/**
 * Enforces strict canonical-path containment so neither the file explorer nor
 * autonomous AI tools can read, write, move, or delete outside the project root.
 */
object PathSandbox {

    class PathTraversalException(message: String) : SecurityException(message)

    /**
     * Resolves [relativePath] strictly within [rootDir] and throws
     * [PathTraversalException] if the canonical target escapes [rootDir].
     */
    fun resolveSafe(rootDir: File, relativePath: String): File {
        require(!relativePath.contains('\u0000')) { "Invalid null byte in path" }
        val normalized = relativePath.trim().replace('\\', '/')
        if (normalized.isEmpty() || normalized == ".") {
            return rootDir.canonicalFile
        }
        val canonicalRoot = rootDir.canonicalFile
        val candidate = if (File(normalized).isAbsolute) {
            File(normalized)
        } else {
            File(canonicalRoot, normalized)
        }
        val canonicalTarget = candidate.canonicalFile
        val rootPath = canonicalRoot.path
        val targetPath = canonicalTarget.path
        val inside = targetPath == rootPath ||
            targetPath.startsWith(if (rootPath.endsWith(File.separator)) rootPath else rootPath + File.separator)
        if (!inside) {
            throw PathTraversalException("Blocked path traversal outside workspace root: $relativePath")
        }
        return canonicalTarget
    }

    fun isSafe(rootDir: File, relativePath: String): Boolean = runCatching {
        resolveSafe(rootDir, relativePath)
    }.isSuccess

    /** Validates a single directory/project slug name. */
    fun sanitizeProjectName(raw: String): String = raw
        .trim()
        .replace(Regex("""[^A-Za-z0-9._\-]"""), "-")
        .replace(Regex("""-+"""), "-")
        .trim('-', '.')
        .take(48)

    fun isValidPackageId(pkg: String): Boolean =
        Regex("""^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$""").matches(pkg.trim())

    fun isValidPort(portText: String): Boolean {
        val port = portText.trim().toIntOrNull() ?: return false
        return port in 1024..65535
    }
}
