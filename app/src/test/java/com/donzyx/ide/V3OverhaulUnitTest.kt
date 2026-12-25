package com.donzyx.ide

import com.donzyx.ide.engine.ai.AiAgentOrchestrator
import com.donzyx.ide.engine.ai.AiRouter
import com.donzyx.ide.engine.db.SqlResult
import com.donzyx.ide.engine.db.SqliteInspector
import com.donzyx.ide.engine.terminal.PtySessionManager
import com.donzyx.ide.engine.terminal.TerminalLineKind
import com.donzyx.ide.features.agent.parseAuditReportStatus
import com.donzyx.ide.features.agent.parseTaskBoxBody
import com.donzyx.ide.features.editor.EditorSessionManager
import com.donzyx.ide.features.runtime.discoverProjectApks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class V3OverhaulUnitTest {

    @Test
    fun aiRouter_normalizesProviderEndpointsAndLegacyGeminiModelIds() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiRouter.normalizeOpenAiUrl("https://api.openai.com")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            AiRouter.normalizeOpenAiUrl("https://api.deepseek.com/v1/")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            AiRouter.normalizeOpenAiUrl("https://openrouter.ai/api/v1")
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            AiRouter.normalizeOpenAiUrl("https://generativelanguage.googleapis.com")
        )
        assertEquals(
            "https://api.anthropic.com/v1/messages",
            AiRouter.normalizeAnthropicUrl("https://api.anthropic.com")
        )
        // Deprecated legacy Gemini IDs automatically upgrade to gemini-3.5-flash-lite, while modern IDs stay intact
        assertEquals(
            "gemini-3.5-flash-lite",
            AiRouter.normalizeModelId(
                "gemini-2.5-flash",
                "GEMINI_REST",
                "https://generativelanguage.googleapis.com"
            )
        )
        assertEquals(
            "gemini-3.5-flash-lite",
            AiRouter.normalizeModelId(
                "gemini-3.5-flash-lite",
                "GEMINI_REST",
                "https://generativelanguage.googleapis.com"
            )
        )
        assertEquals(
            "gemini-3.5-flash-lite",
            AiRouter.extractSuggestedGeminiModel(
                "This model models/gemini-2.5-flash is no longer available to new users. Please update your code to use models/gemini-3.5-flash-lite for the latest features."
            )
        )
    }

    @Test
    fun aiRouter_splitsThinkingTagsCleanly() {
        val raw = """
            <thinking>
            1. Architecture check
            2. Edge case audit
            </thinking>
            Here is the complete solution.
        """.trimIndent()
        val (thought, body) = AiRouter.splitThinking(raw)
        assertTrue(thought.contains("Architecture check"))
        assertEquals("Here is the complete solution.", body)
    }

    @Test
    fun orchestrator_extractsMultipleFileEditsAndRejectsPlaceholders() {
        val reply = """
            <thinking>Planning index.html and app.js together.</thinking>
            <file_edit path="index.html">
            <!DOCTYPE html>
            <html><body><div id="app"></div><script src="app.js"></script></body></html>
            </file_edit>
            <file_edit path="app.js">
            document.getElementById('app').textContent = 'Donzyx v3 Ready';
            </file_edit>
            <summary>Created index.html and app.js.</summary>
        """.trimIndent()

        val edits = AiAgentOrchestrator.extractAllFileEdits(reply)
        assertEquals(2, edits.size)
        assertEquals("index.html", edits[0].path)
        assertEquals("app.js", edits[1].path)
        assertTrue(edits[1].code.contains("Donzyx v3 Ready"))

        val withPlaceholder = """
            <file_edit path="bad.js">
            // ... rest of code
            </file_edit>
        """.trimIndent()
        assertTrue(AiAgentOrchestrator.extractAllFileEdits(withPlaceholder).isEmpty())
    }

    @Test
    fun editorSessionManager_preservesUnsavedBuffersAcrossMultipleTabs() {
        val root = Files.createTempDirectory("donzyx_editor_v3").toFile()
        try {
            File(root, "index.html").writeText("<h1>Initial</h1>")
            File(root, "style.css").writeText("body { margin: 0; }")

            val mgr = EditorSessionManager()
            val s1 = mgr.openFile("proj-1", root, "index.html")
            assertEquals(listOf("index.html"), s1.openTabs)
            assertEquals("index.html", s1.activeTab)

            // Modify index.html in memory, then switch to style.css without saving yet
            val s2 = mgr.switchTab(
                projectId = "proj-1",
                rootDir = root,
                targetPath = "style.css",
                previousTab = "index.html",
                previousEditorText = "<h1>Modified Unsaved</h1>"
            )
            assertEquals(listOf("index.html", "style.css"), s2.openTabs)
            assertEquals("style.css", s2.activeTab)
            assertTrue("index.html" in s2.dirtyTabs)
            assertFalse("style.css" in s2.dirtyTabs)
            assertEquals("<h1>Modified Unsaved</h1>", s2.buffers["index.html"])

            // Save all dirty buffers to disk
            val savedCount = mgr.saveAllDirty("proj-1", root).getOrThrow()
            assertEquals(1, savedCount)
            assertEquals("<h1>Modified Unsaved</h1>", File(root, "index.html").readText())
            assertTrue(mgr.getSession("proj-1").dirtyTabs.isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun ptySessionManager_isolatesTerminalScrollbackAndWorkingDirPerProject() {
        val base = Files.createTempDirectory("donzyx_term_v3").toFile()
        try {
            val projA = File(base, "projA").apply { mkdirs() }
            val projB = File(base, "projB").apply { mkdirs() }
            val term = PtySessionManager(base, prootRuntime = null)

            term.bindProject("id-A", projA)
            term.appendLine("bash", "Output from Project A", TerminalLineKind.OUTPUT)
            assertEquals(projA.absolutePath, term.tabs.value.first().workingDir)

            term.bindProject("id-B", projB)
            assertEquals(projB.absolutePath, term.tabs.value.first().workingDir)
            assertFalse(term.tabs.value.first().lines.any { it.text == "Output from Project A" })

            // Switching back to Project A restores Project A's exact terminal output
            term.bindProject("id-A", projA)
            assertTrue(term.tabs.value.first().lines.any { it.text == "Output from Project A" })
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun sqliteAndApkDiscovery_workCleanly() {
        val stmts = SqliteInspector.splitSqlStatements(
            "CREATE TABLE users(id INT, note TEXT); INSERT INTO users VALUES (1, 'a;b');"
        )
        assertEquals(2, stmts.size)

        val csv = SqliteInspector.exportToCsv(
            SqlResult(
                columns = listOf("id", "name"),
                rows = listOf(listOf("1", "Alice, \"Dev\""))
            )
        )
        assertTrue(csv.contains("\"Alice, \"\"Dev\"\"\""))

        val root = Files.createTempDirectory("donzyx_apk_scan").toFile()
        val out = Files.createTempDirectory("donzyx_apk_out").toFile()
        try {
            val distApk = File(root, "dist/sample-debug.apk").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(128) { 1 })
            }
            val found = discoverProjectApks(root, out)
            assertEquals(1, found.size)
            assertEquals(distApk.absolutePath, found.first().absolutePath)
        } finally {
            root.deleteRecursively()
            out.deleteRecursively()
        }
    }

    @Test
    fun donzyxProtocol_parsesTaskBoxAuditReportAndSystemPrompt() {
        // Casual greetings must NOT trigger coding / [TASK_BOX]
        assertTrue(AiAgentOrchestrator.isConversationalPrompt("hi"))
        assertTrue(AiAgentOrchestrator.isConversationalPrompt("kumusta"))
        assertFalse(AiAgentOrchestrator.isConversationalPrompt("build a pos app with database"))

        val hiPrompt = AiAgentOrchestrator.buildDeepThinkingSystemPrompt(
            projectName = "demo-web",
            stack = "WEB",
            projectRoot = null,
            entryFile = null,
            userPrompt = "hi"
        )
        assertTrue(hiPrompt.contains("DO NOT output [STATUS]"))

        val sysPrompt = AiAgentOrchestrator.buildDeepThinkingSystemPrompt(
            projectName = "demo-web",
            stack = "WEB",
            projectRoot = null,
            entryFile = null,
            userPrompt = "build an inventory system with database"
        )
        assertTrue(sysPrompt.contains("[TASK_BOX]"))
        assertTrue(sysPrompt.contains("[AUDIT_REPORT]"))
        assertTrue(sysPrompt.contains("Third Normal Form (3NF)"))

        val (title, mode, items) = parseTaskBoxBody(
            """
            Title: Build login flow
            Mode: Edit
            Checklist:
            - [x] Read auth files
            - [ ] Run php -l
            """.trimIndent()
        )
        assertEquals("Build login flow", title)
        assertEquals("Edit", mode)
        assertEquals(2, items.size)
        assertTrue(items[0].first)
        assertFalse(items[1].first)

        assertEquals("PASSED_WITH_WARNINGS", parseAuditReportStatus("Overall Status: PASSED_WITH_WARNINGS"))
        assertEquals("FAILED", parseAuditReportStatus("Overall Status: FAILED"))
        assertEquals("PASSED", parseAuditReportStatus("Overall Status: PASSED"))
    }

    @Test
    fun phoneControl_safetyGuardAndSettleDelay_avoidFalsePositives() {
        // Page text containing "pay" or "bank" should NOT trigger confirmation for a scroll/search action
        val scrollRes = com.donzyx.ide.engine.phonecontrol.SafetyGuard.evaluate(
            false, "", "swipe", "", "Scroll down feed", "[{\"t\":\"How to pay bank bills online\"}]"
        )
        assertFalse(scrollRes.requiresConfirmation)

        val searchRes = com.donzyx.ide.engine.phonecontrol.SafetyGuard.evaluate(
            false, "", "search_web", "best bank rates", "Searching Google", "[{\"t\":\"erase\"}]"
        )
        assertFalse(searchRes.requiresConfirmation)

        // Direct tap on a payment button MUST still require confirmation
        val payTapRes = com.donzyx.ide.engine.phonecontrol.SafetyGuard.evaluate(
            false, "", "tap", "Confirm Purchase", "Tapping Pay Now", "[]"
        )
        assertTrue(payTapRes.requiresConfirmation)

        assertEquals(1350L, com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.computeSettleDelayMs("launch_app"))
        assertEquals(1350L, com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.computeSettleDelayMs("play_media"))
        assertEquals(1000L, com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.computeSettleDelayMs("type_and_submit"))

        assertTrue(com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.isLikelyPhoneCommand("play lofi beats on youtube"))
        assertTrue(com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.isLikelyPhoneCommand("inspect current screen"))
        assertTrue(com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.isLikelyPhoneCommand("tingnan mo kung ano nasa screen"))
        assertTrue(com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.isLikelyPhoneCommand("buksan mo ang youtube"))
        assertFalse(com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.isLikelyPhoneCommand("hi"))
        assertFalse(com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.isLikelyPhoneCommand("build a php app with database"))

        // Action batching parser test
        val batched = com.donzyx.ide.engine.phonecontrol.PhoneControlAgentLoop.parseActionBatch(
            """
            {
              "thought": "Tap search bar then submit query",
              "hud_text": "Searching YouTube",
              "actions": [
                {"type": "tap_text", "text": "Search"},
                {"type": "wait", "duration_ms": 300},
                {"type": "type_and_submit", "text": "lofi hip hop"}
              ]
            }
            """.trimIndent()
        )
        assertEquals(3, batched.size)
        assertEquals("tap_text", batched[0].type)
        assertEquals("type_and_submit", batched[2].type)
    }
}
