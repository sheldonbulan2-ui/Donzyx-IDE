package com.donzyx.ide.engine.terminal

import androidx.compose.runtime.Immutable
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.engine.proot.PRootRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TerminalLineKind { PROMPT, OUTPUT, ERROR, WARNING, INFO, SUCCESS }

@Immutable
data class TerminalLine(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val kind: TerminalLineKind = TerminalLineKind.OUTPUT
)

@Immutable
data class TerminalTab(
    val id: String,
    val title: String,
    val workingDir: String,
    val lines: List<TerminalLine>,
    val running: Boolean = false,
    val lastExitCode: Int? = null,
    val phantomKilled: Boolean = false,
    val usingPRoot: Boolean = false
)

/**
 * Real interactive process executor running commands inside PRoot Linux RootFS
 * when installed & verified, or Android /system/bin/sh otherwise.
 * Supports Ctrl+C (destroy active Process), ANSI stripping, and bounded scrollback.
 */
class PtySessionManager(
    private val defaultWorkingDir: File,
    private val prootRuntime: PRootRuntime? = null
) {
    private val ansiRegex = Regex("""\u001B\[[0-9;]*[A-Za-z]""")
    private val maxLines = 800
    private val activeProcesses = ConcurrentHashMap<String, Process>()

    @Volatile
    var activeDistroId: String = "ubuntu-24.04"

    private val initialTabs = listOf(
        createTab("bash", "bash (Linux)", defaultWorkingDir.absolutePath),
        createTab("opencode", "OpenCode CLI", defaultWorkingDir.absolutePath),
        createTab("python", "Python REPL", defaultWorkingDir.absolutePath),
        createTab("cpp", "GCC/CMake", defaultWorkingDir.absolutePath),
        createTab("php", "PHP Server", defaultWorkingDir.absolutePath),
        createTab("errors", "Error Logs", defaultWorkingDir.absolutePath)
    )

    private val _tabs = MutableStateFlow(initialTabs)
    val tabs: StateFlow<List<TerminalTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow("bash")
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    fun selectTab(tabId: String) {
        _activeTabId.value = tabId
    }

    fun addTab(title: String = "sh-${_tabs.value.size + 1}") {
        val tab = createTab(UUID.randomUUID().toString().take(8), title, defaultWorkingDir.absolutePath)
        _tabs.value = _tabs.value + tab
        _activeTabId.value = tab.id
    }

    fun clearTab(tabId: String) {
        updateTab(tabId) { it.copy(lines = emptyList(), phantomKilled = false) }
    }

    fun cancelRunning(tabId: String) {
        activeProcesses.remove(tabId)?.let { proc ->
            runCatching { proc.destroyForcibly() }
            appendLine(tabId, "^C (process terminated)", TerminalLineKind.WARNING)
            updateTab(tabId) { it.copy(running = false) }
        }
    }

    fun appendLine(tabId: String, text: String, kind: TerminalLineKind) {
        updateTab(tabId) { tab ->
            val next = (tab.lines + TerminalLine(text = stripAnsi(text), kind = kind)).takeLast(maxLines)
            tab.copy(lines = next)
        }
    }

    suspend fun executeCommand(
        tabId: String,
        rawCommand: String,
        overrideDir: File? = null
    ): Int = withContext(Dispatchers.IO) {
        val command = rawCommand.trim()
        if (command.isEmpty()) return@withContext 0
        if (command == "clear") {
            clearTab(tabId)
            return@withContext 0
        }

        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return@withContext -1
        val hostCwd = (overrideDir ?: File(tab.workingDir)).let { if (it.exists()) it else defaultWorkingDir }
        val usePRoot = prootRuntime != null &&
            prootRuntime.isProotBinaryReady() &&
            prootRuntime.isRootFsVerified(activeDistroId)

        val promptPrefix = if (usePRoot) "root@$activeDistroId:~$" else "$"
        appendLine(tabId, "$promptPrefix $command", TerminalLineKind.PROMPT)
        updateTab(tabId) { it.copy(running = true, usingPRoot = usePRoot) }

        val exitCode = try {
            val pb = if (usePRoot) {
                val relToWorkspace = runCatching {
                    hostCwd.canonicalFile.relativeTo(prootRuntime!!.workspaceRoot.canonicalFile).path.replace('\\', '/')
                }.getOrDefault("projects")
                val guestDir = if (relToWorkspace.startsWith("..")) "/workspace/projects" else "/workspace/$relToWorkspace"
                prootRuntime!!.buildPRootProcess(activeDistroId, command, guestDir)
            } else {
                ProcessBuilder("/system/bin/sh", "-c", command)
                    .directory(hostCwd)
                    .redirectErrorStream(true).apply {
                        environment()["HOME"] = defaultWorkingDir.absolutePath
                    }
            }
            val process = pb.start()
            activeProcesses[tabId] = process
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val clean = stripAnsi(raw)
                    val kind = when {
                        clean.contains("error", ignoreCase = true) || clean.contains("not found", ignoreCase = true) -> TerminalLineKind.ERROR
                        clean.contains("warn", ignoreCase = true) -> TerminalLineKind.WARNING
                        clean.contains("[SUCCESS]", ignoreCase = true) -> TerminalLineKind.SUCCESS
                        else -> TerminalLineKind.OUTPUT
                    }
                    appendLine(tabId, clean, kind)
                }
            }
            process.waitFor()
        } catch (e: Exception) {
            appendLine(tabId, "Shell error: ${e.message}", TerminalLineKind.ERROR)
            DonzyxLogger.error("TERM", "Command failed: $command", e)
            -1
        } finally {
            activeProcesses.remove(tabId)
        }

        val killedByPhantom = exitCode == 137
        if (killedByPhantom) {
            appendLine(tabId, "Process terminated with exit 137 (SIGKILL / Android Phantom Process Killer possible).", TerminalLineKind.ERROR)
        }
        updateTab(tabId) {
            it.copy(running = false, lastExitCode = exitCode, phantomKilled = killedByPhantom)
        }
        exitCode
    }

    private fun createTab(id: String, title: String, dir: String): TerminalTab {
        val ready = prootRuntime?.isRootFsVerified(activeDistroId) == true
        return TerminalTab(
            id = id,
            title = title,
            workingDir = dir,
            usingPRoot = ready,
            lines = listOf(
                TerminalLine(text = "Donzyx Terminal ($title)", kind = TerminalLineKind.INFO),
                TerminalLine(
                    text = if (ready) "PRoot Linux RootFS ($activeDistroId) verified and active."
                    else "Linux RootFS not installed yet — using Android /system/bin/sh. Install Linux in Setup > Environment.",
                    kind = if (ready) TerminalLineKind.SUCCESS else TerminalLineKind.WARNING
                )
            )
        )
    }

    private fun updateTab(tabId: String, transform: (TerminalTab) -> TerminalTab) {
        _tabs.value = _tabs.value.map { if (it.id == tabId) transform(it) else it }
    }

    fun stripAnsi(text: String): String = ansiRegex.replace(text, "")
}
