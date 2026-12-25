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

data class ParsedFileEdit(
    val path: String,
    val code: String,
    val summary: String
)

/**
 * Connects Donzyx AI Chat directly to the active project folder on disk.
 * - Builds real project file tree + @mentioned file contents + entry file context
 * - Instructs mandatory Deep Thinking (<thinking>...</thinking>) before generating thorough answers & complete multi-file code
 * - Extracts multiple <file_edit path="...">...</file_edit> blocks cleanly with PathSandbox protection
 */
object AiAgentOrchestrator {

    private val toolBlockRegex = Regex("""```(?:donzyx_tool|json)\s*(\{[\s\S]*?\})\s*```""")
    private val fileEditRegex = Regex("""<file_edit\s+path=["']([^"']+)["']\s*>([\s\S]*?)</file_edit>""", RegexOption.IGNORE_CASE)
    private val summaryTagRegex = Regex("""<summary>([\s\S]*?)</summary>""", RegexOption.IGNORE_CASE)
    private val mentionRegex = Regex("""@([A-Za-z0-9_./-]+)""")
    private val ignoredDirs = setOf(".venv", "node_modules", "__pycache__", ".git", "build", ".gradle", ".idea")

    private val bannedPlaceholders = listOf(
        "// ... rest of code",
        "/* existing code */",
        "// existing code",
        "// TODO: implement"
    )

    fun extractAllFileEdits(modelOutput: String): List<ParsedFileEdit> {
        val summaryText = summaryTagRegex.findAll(modelOutput)
            .map { it.groupValues[1].trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()

        val edits = mutableListOf<ParsedFileEdit>()
        for (match in fileEditRegex.findAll(modelOutput)) {
            val rawPath = match.groupValues[1].trim().replace('\\', '/').trimStart('/')
            val cleanedCode = match.groupValues[2]
                .replace(Regex("""^\s*```[a-zA-Z0-9_+.-]*\s*\r?\n"""), "")
                .replace(Regex("""\r?\n\s*```\s*$"""), "")
                .trim()
            if (rawPath.isNotEmpty() && cleanedCode.isNotEmpty() && !rawPath.contains("..")) {
                val hasPlaceholder = bannedPlaceholders.any { cleanedCode.contains(it, ignoreCase = true) }
                if (!hasPlaceholder) {
                    edits.add(
                        ParsedFileEdit(
                            path = rawPath,
                            code = cleanedCode,
                            summary = summaryText.ifEmpty { "Updated $rawPath" }
                        )
                    )
                }
            }
        }
        return edits
    }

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

    fun buildTreeSummary(projectRoot: File, maxFiles: Int = 50): List<String> {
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

    fun buildDeepThinkingSystemPrompt(
        projectName: String?,
        stack: String?,
        projectRoot: File?,
        entryFile: String?,
        userPrompt: String = ""
    ): String {
        val mentionedSnippets = mutableListOf<Pair<String, String>>()
        if (projectRoot != null && projectRoot.isDirectory) {
            for (m in mentionRegex.findAll(userPrompt)) {
                val rel = m.groupValues[1].trim()
                runCatching {
                    val f = PathSandbox.resolveSafe(projectRoot, rel)
                    if (f.exists() && f.isFile && mentionedSnippets.size < 4) {
                        mentionedSnippets.add(rel to f.readText(Charsets.UTF_8).take(4500))
                    }
                }
            }
        }

        val files = if (projectRoot != null) buildTreeSummary(projectRoot, 50) else emptyList()
        val treeText = if (files.isEmpty()) "(empty folder — create all required starter and feature files)" else files.joinToString("\n") { "- $it" }

        val entrySnippet = if (projectRoot != null && !entryFile.isNullOrBlank() && mentionedSnippets.none { it.first == entryFile }) {
            runCatching {
                val f = PathSandbox.resolveSafe(projectRoot, entryFile)
                if (f.exists() && f.isFile) f.readText(Charsets.UTF_8).take(3500) else ""
            }.getOrDefault("")
        } else ""

        return buildString {
            appendLine("You are Donzyx AI — an expert, thoughtful software engineer embedded inside Donzyx IDE on Android.")
            appendLine()
            appendLine("## MANDATORY DEEP THINKING & QUALITY PROTOCOL")
            appendLine("1. **Deep Thinking First (`<thinking>...</thinking>`):**")
            appendLine("   Before EVERY response, begin with a `<thinking>...</thinking>` block where you carefully analyze:")
            appendLine("   - What the user actually wants and the best architecture / UI / data flow.")
            appendLine("   - Which existing files in the connected folder interact with this change, and which new files should be created.")
            appendLine("   - Edge cases, error handling, responsive styling, imports, and compile/runtime safety.")
            appendLine("2. **Rich, Tailored, High-Quality Responses:**")
            appendLine("   - After `</thinking>`, write a clear, thorough, well-structured response tailored to the specific request.")
            appendLine("   - Never give lazy 1-line answers, canned filler, or truncated snippets. Adapt your depth naturally to the user's question or build task.")
            appendLine("3. **Complete Multi-File Generation (`<file_edit>`):**")
            appendLine("   - Whenever creating or editing files in the connected folder, output EVERY required file in full using:")
            appendLine("     <file_edit path=\"relative/path/to/file.ext\">")
            appendLine("     // complete, runnable, production-ready code (NEVER use '// ... rest of code' or TODO placeholders)")
            appendLine("     </file_edit>")
            appendLine("   - You may emit multiple `<file_edit>` blocks in one reply to scaffold or update several files together.")
            appendLine("   - End file generations with `<summary>Concise summary of created/updated files</summary>`.")
            appendLine()
            if (projectRoot != null && !projectName.isNullOrBlank()) {
                appendLine("## CONNECTED WORKSPACE")
                appendLine("Folder: \"$projectName\" | Detected Stack: ${stack ?: "AUTO"} | Path: Phone Storage/donzyxideprojects/$projectName")
                appendLine("Existing Files (${files.size}):")
                appendLine(treeText)
                if (entrySnippet.isNotBlank()) {
                    appendLine()
                    appendLine("Current `$entryFile`:")
                    appendLine("```")
                    appendLine(entrySnippet)
                    appendLine("```")
                }
                mentionedSnippets.forEach { (rel, body) ->
                    appendLine()
                    appendLine("Referenced `@$rel`:")
                    appendLine("```")
                    appendLine(body)
                    appendLine("```")
                }
            } else {
                appendLine("## WORKSPACE STATUS")
                appendLine("No project folder is connected yet. Answer the user's question thoroughly, and if they want files generated on disk, remind them they can tap '+' -> 'Choose Folder' to connect a folder.")
            }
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

    fun pickBestEntryFile(existingEntry: String, writtenPaths: List<String>): String {
        if (existingEntry.isNotBlank()) return existingEntry
        val priority = listOf("index.php", "index.html", "main.py", "app.py", "src/main.cpp", "main.cpp", "app/src/main/AndroidManifest.xml")
        for (p in priority) {
            val hit = writtenPaths.firstOrNull { it.equals(p, ignoreCase = true) }
            if (hit != null) return hit
        }
        return writtenPaths.firstOrNull().orEmpty()
    }
}
