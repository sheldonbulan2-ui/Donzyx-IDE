package com.donzyx.ide

import com.donzyx.ide.core.security.PathSandbox
import com.donzyx.ide.core.storage.ProjectStorageManager
import com.donzyx.ide.engine.ai.pro.ProjectTypeDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProjectStorageManagerTest {

    @Test
    fun sanitizeFolderName_stripsIllegalCharactersAndPreservesReadableName() {
        assertEquals("my-web-app", ProjectStorageManager.sanitizeFolderName("  my/web\\app:*?\"<>|  "))
        assertEquals("Demo-App", ProjectStorageManager.sanitizeFolderName("Demo App"))
        assertEquals("", ProjectStorageManager.sanitizeFolderName("...///..."))
    }

    @Test
    fun ensureRootDirectoryExists_createsVisibleDirAndReadmeWithoutNoMedia() {
        val tempParent = Files.createTempDirectory("dz-storage-test").toFile()
        val fakeRoot = File(tempParent, "donzyxideprojects")
        try {
            val mgr = ProjectStorageManager(fakeRoot)
            assertTrue(mgr.ensureRootDirectoryExists(null))
            assertTrue(fakeRoot.exists() && fakeRoot.isDirectory)
            assertTrue(File(fakeRoot, "README.txt").exists())
            assertFalse(File(fakeRoot, ".nomedia").exists())
        } finally {
            tempParent.deleteRecursively()
        }
    }

    @Test
    fun createListRenameDeleteProject_operatesDirectlyOnDiskAndIgnoresHiddenDirs() {
        val fakeRoot = Files.createTempDirectory("dz-proj-crud").toFile()
        try {
            val mgr = ProjectStorageManager(fakeRoot)
            val webDir = mgr.createProjectFolder(null, "My Web Site", ProjectTypeDetector.ProjectTarget.WEB_STATIC)
            assertTrue(File(webDir, "index.html").exists())
            assertTrue(File(webDir, "assets").isDirectory)

            val appDir = mgr.createProjectFolder(null, "MyAndroidApp", ProjectTypeDetector.ProjectTarget.ANDROID_APP)
            assertTrue(File(appDir, "app/src/main/AndroidManifest.xml").exists())
            assertTrue(File(appDir, "app/src/main/java/com/donzyx/app/MainActivity.java").exists())

            // Simulate hidden dir and manually copied project
            File(fakeRoot, ".hidden_cache").mkdirs()
            File(fakeRoot, "ManualCopiedProj").mkdirs()

            val listed = mgr.listAllProjects(null).map { it.name }.toSet()
            assertTrue(listed.contains(webDir.name))
            assertTrue(listed.contains(appDir.name))
            assertTrue(listed.contains("ManualCopiedProj"))
            assertFalse(listed.contains(".hidden_cache"))

            val renamed = mgr.renameProject(webDir, "RenamedWebSite")
            assertEquals("RenamedWebSite", renamed.name)
            assertTrue(renamed.exists())
            assertFalse(webDir.exists())

            assertTrue(mgr.deleteProject(renamed))
            assertFalse(renamed.exists())
        } finally {
            fakeRoot.deleteRecursively()
        }
    }

    @Test(expected = PathSandbox.PathTraversalException::class)
    fun getProjectFile_blocksPathTraversalOutsideDonzyxProjects() {
        val fakeRoot = Files.createTempDirectory("dz-sandbox").toFile()
        try {
            val mgr = ProjectStorageManager(fakeRoot)
            mgr.createProjectFolder(null, "SafeProj", ProjectTypeDetector.ProjectTarget.WEB_STATIC)
            mgr.getProjectFile("SafeProj", "../../etc/passwd")
        } finally {
            fakeRoot.deleteRecursively()
        }
    }

    @Test
    fun displayPath_matchesSharedPhoneStorageFormat() {
        val mgr = ProjectStorageManager()
        assertEquals("Phone Storage/donzyxideprojects", mgr.getDisplayPath(null))
        assertEquals("Phone Storage/donzyxideprojects/MyApp", mgr.getDisplayPath("MyApp"))
    }
}
