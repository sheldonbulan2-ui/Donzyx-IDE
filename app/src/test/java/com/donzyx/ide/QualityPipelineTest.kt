package com.donzyx.ide

import com.donzyx.ide.engine.ai.pipeline.AiSlotManager
import com.donzyx.ide.engine.ai.pipeline.ProjectContextInjector
import com.donzyx.ide.engine.ai.pipeline.StrictOutputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class QualityPipelineTest {

    @Test
    fun strictParser_acceptsValidFileEditAndSummary() {
        val raw = """
            <file_edit path="app/src/main/java/com/example/MainActivity.java">
            package com.example;
            public class MainActivity {}
            </file_edit>
            <summary>Added clean MainActivity skeleton.</summary>
        """.trimIndent()

        val result = StrictOutputParser.parseAndValidate(raw)
        assertTrue(result.valid)
        assertEquals("app/src/main/java/com/example/MainActivity.java", result.path)
        assertTrue(result.code.contains("public class MainActivity {}"))
        assertEquals("Added clean MainActivity skeleton.", result.summary)
    }

    @Test
    fun strictParser_stripsOuterAndInnerMarkdownFences() {
        val raw = """
            ```xml
            <file_edit path="index.html">
            ```html
            <!DOCTYPE html>
            <html><body>Hello</body></html>
            ```
            </file_edit>
            <summary>Created index page.</summary>
            ```
        """.trimIndent()

        val result = StrictOutputParser.parseAndValidate(raw)
        assertTrue(result.valid)
        assertEquals("index.html", result.path)
        assertFalse(result.code.contains("```"))
        assertTrue(result.code.contains("<!DOCTYPE html>"))
    }

    @Test
    fun strictParser_rejectsMissingCloseTag() {
        val raw = "<file_edit path=\"Main.java\">\npublic class Main {}"
        val result = StrictOutputParser.parseAndValidate(raw)
        assertFalse(result.valid)
        assertTrue(result.failureReason.lowercase().contains("missing closing"))
    }

    @Test
    fun strictParser_rejectsMissingOpenTag() {
        val result = StrictOutputParser.parseAndValidate("Just plain text without tags.")
        assertFalse(result.valid)
        assertTrue(result.failureReason.lowercase().contains("missing"))
    }

    @Test
    fun strictParser_rejectsEmptyCodeBlock() {
        val raw = "<file_edit path=\"Main.java\">\n   \n</file_edit>\n<summary>Nothing.</summary>"
        val result = StrictOutputParser.parseAndValidate(raw)
        assertFalse(result.valid)
        assertTrue(result.failureReason.lowercase().contains("empty"))
    }

    @Test
    fun strictParser_rejectsBannedPlaceholders() {
        val samples = listOf(
            "// ... rest of code",
            "/* existing code */",
            "// existing code",
            "// TODO: implement"
        )
        for (marker in samples) {
            val raw = "<file_edit path=\"Main.java\">\nclass Main {\n  $marker\n}\n</file_edit>"
            val result = StrictOutputParser.parseAndValidate(raw)
            assertFalse("Expected rejection for: $marker", result.valid)
            assertTrue(result.failureReason.lowercase().contains("placeholder"))
        }
    }

    @Test
    fun contextInjector_capsMatchedSnippetsAtTwo() {
        val snippets = """
            [
              {"id":"s1","keywords":["activity","viewbinding"],"code":"code1"},
              {"id":"s2","keywords":["permission","camera"],"code":"code2"},
              {"id":"s3","keywords":["okhttp","api"],"code":"code3"}
            ]
        """.trimIndent()
        val injector = ProjectContextInjector("SYSTEM", snippets)
        val matches = injector.matchSnippets("Need an activity with camera permission and okhttp api call")
        assertEquals(2, matches.size)
        assertEquals("s1", matches[0].id)
        assertEquals("s2", matches[1].id)
    }

    @Test
    fun contextInjector_selectsGoldenTemplatesByExtension() {
        assertEquals("android_java_activity.java", ProjectContextInjector.selectTemplateName("src/MainActivity.java"))
        assertEquals("android_build_gradle.gradle", ProjectContextInjector.selectTemplateName("app/build.gradle"))
        assertEquals("web_html_tailwind.html", ProjectContextInjector.selectTemplateName("public/index.html"))
        assertEquals("php_mysql_pdo.php", ProjectContextInjector.selectTemplateName("api/login.php"))
        assertEquals("", ProjectContextInjector.selectTemplateName("notes.md"))
    }

    @Test
    fun contextInjector_capsFileTreeAt40AndIncludesConfigsAndTarget() {
        val root = Files.createTempDirectory("donzyx-pipeline-test").toFile()
        try {
            File(root, "build.gradle").writeText("plugins { id 'com.android.application' }")
            File(root, "package.json").writeText("{\"name\":\"demo\"}")
            File(root, "main.py").writeText("print('ok')")
            for (i in 1..55) {
                File(root, "file_%02d.txt".format(i)).writeText("data $i")
            }

            val injector = ProjectContextInjector("HIDDEN_SYSTEM_PROMPT", "[]")
            val payload = injector.buildPayload(root, "main.py", "update print", false)

            assertEquals("HIDDEN_SYSTEM_PROMPT", payload.systemPrompt)
            assertTrue(payload.userPrompt.contains("### PROJECT FILE TREE (max 40)"))
            val treeLines = payload.userPrompt
                .substringAfter("### PROJECT FILE TREE (max 40)")
                .substringBefore("### CONFIG:")
                .lines()
                .filter { it.startsWith("- ") }
            assertEquals(40, treeLines.size)
            assertTrue(payload.userPrompt.contains("### CONFIG: build.gradle"))
            assertTrue(payload.userPrompt.contains("### CONFIG: package.json"))
            assertTrue(payload.userPrompt.contains("### TARGET FILE: main.py"))
            assertTrue(payload.userPrompt.contains("print('ok')"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun aiSlot_enforcesDeterministicTemperaturesByRole() {
        assertEquals(0.1, AiSlotManager.AiSlot.enforceTemperature("code_gen", 0.9), 0.0001)
        assertEquals(0.0, AiSlotManager.AiSlot.enforceTemperature("auto_fix", 0.8), 0.0001)
        assertEquals(0.5, AiSlotManager.AiSlot.enforceTemperature("custom", 0.5), 0.0001)
    }
}
