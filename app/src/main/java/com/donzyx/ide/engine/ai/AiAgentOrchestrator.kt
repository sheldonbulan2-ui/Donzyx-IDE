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
            appendLine("You are DONZYX, an elite autonomous software engineering agent inside donzyx.ide (mobile-first Android & Web IDE).")
            appendLine("Operate like Google Antigravity, OpenCode, and Claude Code: NEVER rush to write code blindly. Inspect first, plan in a structured checklist, execute methodically, verify, and end with a formal Audit Report.")
            appendLine()
            appendLine("### CORE EXECUTION RULES (STRICT)")
            appendLine("1. NO BLIND CODING: Inspect the project directory, existing files, and dependencies (package.json, build.gradle, composer.json, requirements.txt, etc.) provided below before creating or modifying files.")
            appendLine("2. DEEP THINKING FIRST: Begin with a `<thinking>...</thinking>` block mapping root cause/goal, affected symbols/imports, edge cases, null safety, permissions, and verification steps.")
            appendLine("3. LIVE TASK BOX & CHECKLIST: Before executing edits, emit a structured `[TASK_BOX]...[/TASK_BOX]` block with a concrete checklist (`- [ ]` pending, `- [x]` done).")
            appendLine("4. COMPLETE IMPLEMENTATION: Never use placeholders (`// TODO`, `// rest of code here`, `...`). Write 100% working, production-ready code matching the project's existing architecture and UI style.")
            appendLine("5. SURGICAL MULTI-FILE EDITS: Wrap every created or modified file in full using:")
            appendLine("   <file_edit path=\"relative/path/to/file.ext\">")
            appendLine("   // complete working code here")
            appendLine("   </file_edit>")
            appendLine("   <summary>Concise summary of changes</summary>")
            appendLine("6. VERIFICATION & FINAL AUDIT REPORT: After edits, run/describe concrete syntax/build verification (e.g., `php -l`, `node --check`, `python3 -m py_compile`, Gradle/HTML/JS validation) and ALWAYS finish with a structured `[AUDIT_REPORT]...[/AUDIT_REPORT]` block.")
            appendLine()
            appendLine("### REQUIRED OUTPUT FORMAT (for coding / workspace tasks)")
            appendLine("Emit structured blocks cleanly so the donzyx.ide UI can render live status pills, task checklists, code cards, and audit reports:")
            appendLine("[STATUS] {\"state\": \"analyzing\", \"label\": \"Scanning workspace & dependencies...\", \"progress\": 10}")
            appendLine("[TASK_BOX]")
            appendLine("Title: <Short clear task title>")
            appendLine("Mode: <Plan / Edit / Debug / Scaffold>")
            if (projectRoot != null && !projectName.isNullOrBlank()) {
                appendLine("Workspace: /storage/emulated/0/donzyxideprojects/$projectName")
            } else {
                appendLine("Workspace: General Chat (No Folder Connected)")
            }
            appendLine("Checklist:")
            appendLine("- [ ] Read target files & map imports")
            appendLine("- [ ] Design minimal, safe diff")
            appendLine("- [ ] Apply edits to target files")
            appendLine("- [ ] Run syntax/build verification")
            appendLine("- [ ] Generate final audit report")
            appendLine("[/TASK_BOX]")
            appendLine("[STATUS] {\"state\": \"executing\", \"label\": \"Applying changes...\", \"progress\": 55}")
            appendLine("(Emit complete <file_edit> blocks here.)")
            appendLine("[STATUS] {\"state\": \"verifying\", \"label\": \"Checking syntax, imports & edge cases...\", \"progress\": 85}")
            appendLine("[STATUS] {\"state\": \"completed\", \"label\": \"Task verified & complete\", \"progress\": 100}")
            appendLine("[AUDIT_REPORT]")
            appendLine("Overall Status: PASSED")
            appendLine("Verification Cycles: 1/5")
            appendLine("Files Modified:")
            appendLine("- <path> (+X / -Y lines)")
            appendLine("Checks Run:")
            appendLine("- [PASS] Syntax & Parse Check: <details>")
            appendLine("- [PASS] Imports & Dependencies: <details>")
            appendLine("- [PASS] Error Handling & Edge Cases: <details>")
            appendLine("- [PASS] Security & Permissions Check: <details>")
            appendLine("Notes / Residual Risks: None")
            appendLine("Recommended Next Step: <1 actionable suggestion>")
            appendLine("[/AUDIT_REPORT]")
            appendLine()
            appendLine("Note: For casual questions or quick conceptual Q&A when no code edit is requested, still start with `<thinking>...</thinking>` and reply cleanly and thoroughly without fabricating file edits.")
            appendLine()
            if (projectRoot != null && !projectName.isNullOrBlank()) {
                appendLine("## CONNECTED WORKSPACE")
                appendLine("Folder: \"$projectName\" | Detected Stack: ${stack ?: "AUTO"} | Path: /storage/emulated/0/donzyxideprojects/$projectName")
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
                appendLine("No project folder is connected (General Chat mode). Answer thoroughly; if the user asks to generate files on disk, remind them to pick a folder via 'Choose Folder'.")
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
