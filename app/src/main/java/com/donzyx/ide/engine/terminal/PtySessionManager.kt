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
    val displayPath: String = "donzyxideprojects",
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
 * Isolates terminal tabs, scrollback, working directory, history, and running background
 * processes PER PROJECT via [bindProject], so each project has its own separate terminal!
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

    private val projectTabsMap = ConcurrentHashMap<String, List<TerminalTab>>()
    private val projectActiveTabMap = ConcurrentHashMap<String, String>()
    private val projectRootDirMap = ConcurrentHashMap<String, File>()

    @Volatile
    private var currentProjectKey: String = "global"

    @Volatile
    var activeDistroId: String = "ubuntu-24.04"

    private val _activeProjectId = MutableStateFlow("global")
    val activeProjectKeyFlow: StateFlow<String> = _activeProjectId.asStateFlow()

    private val _tabs = MutableStateFlow(createDefaultTabSet(defaultWorkingDir))
    val tabs: StateFlow<List<TerminalTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow("bash")
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    init {
        projectTabsMap["global"] = _tabs.value
        projectActiveTabMap["global"] = "bash"
        projectRootDirMap["global"] = defaultWorkingDir
    }

    private fun procKey(projectKey: String, tabId: String): String = "$projectKey::$tabId"

    private fun createDefaultTabSet(rootDir: File): List<TerminalTab> {
        val dirPath = rootDir.absolutePath
        return listOf(
            createTab("bash", "bash", dirPath),
            createTab("python", "Python", dirPath),
            createTab("cpp", "C++", dirPath),
            createTab("web", "Web/PHP", dirPath),
            createTab("errors", "Logs", dirPath)
        )
    }

    /**
     * Switches the active terminal workspace to [projectId], creating an isolated set of
     * terminal tabs rooted at [projectDir] on first visit and preserving previous projects'
     * scrollback, working directories, and running processes in memory.
     */
    @Synchronized
    fun bindProject(projectId: String?, projectDir: File?) {
        val nextKey = projectId?.takeIf { it.isNotBlank() } ?: "global"
        val resolvedDir = projectDir?.takeIf { it.exists() && it.isDirectory }
            ?: projectDir?.apply { runCatching { mkdirs() } }?.takeIf { it.exists() && it.isDirectory }
            ?: defaultWorkingDir

        // Persist current project state before switching
        projectTabsMap[currentProjectKey] = _tabs.value
        projectActiveTabMap[currentProjectKey] = _activeTabId.value

        projectRootDirMap[nextKey] = resolvedDir
        val nextTabs = projectTabsMap.getOrPut(nextKey) {
            createDefaultTabSet(resolvedDir)
        }
        val nextActiveTab = projectActiveTabMap.getOrPut(nextKey) {
            nextTabs.firstOrNull()?.id ?: "bash"
        }

        currentProjectKey = nextKey
        _activeProjectId.value = nextKey
        _tabs.value = nextTabs
        _activeTabId.value = if (nextTabs.any { it.id == nextActiveTab }) nextActiveTab else nextTabs.first().id
    }

    fun resolvedDistroId(): String? =
        prootRuntime?.takeIf { it.isProotBinaryReady() }?.findVerifiedDistroId(activeDistroId)

    @Synchronized
    fun selectTab(tabId: String) {
        _activeTabId.value = tabId
        projectActiveTabMap[currentProjectKey] = tabId
    }

    @Synchronized
    fun addTab(title: String = "sh-${_tabs.value.size + 1}") {
        val rootDir = projectRootDirMap[currentProjectKey] ?: defaultWorkingDir
        val tab = createTab(UUID.randomUUID().toString().take(8), title, rootDir.absolutePath)
        val updated = _tabs.value + tab
        _tabs.value = updated
        _activeTabId.value = tab.id
        projectTabsMap[currentProjectKey] = updated
        projectActiveTabMap[currentProjectKey] = tab.id
    }

    @Synchronized
    fun closeTab(tabId: String) {
        if (_tabs.value.size <= 1) return
        cancelRunning(tabId)
        val remaining = _tabs.value.filterNot { it.id == tabId }
        _tabs.value = remaining
        projectTabsMap[currentProjectKey] = remaining
        if (_activeTabId.value == tabId) {
            val nextId = remaining.first().id
            _activeTabId.value = nextId
            projectActiveTabMap[currentProjectKey] = nextId
        }
    }

    fun clearTab(tabId: String) {
        updateTabForProject(currentProjectKey, tabId) { it.copy(lines = emptyList(), phantomKilled = false) }
    }

    fun setTabWorkingDir(tabId: String, dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        updateTabForProject(currentProjectKey, tabId) {
            it.copy(
                workingDir = dir.absolutePath,
                displayPath = formatDisplayPath(dir)
            )
        }
    }

    fun cancelRunning(tabId: String) {
        val pKey = currentProjectKey
        val key = procKey(pKey, tabId)
        activeWriters.remove(key)?.let { runCatching { it.close() } }
        activeProcesses.remove(key)?.let { proc ->
            runCatching { proc.destroyForcibly() }
            appendLineForProject(pKey, tabId, "^C (terminated)", TerminalLineKind.WARNING)
            updateTabForProject(pKey, tabId) { it.copy(running = false, runningStatusLabel = "") }
        }
    }

    suspend fun sendInput(tabId: String, text: String): Boolean = withContext(Dispatchers.IO) {
        val pKey = currentProjectKey
        val writer = activeWriters[procKey(pKey, tabId)] ?: return@withContext false
        runCatching {
            writer.write(text)
            writer.newLine()
            writer.flush()
            appendLineForProject(pKey, tabId, text, TerminalLineKind.OUTPUT)
            true
        }.getOrElse {
            false
        }
    }

    fun appendLine(tabId: String, text: String, kind: TerminalLineKind) {
        appendLineForProject(currentProjectKey, tabId, text, kind)
    }

    private fun appendLineForProject(projectKey: String, tabId: String, text: String, kind: TerminalLineKind) {
        updateTabForProject(projectKey, tabId) { tab ->
            val next = (tab.lines + TerminalLine(text = stripAnsi(text), kind = kind)).takeLast(maxLines)
            tab.copy(lines = next)
        }
    }

    suspend fun executeCommand(
        tabId: String,
        rawCommand: String,
        overrideDir: File? = null
    ): Int = withContext(Dispatchers.IO) {
        val pKey = currentProjectKey
        val pProcKey = procKey(pKey, tabId)
        val command = rawCommand.trim()
        if (command.isEmpty()) return@withContext 0

        updateTabForProject(pKey, tabId) { tab ->
            val nextHist = if (tab.history.lastOrNull() == command) tab.history
            else (tab.history + command).takeLast(maxHistory)
            tab.copy(history = nextHist)
        }

        if (command == "clear" || command == "cls") {
            updateTabForProject(pKey, tabId) { it.copy(lines = emptyList(), phantomKilled = false) }
            return@withContext 0
        }

        // If a process is already running in this project's tab (e.g. Python input()), forward as stdin!
        if (activeWriters.containsKey(pProcKey)) {
            val writer = activeWriters[pProcKey]
            if (writer != null) {
                runCatching {
                    writer.write(rawCommand)
                    writer.newLine()
                    writer.flush()
                    appendLineForProject(pKey, tabId, rawCommand, TerminalLineKind.OUTPUT)
                }
            }
            return@withContext 0
        }

        val tabsSnapshot = projectTabsMap[pKey] ?: _tabs.value
        val tab = tabsSnapshot.firstOrNull { it.id == tabId } ?: return@withContext -1
        val fallbackRoot = projectRootDirMap[pKey] ?: defaultWorkingDir
        val hostCwd = (overrideDir ?: File(tab.workingDir)).let {
            if (it.exists() && it.isDirectory) it else fallbackRoot
        }
        val verifiedDistro = resolvedDistroId()
        val usePRoot = verifiedDistro != null

        if (overrideDir != null && overrideDir.exists() && overrideDir.isDirectory) {
            updateTabForProject(pKey, tabId) {
                it.copy(workingDir = overrideDir.absolutePath, displayPath = formatDisplayPath(overrideDir))
            }
        }

        appendLineForProject(pKey, tabId, "$ $command", TerminalLineKind.PROMPT)
        val statusLabel = detectStatusLabel(command)
        updateTabForProject(pKey, tabId) {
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
                        environment()["HOME"] = fallbackRoot.absolutePath
                        environment()["TERM"] = "xterm-256color"
                    }
            }
            val process = pb.start()
            activeProcesses[pProcKey] = process
            activeWriters[pProcKey] = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.UTF_8))

            val reader = process.inputStream.bufferedReader(Charsets.UTF_8)
            val chunk = CharArray(1024)
            val lineBuf = StringBuilder()

            fun flushLine(rawLine: String, isPartial: Boolean) {
                val clean = stripAnsi(rawLine)
                val markerIdx = clean.indexOf(pwdMarker)
                if (markerIdx >= 0) {
                    val before = clean.substring(0, markerIdx)
                    if (before.isNotEmpty()) {
                        appendLineForProject(pKey, tabId, before, classifyLine(before))
                    }
                    val reported = clean.substring(markerIdx + pwdMarker.length).trim()
                    val updatedHost = if (usePRoot) guestToHostDir(reported) else File(reported)
                    if (updatedHost != null && updatedHost.exists() && updatedHost.isDirectory) {
                        updateTabForProject(pKey, tabId) {
                            it.copy(
                                workingDir = updatedHost.absolutePath,
                                displayPath = formatDisplayPath(updatedHost)
                            )
                        }
                    }
                } else if (!isPartial || clean.isNotEmpty()) {
                    appendLineForProject(pKey, tabId, clean, classifyLine(clean))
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
            appendLineForProject(pKey, tabId, "Shell error: ${e.message}", TerminalLineKind.ERROR)
            DonzyxLogger.error("TERM", "Command failed: $command", e)
            -1
        } finally {
            activeWriters.remove(pProcKey)?.let { runCatching { it.close() } }
            activeProcesses.remove(pProcKey)
        }

        val isCompile = isCompileCommand(command)
        val isRun = isRunCommand(command)
        if (exitCode == 0) {
            when {
                isCompile && isRun -> {
                    appendLineForProject(pKey, tabId, "Compilation successful.", TerminalLineKind.SUCCESS)
                    appendLineForProject(pKey, tabId, "Program executed successfully.", TerminalLineKind.SUCCESS)
                }
                isCompile -> appendLineForProject(pKey, tabId, "Compilation successful.", TerminalLineKind.SUCCESS)
                isRun -> appendLineForProject(pKey, tabId, "Program executed successfully.", TerminalLineKind.SUCCESS)
            }
        } else if (exitCode == 127) {
            if (!usePRoot) {
                appendLineForProject(
                    pKey,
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
                    appendLineForProject(pKey, tabId, "Tip: Missing toolchain. Run inside this terminal: $fixCmd", TerminalLineKind.WARNING)
                }
            }
        } else if (exitCode == 137) {
            appendLineForProject(
                pKey,
                tabId,
                "Process killed (exit 137 / SIGKILL). On Android 12+, disable Phantom Process Killer or close background apps.",
                TerminalLineKind.ERROR
            )
        } else if (exitCode != -1) {
            if (isCompile) {
                appendLineForProject(pKey, tabId, "Compilation / execution failed (exit $exitCode).", TerminalLineKind.ERROR)
            } else if (isRun) {
                appendLineForProject(pKey, tabId, "Program exited with error (exit $exitCode).", TerminalLineKind.ERROR)
            }
        }

        updateTabForProject(pKey, tabId) {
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
        return l.contains("python3 ") || l.contains("python ") || l.contains("./build/") || l.contains("./main") || l.contains("./app") || l.contains("node ") || l.contains("/tmp/donzyx_cpp_out/")
    }

    private fun detectStatusLabel(cmd: String): String {
        val l = cmd.lowercase()
        return when {
            l.contains("apt-get") || l.contains("apk add") -> "Installing packages..."
            l.contains("gradlew") || l.contains("apksigner") || l.contains("aapt") -> "Building & signing APK..."
            l.contains("g++") || l.contains("gcc") || l.contains("clang++") || l.contains("cmake") -> "Compiling C/C++..."
            l.contains("python3") || l.contains("python ") -> "Running Python..."
            l.contains("node ") || l.contains("php ") -> "Running script..."
            l.contains("git ") -> "Running git..."
            else -> "Running..."
        }
    }

    private fun hostToGuestDir(hostDir: File): String =
        prootRuntime?.hostToGuestDir(hostDir) ?: "/workspace/projects"

    private fun guestToHostDir(guestPath: String): File? {
        val runtime = prootRuntime ?: return null
        val ws = runtime.workspaceRoot
        val proj = runtime.projectsDir
        return when {
            guestPath == "/workspace/projects" || guestPath == "/workspace/projects/" -> proj
            guestPath.startsWith("/workspace/projects/") -> File(proj, guestPath.removePrefix("/workspace/projects/"))
            guestPath == "/workspace" || guestPath == "/workspace/" -> ws
            guestPath.startsWith("/workspace/") -> File(ws, guestPath.removePrefix("/workspace/"))
            guestPath == "/root" -> proj
            else -> null
        }
    }

    private fun formatDisplayPath(dir: File): String {
        val base = defaultWorkingDir
        val rel = runCatching {
            dir.canonicalFile.relativeTo(base.canonicalFile).path.replace('\\', '/')
        }.getOrDefault("")
        return when {
            rel.isEmpty() || rel == "." -> "donzyxideprojects"
            rel.startsWith("..") -> dir.name.ifBlank { "/" }
            else -> "donzyxideprojects/$rel"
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
            line.contains("Program executed successfully", true) || line.contains("APK_READY:", true) -> TerminalLineKind.SUCCESS
        else -> TerminalLineKind.OUTPUT
    }

    private fun createTab(id: String, title: String, dir: String): TerminalTab {
        val verified = resolvedDistroId()
        val f = File(dir)
        val disp = formatDisplayPath(f)
        return TerminalTab(
            id = id,
            title = title,
            workingDir = dir,
            displayPath = disp,
            usingPRoot = verified != null,
            distroName = verified ?: "android-sh",
            lines = listOf(
                TerminalLine(
                    text = if (verified != null) "Donzyx Termux Shell • PRoot Linux ($verified) • $disp"
                    else "Donzyx Shell • Android /system/bin/sh • $disp",
                    kind = if (verified != null) TerminalLineKind.SUCCESS else TerminalLineKind.WARNING
                ),
                TerminalLine(
                    text = "Isolated per-project terminal • `cd` persists across commands.",
                    kind = TerminalLineKind.INFO
                )
            )
        )
    }

    @Synchronized
    private fun updateTabForProject(projectKey: String, tabId: String, transform: (TerminalTab) -> TerminalTab) {
        val existing = projectTabsMap[projectKey] ?: if (projectKey == currentProjectKey) _tabs.value else return
        val updated = existing.map { if (it.id == tabId) transform(it) else it }
        projectTabsMap[projectKey] = updated
        if (projectKey == currentProjectKey) {
            _tabs.value = updated
        }
    }

    fun stripAnsi(text: String): String = ansiRegex.replace(text, "")
}
