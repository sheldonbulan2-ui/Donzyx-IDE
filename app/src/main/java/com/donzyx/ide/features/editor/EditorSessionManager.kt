package com.donzyx.ide.features.editor

import com.donzyx.ide.core.security.PathSandbox
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class ProjectEditorSession(
    val openTabs: List<String> = emptyList(),
    val activeTab: String = "",
    val buffers: Map<String, String> = emptyMap(),
    val dirtyTabs: Set<String> = emptySet()
)

/**
 * Process-lifetime multi-file editor session store keyed by projectId.
 * Preserves open tabs, unsaved in-memory text buffers, and dirty flags across
 * tab switches and screen navigation (Explorer, AI Chat, Terminal).
 */
class EditorSessionManager {
    private val sessions = ConcurrentHashMap<String, ProjectEditorSession>()

    private fun keyFor(projectId: String?): String =
        projectId?.takeIf { it.isNotBlank() } ?: "default"

    fun getSession(projectId: String?): ProjectEditorSession =
        sessions[keyFor(projectId)] ?: ProjectEditorSession()

    @Synchronized
    fun openFile(projectId: String?, rootDir: File, relativePath: String): ProjectEditorSession {
        val cleanPath = relativePath.trim().replace('\\', '/').trimStart('/')
        val k = keyFor(projectId)
        val current = sessions[k] ?: ProjectEditorSession()
        if (cleanPath.isBlank()) return current

        val nextTabs = if (cleanPath in current.openTabs) current.openTabs else current.openTabs + cleanPath
        val nextBuffers = if (current.buffers.containsKey(cleanPath)) {
            current.buffers
        } else {
            val diskText = readFromDisk(rootDir, cleanPath)
            current.buffers + (cleanPath to diskText)
        }
        val updated = current.copy(
            openTabs = nextTabs,
            activeTab = cleanPath,
            buffers = nextBuffers
        )
        sessions[k] = updated
        return updated
    }

    @Synchronized
    fun reloadFromDiskIfClean(projectId: String?, rootDir: File, relativePath: String): String {
        val cleanPath = relativePath.trim().replace('\\', '/').trimStart('/')
        val k = keyFor(projectId)
        val current = sessions[k] ?: ProjectEditorSession()
        if (cleanPath.isBlank()) return ""
        if (cleanPath in current.dirtyTabs && current.buffers.containsKey(cleanPath)) {
            return current.buffers[cleanPath].orEmpty()
        }
        val diskText = readFromDisk(rootDir, cleanPath)
        sessions[k] = current.copy(buffers = current.buffers + (cleanPath to diskText))
        return diskText
    }

    @Synchronized
    fun switchTab(
        projectId: String?,
        rootDir: File,
        targetPath: String,
        previousTab: String?,
        previousEditorText: String?
    ): ProjectEditorSession {
        val k = keyFor(projectId)
        var current = sessions[k] ?: ProjectEditorSession()
        val prev = previousTab?.trim()?.replace('\\', '/')?.trimStart('/').orEmpty()
        if (prev.isNotBlank() && previousEditorText != null && prev in current.openTabs) {
            val prevSaved = readFromDisk(rootDir, prev)
            val isNowDirty = previousEditorText != prevSaved
            current = current.copy(
                buffers = current.buffers + (prev to previousEditorText),
                dirtyTabs = if (isNowDirty) current.dirtyTabs + prev else current.dirtyTabs - prev
            )
        }
        val cleanTarget = targetPath.trim().replace('\\', '/').trimStart('/')
        if (cleanTarget.isBlank()) {
            sessions[k] = current
            return current
        }
        val nextTabs = if (cleanTarget in current.openTabs) current.openTabs else current.openTabs + cleanTarget
        val nextBuffers = if (current.buffers.containsKey(cleanTarget)) {
            current.buffers
        } else {
            current.buffers + (cleanTarget to readFromDisk(rootDir, cleanTarget))
        }
        val updated = current.copy(
            openTabs = nextTabs,
            activeTab = cleanTarget,
            buffers = nextBuffers
        )
        sessions[k] = updated
        return updated
    }

    @Synchronized
    fun updateBuffer(projectId: String?, relativePath: String, newText: String, markDirty: Boolean = true): ProjectEditorSession {
        val cleanPath = relativePath.trim().replace('\\', '/').trimStart('/')
        val k = keyFor(projectId)
        val current = sessions[k] ?: ProjectEditorSession()
        if (cleanPath.isBlank()) return current
        val updated = current.copy(
            buffers = current.buffers + (cleanPath to newText),
            dirtyTabs = if (markDirty) current.dirtyTabs + cleanPath else current.dirtyTabs
        )
        sessions[k] = updated
        return updated
    }

    @Synchronized
    fun markSaved(projectId: String?, relativePath: String, savedText: String): ProjectEditorSession {
        val cleanPath = relativePath.trim().replace('\\', '/').trimStart('/')
        val k = keyFor(projectId)
        val current = sessions[k] ?: ProjectEditorSession()
        val updated = current.copy(
            buffers = current.buffers + (cleanPath to savedText),
            dirtyTabs = current.dirtyTabs - cleanPath
        )
        sessions[k] = updated
        return updated
    }

    @Synchronized
    fun closeTab(projectId: String?, relativePath: String): ProjectEditorSession {
        val cleanPath = relativePath.trim().replace('\\', '/').trimStart('/')
        val k = keyFor(projectId)
        val current = sessions[k] ?: ProjectEditorSession()
        val remaining = current.openTabs.filterNot { it == cleanPath }
        val nextActive = when {
            current.activeTab != cleanPath -> current.activeTab
            remaining.isNotEmpty() -> remaining.last()
            else -> ""
        }
        val updated = current.copy(
            openTabs = remaining,
            activeTab = nextActive,
            buffers = current.buffers - cleanPath,
            dirtyTabs = current.dirtyTabs - cleanPath
        )
        sessions[k] = updated
        return updated
    }

    @Synchronized
    fun saveAllDirty(projectId: String?, rootDir: File): Result<Int> = runCatching {
        val k = keyFor(projectId)
        val current = sessions[k] ?: return@runCatching 0
        var savedCount = 0
        for (rel in current.dirtyTabs) {
            val content = current.buffers[rel] ?: continue
            val f = PathSandbox.resolveSafe(rootDir, rel)
            f.parentFile?.mkdirs()
            f.writeText(content, Charsets.UTF_8)
            savedCount++
        }
        sessions[k] = current.copy(dirtyTabs = emptySet())
        savedCount
    }

    fun listProjectFiles(rootDir: File, maxCount: Int = 200): List<String> {
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
        val ignoredDirs = setOf(".git", "node_modules", ".gradle", "build", ".idea", "__pycache__", ".venv")
        val binaryExts = setOf("png", "jpg", "jpeg", "webp", "gif", "ico", "apk", "jar", "so", "zip", "tar", "gz", "xz", "pdf", "db", "sqlite", "sqlite3", "jks", "keystore")
        val results = mutableListOf<String>()
        fun walk(dir: File) {
            if (results.size >= maxCount) return
            val children = dir.listFiles()?.sortedWith(compareBy<File> { !it.isFile }.thenBy { it.name.lowercase() }) ?: return
            for (child in children) {
                if (results.size >= maxCount) return
                if (child.isDirectory) {
                    if (child.name !in ignoredDirs && !child.name.startsWith(".donzyx")) {
                        walk(child)
                    }
                } else {
                    val ext = child.extension.lowercase()
                    if (ext !in binaryExts && child.length() <= 1_500_000L) {
                        val rel = runCatching {
                            child.relativeTo(rootDir).path.replace('\\', '/')
                        }.getOrDefault("")
                        if (rel.isNotBlank() && !rel.startsWith("..")) {
                            results.add(rel)
                        }
                    }
                }
            }
        }
        walk(rootDir)
        return results
    }

    private fun readFromDisk(rootDir: File, relativePath: String): String =
        runCatching {
            val f = PathSandbox.resolveSafe(rootDir, relativePath)
            if (f.exists() && f.isFile) f.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
}
