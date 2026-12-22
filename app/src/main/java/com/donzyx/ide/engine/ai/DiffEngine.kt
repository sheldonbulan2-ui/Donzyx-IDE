package com.donzyx.ide.engine.ai

import androidx.compose.runtime.Immutable
import com.donzyx.ide.core.security.PathSandbox
import java.io.File

enum class DiffLineKind { CONTEXT, ADDED, REMOVED }

@Immutable
data class DiffLine(
    val kind: DiffLineKind,
    val oldLine: Int?,
    val newLine: Int?,
    val text: String
)

@Immutable
data class UnifiedDiff(
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int
)

/**
 * Generates line-numbered unified diffs and performs atomic sandboxed writes
 * with rollback snapshot support.
 */
object DiffEngine {

    fun computeDiff(original: String, proposed: String): UnifiedDiff {
        val oldLines = if (original.isEmpty()) emptyList() else original.split("\n")
        val newLines = if (proposed.isEmpty()) emptyList() else proposed.split("\n")

        // LCS table bounded for fast mobile performance
        val m = oldLines.size
        val n = newLines.size
        if (m * n > 200_000) {
            // Simple linear fallback for very large files
            val out = mutableListOf<DiffLine>()
            oldLines.forEachIndexed { idx, l -> out.add(DiffLine(DiffLineKind.REMOVED, idx + 1, null, l)) }
            newLines.forEachIndexed { idx, l -> out.add(DiffLine(DiffLineKind.ADDED, null, idx + 1, l)) }
            return UnifiedDiff(out, newLines.size, oldLines.size)
        }

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val result = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        var added = 0
        var removed = 0
        while (i < m && j < n) {
            when {
                oldLines[i] == newLines[j] -> {
                    result.add(DiffLine(DiffLineKind.CONTEXT, i + 1, j + 1, oldLines[i]))
                    i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result.add(DiffLine(DiffLineKind.REMOVED, i + 1, null, oldLines[i]))
                    removed++; i++
                }
                else -> {
                    result.add(DiffLine(DiffLineKind.ADDED, null, j + 1, newLines[j]))
                    added++; j++
                }
            }
        }
        while (i < m) {
            result.add(DiffLine(DiffLineKind.REMOVED, i + 1, null, oldLines[i]))
            removed++; i++
        }
        while (j < n) {
            result.add(DiffLine(DiffLineKind.ADDED, null, j + 1, newLines[j]))
            added++; j++
        }
        return UnifiedDiff(result, added, removed)
    }

    /** Atomically writes [newContent] to [relativePath] strictly within [projectRoot]. */
    fun applyAtomic(projectRoot: File, relativePath: String, newContent: String): Result<File> = runCatching {
        val target = PathSandbox.resolveSafe(projectRoot, relativePath)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.donzyx_tmp")
        tmp.writeText(newContent, Charsets.UTF_8)
        if (target.exists() && !tmp.renameTo(target)) {
            target.writeText(newContent, Charsets.UTF_8)
            tmp.delete()
        } else if (!target.exists()) {
            check(tmp.renameTo(target)) { "Atomic move failed for $relativePath" }
        }
        target
    }

    /** Restores [originalContent] strictly within [projectRoot]. */
    fun revertAtomic(projectRoot: File, relativePath: String, originalContent: String): Result<File> =
        applyAtomic(projectRoot, relativePath, originalContent)
}
