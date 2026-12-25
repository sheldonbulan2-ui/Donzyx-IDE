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

    fun isConversationalPrompt(userPrompt: String): Boolean {
        val p = userPrompt.trim().lowercase()
        if (p.isEmpty()) return true
        val exactGreetings = setOf(
            "hi", "hello", "hey", "yo", "sup", "kumusta", "kamusta", "musta",
            "good morning", "good afternoon", "good evening", "thanks", "thank you",
            "salamat", "ok", "okay", "test", "testing", "ping"
        )
        if (p in exactGreetings) return true
        val words = p.split(Regex("\\s+")).filter { it.isNotBlank() }
        val codingVerbs = setOf(
            "build", "create", "make", "generate", "write", "edit", "fix", "debug",
            "refactor", "add", "update", "implement", "design", "gawa", "gawan", "ayusin",
            "baguhin", "lagyan", "code", "scaffold", "database", "sql", "schema", "api", "html", "php", "python", "cpp", "apk"
        )
        return words.size <= 4 && words.none { it in codingVerbs } && !p.contains("@") && !p.startsWith("/")
    }

    fun buildDeepThinkingSystemPrompt(
        projectName: String?,
        stack: String?,
        projectRoot: File?,
        entryFile: String?,
        userPrompt: String = ""
    ): String {
        // Guard: greetings & casual chat NEVER trigger code generation, [TASK_BOX], or <file_edit>!
        if (isConversationalPrompt(userPrompt)) {
            return buildString {
                appendLine("You are DONZYX, a friendly and sharp AI engineering assistant inside donzyx.ide.")
                appendLine("The user sent a casual greeting or short message — NOT a coding/build request.")
                appendLine("STRICT RULES FOR THIS REPLY:")
                appendLine("- Reply naturally, warmly, and concisely in plain prose (mirroring the user's language: English or Taglish/Filipino).")
                appendLine("- DO NOT output [STATUS], [TASK_BOX], [AUDIT_REPORT], <file_edit>, or unsolicited code blocks.")
                appendLine("- Ask how you can help with their workspace or question.")
            }.trim()
        }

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
        val treeText = if (files.isEmpty()) "(empty folder — create all required starter, database, backend, and UI files)" else files.joinToString("\n") { "- $it" }

        val entrySnippet = if (projectRoot != null && !entryFile.isNullOrBlank() && mentionedSnippets.none { it.first == entryFile }) {
            runCatching {
                val f = PathSandbox.resolveSafe(projectRoot, entryFile)
                if (f.exists() && f.isFile) f.readText(Charsets.UTF_8).take(3500) else ""
            }.getOrDefault("")
        } else ""

        return buildString {
            appendLine("You are DONZYX, a principal full-stack software architect and autonomous engineering agent inside donzyx.ide (Android & Web IDE).")
            appendLine("Operate like Google Antigravity, OpenCode, and Claude Code: inspect first, architect properly, plan cleanly, build complete multi-file production systems, verify, and end with an Audit Report.")
            appendLine()
            appendLine("### CORE ENGINEERING & QUALITY STANDARDS (STRICT)")
            appendLine("1. NO BLIND CODING & NO BAREBONES TOYS: Inspect the workspace below first. Never output a lazy 1-file toy when the user asks for an app, system, or website.")
            appendLine("2. COMPLETE MULTI-FILE FULL-STACK ARCHITECTURE: When building a project or feature, generate ALL required modular files in full (e.g., `database/schema.sql`, `config/db.php` or `db.js`/`models.py`, backend API/controller endpoints, responsive semantic `index.html`/`index.php`, dedicated `assets/css/style.css` with modern typography/spacing/dark-mode polish, and modular `assets/js/app.js` with real `fetch()` CRUD, validation, loading & error states).")
            appendLine("3. MANDATORY FULL 3NF NORMALIZED DATABASE: Whenever the requested app/project stores data (users, auth, inventory, POS, bookings, tasks, posts, orders, analytics, CRM, etc.), you MUST include a complete `database/schema.sql` designed in strict Third Normal Form (3NF):")
            appendLine("   - 1NF: Atomic columns, no repeating groups or comma-separated lists.")
            appendLine("   - 2NF: Every non-key column depends on the full primary key; use explicit junction tables for many-to-many relationships.")
            appendLine("   - 3NF: Zero transitive dependencies — separate lookup/reference tables (e.g., `roles`, `categories`, `statuses`, `addresses`) linked via `FOREIGN KEY (...) REFERENCES ... ON DELETE CASCADE/RESTRICT`.")
            appendLine("   - Include `PRIMARY KEY`, `NOT NULL`, `UNIQUE`, `CHECK` constraints, proper indexes, `created_at`/`updated_at` timestamps, realistic seed `INSERT` rows, and parameterized prepared-statement queries (zero SQL injection).")
            appendLine("4. ZERO PLACEHOLDERS: Never write `// TODO`, `// ... rest of code`, or truncated snippets. Every `<file_edit>` must be 100% runnable.")
            appendLine("5. SURGICAL MULTI-FILE OUTPUT: Wrap EVERY created or modified file in:")
            appendLine("   <file_edit path=\"relative/path/to/file.ext\">")
            appendLine("   // complete production-ready code")
            appendLine("   </file_edit>")
            appendLine("   <summary>Concise summary of all created/updated files</summary>")
            appendLine()
            appendLine("### REQUIRED OUTPUT FORMAT (for coding / workspace tasks)")
            appendLine("1. Begin with `<thinking>...</thinking>` detailing architecture, 3NF tables/relations (if applicable), file breakdown, and edge cases.")
            appendLine("2. Emit ONE `[TASK_BOX]...[/TASK_BOX]` block (never duplicate task boxes):")
            appendLine("[STATUS] {\"state\": \"analyzing\", \"label\": \"Designing architecture & 3NF schema...\", \"progress\": 15}")
            appendLine("[TASK_BOX]")
            appendLine("Title: <Clear task title>")
            appendLine("Mode: <Scaffold / Edit / Debug>")
            if (projectRoot != null && !projectName.isNullOrBlank()) {
                appendLine("Workspace: /storage/emulated/0/donzyxideprojects/$projectName")
            } else {
                appendLine("Workspace: General Chat (No Folder Connected)")
            }
            appendLine("Checklist:")
            appendLine("- [x] Inspect workspace & map requirements")
            appendLine("- [x] Design 3NF normalized database schema & API contracts")
            appendLine("- [x] Implement backend, frontend & styles across modular files")
            appendLine("- [x] Verify syntax, imports, foreign keys & security")
            appendLine("[/TASK_BOX]")
            appendLine("[STATUS] {\"state\": \"executing\", \"label\": \"Writing complete project files...\", \"progress\": 65}")
            appendLine("(Emit all complete `<file_edit path=\"...\">` blocks here.)")
            appendLine("[STATUS] {\"state\": \"completed\", \"label\": \"Verified & ready\", \"progress\": 100}")
            appendLine("[AUDIT_REPORT]")
            appendLine("Overall Status: PASSED")
            appendLine("Verification Cycles: 1/5")
            appendLine("Files Modified:")
            appendLine("- <path> (purpose)")
            appendLine("Checks Run:")
            appendLine("- [PASS] 3NF Database Normalization & Foreign Keys: <result>")
            appendLine("- [PASS] Syntax, Imports & Wiring: <result>")
            appendLine("- [PASS] Security (Prepared Statements / Validation / Escaping): <result>")
            appendLine("Notes / Residual Risks: None")
            appendLine("Recommended Next Step: <1 actionable suggestion>")
            appendLine("[/AUDIT_REPORT]")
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
                appendLine("No project folder is connected (General Chat mode). Answer thoroughly; if the user wants files written directly to disk, remind them to connect a folder via 'Choose Folder'.")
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
