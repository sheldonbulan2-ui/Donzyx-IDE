package com.donzyx.ide.engine.ai

import com.donzyx.ide.core.security.PathSandbox
import org.json.JSONObject
import java.io.File

data class AgentToolCall(
    val tool: String, // list_directory | read_file | write_file | replace_in_file | execute_shell
    val path: String = "",
    val content: String = "",
    val target: String = "",
    val replacement: String = "",
    val command: String = "",
    val summary: String = ""
)

/**
 * Connects Ask AI and Autonomous Agent directly to the active project folder on disk.
 * - Builds real project file tree + entry file context snapshots
 * - Parses structured ```donzyx_tool ... ``` JSON blocks
 * - Enforces PathSandbox containment on every filesystem read/write
 * - Supports safe atomic writes with updated file count tracking
 */
object AiAgentOrchestrator {

    private val toolBlockRegex = Regex("""```(?:donzyx_tool|json)\s*(\{[\s\S]*?\})\s*```""")
    private val ignoredDirs = setOf(".venv", "node_modules", "__pycache__", ".git", "build", ".gradle")

    fun parseToolCalls(modelOutput: String): List<AgentToolCall> {
        val calls = mutableListOf<AgentToolCall>()
        for (match in toolBlockRegex.findAll(modelOutput)) {
            runCatching {
                val obj = JSONObject(match.groupValues[1])
                val tool = obj.optString("tool").trim()
                if (tool.isNotBlank()) {
                    calls.add(
                        AgentToolCall(
                            tool = tool,
                            path = obj.optString("path"),
                            content = obj.optString("content"),
                            target = obj.optString("target"),
                            replacement = obj.optString("replacement"),
                            command = obj.optString("command"),
                            summary = obj.optString("summary", "$tool ${obj.optString("path")}")
                        )
                    )
                }
            }
        }
        return calls
    }

    fun buildTreeSummary(projectRoot: File, maxFiles: Int = 40): List<String> {
        if (!projectRoot.exists() || !projectRoot.isDirectory) return emptyList()
        return runCatching {
            projectRoot.walkTopDown()
                .onEnter { dir -> dir == projectRoot || dir.name !in ignoredDirs }
                .filter { it.isFile }
                .map { it.relativeTo(projectRoot).path.replace('\\', '/') }
                .sorted()
                .take(maxFiles)
                .toList()
        }.getOrDefault(emptyList())
    }

    fun buildChatContextPrompt(
        projectName: String?,
        stack: String?,
        projectRoot: File?,
        entryFile: String?
    ): String {
        if (projectRoot == null || projectName.isNullOrBlank()) {
            return "You are Donzyx AI Assistant inside a mobile IDE. No project folder is selected yet; ask the user to create or select a project if they want file edits."
        }
        val files = buildTreeSummary(projectRoot)
        val treeText = if (files.isEmpty()) "(empty folder)" else files.joinToString("\n") { "- $it" }
        val entrySnippet = if (!entryFile.isNullOrBlank()) {
            runCatching {
                val f = PathSandbox.resolveSafe(projectRoot, entryFile)
                if (f.exists() && f.isFile) f.readText(Charsets.UTF_8).take(2500) else ""
            }.getOrDefault("")
        } else ""

        return buildString {
            appendLine("You are Donzyx AI Assistant connected DIRECTLY to the user's active project folder.")
            appendLine("Project: \"$projectName\" | Stack: ${stack ?: "UNKNOWN"} | Files (${files.size}):")
            appendLine(treeText)
            if (entrySnippet.isNotBlank()) {
                appendLine()
                appendLine("Preview of $entryFile:")
                appendLine("```")
                appendLine(entrySnippet)
                appendLine("```")
            }
            appendLine()
            appendLine("To inspect, create, edit, or run commands inside this folder, emit a JSON block inside ```donzyx_tool ... ```:")
            appendLine("- {\"tool\":\"list_directory\",\"path\":\".\"}")
            appendLine("- {\"tool\":\"read_file\",\"path\":\"main.py\"}")
            appendLine("- {\"tool\":\"write_file\",\"path\":\"index.html\",\"content\":\"...\",\"summary\":\"Create file\"}")
            appendLine("- {\"tool\":\"replace_in_file\",\"path\":\"main.py\",\"target\":\"old\",\"replacement\":\"new\",\"summary\":\"Update logic\"}")
            appendLine("- {\"tool\":\"execute_shell\",\"command\":\"python3 main.py\",\"summary\":\"Run script\"}")
            appendLine("Write edits are queued as Diff Snapshots for user approval before writing to disk. Never claim a file changed before approval.")
        }.trim()
    }

    fun executeReadOnlyTool(projectRoot: File, call: AgentToolCall): Result<String> = runCatching {
        when (call.tool) {
            "list_directory" -> {
                val dir = PathSandbox.resolveSafe(projectRoot, call.path.ifBlank { "." })
                check(dir.isDirectory) { "Not a directory: ${call.path}" }
                dir.listFiles().orEmpty()
                    .sortedWith(compareBy({ !it.isDirectory }, { it.name }))
                    .joinToString("\n") { if (it.isDirectory) "${it.name}/" else it.name }
                    .ifBlank { "(empty directory)" }
            }
            "read_file" -> {
                val file = PathSandbox.resolveSafe(projectRoot, call.path)
                check(file.exists() && file.isFile) { "File not found: ${call.path}" }
                file.readText(Charsets.UTF_8).take(12_000)
            }
            else -> error("Tool ${call.tool} requires approval before execution")
        }
    }

    fun applyFileWrite(projectRoot: File, relativePath: String, content: String): Result<Int> = runCatching {
        val target = PathSandbox.resolveSafe(projectRoot, relativePath)
        target.parentFile?.mkdirs()
        target.writeText(content, Charsets.UTF_8)
        projectRoot.walkTopDown()
            .onEnter { dir -> dir == projectRoot || dir.name !in ignoredDirs }
            .count { it.isFile }
    }

    fun buildAgentSystemPrompt(projectName: String, stack: String): String = """
        You are Donzyx Autonomous Coding Agent working inside project "$projectName" ($stack).
        When you need to inspect or edit files, emit JSON inside a ```donzyx_tool code block:
        - {"tool":"list_directory","path":"."}
        - {"tool":"read_file","path":"src/main.cpp"}
        - {"tool":"write_file","path":"index.html","content":"...","summary":"Create landing page"}
        - {"tool":"replace_in_file","path":"main.py","target":"old","replacement":"new","summary":"Fix bug"}
        - {"tool":"execute_shell","command":"ls -la","summary":"Check files"}
        Never claim a file was modified until the user approves the diff.
    """.trimIndent()
}
