package com.donzyx.ide.engine.ai.pro;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Classifies the active workspace into Android App or Web project targets.
 */
public final class ProjectTypeDetector {
    public enum ProjectTarget {
        ANDROID_APP("APP", "Android App"),
        WEB_FULLSTACK_PHP("WEB", "Web Full-Stack (PHP)"),
        WEB_NODE("WEB", "Web Node / SPA"),
        WEB_STATIC("WEB", "Web Static");

        private final String badge;
        private final String displayName;

        ProjectTarget(String badge, String displayName) {
            this.badge = badge;
            this.displayName = displayName;
        }

        public String shortBadge() {
            return badge;
        }

        public String displayName() {
            return displayName;
        }

        public boolean isWeb() {
            return this != ANDROID_APP;
        }
    }

    private static final Set<String> IGNORED_DIRS = new HashSet<>(Arrays.asList(
            ".git", ".gradle", "node_modules", "build", ".venv", "__pycache__", ".donzyx_checkpoints"
    ));

    private ProjectTypeDetector() {
    }

    public static ProjectTarget detect(File projectRoot) {
        if (projectRoot == null || !projectRoot.exists() || !projectRoot.isDirectory()) {
            return ProjectTarget.WEB_STATIC;
        }

        ScanFlags flags = new ScanFlags();
        scan(projectRoot, 0, 4, flags);

        if (flags.hasAndroid) return ProjectTarget.ANDROID_APP;
        if (flags.hasPhp) return ProjectTarget.WEB_FULLSTACK_PHP;
        if (flags.hasNode) return ProjectTarget.WEB_NODE;
        return ProjectTarget.WEB_STATIC;
    }

    public static ProjectTarget fromStackHint(String stackOrCategory) {
        if (stackOrCategory == null) return ProjectTarget.WEB_STATIC;
        String lower = stackOrCategory.toLowerCase(Locale.US);
        if (lower.contains("android") || lower.contains("apk") || lower.contains("mvvm") || lower.contains("bottomnav")) {
            return ProjectTarget.ANDROID_APP;
        }
        if (lower.contains("php") || lower.contains("mysql") || lower.contains("full-stack") || lower.contains("fullstack")) {
            return ProjectTarget.WEB_FULLSTACK_PHP;
        }
        if (lower.contains("node") || lower.contains("vite") || lower.contains("next") || lower.contains("react")) {
            return ProjectTarget.WEB_NODE;
        }
        return ProjectTarget.WEB_STATIC;
    }

    private static class ScanFlags {
        boolean hasAndroid;
        boolean hasPhp;
        boolean hasNode;
        boolean hasStaticWeb;
    }

    private static void scan(File dir, int depth, int maxDepth, ScanFlags flags) {
        if (depth > maxDepth || flags.hasAndroid) return;
        File[] children = dir.listFiles();
        if (children == null) return;

        for (File f : children) {
            String name = f.getName();
            String lower = name.toLowerCase(Locale.US);
            if (f.isDirectory()) {
                if (IGNORED_DIRS.contains(name)) continue;
                String normalizedPath = f.getAbsolutePath().replace('\\', '/').toLowerCase(Locale.US);
                if (normalizedPath.endsWith("/app/src/main")) {
                    flags.hasAndroid = true;
                    return;
                }
                scan(f, depth + 1, maxDepth, flags);
            } else {
                if (lower.equals("androidmanifest.xml") || lower.equals("build.gradle") || lower.equals("build.gradle.kts")) {
                    flags.hasAndroid = true;
                    return;
                }
                if (lower.endsWith(".php") || lower.equals("composer.json") || lower.equals("schema.sql")) {
                    flags.hasPhp = true;
                } else if (lower.equals("package.json") || lower.startsWith("vite.config.") || lower.startsWith("next.config.")) {
                    flags.hasNode = true;
                } else if (lower.equals("index.html") || lower.endsWith(".css") || lower.endsWith(".js")) {
                    flags.hasStaticWeb = true;
                }
            }
        }
    }
}
