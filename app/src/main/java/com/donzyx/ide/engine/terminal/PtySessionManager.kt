package com.donzyx.ide.engine.terminal

import androidx.compose.runtime.Immutable
import com.donzyx.ide.core.logging.DonzyxLogger
import com.donzyx.ide.engine.proot.PRootRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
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
    val displayPath: String = "~/projects",
    val lines: List<TerminalLine>,
    val history: List<String> = emptyList(),
    val running: Boolean = false,
    val runningStatusLabel: String = "",
    val lastCommand: String = "",
    val lastExitCode: Int? = null,
    val phantomKilled: Boolean = false,
    val usingPRoot: Boolean = false,
    val distroName: String = "android-sh"
)

/**
 * Termux-style real interactive process executor running commands inside a verified
 * PRoot Linux RootFS (auto-detected) or Android /system/bin/sh when RootFS is absent.
 *
 * Features:
 * - Persistent working directory across commands (`cd` actually persists via sentinel)
 * - Live stdin forwarding (`sendInput`) for interactive scripts (e.g., Python `input()`)
 * - Per-tab command history (arrow ↑/↓ support)
 * - Auto-detection of verified distro (`findVerifiedDistroId`) so Python/GCC/Node/PHP always find PRoot
 * - ANSI escape stripping, Ctrl+C (SIGKILL), Phantom Process Killer (137) detection
 */
class PtySessionManager(
    private val defaultWorkingDir: File,
    private val prootRuntime: PRootRuntime? = null
) {
    private val ansiRegex = Regex("""\u001B\[[0-9;?]*[A-Za-z]""")
    private val pwdMarker = "__DONZYX_PWD__:"
    private val maxLines = 1200
    private val maxHistory = 100

    private val activeProcesses = ConcurrentHashMap<String, Process>()
    private val activeWriters = ConcurrentHashMap<String, BufferedWriter>()

    @Volatile
    var activeDistroId: String = "ubuntu-24.04"

    private val initialTabs = listOf(
        createTab("bash", "bash", defaultWorkingDir.absolutePath),
        createTab("python", "Python", defaultWorkingDir.absolutePath),
        createTab("cpp", "C++", defaultWorkingDir.absolutePath),
        createTab("web", "Web/PHP", defaultWorkingDir.absolutePath),
        createTab("errors", "Logs", defaultWorkingDir.absolutePath)
    )

    private val _tabs = MutableStateFlow(initialTabs)
    val tabs: StateFlow<List<TerminalTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow("bash")
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    fun resolvedDistroId(): String? =
        prootRuntime?.takeIf { it.isProotBinaryReady() }?.findVerifiedDistroId(activeDistroId)

    fun selectTab(tabId: String) {
        _activeTabId.value = tabId
    }

    fun addTab(title: String = "sh-${_tabs.value.size + 1}") {
        val tab = createTab(UUID.randomUUID().toString().take(8), title, defaultWorkingDir.absolutePath)
        _tabs.value = _tabs.value + tab
        _activeTabId.value = tab.id
    }

    fun closeTab(tabId: String) {
        if (_tabs.value.size <= 1) return
        cancelRunning(tabId)
        val remaining = _tabs.value.filterNot { it.id == tabId }
        _tabs.value = remaining
        if (_activeTabId.value == tabId) {
            _activeTabId.value = remaining.first().id
        }
    }

    fun clearTab(tabId: String) {
        updateTab(tabId) { it.copy(lines = emptyList(), phantomKilled = false) }
    }

    fun setTabWorkingDir(tabId: String, dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        updateTab(tabId) {
            it.copy(
                workingDir = dir.absolutePath,
                displayPath = formatDisplayPath(dir)
            )
        }
    }

    fun cancelRunning(tabId: String) {
        activeWriters.remove(tabId)?.let { runCatching { it.close() } }
        activeProcesses.remove(tabId)?.let { proc ->
            runCatching { proc.destroyForcibly() }
            appendLine(tabId, "^C (terminated)", TerminalLineKind.WARNING)
            updateTab(tabId) { it.copy(running = false) }
        }
    }

    suspend fun sendInput(tabId: String, text: String): Boolean = withContext(Dispatchers.IO) {
        val writer = activeWriters[tabId] ?: return@withContext false
        runCatching {
            writer.write(text)
            writer.newLine()
            writer.flush()
            appendLine(tabId, text, TerminalLineKind.OUTPUT)
            true
        }.getOrElse {
            false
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

        // Record history
        updateTab(tabId) { tab ->
            val nextHist = if (tab.history.lastOrNull() == command) tab.history
            else (tab.history + command).takeLast(maxHistory)
            tab.copy(history = nextHist)
        }

        if (command == "clear" || command == "cls") {
            clearTab(tabId)
            return@withContext 0
        }

        // If a process is already running in this tab (e.g. Python input()), forward as stdin!
        if (activeWriters.containsKey(tabId)) {
            sendInput(tabId, rawCommand)
            return@withContext 0
        }

        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return@withContext -1
        val hostCwd = (overrideDir ?: File(tab.workingDir)).let { if (it.exists() && it.isDirectory) it else defaultWorkingDir }
        val verifiedDistro = resolvedDistroId()
        val usePRoot = verifiedDistro != null

        if (overrideDir != null && overrideDir.exists() && overrideDir.isDirectory) {
            updateTab(tabId) { it.copy(workingDir = overrideDir.absolutePath, displayPath = formatDisplayPath(overrideDir)) }
        }

        appendLine(tabId, "$ $command", TerminalLineKind.PROMPT)
        val statusLabel = detectStatusLabel(command)
        updateTab(tabId) {
            it.copy(
                running = true,
                runningStatusLabel = statusLabel,
                lastCommand = command,
                usingPRoot = usePRoot,
                distroName = verifiedDistro ?: "android-sh"
            )
        }

        val wrappedCmd = """
            $command
            __dz_ec=${'$'}?
            printf '\n$pwdMarker%s\n' "${'$'}PWD"
            exit ${'$'}__dz_ec
        """.trimIndent()

        val exitCode = try {
            val pb = if (usePRoot) {
                activeDistroId = verifiedDistro!!
                val guestDir = hostToGuestDir(hostCwd)
                prootRuntime!!.buildPRootProcess(verifiedDistro, wrappedCmd, guestDir)
            } else {
                ProcessBuilder("/system/bin/sh", "-c", wrappedCmd)
                    .directory(hostCwd)
                    .redirectErrorStream(true).apply {
                        environment()["HOME"] = defaultWorkingDir.absolutePath
                        environment()["TERM"] = "xterm-256color"
                    }
            }
            val process = pb.start()
            activeProcesses[tabId] = process
            activeWriters[tabId] = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.UTF_8))

            // Real streaming reader: emits complete lines immediately AND flushes partial prompts
            // (e.g. Python `input("Name: ")` or C++ `cout << "Enter x: ";`) without blocking on newline!
            val reader = process.inputStream.bufferedReader(Charsets.UTF_8)
            val chunk = CharArray(1024)
            val lineBuf = StringBuilder()

            fun flushLine(rawLine: String, isPartial: Boolean) {
                val clean = stripAnsi(rawLine)
                val markerIdx = clean.indexOf(pwdMarker)
                if (markerIdx >= 0) {
                    val before = clean.substring(0, markerIdx)
                    if (before.isNotEmpty()) {
                        appendLine(tabId, before, classifyLine(before))
                    }
                    val reported = clean.substring(markerIdx + pwdMarker.length).trim()
                    val updatedHost = if (usePRoot) guestToHostDir(reported) else File(reported)
                    if (updatedHost != null && updatedHost.exists() && updatedHost.isDirectory) {
                        updateTab(tabId) {
                            it.copy(
                                workingDir = updatedHost.absolutePath,
                                displayPath = formatDisplayPath(updatedHost)
                            )
                        }
                    }
                } else if (!isPartial || clean.isNotEmpty()) {
                    appendLine(tabId, clean, classifyLine(clean))
                }
            }

            while (true) {
                val n = reader.read(chunk)
                if (n == -1) break
                for (i in 0 until n) {
                    val ch = chunk[i]
                    if (ch == '\r') continue
                    if (ch == '\n') {
                        flushLine(lineBuf.toString(), isPartial = false)
                        lineBuf.setLength(0)
                    } else {
                        lineBuf.append(ch)
                    }
                }
                // If stream is idle with a partial prompt (no trailing \n), flush immediately so user sees it
                if (lineBuf.isNotEmpty() && !reader.ready() && !lineBuf.contains(pwdMarker)) {
                    flushLine(lineBuf.toString(), isPartial = true)
                    lineBuf.setLength(0)
                }
            }
            if (lineBuf.isNotEmpty()) {
                flushLine(lineBuf.toString(), isPartial = false)
            }
            process.waitFor()
        } catch (e: Exception) {
            appendLine(tabId, "Shell error: ${e.message}", TerminalLineKind.ERROR)
            DonzyxLogger.error("TERM", "Command failed: $command", e)
            -1
        } finally {
            activeWriters.remove(tabId)?.let { runCatching { it.close() } }
            activeProcesses.remove(tabId)
        }

        val isCompile = isCompileCommand(command)
        val isRun = isRunCommand(command)
        if (exitCode == 0) {
            when {
                isCompile && isRun -> {
                    appendLine(tabId, "Compilation successful.", TerminalLineKind.SUCCESS)
                    appendLine(tabId, "Program executed successfully.", TerminalLineKind.SUCCESS)
                }
                isCompile -> appendLine(tabId, "Compilation successful.", TerminalLineKind.SUCCESS)
                isRun -> appendLine(tabId, "Program executed successfully.", TerminalLineKind.SUCCESS)
            }
        } else if (exitCode == 127) {
            if (!usePRoot) {
                appendLine(
                    tabId,
                    "Tip: Linux RootFS is not installed yet. Go to Setup > Linux Environment to install Ubuntu/Debian/Alpine for python3, gcc/g++, cmake, node, php & git.",
                    TerminalLineKind.WARNING
                )
            } else {
                val musl = prootRuntime!!.isMuslDistro(verifiedDistro!!)
                val fixCmd = when {
                    command.contains("g++") || command.contains("gcc") || command.contains("clang++") || command.contains("cmake") || command.contains("make") ->
                        if (musl) "apk add --no-cache gcc g++ musl-dev make cmake"
                        else "apt-get update && apt-get install -y --no-install-recommends gcc g++ libc6-dev make cmake"
                    command.contains("python") || command.contains("pip") ->
                        if (musl) "apk add --no-cache python3 py3-pip"
                        else "apt-get update && apt-get install -y --no-install-recommends python3 python3-pip python3-venv"
                    command.contains("node") || command.contains("npm") ->
                        if (musl) "apk add --no-cache nodejs npm"
                        else "apt-get update && apt-get install -y --no-install-recommends nodejs npm"
                    command.contains("php") ->
                        if (musl) "apk add --no-cache php82 php82-sqlite3"
                        else "apt-get update && apt-get install -y --no-install-recommends php-cli php-sqlite3"
                    command.contains("git") ->
                        if (musl) "apk add --no-cache git"
                        else "apt-get update && apt-get install -y --no-install-recommends git"
                    else -> null
                }
                if (fixCmd != null) {
                    appendLine(tabId, "Tip: Missing toolchain. Run inside this terminal: $fixCmd", TerminalLineKind.WARNING)
                }
            }
        } else if (exitCode == 137) {
            appendLine(
                tabId,
                "Process killed (exit 137 / SIGKILL). On Android 12+, disable Phantom Process Killer or close background apps.",
                TerminalLineKind.ERROR
            )
        } else if (exitCode != -1) {
            if (isCompile) {
                appendLine(tabId, "Compilation / execution failed (exit $exitCode).", TerminalLineKind.ERROR)
            } else if (isRun) {
                appendLine(tabId, "Program exited with error (exit $exitCode).", TerminalLineKind.ERROR)
            }
        }

        updateTab(tabId) {
            it.copy(
                running = false,
                runningStatusLabel = "",
                lastExitCode = exitCode,
                phantomKilled = exitCode == 137
            )
        }
        exitCode
    }

    fun buildAiErrorContext(tabId: String): String {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return "Help me with this terminal command."
        val recent = tab.lines.takeLast(35).joinToString("\n") { it.text }
        val ec = tab.lastExitCode
        val cmd = tab.lastCommand.ifBlank { "(latest command)" }
        return if (ec != null && ec != 0) {
            "Fix this terminal error (exit code $ec) after running `$cmd`:\n\n```\n$recent\n```\nExplain the exact cause and provide the fixed code/command."
        } else {
            "Explain or help me improve this terminal session (`$cmd`):\n\n```\n$recent\n```"
        }
    }

    private fun isCompileCommand(cmd: String): Boolean {
        val l = cmd.lowercase()
        return l.contains("g++") || l.contains("gcc") || l.contains("clang++") || l.contains("cmake --build") || l.contains("make ")
    }

    private fun isRunCommand(cmd: String): Boolean {
        val l = cmd.lowercase()
        return l.contains("python3 ") || l.contains("python ") || l.contains("./build/") || l.contains("./main") || l.contains("./app") || l.contains("node ")
    }

    private fun detectStatusLabel(cmd: String): String {
        val l = cmd.lowercase()
        return when {
            l.contains("apt-get") || l.contains("apk add") -> "Installing packages..."
            l.contains("g++") || l.contains("gcc") || l.contains("clang++") || l.contains("cmake") -> "Compiling C/C++..."
            l.contains("python3") || l.contains("python ") -> "Running Python..."
            l.contains("node ") || l.contains("php ") -> "Running script..."
            l.contains("git ") -> "Running git..."
            else -> "Running..."
        }
    }

    private fun hostToGuestDir(hostDir: File): String {
        val ws = prootRuntime?.workspaceRoot ?: return "/workspace/projects"
        val rel = runCatching {
            hostDir.canonicalFile.relativeTo(ws.canonicalFile).path.replace('\\', '/')
        }.getOrDefault("projects")
        return when {
            rel.isEmpty() || rel == "." -> "/workspace"
            rel.startsWith("..") -> "/workspace/projects"
            else -> "/workspace/$rel"
        }
    }

    private fun guestToHostDir(guestPath: String): File? {
        val ws = prootRuntime?.workspaceRoot ?: return null
        return when {
            guestPath == "/workspace" || guestPath == "/workspace/" -> ws
            guestPath.startsWith("/workspace/") -> File(ws, guestPath.removePrefix("/workspace/"))
            guestPath == "/root" -> ws
            else -> null
        }
    }

    private fun formatDisplayPath(dir: File): String {
        val base = defaultWorkingDir
        val rel = runCatching {
            dir.canonicalFile.relativeTo(base.canonicalFile).path.replace('\\', '/')
        }.getOrDefault("")
        return when {
            rel.isEmpty() || rel == "." -> "~/projects"
            rel.startsWith("..") -> dir.name.ifBlank { "/" }
            else -> "~/projects/$rel"
        }
    }

    private fun classifyLine(line: String): TerminalLineKind = when {
        line.contains("Traceback (most recent call last)", true) -> TerminalLineKind.ERROR
        line.contains("SyntaxError", true) || line.contains("IndentationError", true) ||
            line.contains("NameError", true) || line.contains("TypeError", true) ||
            line.contains("ValueError", true) || line.contains("ZeroDivisionError", true) ||
            line.contains("ModuleNotFoundError", true) || line.contains("ImportError", true) -> TerminalLineKind.ERROR
        line.contains("fatal error:", true) || line.contains("error:", true) ||
            line.contains("undefined reference", true) || line.contains("collect2:", true) ||
            line.contains("ld returned", true) || line.contains("Segmentation fault", true) ||
            line.contains("failed (exit", true) || line.contains("exited with error", true) ||
            line.contains("fatal:", true) -> TerminalLineKind.ERROR
        line.contains("not found", true) || line.contains("inaccessible", true) ||
            line.contains("No such file or directory", true) -> TerminalLineKind.ERROR
        line.contains("warning:", true) || line.contains("warn", true) -> TerminalLineKind.WARNING
        line.contains("[SUCCESS]", true) || line.contains("Compilation successful", true) ||
            line.contains("Program executed successfully", true) -> TerminalLineKind.SUCCESS
        else -> TerminalLineKind.OUTPUT
    }

    private fun createTab(id: String, title: String, dir: String): TerminalTab {
        val verified = resolvedDistroId()
        return TerminalTab(
            id = id,
            title = title,
            workingDir = dir,
            displayPath = formatDisplayPath(File(dir)),
            usingPRoot = verified != null,
            distroName = verified ?: "android-sh",
            lines = listOf(
                TerminalLine(
                    text = if (verified != null) "Donzyx Termux Shell • PRoot Linux ($verified) ready"
                    else "Donzyx Shell • Android /system/bin/sh (install Linux RootFS for python3/g++/node/php)",
                    kind = if (verified != null) TerminalLineKind.SUCCESS else TerminalLineKind.WARNING
                ),
                TerminalLine(
                    text = "Tip: `cd` persists across commands • Type `help` or use soft keys below.",
                    kind = TerminalLineKind.INFO
                )
            )
        )
    }

    private fun updateTab(tabId: String, transform: (TerminalTab) -> TerminalTab) {
        _tabs.value = _tabs.value.map { if (it.id == tabId) transform(it) else it }
    }

    fun stripAnsi(text: String): String = ansiRegex.replace(text, "")
}
