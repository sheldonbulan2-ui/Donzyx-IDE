package com.donzyx.ide.core.storage;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.donzyx.ide.core.security.PathSandbox;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single source-of-truth project storage manager for Donzyx IDE.
 * All user projects live visibly on shared phone storage under:
 *   /storage/emulated/0/donzyxideprojects/
 *
 * Compatible with Android 8.0 (API 26) through Android 15 (API 35).
 * App-private backups (e.g., CheckpointManager) stay strictly separate inside context.filesDir.
 */
public class ProjectStorageManager {
    public static final String ROOT_FOLDER_NAME = "donzyxideprojects";
    public static final String DISPLAY_ROOT_PATH = "Phone Storage/" + ROOT_FOLDER_NAME;
    public static final int REQUEST_CODE_LEGACY_STORAGE = 4091;

    public enum ProjectTarget {
        ANDROID_APP("Android App"),
        WEB_FULLSTACK_PHP("Full-Stack PHP Web"),
        WEB_NODE("Node.js / SPA Web"),
        WEB_STATIC("Static Web"),
        PYTHON("Python Project"),
        CPP("C++ Native");

        private final String displayName;

        ProjectTarget(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public static ProjectTarget detectProjectTarget(File dir) {
        if (dir == null || !dir.isDirectory()) return ProjectTarget.WEB_STATIC;
        if (new File(dir, "app/src/main/AndroidManifest.xml").exists()
                || new File(dir, "AndroidManifest.xml").exists()
                || new File(dir, "build.gradle").exists()
                || new File(dir, "build.gradle.kts").exists()) {
            return ProjectTarget.ANDROID_APP;
        }
        if (new File(dir, "main.py").exists() || new File(dir, "requirements.txt").exists() || new File(dir, "pyproject.toml").exists()) {
            return ProjectTarget.PYTHON;
        }
        if (new File(dir, "CMakeLists.txt").exists() || new File(dir, "Makefile").exists() || new File(dir, "src/main.cpp").exists() || new File(dir, "main.cpp").exists()) {
            return ProjectTarget.CPP;
        }
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().endsWith(".php")) return ProjectTarget.WEB_FULLSTACK_PHP;
            }
        }
        if (new File(dir, "package.json").exists()) return ProjectTarget.WEB_NODE;
        return ProjectTarget.WEB_STATIC;
    }

    private final File rootDirOverride;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface ListCallback {
        void onLoaded(List<File> projectDirs);
    }

    public interface OpCallback {
        void onComplete(boolean success, String message);
    }

    public interface MigrationCallback {
        void onComplete(int migratedCount, int skippedCount, String error);
    }

    public ProjectStorageManager() {
        this.rootDirOverride = null;
    }

    /**
     * Pure-JVM constructor for unit tests.
     */
    public ProjectStorageManager(File rootDirOverride) {
        this.rootDirOverride = rootDirOverride;
    }

    /**
     * Always returns the single shared root directory: /storage/emulated/0/donzyxideprojects
     */
    public File getRootProjectsDir() {
        if (rootDirOverride != null) {
            return rootDirOverride;
        }
        return new File(Environment.getExternalStorageDirectory(), ROOT_FOLDER_NAME);
    }

    public String getDisplayPath(String projectName) {
        if (projectName == null || projectName.trim().isEmpty()) {
            return DISPLAY_ROOT_PATH;
        }
        return DISPLAY_ROOT_PATH + "/" + projectName.trim();
    }

    public static boolean hasStoragePermission(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        int read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE);
        int write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE);
        return read == PackageManager.PERMISSION_GRANTED && write == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Launches the appropriate system storage permission flow for Android 8-10 or Android 11+.
     */
    public static void requestStoragePermission(Activity activity) {
        if (activity == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(intent);
            } catch (Exception fallbackErr) {
                try {
                    activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                } catch (Exception ignored) {
                }
            }
        } else {
            ActivityCompat.requestPermissions(
                    activity,
                    new String[]{
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                    },
                    REQUEST_CODE_LEGACY_STORAGE
            );
        }
    }

    /**
     * Ensures /storage/emulated/0/donzyxideprojects exists and is writable.
     * NEVER touches shared storage before hasStoragePermission(context) returns true.
     * Does NOT create .nomedia so projects stay visible in the phone's File Manager.
     */
    public boolean ensureRootDirectoryExists(Context context) {
        if (rootDirOverride == null && !hasStoragePermission(context)) {
            return false;
        }
        File dir = getRootProjectsDir();
        if (!dir.exists() && !dir.mkdirs()) {
            return false;
        }
        if (!dir.isDirectory() || !dir.canWrite()) {
            return false;
        }
        File[] children = dir.listFiles();
        if (children == null || children.length == 0) {
            File readme = new File(dir, "README.txt");
            if (!readme.exists()) {
                try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(readme), StandardCharsets.UTF_8)) {
                    w.write("Donzyx IDE Projects Workspace\n");
                    w.write("Path: " + dir.getAbsolutePath() + "\n");
                    w.write("Any project folder placed here appears automatically inside Donzyx IDE.\n");
                } catch (IOException ignored) {
                }
            }
        }
        return true;
    }

    /**
     * Scans real visible project subdirectories inside donzyxideprojects/ (ignoring dotfiles).
     */
    public List<File> listAllProjects(Context context) {
        if (rootDirOverride == null && !hasStoragePermission(context)) {
            return Collections.emptyList();
        }
        File root = getRootProjectsDir();
        if (!root.exists() || !root.isDirectory()) {
            return Collections.emptyList();
        }
        File[] entries = root.listFiles();
        if (entries == null || entries.length == 0) {
            return Collections.emptyList();
        }
        List<File> dirs = new ArrayList<>();
        for (File f : entries) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                dirs.add(f);
            }
        }
        dirs.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return dirs;
    }

    public void listAllProjectsAsync(Context context, ListCallback callback) {
        executor.execute(() -> {
            List<File> dirs = listAllProjects(context);
            mainHandler.post(() -> callback.onLoaded(dirs));
        });
    }

    /**
     * Strips illegal filesystem characters (/ \ : * ? " < > |) and preserves readable folder names.
     */
    public static String sanitizeFolderName(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim()
                .replaceAll("[/\\\\:*?\"<>|]", "-")
                .replaceAll("\\s+", "-")
                .replaceAll("-+", "-")
                .replaceAll("^[.-]+|[.-]+$", "");
        if (cleaned.length() > 60) {
            cleaned = cleaned.substring(0, 60);
        }
        return cleaned;
    }

    /**
     * Creates donzyxideprojects/<ProjectName>/ and seeds minimal starter files for Web or Android App.
     */
    public File createProjectFolder(Context context, String projectName, ProjectTarget target) throws IOException {
        if (rootDirOverride == null && !hasStoragePermission(context)) {
            throw new IOException("Storage permission is required to create projects in " + DISPLAY_ROOT_PATH);
        }
        if (!ensureRootDirectoryExists(context)) {
            throw new IOException("Unable to create writable workspace at " + getRootProjectsDir().getAbsolutePath());
        }
        String safe = sanitizeFolderName(projectName);
        if (safe.isEmpty()) {
            safe = target == ProjectTarget.ANDROID_APP ? "DonzyxAndroidApp" : "donzyx-web-app";
        }
        File root = getRootProjectsDir();
        File candidate = new File(root, safe);
        int idx = 2;
        while (candidate.exists()) {
            candidate = new File(root, safe + "-" + idx);
            idx++;
        }
        if (!candidate.mkdirs()) {
            throw new IOException("Failed creating folder: " + candidate.getAbsolutePath());
        }

        if (target == ProjectTarget.ANDROID_APP) {
            File srcDir = new File(candidate, "app/src/main/java/com/donzyx/app");
            File resDir = new File(candidate, "app/src/main/res/layout");
            srcDir.mkdirs();
            resDir.mkdirs();
            writeUtf8(new File(candidate, "app/src/main/AndroidManifest.xml"),
                    "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
                            "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
                            "    <application android:label=\"" + candidate.getName() + "\">\n" +
                            "        <activity android:name=\".MainActivity\" android:exported=\"true\" />\n" +
                            "    </application>\n" +
                            "</manifest>\n");
            writeUtf8(new File(srcDir, "MainActivity.java"),
                    "package com.donzyx.app;\n\nimport android.app.Activity;\nimport android.os.Bundle;\n\n" +
                            "public class MainActivity extends Activity {\n    @Override protected void onCreate(Bundle savedInstanceState) {\n" +
                            "        super.onCreate(savedInstanceState);\n    }\n}\n");
        } else {
            new File(candidate, "assets").mkdirs();
            writeUtf8(new File(candidate, "index.html"),
                    "<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\">" +
                            "<title>" + candidate.getName() + "</title></head><body><h1>" + candidate.getName() + "</h1></body></html>\n");
        }
        return candidate;
    }

    /**
     * Safely resolves a relative path inside donzyxideprojects/<projectName>/ blocking ../ traversal.
     */
    public File getProjectFile(String projectName, String relativePath) {
        String safeProj = sanitizeFolderName(projectName);
        File projDir = PathSandbox.INSTANCE.resolveSafe(getRootProjectsDir(), safeProj);
        return PathSandbox.INSTANCE.resolveSafe(projDir, relativePath != null ? relativePath : "");
    }

    public boolean deleteProject(File projectDir) {
        if (projectDir == null || !isInsideRoot(projectDir)) {
            return false;
        }
        return deleteRecursive(projectDir);
    }

    public void deleteProjectAsync(File projectDir, OpCallback callback) {
        executor.execute(() -> {
            boolean ok = deleteProject(projectDir);
            mainHandler.post(() -> callback.onComplete(ok, ok ? "Deleted " + projectDir.getName() : "Delete failed"));
        });
    }

    public File renameProject(File projectDir, String newName) throws IOException {
        if (projectDir == null || !projectDir.exists() || !isInsideRoot(projectDir)) {
            throw new IOException("Project folder is invalid or outside " + DISPLAY_ROOT_PATH);
        }
        String safe = sanitizeFolderName(newName);
        if (safe.isEmpty()) {
            throw new IOException("Enter a valid folder name.");
        }
        File target = new File(getRootProjectsDir(), safe);
        if (target.exists()) {
            throw new IOException("A project named '" + safe + "' already exists.");
        }
        if (!projectDir.renameTo(target)) {
            throw new IOException("Failed to rename project folder.");
        }
        return target;
    }

    public boolean isInsideRoot(File candidate) {
        try {
            String rootCanonical = getRootProjectsDir().getCanonicalPath();
            String candCanonical = candidate.getCanonicalPath();
            return candCanonical.startsWith(rootCanonical.endsWith(File.separator) ? rootCanonical : rootCanonical + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Detects legacy projects previously stored inside app-private filesDir/donzyx_workspace/projects/.
     */
    public List<File> findLegacyInternalProjects(Context context) {
        if (context == null) return Collections.emptyList();
        File legacy = new File(context.getFilesDir(), "donzyx_workspace/projects");
        if (!legacy.exists() || !legacy.isDirectory()) return Collections.emptyList();
        File[] children = legacy.listFiles();
        if (children == null) return Collections.emptyList();
        List<File> found = new ArrayList<>();
        for (File f : children) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                found.add(f);
            }
        }
        return found;
    }

    /**
     * One-time safe migration: copies legacy internal projects into /storage/emulated/0/donzyxideprojects/
     * without overwriting any existing folder of the same name.
     */
    public void migrateLegacyProjectsAsync(Context context, MigrationCallback callback) {
        executor.execute(() -> {
            if (!hasStoragePermission(context) || !ensureRootDirectoryExists(context)) {
                mainHandler.post(() -> callback.onComplete(0, 0, "Grant Storage Access first to migrate old projects."));
                return;
            }
            List<File> legacy = findLegacyInternalProjects(context);
            int migrated = 0;
            int skipped = 0;
            try {
                File destRoot = getRootProjectsDir();
                for (File oldDir : legacy) {
                    File dest = new File(destRoot, oldDir.getName());
                    if (dest.exists()) {
                        skipped++;
                        continue;
                    }
                    copyDirectory(oldDir, dest);
                    migrated++;
                }
                final int m = migrated;
                final int s = skipped;
                mainHandler.post(() -> callback.onComplete(m, s, null));
            } catch (IOException err) {
                final int m = migrated;
                final int s = skipped;
                mainHandler.post(() -> callback.onComplete(m, s, err.getMessage()));
            }
        });
    }

    private void copyDirectory(File src, File dst) throws IOException {
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) {
                throw new IOException("Cannot create dir: " + dst.getAbsolutePath());
            }
            File[] items = src.listFiles();
            if (items != null) {
                Arrays.sort(items);
                for (File item : items) {
                    copyDirectory(item, new File(dst, item.getName()));
                }
            }
        } else {
            File parent = dst.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileInputStream in = new FileInputStream(src);
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
        }
    }

    private boolean deleteRecursive(File target) {
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File c : children) {
                    if (!deleteRecursive(c)) return false;
                }
            }
        }
        return !target.exists() || target.delete();
    }

    private void writeUtf8(File file, String content) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            w.write(content);
        }
    }
}
