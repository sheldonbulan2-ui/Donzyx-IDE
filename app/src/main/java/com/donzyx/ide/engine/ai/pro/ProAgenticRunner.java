package com.donzyx.ide.engine.ai.pro;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.donzyx.ide.core.security.PathSandbox;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Autonomous multi-file Pro Mode Agentic Runner with:
 * - Step 1: Architect plan (max 5 files for edits)
 * - Step 2: Senior Coder multi-file XML output validated by MultiFileOutputParser / StrictOutputParser
 * - Step 3: Pre-Apply Reviewer cross-file audit (1 coder revision pass if rejected)
 * - Step 4: CheckpointManager backup + VisualDiffBuilder preview (or auto-apply if enabled)
 * - Step 5: Dual-target 5-cycle Auto-Fix with SHA-256 anti-loop escalation & failover rotation.
 *
 * Every public entry point checks ProModeLockManager.canRunProMode() strictly first.
 */
public class ProAgenticRunner {
    private static final int MAX_AUTOFIX_CYCLES = 5;

    public interface AgentCallback {
        void onProgress(String targetBadge, String phase, String activeSlot, String detail);
        void onDiffReady(List<VisualDiffBuilder.FileDiff> diffs, String checkpointId, List<String> reviewNotes, boolean autoApplied);
        void onBlocked(String reason);
        void onError(String message, String restoreCheckpointId);
    }

    /**
     * Optional real compiler/syntax verification hook executed after each auto-fix cycle
     * (e.g., javac, python3 -m py_compile, php -l, g++ -fsyntax-only inside PRoot).
     */
    public interface VerificationRunner {
        boolean verify(File projectRoot, String entryFile, StringBuilder errorOut);
    }

    private volatile VerificationRunner verificationRunner;

    public void setVerificationRunner(VerificationRunner runner) {
        this.verificationRunner = runner;
    }

    private final Context context;
    private final ProModeLockManager lockManager;
    private final ProSlotRouter slotRouter;
    private final ProContextEngine contextEngine;
    private final CheckpointManager checkpointManager;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    public ProAgenticRunner(
            Context context,
            ProModeLockManager lockManager,
            ProSlotRouter slotRouter,
            ProContextEngine contextEngine,
            CheckpointManager checkpointManager
    ) {
        this.context = context.getApplicationContext();
        this.lockManager = lockManager;
        this.slotRouter = slotRouter;
        this.contextEngine = contextEngine;
        this.checkpointManager = checkpointManager;
    }

    public void cancel() {
        cancelled.set(true);
    }

    public void runMultiFileEdit(
            String projectId,
            File projectRoot,
            String activeFileRelPath,
            String userInstruction,
            AgentCallback callback
    ) {
        if (!lockManager.canRunProMode()) {
            mainHandler.post(() -> callback.onBlocked("Pro Mode is locked or OFF. Unlock and enable Pro Mode to run multi-file edits."));
            return;
        }
        cancelled.set(false);
        executor.execute(() -> {
            String lastCheckpointId = "";
            try {
                ProContextEngine.ContextBundle bundle = contextEngine.buildContext(projectRoot, activeFileRelPath, 12000);
                String badge = bundle.target.shortBadge();
                String archPrompt = readAsset("pro/architect_prompt.txt");
                String coderPrompt = readAsset("pro/pro_coder_prompt.txt");
                String reviewerPrompt = readAsset("pro/reviewer_prompt.txt");

                // Step 1: Plan
                postProgress(callback, badge, "Planning", "Architect", "Designing multi-file edit plan...");
                String planUser = bundle.fullContext + "\n\n### USER REQUEST\n" + userInstruction;
                ProSlotRouter.SlotCallResult planRes = slotRouter.executeRoleCall(ProSlotRouter.ROLE_ARCHITECT, archPrompt, planUser, false);
                if (checkCancelled(callback, lastCheckpointId)) return;

                // Step 2: Code
                postProgress(callback, badge, "Coding", "Senior Coder", "Generating complete files...");
                String codeUser = bundle.fullContext +
                        "\n\n### ARCHITECT PLAN\n" + planRes.content +
                        "\n\n### USER REQUEST\n" + userInstruction;
                ProSlotRouter.SlotCallResult codeRes = slotRouter.executeRoleCall(ProSlotRouter.ROLE_CODER, coderPrompt, codeUser, false);
                MultiFileOutputParser.MultiParseResult parsed = MultiFileOutputParser.parseAll(codeRes.content);
                if (!parsed.valid) {
                    // One retry with failover rotation
                    postProgress(callback, badge, "Coding", "Failover", "Retrying after Quality Gate: " + parsed.failureReason);
                    codeRes = slotRouter.executeRoleCall(
                            ProSlotRouter.ROLE_CODER,
                            coderPrompt,
                            codeUser + "\n\n### QUALITY GATE ERROR\n" + parsed.failureReason + "\nReturn complete code strictly inside <file_edit> tags.",
                            true
                    );
                    parsed = MultiFileOutputParser.parseAll(codeRes.content);
                    if (!parsed.valid) {
                        postError(callback, "Quality Gate failed: " + parsed.failureReason, lastCheckpointId);
                        return;
                    }
                }
                if (checkCancelled(callback, lastCheckpointId)) return;

                // Step 3: Pre-Apply Reviewer
                postProgress(callback, badge, "Auditing", "Reviewer", "Checking cross-file integrity...");
                List<String> reviewNotes = new ArrayList<>();
                String reviewUser = "PROJECT_TARGET: " + bundle.target.name() + "\n" +
                        bundle.fullContext + "\n\n### PROPOSED EDITS\n" + codeRes.content;
                try {
                    ProSlotRouter.SlotCallResult revRes = slotRouter.executeRoleCall(ProSlotRouter.ROLE_REVIEWER, reviewerPrompt, reviewUser, false);
                    JSONObject revJson = parseJsonLoose(revRes.content);
                    if (revJson != null && !revJson.optBoolean("approved", true)) {
                        String fixInst = revJson.optString("fix_instructions", "");
                        JSONArray issues = revJson.optJSONArray("critical_issues");
                        if (issues != null) {
                            for (int i = 0; i < issues.length(); i++) reviewNotes.add(issues.optString(i));
                        }
                        if (!fixInst.isEmpty()) {
                            postProgress(callback, badge, "Coding", "Senior Coder", "Applying Reviewer fix pass...");
                            ProSlotRouter.SlotCallResult revised = slotRouter.executeRoleCall(
                                    ProSlotRouter.ROLE_CODER,
                                    coderPrompt,
                                    codeUser + "\n\n### REVIEWER CRITICAL ISSUES\n" + fixInst,
                                    false
                            );
                            MultiFileOutputParser.MultiParseResult revParsed = MultiFileOutputParser.parseAll(revised.content);
                            if (revParsed.valid) {
                                parsed = revParsed;
                                reviewNotes.add("Reviewer requested fixes applied automatically.");
                            }
                        }
                    } else {
                        reviewNotes.add("Pre-apply audit approved.");
                    }
                } catch (Exception revErr) {
                    reviewNotes.add("Reviewer skipped: " + revErr.getMessage());
                }
                if (checkCancelled(callback, lastCheckpointId)) return;

                // Step 4: Build Visual Diffs + Save Checkpoint
                List<String> targetPaths = new ArrayList<>();
                List<VisualDiffBuilder.FileDiff> diffs = new ArrayList<>();
                for (MultiFileOutputParser.ParsedFileEdit edit : parsed.edits) {
                    File f = PathSandbox.INSTANCE.resolveSafe(projectRoot, edit.path);
                    boolean exists = f.exists() && f.isFile();
                    String orig = exists ? readUtf8(f) : "";
                    targetPaths.add(edit.path);
                    diffs.add(VisualDiffBuilder.build(edit.path, edit.summary, orig, edit.code, !exists));
                }

                CheckpointManager.CheckpointInfo cp = checkpointManager.createCheckpoint(
                        projectId, projectRoot, targetPaths, "Pro Edit: " + truncate(userInstruction, 42)
                );
                lastCheckpointId = cp.id;

                boolean autoApply = lockManager.isAutoApplyApprovedEdits();
                if (autoApply) {
                    applyDiffsInternal(projectRoot, diffs);
                }

                final String cpIdFinal = cp.id;
                mainHandler.post(() -> callback.onDiffReady(diffs, cpIdFinal, reviewNotes, autoApply));
            } catch (Exception e) {
                postError(callback, "Pro Mode run failed: " + e.getMessage(), lastCheckpointId);
            }
        });
    }

    public int applySelectedDiffs(File projectRoot, List<VisualDiffBuilder.FileDiff> diffs) throws IOException {
        if (!lockManager.canRunProMode()) {
            throw new IOException("Pro Mode is locked or OFF.");
        }
        return applyDiffsInternal(projectRoot, diffs);
    }

    private int applyDiffsInternal(File projectRoot, List<VisualDiffBuilder.FileDiff> diffs) throws IOException {
        int written = 0;
        for (VisualDiffBuilder.FileDiff diff : diffs) {
            File target = PathSandbox.INSTANCE.resolveSafe(projectRoot, diff.path);
            writeUtf8(target, diff.proposedContent);
            written++;
        }
        return written;
    }

    /**
     * Dual-target 5-cycle self-healing auto-fix loop with SHA-256 anti-loop escalation & failover rotation.
     */
    public void runDualTargetAutoFix(
            String projectId,
            File projectRoot,
            String activeFileRelPath,
            String errorLog,
            AgentCallback callback
    ) {
        if (!lockManager.canRunProMode()) {
            mainHandler.post(() -> callback.onBlocked("Pro Mode is locked or OFF. Unlock and enable Pro Mode for 5-Cycle Auto-Fix."));
            return;
        }
        cancelled.set(false);
        executor.execute(() -> {
            String cpId = "";
            try {
                ProContextEngine.ContextBundle bundle = contextEngine.buildContext(projectRoot, activeFileRelPath, 12000);
                String badge = bundle.target.shortBadge();
                String coderPrompt = readAsset("pro/pro_coder_prompt.txt");
                String hint = lookupErrorHints(errorLog);

                String prevHash = "";
                String currentErr = errorLog != null ? errorLog : "";
                String lastFailure = "Unable to produce valid fix.";

                for (int cycle = 1; cycle <= MAX_AUTOFIX_CYCLES; cycle++) {
                    if (checkCancelled(callback, cpId)) return;
                    String sigHash = sha256(normalizeErrorSignature(currentErr));
                    boolean repeatedLoop = !prevHash.isEmpty() && prevHash.equals(sigHash);
                    prevHash = sigHash;

                    String activeRole = repeatedLoop ? ProSlotRouter.ROLE_FAILOVER : ProSlotRouter.ROLE_DEBUGGER;
                    String slotLabel = repeatedLoop ? "Failover (Anti-Loop)" : "Deep Debugger";
                    postProgress(callback, badge, "Auto-Fix " + cycle + "/" + MAX_AUTOFIX_CYCLES, slotLabel,
                            repeatedLoop ? "Same error repeated — escalating approach..." : "Analyzing root cause...");

                    StringBuilder userMsg = new StringBuilder();
                    userMsg.append(bundle.fullContext).append("\n\n");
                    userMsg.append("### ERROR LOG (").append(bundle.target.displayName()).append(")\n```\n")
                            .append(truncate(currentErr, 3500)).append("\n```\n");
                    if (!hint.isEmpty()) {
                        userMsg.append("\n### MATCHED ERROR HINTS\n").append(hint).append('\n');
                    }
                    if (repeatedLoop) {
                        userMsg.append("\n### MANDATORY ANTI-LOOP ESCALATION\n")
                                .append("Previous fix failed with the exact same error. Discard the previous approach, analyze the root cause from scratch, and try a fundamentally different fix.\n");
                    }
                    userMsg.append("\nReturn ONLY complete fixed file(s) inside <file_edit path=\"...\">...</file_edit> and <summary>...</summary>.");

                    ProSlotRouter.SlotCallResult res = slotRouter.executeRoleCall(activeRole, coderPrompt, userMsg.toString(), repeatedLoop);
                    MultiFileOutputParser.MultiParseResult parsed = MultiFileOutputParser.parseAll(res.content);
                    if (!parsed.valid) {
                        lastFailure = parsed.failureReason;
                        currentErr = errorLog + "\nQuality Gate: " + parsed.failureReason;
                        continue;
                    }

                    List<String> paths = new ArrayList<>();
                    List<VisualDiffBuilder.FileDiff> diffs = new ArrayList<>();
                    for (MultiFileOutputParser.ParsedFileEdit edit : parsed.edits) {
                        File f = PathSandbox.INSTANCE.resolveSafe(projectRoot, edit.path);
                        boolean exists = f.exists() && f.isFile();
                        String orig = exists ? readUtf8(f) : "";
                        paths.add(edit.path);
                        diffs.add(VisualDiffBuilder.build(edit.path, edit.summary, orig, edit.code, !exists));
                    }

                    CheckpointManager.CheckpointInfo cp = checkpointManager.createCheckpoint(
                            projectId, projectRoot, paths, "Auto-Fix Cycle " + cycle + "/" + MAX_AUTOFIX_CYCLES
                    );
                    cpId = cp.id;

                    boolean autoApply = lockManager.isAutoApplyApprovedEdits();
                    VerificationRunner verifier = this.verificationRunner;
                    if (autoApply) {
                        applyDiffsInternal(projectRoot, diffs);
                        if (verifier != null) {
                            postProgress(callback, badge, "Verifying " + cycle + "/" + MAX_AUTOFIX_CYCLES, "Compiler Check", "Re-running syntax/compile verification...");
                            StringBuilder verifyErr = new StringBuilder();
                            boolean passed = verifier.verify(projectRoot, activeFileRelPath, verifyErr);
                            if (!passed && cycle < MAX_AUTOFIX_CYCLES) {
                                lastFailure = "Verification failed: " + verifyErr.toString();
                                currentErr = verifyErr.toString();
                                continue;
                            }
                            if (!passed) {
                                postError(callback, "Stopped after " + MAX_AUTOFIX_CYCLES + " cycles. Compiler still failing: " + truncate(verifyErr.toString(), 400), cp.id);
                                return;
                            }
                        }
                    }
                    List<String> notes = new ArrayList<>();
                    notes.add("Root-cause fix generated by " + res.slotUsedLabel + " on cycle " + cycle + "/" + MAX_AUTOFIX_CYCLES + ".");
                    if (autoApply && verifier != null) {
                        notes.add("Automated compiler/syntax verification PASSED.");
                    }
                    if (repeatedLoop) notes.add("Anti-loop escalation rotated to backup strategy.");
                    final String cpFinal = cp.id;
                    mainHandler.post(() -> callback.onDiffReady(diffs, cpFinal, notes, autoApply));
                    return;
                }

                postError(callback, "Stopped after " + MAX_AUTOFIX_CYCLES + " cycles. Root-Cause Summary: " + lastFailure, cpId);
            } catch (Exception e) {
                postError(callback, "Auto-Fix aborted: " + e.getMessage(), cpId);
            }
        });
    }

    public String lookupErrorHints(String errorLog) {
        if (errorLog == null || errorLog.trim().isEmpty()) return "";
        String raw = readAsset("error_fixes.json");
        if (raw.isEmpty()) return "";
        try {
            JSONObject dict = new JSONObject(raw);
            StringBuilder out = new StringBuilder();
            String lowerLog = errorLog.toLowerCase();
            Iterator<String> keys = dict.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (lowerLog.contains(k.toLowerCase())) {
                    out.append("- ").append(k).append(": ").append(dict.optString(k)).append('\n');
                }
            }
            return out.toString().trim();
        } catch (JSONException e) {
            return "";
        }
    }

    public static String normalizeErrorSignature(String log) {
        if (log == null) return "";
        String normalized = log.replaceAll("\\b\\d+\\b", "#").replaceAll("\\s+", " ").trim();
        return normalized.length() > 400 ? normalized.substring(0, 400) : normalized;
    }

    public static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest((input != null ? input : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : bytes) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) hex.append('0');
                hex.append(h);
            }
            return hex.toString();
        } catch (Exception e) {
            return String.valueOf((input != null ? input : "").hashCode());
        }
    }

    private boolean checkCancelled(AgentCallback cb, String cpId) {
        if (cancelled.get()) {
            postError(cb, "Cancelled by user.", cpId);
            return true;
        }
        return false;
    }

    private void postProgress(AgentCallback cb, String badge, String phase, String slot, String detail) {
        mainHandler.post(() -> cb.onProgress(badge, phase, slot, detail));
    }

    private void postError(AgentCallback cb, String msg, String cpId) {
        mainHandler.post(() -> cb.onError(msg, cpId));
    }

    private JSONObject parseJsonLoose(String raw) {
        if (raw == null) return null;
        int s = raw.indexOf('{');
        int e = raw.lastIndexOf('}');
        if (s < 0 || e <= s) return null;
        try {
            return new JSONObject(raw.substring(s, e + 1));
        } catch (JSONException ex) {
            return null;
        }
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

    private String readUtf8(File f) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) != -1) sb.append(buf, 0, n);
            return sb.toString();
        }
    }

    private void writeUtf8(File f, String content) throws IOException {
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write(content);
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
