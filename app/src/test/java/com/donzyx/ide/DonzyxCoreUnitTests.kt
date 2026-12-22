package com.donzyx.ide

import com.donzyx.ide.core.data.manifests.DistrosManifest
import com.donzyx.ide.core.data.manifests.FreeModelsManifest
import com.donzyx.ide.core.data.manifests.LocalModelsManifest
import com.donzyx.ide.core.data.manifests.UpdatesManifest
import com.donzyx.ide.core.security.DeviceIdService
import com.donzyx.ide.core.security.PathSandbox
import com.donzyx.ide.core.security.SecretRedactor
import com.donzyx.ide.core.state.OperationState
import com.donzyx.ide.core.state.isActive
import com.donzyx.ide.engine.ai.AiAgentOrchestrator
import com.donzyx.ide.engine.ai.DiffEngine
import com.donzyx.ide.engine.ai.DiffLineKind
import com.donzyx.ide.engine.proot.RootFsExtractor
import com.donzyx.ide.engine.builders.ApkScaffoldConfig
import com.donzyx.ide.engine.builders.CppScaffoldConfig
import com.donzyx.ide.engine.builders.ProjectScaffolder
import com.donzyx.ide.engine.builders.PythonScaffoldConfig
import com.donzyx.ide.engine.builders.WebScaffoldConfig
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DonzyxCoreUnitTests {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pathSandbox_blocksTraversalOutsideRoot() {
        val root = tempFolder.newFolder("project")
        assertTrue(PathSandbox.isSafe(root, "src/main.cpp"))
        assertFalse(PathSandbox.isSafe(root, "../../etc/passwd"))
        assertFalse(PathSandbox.isSafe(root, "../other_project/secret.txt"))
    }

    @Test
    fun pathSandbox_validatesPackageAndPort() {
        assertTrue(PathSandbox.isValidPackageId("com.donzyx.sample"))
        assertFalse(PathSandbox.isValidPackageId("InvalidPackage"))
        assertTrue(PathSandbox.isValidPort("8080"))
        assertFalse(PathSandbox.isValidPort("80"))
        assertFalse(PathSandbox.isValidPort("99999"))
    }

    @Test
    fun secretRedactor_stripsKnownKeyFormats() {
        val raw = "Error auth sk-1234567890abcdef123456 and Bearer eyJhbGciOiJIUzI1NiJ9.abc and ghp_abcdefghijklmnopqrstuvwx"
        val clean = SecretRedactor.redact(raw)
        assertFalse(clean.contains("sk-1234567890abcdef"))
        assertFalse(clean.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(clean.contains("ghp_abcdefghijklmnopqrstuvwx"))
        assertTrue(clean.contains("[REDACTED]"))
    }

    @Test
    fun deviceId_persistsAcrossCalls() {
        val store = mutableMapOf<String, String>()
        val svc = DeviceIdService({ store[it] }, { k, v -> store[k] = v }, "seed")
        val first = svc.getOrCreateDeviceId()
        val second = svc.getOrCreateDeviceId()
        assertEquals(first, second)
        assertTrue(Regex("""^DNZ-[0-9A-F]{4}-[0-9A-F]{4}$""").matches(first))
    }

    @Test
    fun diffEngine_computesAndRollsBackAtomically() {
        val root = tempFolder.newFolder("diffproj")
        val orig = "line1\noldLine\nline3"
        val next = "line1\nnewLine\nextra\nline3"
        val diff = DiffEngine.computeDiff(orig, next)
        assertEquals(2, diff.addedCount)
        assertEquals(1, diff.removedCount)
        assertTrue(diff.lines.any { it.kind == DiffLineKind.ADDED && it.text == "newLine" })

        val applied = DiffEngine.applyAtomic(root, "src/test.txt", next)
        assertTrue(applied.isSuccess)
        assertEquals(next, File(root, "src/test.txt").readText())

        val reverted = DiffEngine.revertAtomic(root, "src/test.txt", orig)
        assertTrue(reverted.isSuccess)
        assertEquals(orig, File(root, "src/test.txt").readText())
    }

    @Test
    fun projectScaffolder_createsAllFourStacks() {
        val projects = tempFolder.newFolder("projects")
        val web = ProjectScaffolder.createWebProject(
            projects, WebScaffoldConfig("webdemo", "PHP 8.2 + SQLite Fullstack", 8080, true, true, true, true)
        )
        assertTrue(File(web.rootPath, "index.php").exists())
        assertTrue(File(web.rootPath, "config.php").exists())

        val apk = ProjectScaffolder.createApkProject(
            projects, ApkScaffoldConfig("apkdemo", "com.donzyx.demo", 35, 28, "Kotlin", "On-Device", "Debug", true, true, true, false)
        )
        assertTrue(File(apk.rootPath, "app/src/main/AndroidManifest.xml").exists())
        assertTrue(File(apk.rootPath, apk.entryFile).exists())

        val py = ProjectScaffolder.createPythonProject(
            projects, PythonScaffoldConfig("pydemo", "FastAPI", "Python 3.11", true, "fastapi,uvicorn", true, true, true)
        )
        assertTrue(File(py.rootPath, "main.py").exists())
        assertTrue(File(py.rootPath, "requirements.txt").exists())

        val cpp = ProjectScaffolder.createCppProject(
            projects, CppScaffoldConfig("cppdemo", "CMake", "C++20", "GCC", "Console", true, true, true, true)
        )
        assertTrue(File(cpp.rootPath, "CMakeLists.txt").exists())
        assertTrue(File(cpp.rootPath, "src/main.cpp").exists())
    }

    @Test
    fun operationState_reportsActiveAndProgressCorrectly() {
        val dl = OperationState.Downloading("rootfs", bytesRead = 50L, totalBytes = 100L, speedBps = 10L, etaSec = 5L)
        assertTrue(dl.isActive)
        assertEquals(0.5f, dl.fraction ?: 0f, 0.001f)
        val done = OperationState.Completed("ok")
        assertFalse(done.isActive)
    }

    @Test
    fun agentOrchestrator_parsesRealToolCalls() {
        val sample = """
            Let me create the file:
            ```donzyx_tool
            {"tool":"write_file","path":"index.html","content":"<h1>Hi</h1>","summary":"Create page"}
            ```
        """.trimIndent()
        val calls = AiAgentOrchestrator.parseToolCalls(sample)
        assertEquals(1, calls.size)
        assertEquals("write_file", calls.first().tool)
        assertEquals("index.html", calls.first().path)
    }

    @Test
    fun rootFsExtractor_rejectsCorruptedArchiveHeader() {
        val fake = tempFolder.newFile("bad.tar.gz")
        fake.writeText("NOT_A_GZIP_FILE_AT_ALL_01234567890123456789012345678901234567890123456789")
        assertFalse(RootFsExtractor.isValidArchiveHeader(fake))
    }

    @Test
    fun bundledManifests_parseCleanly() {
        val json = Json { ignoreUnknownKeys = true }
        val base = File("src/main/assets/manifests")
        if (base.exists()) {
            assertTrue(json.decodeFromString(FreeModelsManifest.serializer(), File(base, "free_models_manifest.json").readText()).models.isNotEmpty())
            assertTrue(json.decodeFromString(DistrosManifest.serializer(), File(base, "distros_manifest.json").readText()).distros.size == 3)
            assertTrue(json.decodeFromString(LocalModelsManifest.serializer(), File(base, "local_models_manifest.json").readText()).models.isNotEmpty())
            assertTrue(json.decodeFromString(UpdatesManifest.serializer(), File(base, "updates_manifest.json").readText()).changelog.isNotEmpty())
        }
    }
}
