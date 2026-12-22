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
 * Parses real structured JSON tool calls emitted by LLMs inside ```donzyx_tool ... ``` blocks
 * or bare JSON objects, and enforces PathSandbox containment on every filesystem read/write.
 */
object AiAgentOrchestrator {

    private val toolBlockRegex = Regex("""```(?:donzyx_tool|json)\s*(\{[\s\S]*?\})\s*```""")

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

    fun executeReadOnlyTool(projectRoot: File, call: AgentToolCall): Result<String> = runCatching {
        when (call.tool) {
            "list_directory" -> {
                val dir = PathSandbox.resolveSafe(projectRoot, call.path.ifBlank { "." })
                check(dir.isDirectory) { "Not a directory: ${call.path}" }
                dir.listFiles().orEmpty()
                    .sortedWith(compareBy({ !it.isDirectory }, { it.name }))
                    .joinToString("\n") { if (it.isDirectory) "${it.name}/" else it.name }
            }
            "read_file" -> {
                val file = PathSandbox.resolveSafe(projectRoot, call.path)
                check(file.exists() && file.isFile) { "File not found: ${call.path}" }
                file.readText(Charsets.UTF_8).take(12_000)
            }
            else -> error("Tool ${call.tool} requires approval before execution")
        }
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
