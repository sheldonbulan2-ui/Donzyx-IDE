package com.donzyx.ide.engine.terminal

import androidx.compose.runtime.Immutable
import com.donzyx.ide.core.logging.DonzyxLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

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
    val phantomKilled: Boolean = false
)

/**
 * Real shell command executor running commands in Android's /system/bin/sh
 * (or PRoot when bundled/installed) with bounded scrollback and ANSI stripping.
 */
class PtySessionManager(private val defaultWorkingDir: File) {
    private val ansiRegex = Regex("""\u001B\[[0-9;]*[A-Za-z]""")
    private val maxLines = 600

    private val initialTabs = listOf(
        createTab("bash", "bash (Shell)", defaultWorkingDir.absolutePath),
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
        val cwd = (overrideDir ?: File(tab.workingDir)).let { if (it.exists()) it else defaultWorkingDir }

        appendLine(tabId, "$ $command", TerminalLineKind.PROMPT)
        updateTab(tabId) { it.copy(running = true) }

        val exitCode = try {
            val pb = ProcessBuilder("/system/bin/sh", "-c", command)
                .directory(cwd)
                .redirectErrorStream(true)
            pb.environment()["HOME"] = defaultWorkingDir.absolutePath
            val process = pb.start()
            val reader = process.inputStream.bufferedReader()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val clean = stripAnsi(line.orEmpty())
                val kind = when {
                    clean.contains("error", ignoreCase = true) || clean.contains("not found", ignoreCase = true) -> TerminalLineKind.ERROR
                    clean.contains("warn", ignoreCase = true) -> TerminalLineKind.WARNING
                    clean.contains("[SUCCESS]", ignoreCase = true) -> TerminalLineKind.SUCCESS
                    else -> TerminalLineKind.OUTPUT
                }
                appendLine(tabId, clean, kind)
            }
            process.waitFor()
        } catch (e: Exception) {
            appendLine(tabId, "Shell execution error: ${e.message}", TerminalLineKind.ERROR)
            DonzyxLogger.error("TERM", "Command failed: $command", e)
            -1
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

    private fun createTab(id: String, title: String, dir: String) = TerminalTab(
        id = id,
        title = title,
        workingDir = dir,
        lines = listOf(
            TerminalLine(
                text = "Donzyx Shell ($title) • cwd: $dir",
                kind = TerminalLineKind.INFO
            ),
            TerminalLine(
                text = "Runtime: Android /system/bin/sh (PRoot Linux RootFS optional via Setup/About)",
                kind = TerminalLineKind.OUTPUT
            )
        )
    )

    private fun updateTab(tabId: String, transform: (TerminalTab) -> TerminalTab) {
        _tabs.value = _tabs.value.map { if (it.id == tabId) transform(it) else it }
    }

    fun stripAnsi(text: String): String = ansiRegex.replace(text, "")
}
