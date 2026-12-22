package com.donzyx.ide.engine.explorer

import com.donzyx.ide.core.security.PathSandbox
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class WorkspaceEntry(
    val file: File,
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val depth: Int
)

/**
 * Sandboxed filesystem operations for the File Explorer and AI tools.
 * Every operation enforces [PathSandbox.resolveSafe].
 */
object FileWorkspaceManager {

    fun listTree(
        rootDir: File,
        showHidden: Boolean = false,
        expandedPaths: Set<String> = emptySet(),
        searchQuery: String = ""
    ): List<WorkspaceEntry> {
        if (!rootDir.exists()) return emptyList()
        val q = searchQuery.trim().lowercase()
        val result = mutableListOf<WorkspaceEntry>()

        if (q.isNotEmpty()) {
            rootDir.walkTopDown().forEach { f ->
                if (f == rootDir) return@forEach
                val rel = f.relativeTo(rootDir).path.replace('\\', '/')
                if (!showHidden && rel.split('/').any { it.startsWith('.') }) return@forEach
                if (f.name.lowercase().contains(q) || rel.lowercase().contains(q)) {
                    result.add(
                        WorkspaceEntry(
                            file = f,
                            relativePath = rel,
                            name = f.name,
                            isDirectory = f.isDirectory,
                            sizeBytes = if (f.isFile) f.length() else 0L,
                            lastModifiedMs = f.lastModified(),
                            depth = 0
                        )
                    )
                }
            }
            return result.sortedWith(compareBy({ !it.isDirectory }, { it.relativePath.lowercase() }))
        }

        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles().orEmpty()
                .filter { showHidden || !it.name.startsWith('.') }
                .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            for (child in children) {
                val rel = child.relativeTo(rootDir).path.replace('\\', '/')
                result.add(
                    WorkspaceEntry(
                        file = child,
                        relativePath = rel,
                        name = child.name,
                        isDirectory = child.isDirectory,
                        sizeBytes = if (child.isFile) child.length() else 0L,
                        lastModifiedMs = child.lastModified(),
                        depth = depth
                    )
                )
                if (child.isDirectory && expandedPaths.contains(rel)) {
                    walk(child, depth + 1)
                }
            }
        }
        walk(rootDir, 0)
        return result
    }

    fun createFile(rootDir: File, relativePath: String, content: String = ""): Result<File> = runCatching {
        val target = PathSandbox.resolveSafe(rootDir, relativePath)
        target.parentFile?.mkdirs()
        if (!target.exists()) target.writeText(content, Charsets.UTF_8)
        target
    }

    fun createFolder(rootDir: File, relativePath: String): Result<File> = runCatching {
        val target = PathSandbox.resolveSafe(rootDir, relativePath)
        check(target.exists() || target.mkdirs()) { "Could not create folder: $relativePath" }
        target
    }

    fun rename(rootDir: File, relativePath: String, newName: String): Result<File> = runCatching {
        val clean = newName.trim().replace('/', '_').replace('\\', '_')
        require(clean.isNotEmpty()) { "Name cannot be empty" }
        val src = PathSandbox.resolveSafe(rootDir, relativePath)
        val dst = PathSandbox.resolveSafe(rootDir, File(src.parentFile, clean).relativeTo(rootDir).path)
        check(src.renameTo(dst)) { "Rename failed" }
        dst
    }

    fun delete(rootDir: File, relativePath: String): Result<Unit> = runCatching {
        val target = PathSandbox.resolveSafe(rootDir, relativePath)
        require(target.canonicalFile != rootDir.canonicalFile) { "Cannot delete project root" }
        check(target.deleteRecursively()) { "Delete failed" }
    }

    fun exportZip(projectRoot: File, destinationZip: File): Result<File> = runCatching {
        destinationZip.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(destinationZip)).use { zos ->
            projectRoot.walkTopDown().filter { it.isFile }.forEach { file ->
                val rel = file.relativeTo(projectRoot).path.replace('\\', '/')
                zos.putNextEntry(ZipEntry(rel))
                FileInputStream(file).use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        destinationZip
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
        else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
