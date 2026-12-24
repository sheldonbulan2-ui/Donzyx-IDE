package com.donzyx.ide

import com.donzyx.ide.engine.ai.pro.CheckpointManager
import com.donzyx.ide.engine.ai.pro.MultiFileOutputParser
import com.donzyx.ide.engine.ai.pro.ProAgenticRunner
import com.donzyx.ide.engine.ai.pro.ProContextEngine
import com.donzyx.ide.engine.ai.pro.ProModeLockManager
import com.donzyx.ide.engine.ai.pro.ProSlotRouter
import com.donzyx.ide.engine.ai.pro.ProjectTypeDetector
import com.donzyx.ide.engine.ai.pro.VisualDiffBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProModeTest {

    @Test
    fun lockManager_defaultsStrictlyLockedAndRefusesEnable() {
        val lock = ProModeLockManager(ProModeLockManager.LockedEntitlementVerifier(), false)
        assertFalse(lock.isProUnlocked)
        assertFalse(lock.isProModeEnabled)
        assertFalse(lock.canRunProMode())
        assertFalse(lock.setProModeEnabled(true))
        assertFalse(lock.isProModeEnabled)
        assertEquals("LOCKED", lock.getStatusPillText(ProjectTypeDetector.ProjectTarget.ANDROID_APP))
    }

    @Test
    fun lockManager_ignoresDebugUnlockInReleaseMode() {
        val lock = ProModeLockManager(ProModeLockManager.LockedEntitlementVerifier(), false)
        assertFalse(lock.setDebugDevUnlock(true))
        assertFalse(lock.isProUnlocked)
        assertFalse(lock.canRunProMode())
    }

    @Test
    fun lockManager_allowsToggleAndStatusBadgesWhenVerifiedUnlocked() {
        val lock = ProModeLockManager({ true }, false)
        assertTrue(lock.isProUnlocked)
        assertFalse(lock.isProModeEnabled)
        assertTrue(lock.setProModeEnabled(true))
        assertTrue(lock.canRunProMode())
        assertEquals("PRO MODE: ON • WEB", lock.getStatusPillText(ProjectTypeDetector.ProjectTarget.WEB_FULLSTACK_PHP))
        assertEquals("PRO MODE: ON • APP", lock.getStatusPillText(ProjectTypeDetector.ProjectTarget.ANDROID_APP))
    }

    @Test
    fun projectTypeDetector_classifiesAllFourTargets() {
        val rootAndroid = Files.createTempDirectory("dz-android").toFile()
        val rootPhp = Files.createTempDirectory("dz-php").toFile()
        val rootNode = Files.createTempDirectory("dz-node").toFile()
        val rootStatic = Files.createTempDirectory("dz-static").toFile()
        try {
            File(rootAndroid, "app/src/main").mkdirs()
            File(rootAndroid, "app/src/main/AndroidManifest.xml").writeText("<manifest/>")
            assertEquals(ProjectTypeDetector.ProjectTarget.ANDROID_APP, ProjectTypeDetector.detect(rootAndroid))

            File(rootPhp, "api").mkdirs()
            File(rootPhp, "api/items.php").writeText("<?php echo 1;")
            assertEquals(ProjectTypeDetector.ProjectTarget.WEB_FULLSTACK_PHP, ProjectTypeDetector.detect(rootPhp))

            File(rootNode, "package.json").writeText("{\"name\":\"spa\"}")
            assertEquals(ProjectTypeDetector.ProjectTarget.WEB_NODE, ProjectTypeDetector.detect(rootNode))

            File(rootStatic, "index.html").writeText("<!DOCTYPE html><html></html>")
            assertEquals(ProjectTypeDetector.ProjectTarget.WEB_STATIC, ProjectTypeDetector.detect(rootStatic))
        } finally {
            rootAndroid.deleteRecursively()
            rootPhp.deleteRecursively()
            rootNode.deleteRecursively()
            rootStatic.deleteRecursively()
        }
    }

    @Test
    fun proSlotRouter_enforcesRoleTemperatures() {
        assertEquals(0.2, ProSlotRouter.ProSlot.enforceRoleTemperature(ProSlotRouter.ROLE_ARCHITECT, 0.9), 0.0001)
        assertEquals(0.1, ProSlotRouter.ProSlot.enforceRoleTemperature(ProSlotRouter.ROLE_CODER, 0.8), 0.0001)
        assertEquals(0.0, ProSlotRouter.ProSlot.enforceRoleTemperature(ProSlotRouter.ROLE_REVIEWER, 0.7), 0.0001)
        assertEquals(0.0, ProSlotRouter.ProSlot.enforceRoleTemperature(ProSlotRouter.ROLE_DEBUGGER, 0.6), 0.0001)
    }

    @Test
    fun proContextEngine_readsRulesAndExtractsAndroidAndWebContracts() {
        val root = Files.createTempDirectory("dz-ctx").toFile()
        try {
            File(root, ".donzyx").mkdirs()
            File(root, ".donzyx/rules.md").writeText("Always use PDO prepared statements.")
            File(root, "schema.sql").writeText("CREATE TABLE items (id INT PRIMARY KEY, title VARCHAR(120));")
            File(root, "index.html").writeText("<form><input id=\"itemTitle\" name=\"title\" /></form><script src=\"app.js\"></script>")
            File(root, "app.js").writeText("async function loadItems() { return fetch('api/items.php'); }")

            val engine = ProContextEngine()
            val bundle = engine.buildContext(root, "index.html", 8000)
            assertTrue(bundle.fullContext.contains("Always use PDO prepared statements."))
            assertTrue(bundle.fullContext.contains("itemTitle"))
            assertTrue(bundle.fullContext.contains("Table items"))
            assertTrue(bundle.fullContext.contains("api/items.php"))
            assertTrue(bundle.estimatedTokens > 0)

            val javaSig = ProContextEngine.summarizeJavaSignatures(
                "MainActivity.java",
                "public class MainActivity {\n  public void refreshData(String url) {}\n}"
            )
            assertTrue(javaSig.contains("MainActivity"))
            assertTrue(javaSig.contains("refreshData"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun checkpointManager_createsListsAndRestoresModifiedAndNewFiles() {
        val appFiles = Files.createTempDirectory("dz-cp-app").toFile()
        val projectRoot = Files.createTempDirectory("dz-cp-proj").toFile()
        try {
            val origFile = File(projectRoot, "index.html")
            origFile.writeText("<h1>v1</h1>")
            val mgr = CheckpointManager(appFiles)

            val cp = mgr.createCheckpoint("proj1", projectRoot, listOf("index.html", "extra.js"), "Before Pro Edit")
            assertEquals(2, cp.fileCount)

            origFile.writeText("<h1>v2 broken</h1>")
            val newFile = File(projectRoot, "extra.js")
            newFile.writeText("bad();")

            val list = mgr.listCheckpoints("proj1")
            assertEquals(1, list.size)

            val restoredCount = mgr.restoreCheckpoint("proj1", projectRoot, cp.id)
            assertEquals(2, restoredCount)
            assertEquals("<h1>v1</h1>", origFile.readText())
            assertFalse(newFile.exists())
        } finally {
            appFiles.deleteRecursively()
            projectRoot.deleteRecursively()
        }
    }

    @Test
    fun visualDiffBuilder_countsAddedAndRemovedLines() {
        val diff = VisualDiffBuilder.build("a.js", "Updated greeting", "line1\nline2", "line1\nline2_mod\nline3", false)
        assertFalse(diff.isNewFile)
        assertEquals(2, diff.addedLines)
        assertEquals(1, diff.removedLines)
        assertEquals("+2 / -1", diff.badgeLabel())

        val newDiff = VisualDiffBuilder.build("new.html", "New page", "", "<html></html>", true)
        assertTrue(newDiff.isNewFile)
        assertEquals("NEW FILE", newDiff.badgeLabel())
    }

    @Test
    fun multiFileOutputParser_parsesMultipleValidBlocksAndRejectsPlaceholders() {
        val valid = """
            <file_edit path="index.html">
            <!DOCTYPE html><html><body>Hi</body></html>
            </file_edit>
            <summary>Added page.</summary>
            <file_edit path="app.js">
            console.log('ready');
            </file_edit>
            <summary>Added script.</summary>
        """.trimIndent()
        val okRes = MultiFileOutputParser.parseAll(valid)
        assertTrue(okRes.valid)
        assertEquals(2, okRes.edits.size)
        assertEquals("index.html", okRes.edits[0].path)
        assertEquals("app.js", okRes.edits[1].path)

        val bad = """
            <file_edit path="index.html">
            <!DOCTYPE html><html><body>// ... rest of code</body></html>
            </file_edit>
        """.trimIndent()
        val badRes = MultiFileOutputParser.parseAll(bad)
        assertFalse(badRes.valid)
        assertTrue(badRes.failureReason.lowercase().contains("placeholder"))
    }

    @Test
    fun errorSignatureNormalization_hashesIdenticalErrorsAcrossLineNumbers() {
        val h1 = ProAgenticRunner.sha256(ProAgenticRunner.normalizeErrorSignature("SyntaxError at line 12 column 4"))
        val h2 = ProAgenticRunner.sha256(ProAgenticRunner.normalizeErrorSignature("SyntaxError at line 99 column 8"))
        assertEquals(h1, h2)
    }
}
