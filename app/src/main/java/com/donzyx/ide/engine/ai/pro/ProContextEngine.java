package com.donzyx.ide.engine.ai.pro;

import com.donzyx.ide.core.security.PathSandbox;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dual-target AST-lite context engine for Pro Mode:
 * - Injects .donzyx/rules.md as highest-priority rules
 * - ANDROID_APP: referenced Java/Kotlin signatures, @+id/ XML IDs, AndroidManifest.xml, build.gradle
 * - WEB_*: HTML element IDs & form inputs, asset/fetch links, exported JS functions, PHP routes, SQL columns
 * - Guards token budget using chars/4 estimation and trims lower-priority blocks cleanly.
 */
public class ProContextEngine {
    public static final String RULES_RELATIVE_PATH = ".donzyx/rules.md";

    private static final Pattern JAVA_IMPORT = Pattern.compile("^\\s*import\\s+([a-zA-Z0-9_.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern JAVA_CLASS_SIG = Pattern.compile("^\\s*(?:public|private|protected|abstract|final|\\s)*(?:class|interface|enum)\\s+[A-Za-z0-9_<> ,]+", Pattern.MULTILINE);
    private static final Pattern JAVA_METHOD_SIG = Pattern.compile("^\\s*public\\s+[A-Za-z0-9_<>,\\[\\]]+\\s+[A-Za-z0-9_]+\\s*\\([^)]*\\)", Pattern.MULTILINE);
    private static final Pattern XML_ID = Pattern.compile("@\\+id/([A-Za-z0-9_]+)");
    private static final Pattern HTML_ID = Pattern.compile("\\bid\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_INPUT = Pattern.compile("<(?:input|select|textarea)[^>]*\\bname\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_ASSET = Pattern.compile("(?:src|href)\\s*=\\s*[\"']([^\"'#]+\\.(?:js|css|mjs))[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern JS_EXPORT_FN = Pattern.compile("(?:export\\s+)?(?:async\\s+)?function\\s+([A-Za-z0-9_]+\\s*\\([^)]*\\))");
    private static final Pattern JS_FETCH = Pattern.compile("fetch\\s*\\(\\s*[\"']([^\"']+)[\"']");
    private static final Pattern SQL_CREATE = Pattern.compile("CREATE\\s+TABLE(?:\\s+IF\\s+NOT\\s+EXISTS)?\\s+([A-Za-z0-9_`]+)\\s*\\(([\\s\\S]*?)\\)\\s*;", Pattern.CASE_INSENSITIVE);

    private static final Set<String> IGNORED_DIRS = new HashSet<>(Arrays.asList(
            ".git", ".gradle", "node_modules", "build", ".venv", "__pycache__", ".donzyx_checkpoints"
    ));

    public static class ContextBundle {
        public final ProjectTypeDetector.ProjectTarget target;
        public final String fullContext;
        public final int estimatedTokens;
        public final boolean trimmedToBudget;

        public ContextBundle(ProjectTypeDetector.ProjectTarget target, String fullContext, int estimatedTokens, boolean trimmedToBudget) {
            this.target = target;
            this.fullContext = fullContext;
            this.estimatedTokens = estimatedTokens;
            this.trimmedToBudget = trimmedToBudget;
        }
    }

    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        return (text.length() + 3) / 4;
    }

    public String readProjectRules(File projectRoot) {
        if (projectRoot == null) return "";
        try {
            File f = PathSandbox.INSTANCE.resolveSafe(projectRoot, RULES_RELATIVE_PATH);
            return f.exists() && f.isFile() ? readUtf8(f, 8000) : "";
        } catch (Exception e) {
            return "";
        }
    }

    public void saveProjectRules(File projectRoot, String rulesMarkdown) throws IOException {
        File f = PathSandbox.INSTANCE.resolveSafe(projectRoot, RULES_RELATIVE_PATH);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            writer.write(rulesMarkdown != null ? rulesMarkdown : "");
        }
    }

    public ContextBundle buildContext(
            File projectRoot,
            String activeFileRelPath,
            int maxContextTokens
    ) {
        ProjectTypeDetector.ProjectTarget target = ProjectTypeDetector.detect(projectRoot);
        List<String> highPriority = new ArrayList<>();
        List<String> mediumPriority = new ArrayList<>();
        List<String> lowPriority = new ArrayList<>();

        highPriority.add("PROJECT_TARGET: " + target.name() + " (" + target.displayName() + ")");

        String rules = readProjectRules(projectRoot);
        if (!rules.isEmpty()) {
            highPriority.add("### PROJECT RULES (.donzyx/rules.md)\n" + rules);
        }

        if (projectRoot != null && projectRoot.exists()) {
            List<String> tree = collectFiles(projectRoot, 50);
            StringBuilder treeSb = new StringBuilder("### PROJECT FILES\n");
            for (String p : tree) {
                treeSb.append("- ").append(p).append('\n');
            }
            lowPriority.add(treeSb.toString().trim());

            if (activeFileRelPath != null && !activeFileRelPath.trim().isEmpty()) {
                try {
                    File active = PathSandbox.INSTANCE.resolveSafe(projectRoot, activeFileRelPath);
                    if (active.exists() && active.isFile()) {
                        String code = readUtf8(active, 16000);
                        highPriority.add("### OPEN FILE: " + activeFileRelPath + "\n```\n" + code + "\n```");
                        if (target == ProjectTypeDetector.ProjectTarget.ANDROID_APP) {
                            extractAndroidContext(projectRoot, code, mediumPriority);
                        } else {
                            extractWebContext(projectRoot, code, mediumPriority, lowPriority);
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            if (target == ProjectTypeDetector.ProjectTarget.ANDROID_APP) {
                appendConfig(projectRoot, "app/src/main/AndroidManifest.xml", mediumPriority);
                appendConfig(projectRoot, "app/build.gradle", mediumPriority);
                appendConfig(projectRoot, "build.gradle", lowPriority);
                extractAllLayoutIds(projectRoot, mediumPriority);
            } else {
                appendConfig(projectRoot, "package.json", mediumPriority);
                extractSqlSchema(projectRoot, mediumPriority);
                extractWebContractsAcrossProject(projectRoot, lowPriority);
            }
        }

        int budgetChars = Math.max(1600, maxContextTokens * 4);
        StringBuilder assembled = new StringBuilder();
        boolean trimmed = false;

        for (String block : highPriority) {
            if (assembled.length() + block.length() <= budgetChars) {
                assembled.append(block).append("\n\n");
            } else {
                int remain = Math.max(0, budgetChars - assembled.length());
                if (remain > 200) {
                    assembled.append(block, 0, remain).append("\n[...trimmed]\n\n");
                }
                trimmed = true;
            }
        }
        for (String block : mediumPriority) {
            if (assembled.length() + block.length() <= budgetChars) {
                assembled.append(block).append("\n\n");
            } else {
                trimmed = true;
            }
        }
        for (String block : lowPriority) {
            if (assembled.length() + block.length() <= budgetChars) {
                assembled.append(block).append("\n\n");
            } else {
                trimmed = true;
            }
        }

        String finalStr = assembled.toString().trim();
        return new ContextBundle(target, finalStr, estimateTokens(finalStr), trimmed);
    }

    private void extractAndroidContext(File root, String activeCode, List<String> out) {
        Set<String> imports = new LinkedHashSet<>();
        Matcher im = JAVA_IMPORT.matcher(activeCode);
        while (im.find()) {
            imports.add(im.group(1));
        }
        if (imports.isEmpty()) return;

        List<String> allFiles = collectFiles(root, 120);
        StringBuilder sigs = new StringBuilder("### REFERENCED ANDROID SYMBOLS\n");
        int count = 0;
        for (String imp : imports) {
            String suffix = "/" + imp.replace('.', '/');
            for (String rel : allFiles) {
                if ((rel.endsWith(suffix + ".java") || rel.endsWith(suffix + ".kt")) && count < 8) {
                    File f = new File(root, rel);
                    String src = readUtf8(f, 8000);
                    String summary = summarizeJavaSignatures(rel, src);
                    if (!summary.isEmpty()) {
                        sigs.append(summary).append('\n');
                        count++;
                    }
                }
            }
        }
        if (count > 0) out.add(sigs.toString().trim());
    }

    public static String summarizeJavaSignatures(String relPath, String source) {
        StringBuilder sb = new StringBuilder("// ").append(relPath).append('\n');
        Matcher cm = JAVA_CLASS_SIG.matcher(source);
        while (cm.find()) {
            sb.append(cm.group().trim()).append(" { ... }\n");
        }
        Matcher mm = JAVA_METHOD_SIG.matcher(source);
        int methods = 0;
        while (mm.find() && methods < 12) {
            sb.append("  ").append(mm.group().trim()).append(";\n");
            methods++;
        }
        return sb.toString().trim();
    }

    private void extractAllLayoutIds(File root, List<String> out) {
        List<String> files = collectFiles(root, 120);
        StringBuilder sb = new StringBuilder("### XML LAYOUT VIEW IDS\n");
        int found = 0;
        for (String rel : files) {
            if (rel.contains("res/layout/") && rel.endsWith(".xml") && found < 8) {
                String xml = readUtf8(new File(root, rel), 8000);
                Set<String> ids = new LinkedHashSet<>();
                Matcher m = XML_ID.matcher(xml);
                while (m.find()) ids.add(m.group(1));
                if (!ids.isEmpty()) {
                    sb.append("- ").append(rel).append(": ").append(String.join(", ", ids)).append('\n');
                    found++;
                }
            }
        }
        if (found > 0) out.add(sb.toString().trim());
    }

    private void extractWebContext(File root, String activeCode, List<String> mediumOut, List<String> lowOut) {
        String contracts = summarizeWebContracts(activeCode);
        if (!contracts.isEmpty()) {
            mediumOut.add("### ACTIVE WEB CONTRACTS\n" + contracts);
        }
        Matcher am = HTML_ASSET.matcher(activeCode);
        int refs = 0;
        StringBuilder linked = new StringBuilder("### REFERENCED WEB ASSETS\n");
        while (am.find() && refs < 5) {
            String assetPath = am.group(1);
            if (assetPath.startsWith("http://") || assetPath.startsWith("https://")) continue;
            try {
                File f = PathSandbox.INSTANCE.resolveSafe(root, assetPath);
                if (f.exists() && f.isFile()) {
                    linked.append("// ").append(assetPath).append('\n');
                    linked.append(summarizeWebContracts(readUtf8(f, 5000))).append('\n');
                    refs++;
                }
            } catch (Exception ignored) {
            }
        }
        if (refs > 0) lowOut.add(linked.toString().trim());
    }

    public static String summarizeWebContracts(String source) {
        Set<String> domIds = new LinkedHashSet<>();
        Set<String> inputs = new LinkedHashSet<>();
        Set<String> fns = new LinkedHashSet<>();
        Set<String> fetches = new LinkedHashSet<>();

        Matcher mId = HTML_ID.matcher(source);
        while (mId.find() && domIds.size() < 30) domIds.add(mId.group(1));

        Matcher mIn = HTML_INPUT.matcher(source);
        while (mIn.find() && inputs.size() < 20) inputs.add(mIn.group(1));

        Matcher mFn = JS_EXPORT_FN.matcher(source);
        while (mFn.find() && fns.size() < 20) fns.add(mFn.group(1));

        Matcher mFe = JS_FETCH.matcher(source);
        while (mFe.find() && fetches.size() < 15) fetches.add(mFe.group(1));

        StringBuilder sb = new StringBuilder();
        if (!domIds.isEmpty()) sb.append("DOM IDs: ").append(String.join(", ", domIds)).append('\n');
        if (!inputs.isEmpty()) sb.append("Form Inputs: ").append(String.join(", ", inputs)).append('\n');
        if (!fns.isEmpty()) sb.append("JS Functions: ").append(String.join(", ", fns)).append('\n');
        if (!fetches.isEmpty()) sb.append("fetch() Routes: ").append(String.join(", ", fetches)).append('\n');
        return sb.toString().trim();
    }

    private void extractSqlSchema(File root, List<String> out) {
        try {
            File schema = PathSandbox.INSTANCE.resolveSafe(root, "schema.sql");
            if (!schema.exists()) return;
            String sql = readUtf8(schema, 6000);
            Matcher m = SQL_CREATE.matcher(sql);
            StringBuilder sb = new StringBuilder("### SQL SCHEMA (schema.sql)\n");
            boolean any = false;
            while (m.find()) {
                sb.append("Table ").append(m.group(1)).append(": ").append(m.group(2).replaceAll("\\s+", " ").trim()).append('\n');
                any = true;
            }
            out.add(any ? sb.toString().trim() : ("### SQL SCHEMA\n" + sql));
        } catch (Exception ignored) {
        }
    }

    private void extractWebContractsAcrossProject(File root, List<String> out) {
        List<String> files = collectFiles(root, 60);
        StringBuilder sb = new StringBuilder("### PHP / HTML / JS ENDPOINTS\n");
        int count = 0;
        for (String rel : files) {
            String lower = rel.toLowerCase(Locale.US);
            if ((lower.endsWith(".php") || lower.endsWith(".html") || lower.endsWith(".js")) && count < 10) {
                String c = summarizeWebContracts(readUtf8(new File(root, rel), 4000));
                if (!c.isEmpty()) {
                    sb.append("- ").append(rel).append(" -> ").append(c.replace('\n', ' ')).append('\n');
                    count++;
                } else if (lower.endsWith(".php")) {
                    sb.append("- PHP endpoint: ").append(rel).append('\n');
                    count++;
                }
            }
        }
        if (count > 0) out.add(sb.toString().trim());
    }

    private void appendConfig(File root, String rel, List<String> out) {
        try {
            File f = PathSandbox.INSTANCE.resolveSafe(root, rel);
            if (f.exists() && f.isFile()) {
                out.add("### CONFIG: " + rel + "\n```\n" + readUtf8(f, 3500) + "\n```");
            }
        } catch (Exception ignored) {
        }
    }

    private List<String> collectFiles(File root, int limit) {
        List<String> out = new ArrayList<>();
        walk(root, root, out, limit);
        Collections.sort(out);
        return out;
    }

    private void walk(File root, File dir, List<String> out, int limit) {
        if (out.size() >= limit) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File f : children) {
            if (out.size() >= limit) return;
            if (f.isDirectory()) {
                if (IGNORED_DIRS.contains(f.getName())) continue;
                walk(root, f, out, limit);
            } else {
                String rel = root.toURI().relativize(f.toURI()).getPath();
                if (rel != null && !rel.isEmpty()) out.add(rel);
            }
        }
    }

    private String readUtf8(File f, int maxChars) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) != -1 && sb.length() < maxChars) {
                sb.append(buf, 0, Math.min(n, maxChars - sb.length()));
            }
            return sb.toString();
        } catch (IOException e) {
            return "";
        }
    }
}
