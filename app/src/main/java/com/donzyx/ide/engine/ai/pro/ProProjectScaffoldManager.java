package com.donzyx.ide.engine.ai.pro;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.donzyx.ide.core.security.PathSandbox;
import com.donzyx.ide.engine.ai.pipeline.StrictOutputParser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pro Mode dual-target project scaffolding manager (Web + Android App).
 * Executes safely batched 3-phase generation:
 *   Phase 1 (Architect): JSON blueprint (max 8 core starter files + shared contracts)
 *   Phase 2 (Template Seed + Sequential Coder): seeds Pro Golden Templates then writes files sequentially
 *   Phase 3 (Cross-File Reviewer): audits broken imports, IDs, Manifest registrations, and asset links.
 *
 * Strictly blocked whenever ProModeLockManager.canRunProMode() is false.
 */
public class ProProjectScaffoldManager {
    private static final int MAX_SCAFFOLD_FILES = 8;

    public interface Callback {
        void onProgress(String phaseLabel, String detail, int completed, int total, String activeSlot);
        void onComplete(File projectRoot, ProjectTypeDetector.ProjectTarget target, String entryFile, int fileCount, List<String> reviewNotes);
        void onBlocked(String reason);
        void onError(String message);
    }

    private final Context context;
    private final ProModeLockManager lockManager;
    private final ProSlotRouter slotRouter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    public ProProjectScaffoldManager(Context context, ProModeLockManager lockManager, ProSlotRouter slotRouter) {
        this.context = context.getApplicationContext();
        this.lockManager = lockManager;
        this.slotRouter = slotRouter;
    }

    public void cancel() {
        cancelled.set(true);
    }

    public void scaffoldProject(
            File projectsParentDir,
            String projectName,
            String categoryLabel, // "Web Project" | "Android App"
            String stackPreset,   // e.g. "HTML/Tailwind/JS", "PHP + MySQL Full-Stack", "Android Java Material App", "Android Java MVVM App"
            String descriptionPrompt,
            Callback callback
    ) {
        if (!lockManager.canRunProMode()) {
            mainHandler.post(() -> callback.onBlocked("Pro Mode is locked or turned OFF. Unlock and toggle Pro Mode ON to generate projects."));
            return;
        }
        cancelled.set(false);
        executor.execute(() -> {
            try {
                String safeName = PathSandbox.INSTANCE.sanitizeProjectName(projectName);
                if (safeName.isEmpty()) safeName = "pro-project";
                File root = uniqueDir(projectsParentDir, safeName);
                if (!root.mkdirs() && !root.exists()) {
                    postError(callback, "Failed to create project directory: " + root.getAbsolutePath());
                    return;
                }

                ProjectTypeDetector.ProjectTarget target = ProjectTypeDetector.fromStackHint(categoryLabel + " " + stackPreset);
                String archPrompt = readAsset("pro/architect_prompt.txt");
                String coderPrompt = readAsset("pro/pro_coder_prompt.txt");
                String reviewerPrompt = readAsset("pro/reviewer_prompt.txt");

                // Phase 1: Architect blueprint
                postProgress(callback, "Planning", "Architect creating blueprint for " + target.displayName() + "...", 0, 3, "Architect");
                String archUser = "PROJECT_TARGET: " + target.name() +
                        "\nCATEGORY: " + categoryLabel +
                        "\nSTACK_PRESET: " + stackPreset +
                        "\nPROJECT_NAME: " + root.getName() +
                        "\nMODE: NEW_PROJECT_SCAFFOLD (max " + MAX_SCAFFOLD_FILES + " files)\n\n" +
                        "DESCRIPTION:\n" + descriptionPrompt;

                ProSlotRouter.SlotCallResult archRes = slotRouter.executeRoleCall(ProSlotRouter.ROLE_ARCHITECT, archPrompt, archUser, false);
                if (cancelled.get()) {
                    postError(callback, "Cancelled by user.");
                    return;
                }

                JSONObject blueprint = parseJsonObjectLoose(archRes.content);
                List<String> plannedPaths = new ArrayList<>();
                StringBuilder contractsBuf = new StringBuilder();
                if (blueprint != null) {
                    JSONArray contracts = blueprint.optJSONArray("contracts");
                    if (contracts != null) {
                        for (int i = 0; i < contracts.length(); i++) {
                            contractsBuf.append("- ").append(contracts.optString(i)).append('\n');
                        }
                    }
                    JSONArray files = blueprint.optJSONArray("files_to_modify");
                    if (files != null) {
                        for (int i = 0; i < files.length() && plannedPaths.size() < MAX_SCAFFOLD_FILES; i++) {
                            JSONObject f = files.optJSONObject(i);
                            if (f == null) continue;
                            String p = f.optString("path", "").trim().replace('\\', '/');
                            if (!p.isEmpty() && !plannedPaths.contains(p)) plannedPaths.add(p);
                        }
                    }
                }

                // Phase 2: Seed Golden Templates first so base config stays rock-solid
                Map<String, String> generatedFiles = new LinkedHashMap<>();
                seedGoldenTemplate(stackPreset, target, root, generatedFiles);
                for (String p : generatedFiles.keySet()) {
                    if (!plannedPaths.contains(p) && plannedPaths.size() < MAX_SCAFFOLD_FILES) {
                        plannedPaths.add(p);
                    }
                }
                if (plannedPaths.isEmpty()) {
                    plannedPaths.add(target == ProjectTypeDetector.ProjectTarget.ANDROID_APP
                            ? "app/src/main/java/com/donzyx/app/MainActivity.java"
                            : "index.html");
                }

                StringBuilder runningContracts = new StringBuilder(contractsBuf.toString());
                int total = plannedPaths.size();
                for (int i = 0; i < total; i++) {
                    if (cancelled.get()) {
                        postError(callback, "Cancelled by user.");
                        return;
                    }
                    String rel = plannedPaths.get(i);
                    postProgress(callback, "Scaffolding " + (i + 1) + "/" + total, "Coding " + rel + "...", i + 1, total, "Senior Coder");
                    String seedCode = generatedFiles.getOrDefault(rel, "");
                    String coderUser = "PROJECT_TARGET: " + target.name() +
                            "\nPROJECT_NAME: " + root.getName() +
                            "\nSTACK_PRESET: " + stackPreset +
                            "\nTARGET FILE: " + rel +
                            "\n\n### SHARED CONTRACTS\n" + runningContracts +
                            (seedCode.isEmpty() ? "" : "\n### TEMPLATE SEED FOR " + rel + "\n```\n" + seedCode + "\n```\n") +
                            "\n### USER DESCRIPTION\n" + descriptionPrompt +
                            "\n\nOutput ONLY <file_edit path=\"" + rel + "\">...complete code...</file_edit> and <summary>...</summary>.";

                    ProSlotRouter.SlotCallResult codeRes = slotRouter.executeRoleCall(ProSlotRouter.ROLE_CODER, coderPrompt, coderUser, false);
                    StrictOutputParser.ParseResult parsed = StrictOutputParser.parseAndValidate(codeRes.content);
                    if (parsed.valid) {
                        File safeFile = PathSandbox.INSTANCE.resolveSafe(root, rel);
                        writeUtf8(safeFile, parsed.code);
                        generatedFiles.put(rel, parsed.code);
                        appendSignatureSummary(rel, parsed.code, target, runningContracts);
                    } else if (!seedCode.isEmpty()) {
                        File safeFile = PathSandbox.INSTANCE.resolveSafe(root, rel);
                        writeUtf8(safeFile, seedCode);
                    }
                }

                // Phase 3: Cross-File Reviewer audit
                postProgress(callback, "Auditing", "Reviewer checking cross-file integrity...", total, total, "Reviewer");
                StringBuilder auditPayload = new StringBuilder();
                auditPayload.append("PROJECT_TARGET: ").append(target.name()).append('\n');
                auditPayload.append("CONTRACTS:\n").append(runningContracts).append("\nFILES:\n");
                for (Map.Entry<String, String> entry : generatedFiles.entrySet()) {
                    String content = entry.getValue();
                    if (content.length() > 3500) content = content.substring(0, 3500) + "\n/* ...truncated for audit... */";
                    auditPayload.append("--- ").append(entry.getKey()).append(" ---\n").append(content).append("\n\n");
                }

                List<String> reviewNotes = new ArrayList<>();
                try {
                    ProSlotRouter.SlotCallResult revRes = slotRouter.executeRoleCall(ProSlotRouter.ROLE_REVIEWER, reviewerPrompt, auditPayload.toString(), false);
                    JSONObject revJson = parseJsonObjectLoose(revRes.content);
                    if (revJson != null) {
                        boolean approved = revJson.optBoolean("approved", true);
                        JSONArray issues = revJson.optJSONArray("critical_issues");
                        if (!approved && issues != null) {
                            for (int i = 0; i < issues.length(); i++) {
                                reviewNotes.add(issues.optString(i));
                            }
                        }
                        if (approved) {
                            reviewNotes.add("Reviewer approved all generated files.");
                        }
                    }
                } catch (Exception revErr) {
                    reviewNotes.add("Audit skipped: " + revErr.getMessage());
                }

                String entryFile = pickEntryFile(generatedFiles, target);
                int count = generatedFiles.size();
                mainHandler.post(() -> callback.onComplete(root, target, entryFile, count, reviewNotes));
            } catch (Exception err) {
                postError(callback, "Pro scaffolding failed: " + err.getMessage());
            }
        });
    }

    private void seedGoldenTemplate(String stackPreset, ProjectTypeDetector.ProjectTarget target, File root, Map<String, String> out) {
        String lower = stackPreset != null ? stackPreset.toLowerCase(Locale.US) : "";
        try {
            if (target == ProjectTypeDetector.ProjectTarget.ANDROID_APP) {
                String asset = lower.contains("mvvm")
                        ? "templates/pro/android_mvvm_starter.json"
                        : "templates/pro/android_bottomnav_starter.json";
                loadBundleIntoMap(asset, root, out);
            } else if (target == ProjectTypeDetector.ProjectTarget.WEB_FULLSTACK_PHP) {
                loadBundleIntoMap("templates/pro/web_php_fullstack_starter.json", root, out);
            } else {
                String html = readAsset("templates/pro/web_saas_dashboard.html");
                if (!html.isEmpty()) {
                    writeUtf8(PathSandbox.INSTANCE.resolveSafe(root, "index.html"), html);
                    out.put("index.html", html);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void loadBundleIntoMap(String assetPath, File root, Map<String, String> out) throws JSONException, IOException {
        String raw = readAsset(assetPath);
        if (raw.isEmpty()) return;
        JSONObject bundle = new JSONObject(raw);
        JSONObject files = bundle.optJSONObject("files");
        if (files == null) return;
        Iterator<String> keys = files.keys();
        while (keys.hasNext()) {
            String rel = keys.next();
            String content = files.optString(rel, "");
            writeUtf8(PathSandbox.INSTANCE.resolveSafe(root, rel), content);
            out.put(rel, content);
        }
    }

    private void appendSignatureSummary(String rel, String code, ProjectTypeDetector.ProjectTarget target, StringBuilder out) {
        if (target == ProjectTypeDetector.ProjectTarget.ANDROID_APP && (rel.endsWith(".java") || rel.endsWith(".kt"))) {
            out.append(ProContextEngine.summarizeJavaSignatures(rel, code)).append('\n');
        } else if (target.isWeb() && (rel.endsWith(".html") || rel.endsWith(".js") || rel.endsWith(".php"))) {
            String s = ProContextEngine.summarizeWebContracts(code);
            if (!s.isEmpty()) out.append("// ").append(rel).append(": ").append(s.replace('\n', ' ')).append('\n');
        }
    }

    private String pickEntryFile(Map<String, String> files, ProjectTypeDetector.ProjectTarget target) {
        for (String key : files.keySet()) {
            if (target == ProjectTypeDetector.ProjectTarget.ANDROID_APP && key.endsWith("MainActivity.java")) return key;
            if (target.isWeb() && (key.equals("index.html") || key.equals("index.php"))) return key;
        }
        return files.keySet().isEmpty() ? "index.html" : files.keySet().iterator().next();
    }

    private JSONObject parseJsonObjectLoose(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) return null;
        try {
            return new JSONObject(raw.substring(start, end + 1));
        } catch (JSONException e) {
            return null;
        }
    }

    private File uniqueDir(File parent, String base) {
        File candidate = new File(parent, base);
        int n = 2;
        while (candidate.exists()) {
            candidate = new File(parent, base + "-" + n);
            n++;
        }
        return candidate;
    }

    private void postProgress(Callback cb, String phase, String detail, int done, int total, String slot) {
        mainHandler.post(() -> cb.onProgress(phase, detail, done, total, slot));
    }

    private void postError(Callback cb, String msg) {
        mainHandler.post(() -> cb.onError(msg));
    }

    private String readAsset(String path) {
        try (InputStream is = context.getAssets().open(path);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return sb.toString().trim();
        } catch (IOException e) {
            return "";
        }
    }

    private void writeUtf8(File file, String content) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            w.write(content);
        }
    }
}
