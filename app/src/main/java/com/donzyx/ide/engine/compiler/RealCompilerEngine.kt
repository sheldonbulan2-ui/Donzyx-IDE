package com.donzyx.ide.engine.compiler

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

enum class CompilerPhase { IDLE, COMPILING, RUNNING, INSTALLING, SUCCESS, FAILED }

enum class OutputStreamKind { SYSTEM, STDOUT, STDERR, WARNING, SUCCESS }

@Immutable
data class CompilerOutputLine(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val kind: OutputStreamKind = OutputStreamKind.STDOUT
)

@Immutable
data class CompilerDiagnostic(
    val file: String,
    val line: Int,
    val severity: String, // "error" | "warning"
    val message: String
)

@Immutable
data class CompilerSessionState(
    val mode: String, // "PYTHON" | "CPP"
    val phase: CompilerPhase = CompilerPhase.IDLE,
    val statusText: String = "Ready",
    val compilerCommand: String = "",
    val targetFile: String = "",
    val outputLines: List<CompilerOutputLine> = emptyList(),
    val diagnostics: List<CompilerDiagnostic> = emptyList(),
    val compileDurationMs: Long = 0L,
    val runDurationMs: Long = 0L,
    val exitCode: Int? = null,
    val running: Boolean = false
)

/**
 * Dedicated, standalone real Python & C/C++ compiler and execution engine running directly
 * inside PRoot Linux — completely isolated from the Termux Terminal tabs (PtySessionManager).
 */
class RealCompilerEngine(private val prootRuntime: PRootRuntime) {

    private val ansiRegex = Regex("""\u001B\[[0-9;?]*[A-Za-z]""")
    private val gccDiagRegex = Regex("""^([^:\s]+):(\d+):(?:\d+:)?\s*(fatal error|error|warning):\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val pyDiagRegex = Regex("""File "([^"]+)", line (\d+)""")

    private val processes = ConcurrentHashMap<String, Process>()
    private val writers = ConcurrentHashMap<String, BufferedWriter>()

    private val _pythonState = MutableStateFlow(CompilerSessionState(mode = "PYTHON"))
    val pythonState: StateFlow<CompilerSessionState> = _pythonState.asStateFlow()

    private val _cppState = MutableStateFlow(CompilerSessionState(mode = "CPP"))
    val cppState: StateFlow<CompilerSessionState> = _cppState.asStateFlow()

    fun stateFor(mode: String): StateFlow<CompilerSessionState> =
        if (mode.equals("PYTHON", true)) pythonState else cppState

    private fun flowFor(mode: String): MutableStateFlow<CompilerSessionState> =
        if (mode.equals("PYTHON", true)) _pythonState else _cppState

    fun clear(mode: String) {
        val f = flowFor(mode)
        f.value = CompilerSessionState(mode = mode.uppercase())
    }

    fun stop(mode: String) {
        val key = mode.uppercase()
        writers.remove(key)?.let { runCatching { it.close() } }
        processes.remove(key)?.let { p ->
            runCatching { p.destroyForcibly() }
            appendLine(key, "Process terminated by user.", OutputStreamKind.WARNING)
            val f = flowFor(key)
            f.value = f.value.copy(
                phase = CompilerPhase.FAILED,
                statusText = "Stopped",
                running = false
            )
        }
    }

    suspend fun sendStdin(mode: String, input: String): Boolean = withContext(Dispatchers.IO) {
        val key = mode.uppercase()
        val w = writers[key] ?: return@withContext false
        runCatching {
            w.write(input)
            w.newLine()
            w.flush()
            appendLine(key, "> $input", OutputStreamKind.SYSTEM)
            true
        }.getOrDefault(false)
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    suspend fun runPython(
        distroId: String,
        projectDir: File,
        relativeFile: String,
        projectSlug: String
    ): Int = withContext(Dispatchers.IO) {
        val key = "PYTHON"
        stop(key)
        val flow = flowFor(key)
        val cleanSlug = projectSlug.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }
        val srcQ = shellQuote(relativeFile)
        val guestDir = prootRuntime.hostToGuestDir(projectDir)
        val cmd = "if [ -x /root/.donzyx_venvs/$cleanSlug/bin/python3 ]; then /root/.donzyx_venvs/$cleanSlug/bin/python3 -u $srcQ; else python3 -u $srcQ; fi"

        flow.value = CompilerSessionState(
            mode = key,
            phase = CompilerPhase.RUNNING,
            statusText = "Running $relativeFile...",
            compilerCommand = "python3 -u $relativeFile",
            targetFile = relativeFile,
            outputLines = listOf(
                CompilerOutputLine(text = "▶ Python 3 Interpreter ($distroId) • $relativeFile", kind = OutputStreamKind.SYSTEM)
            ),
            running = true
        )

        val t0 = System.currentTimeMillis()
        val exit = execStreaming(key, distroId, guestDir, cmd)
        val runMs = System.currentTimeMillis() - t0
        val ok = exit == 0

        appendLine(
            key,
            if (ok) "✓ Finished in ${runMs}ms (exit 0)" else "✗ Exited with code $exit (${runMs}ms)",
            if (ok) OutputStreamKind.SUCCESS else OutputStreamKind.STDERR
        )
        flow.value = flow.value.copy(
            phase = if (ok) CompilerPhase.SUCCESS else CompilerPhase.FAILED,
            statusText = if (ok) "Success • ${runMs}ms" else "Runtime Error (exit $exit)",
            runDurationMs = runMs,
            exitCode = exit,
            running = false
        )
        exit
    }

    suspend fun compileAndRunCpp(
        distroId: String,
        projectDir: File,
        relativeFile: String,
        projectSlug: String,
        cppStandard: String = "C++20",
        preferClang: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val key = "CPP"
        stop(key)
        val flow = flowFor(key)
        val cleanSlug = projectSlug.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app" }
        val srcQ = shellQuote(relativeFile)
        val guestDir = prootRuntime.hostToGuestDir(projectDir)
        val isC = relativeFile.endsWith(".c", ignoreCase = true)
        val stdFlag = when {
            isC -> "-std=c17"
            cppStandard == "C++23" -> "-std=c++23"
            cppStandard == "C++17" -> "-std=c++17"
            else -> "-std=c++20"
        }
        val compiler = when {
            isC -> "gcc"
            preferClang -> "clang++"
            else -> "g++"
        }
        val outBin = "/tmp/donzyx_cpp_bin/$cleanSlug"
        val compileCmd = "mkdir -p /tmp/donzyx_cpp_bin && $compiler $stdFlag -O2 -Iinclude -Wall -Wextra $srcQ -o $outBin"

        flow.value = CompilerSessionState(
            mode = key,
            phase = CompilerPhase.COMPILING,
            statusText = "Compiling $relativeFile ($compiler $stdFlag)...",
            compilerCommand = "$compiler $stdFlag $relativeFile",
            targetFile = relativeFile,
            outputLines = listOf(
                CompilerOutputLine(text = "⚙ Compiling: $compiler $stdFlag -Iinclude -Wall -Wextra $relativeFile", kind = OutputStreamKind.SYSTEM)
            ),
            running = true
        )

        val tCompile0 = System.currentTimeMillis()
        val compileExit = execStreaming(key, distroId, guestDir, compileCmd)
        val compileMs = System.currentTimeMillis() - tCompile0

        if (compileExit != 0) {
            appendLine(key, "✗ Compilation failed in ${compileMs}ms (exit $compileExit)", OutputStreamKind.STDERR)
            flow.value = flow.value.copy(
                phase = CompilerPhase.FAILED,
                statusText = "Compile Failed (exit $compileExit)",
                compileDurationMs = compileMs,
                exitCode = compileExit,
                running = false
            )
            return@withContext compileExit
        }

        appendLine(key, "✓ Compiled in ${compileMs}ms — running binary...", OutputStreamKind.SUCCESS)
        flow.value = flow.value.copy(
            phase = CompilerPhase.RUNNING,
            statusText = "Compiled (${compileMs}ms) • Running...",
            compileDurationMs = compileMs
        )

        val tRun0 = System.currentTimeMillis()
        val runExit = execStreaming(key, distroId, guestDir, outBin)
        val runMs = System.currentTimeMillis() - tRun0
        val ok = runExit == 0

        appendLine(
            key,
            if (ok) "✓ Program exited cleanly in ${runMs}ms (exit 0)" else "✗ Program crashed / exited with code $runExit (${runMs}ms)",
            if (ok) OutputStreamKind.SUCCESS else OutputStreamKind.STDERR
        )
        flow.value = flow.value.copy(
            phase = if (ok) CompilerPhase.SUCCESS else CompilerPhase.FAILED,
            statusText = if (ok) "Compiled ${compileMs}ms • Ran ${runMs}ms" else "Runtime Error (exit $runExit)",
            runDurationMs = runMs,
            exitCode = runExit,
            running = false
        )
        runExit
    }

    suspend fun installToolchain(mode: String, distroId: String, installCmd: String): Int = withContext(Dispatchers.IO) {
        val key = mode.uppercase()
        stop(key)
        val flow = flowFor(key)
        flow.value = CompilerSessionState(
            mode = key,
            phase = CompilerPhase.INSTALLING,
            statusText = "Installing $key compiler toolchain...",
            compilerCommand = installCmd,
            outputLines = listOf(
                CompilerOutputLine(text = "⬇ Installing toolchain inside $distroId...", kind = OutputStreamKind.SYSTEM)
            ),
            running = true
        )
        val exit = execStreaming(key, distroId, "/workspace/projects", installCmd)
        val ok = exit == 0
        appendLine(
            key,
            if (ok) "✓ Toolchain installed successfully!" else "✗ Toolchain install exited with code $exit",
            if (ok) OutputStreamKind.SUCCESS else OutputStreamKind.STDERR
        )
        flow.value = flow.value.copy(
            phase = if (ok) CompilerPhase.SUCCESS else CompilerPhase.FAILED,
            statusText = if (ok) "Toolchain Ready" else "Install Failed (exit $exit)",
            exitCode = exit,
            running = false
        )
        exit
    }

    fun buildAiFixPrompt(mode: String): String {
        val st = stateFor(mode).value
        val recent = st.outputLines.takeLast(40).joinToString("\n") { it.text }
        return "Fix this ${st.mode} compiler/runtime error in `${st.targetFile}` (exit ${st.exitCode}):\n\n```\n$recent\n```\nProvide the complete fixed file."
    }

    private fun execStreaming(key: String, distroId: String, guestDir: String, command: String): Int {
        return try {
            val pb = prootRuntime.buildPRootProcess(distroId, command, guestDir)
            val proc = pb.start()
            processes[key] = proc
            writers[key] = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))

            val reader = proc.inputStream.bufferedReader(Charsets.UTF_8)
            val buf = CharArray(1024)
            val lineBuf = StringBuilder()

            fun emit(raw: String) {
                val clean = ansiRegex.replace(raw, "")
                val kind = classify(clean)
                appendLine(key, clean, kind)
                parseDiagnostic(key, clean)
            }

            while (true) {
                val n = reader.read(buf)
                if (n == -1) break
                for (i in 0 until n) {
                    val ch = buf[i]
                    if (ch == '\r') continue
                    if (ch == '\n') {
                        emit(lineBuf.toString())
                        lineBuf.setLength(0)
                    } else {
                        lineBuf.append(ch)
                    }
                }
                if (lineBuf.isNotEmpty() && !reader.ready()) {
                    emit(lineBuf.toString())
                    lineBuf.setLength(0)
                }
            }
            if (lineBuf.isNotEmpty()) emit(lineBuf.toString())
            proc.waitFor()
        } catch (e: Exception) {
            appendLine(key, "Compiler engine error: ${e.message}", OutputStreamKind.STDERR)
            DonzyxLogger.error("COMPILER", "Failed $key command", e)
            -1
        } finally {
            writers.remove(key)?.let { runCatching { it.close() } }
            processes.remove(key)
        }
    }

    private fun appendLine(key: String, text: String, kind: OutputStreamKind) {
        val f = flowFor(key)
        val next = (f.value.outputLines + CompilerOutputLine(text = text, kind = kind)).takeLast(800)
        f.value = f.value.copy(outputLines = next)
    }

    private fun parseDiagnostic(key: String, line: String) {
        val f = flowFor(key)
        gccDiagRegex.find(line)?.let { m ->
            val diag = CompilerDiagnostic(
                file = m.groupValues[1],
                line = m.groupValues[2].toIntOrNull() ?: 1,
                severity = if (m.groupValues[3].contains("warn", true)) "warning" else "error",
                message = m.groupValues[4].trim()
            )
            f.value = f.value.copy(diagnostics = (f.value.diagnostics + diag).takeLast(30))
            return
        }
        pyDiagRegex.find(line)?.let { m ->
            val diag = CompilerDiagnostic(
                file = m.groupValues[1],
                line = m.groupValues[2].toIntOrNull() ?: 1,
                severity = "error",
                message = line.trim()
            )
            f.value = f.value.copy(diagnostics = (f.value.diagnostics + diag).takeLast(30))
        }
    }

    private fun classify(line: String): OutputStreamKind = when {
        line.contains("error:", true) || line.contains("Traceback", true) ||
            line.contains("SyntaxError", true) || line.contains("NameError", true) ||
            line.contains("TypeError", true) || line.contains("undefined reference", true) ||
            line.contains("Segmentation fault", true) -> OutputStreamKind.STDERR
        line.contains("warning:", true) -> OutputStreamKind.WARNING
        else -> OutputStreamKind.STDOUT
    }
}
