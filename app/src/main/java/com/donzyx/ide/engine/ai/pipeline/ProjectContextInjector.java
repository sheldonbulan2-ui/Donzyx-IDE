package com.donzyx.ide.engine.ai.pipeline;

import android.content.Context;

import com.donzyx.ide.core.security.PathSandbox;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Automatically builds a compact, high-signal coding context payload before each AI request:
 * - Project file tree (capped at 40 paths)
 * - build.gradle + AndroidManifest.xml (or package.json for web projects)
 * - Full content of the single active target file
 * - Up to 2 keyword-matched snippets from assets/snippets.json
 * - Optional golden template from assets/templates/ when creating a new file
 */
public class ProjectContextInjector {
    private static final int MAX_TREE_PATHS = 40;
    private static final int MAX_CONFIG_CHARS = 3500;
    private static final int MAX_TARGET_CHARS = 18000;
    private static final int MAX_SNIPPETS = 2;

    private static final Set<String> IGNORED_DIRS = new HashSet<>(Arrays.asList(
            ".git", ".gradle", ".venv", "node_modules", "__pycache__", "build"
    ));

    public static class SnippetMatch {
        public final String id;
        public final String code;

        public SnippetMatch(String id, String code) {
            this.id = id;
            this.code = code;
        }
    }

    public static class InjectedPayload {
        public final String systemPrompt;
        public final String userPrompt;
        public final List<String> matchedSnippetIds;
        public final String templateUsed;

        public InjectedPayload(String systemPrompt, String userPrompt, List<String> matchedSnippetIds, String templateUsed) {
            this.systemPrompt = systemPrompt;
            this.userPrompt = userPrompt;
            this.matchedSnippetIds = matchedSnippetIds;
            this.templateUsed = templateUsed;
        }
    }

    private final String baseSystemPrompt;
    private final String snippetsJsonRaw;
    private final Context context;

    public ProjectContextInjector(Context context) {
        this.context = context.getApplicationContext();
        this.baseSystemPrompt = readAsset("system_prompt.txt");
        this.snippetsJsonRaw = readAsset("snippets.json");
    }

    /**
     * Pure JVM-friendly constructor for unit tests.
     */
    public ProjectContextInjector(String baseSystemPrompt, String snippetsJsonRaw) {
        this.context = null;
        this.baseSystemPrompt = baseSystemPrompt != null ? baseSystemPrompt : "";
        this.snippetsJsonRaw = snippetsJsonRaw != null ? snippetsJsonRaw : "[]";
    }

    public InjectedPayload buildPayload(
            File projectRoot,
            String targetRelativePath,
            String userRequest,
            boolean isNewFile
    ) {
        StringBuilder body = new StringBuilder();
        List<String> matchedIds = new ArrayList<>();
        String templateUsed = "";

        if (projectRoot != null && projectRoot.exists() && projectRoot.isDirectory()) {
            List<String> tree = collectTree(projectRoot, MAX_TREE_PATHS);
            body.append("### PROJECT FILE TREE (max ").append(MAX_TREE_PATHS).append(")\n");
            if (tree.isEmpty()) {
                body.append("(empty project)\n");
            } else {
                for (String rel : tree) {
                    body.append("- ").append(rel).append('\n');
                }
            }
            body.append('\n');

            appendConfigIfPresent(projectRoot, "app/build.gradle", body);
            appendConfigIfPresent(projectRoot, "build.gradle", body);
            appendConfigIfPresent(projectRoot, "app/src/main/AndroidManifest.xml", body);
            appendConfigIfPresent(projectRoot, "package.json", body);

            if (targetRelativePath != null && !targetRelativePath.trim().isEmpty()) {
                String cleanPath = targetRelativePath.trim().replace('\\', '/');
                try {
                    File target = PathSandbox.INSTANCE.resolveSafe(projectRoot, cleanPath);
                    if (target.exists() && target.isFile()) {
                        String content = readFileSafe(target, MAX_TARGET_CHARS);
                        body.append("### TARGET FILE: ").append(cleanPath).append('\n');
                        body.append("```\n").append(content).append("\n```\n\n");
                    } else if (isNewFile) {
                        String tplName = selectTemplateName(cleanPath);
                        if (!tplName.isEmpty()) {
                            String tpl = readAsset("templates/" + tplName);
                            if (!tpl.isEmpty()) {
                                templateUsed = tplName;
                                body.append("### GOLDEN TEMPLATE (").append(tplName).append(") FOR NEW FILE: ").append(cleanPath).append('\n');
                                body.append("```\n").append(tpl).append("\n```\n\n");
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }

        List<SnippetMatch> snippets = matchSnippets(userRequest + " " + (targetRelativePath != null ? targetRelativePath : ""));
        if (!snippets.isEmpty()) {
            body.append("### REFERENCE SNIPPETS\n");
            for (SnippetMatch sm : snippets) {
                matchedIds.add(sm.id);
                body.append("// Snippet: ").append(sm.id).append('\n');
                body.append(sm.code).append("\n\n");
            }
        }

        body.append("### TASK\n");
        if (targetRelativePath != null && !targetRelativePath.trim().isEmpty()) {
            body.append("Target file: ").append(targetRelativePath.trim()).append('\n');
        }
        body.append(userRequest != null ? userRequest.trim() : "");

        return new InjectedPayload(baseSystemPrompt, body.toString(), matchedIds, templateUsed);
    }

    public List<SnippetMatch> matchSnippets(String promptText) {
        if (promptText == null || promptText.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String lower = promptText.toLowerCase(Locale.US);
        List<SnippetMatch> matches = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(snippetsJsonRaw);
            for (int i = 0; i < arr.length() && matches.size() < MAX_SNIPPETS; i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                JSONArray kws = item.optJSONArray("keywords");
                if (kws == null) continue;
                boolean hit = false;
                for (int k = 0; k < kws.length(); k++) {
                    String kw = kws.optString(k, "").toLowerCase(Locale.US);
                    if (!kw.isEmpty() && lower.contains(kw)) {
                        hit = true;
                        break;
                    }
                }
                if (hit) {
                    matches.add(new SnippetMatch(
                            item.optString("id", "snippet"),
                            item.optString("code", "")
                    ));
                }
            }
        } catch (JSONException ignored) {
            return Collections.emptyList();
        }
        return matches;
    }

    public static String selectTemplateName(String relativePath) {
        String lower = relativePath.toLowerCase(Locale.US);
        if (lower.endsWith("build.gradle")) return "android_build_gradle.gradle";
        if (lower.endsWith(".java")) return "android_java_activity.java";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "web_html_tailwind.html";
        if (lower.endsWith(".php")) return "php_mysql_pdo.php";
        return "";
    }

    private void appendConfigIfPresent(File root, String rel, StringBuilder out) {
        try {
            File f = PathSandbox.INSTANCE.resolveSafe(root, rel);
            if (f.exists() && f.isFile()) {
                out.append("### CONFIG: ").append(rel).append('\n');
                out.append("```\n").append(readFileSafe(f, MAX_CONFIG_CHARS)).append("\n```\n\n");
            }
        } catch (Exception ignored) {
        }
    }

    private List<String> collectTree(File root, int limit) {
        List<String> paths = new ArrayList<>();
        walkDir(root, root, paths, limit);
        Collections.sort(paths);
        return paths;
    }

    private void walkDir(File root, File dir, List<String> out, int limit) {
        if (out.size() >= limit) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        Arrays.sort(children, (a, b) -> {
            if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
        for (File f : children) {
            if (out.size() >= limit) return;
            if (f.isDirectory()) {
                if (IGNORED_DIRS.contains(f.getName())) continue;
                walkDir(root, f, out, limit);
            } else {
                String rel = root.toURI().relativize(f.toURI()).getPath();
                if (rel != null && !rel.isEmpty()) {
                    out.add(rel);
                }
            }
        }
    }

    private String readFileSafe(File file, int maxChars) {
        try (InputStream is = new FileInputStream(file);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) != -1 && sb.length() < maxChars) {
                int take = Math.min(n, maxChars - sb.length());
                sb.append(buf, 0, take);
            }
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }

    private String readAsset(String assetPath) {
        if (context == null) return "";
        try (InputStream is = context.getAssets().open(assetPath);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString().trim();
        } catch (IOException e) {
            return "";
        }
    }
}
