package com.donzyx.ide.engine.ai.pro;

import com.donzyx.ide.core.security.PathSandbox;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Manages timestamped multi-file rollback snapshots inside app-private storage:
 * `.donzyx_checkpoints/<project_id>/<timestamp>/`
 */
public class CheckpointManager {
    private final File checkpointsBaseDir;

    public static class CheckpointInfo {
        public final String id;
        public final String label;
        public final long createdAtMs;
        public final int fileCount;

        public CheckpointInfo(String id, String label, long createdAtMs, int fileCount) {
            this.id = id;
            this.label = label;
            this.createdAtMs = createdAtMs;
            this.fileCount = fileCount;
        }
    }

    public CheckpointManager(File appFilesDir) {
        this.checkpointsBaseDir = new File(appFilesDir, ".donzyx_checkpoints");
    }

    public CheckpointInfo createCheckpoint(
            String projectId,
            File projectRoot,
            List<String> targetRelativePaths,
            String label
    ) throws IOException {
        String safeProj = sanitizeId(projectId);
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        File snapDir = new File(new File(checkpointsBaseDir, safeProj), stamp);
        if (!snapDir.mkdirs() && !snapDir.exists()) {
            throw new IOException("Cannot create checkpoint directory: " + snapDir.getAbsolutePath());
        }

        JSONArray entries = new JSONArray();
        for (String rawRel : targetRelativePaths) {
            String rel = rawRel.replace('\\', '/');
            File orig = PathSandbox.INSTANCE.resolveSafe(projectRoot, rel);
            boolean existed = orig.exists() && orig.isFile();
            if (existed) {
                File backupFile = new File(snapDir, "files/" + rel);
                File parent = backupFile.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                copyFile(orig, backupFile);
            }
            try {
                entries.put(new JSONObject()
                        .put("path", rel)
                        .put("existed", existed));
            } catch (JSONException ignored) {
            }
        }

        long now = System.currentTimeMillis();
        JSONObject manifest = new JSONObject();
        try {
            manifest.put("id", stamp)
                    .put("label", label != null && !label.isEmpty() ? label : "Pro Mode Checkpoint")
                    .put("created_at_ms", now)
                    .put("files", entries);
        } catch (JSONException ignored) {
        }
        writeUtf8(new File(snapDir, "manifest.json"), manifest.toString());
        return new CheckpointInfo(stamp, manifest.optString("label", "Checkpoint"), now, entries.length());
    }

    public List<CheckpointInfo> listCheckpoints(String projectId) {
        File projDir = new File(checkpointsBaseDir, sanitizeId(projectId));
        File[] children = projDir.listFiles();
        if (children == null || children.length == 0) {
            return Collections.emptyList();
        }
        Arrays.sort(children, (a, b) -> b.getName().compareTo(a.getName()));
        List<CheckpointInfo> out = new ArrayList<>();
        for (File dir : children) {
            if (!dir.isDirectory()) continue;
            File mf = new File(dir, "manifest.json");
            if (!mf.exists()) continue;
            try {
                JSONObject o = new JSONObject(readUtf8(mf));
                JSONArray arr = o.optJSONArray("files");
                out.add(new CheckpointInfo(
                        o.optString("id", dir.getName()),
                        o.optString("label", "Checkpoint"),
                        o.optLong("created_at_ms", dir.lastModified()),
                        arr != null ? arr.length() : 0
                ));
            } catch (JSONException | IOException ignored) {
            }
        }
        return out;
    }

    public int restoreCheckpoint(String projectId, File projectRoot, String checkpointId) throws IOException {
        File snapDir = new File(new File(checkpointsBaseDir, sanitizeId(projectId)), checkpointId);
        File manifestFile = new File(snapDir, "manifest.json");
        if (!manifestFile.exists()) {
            throw new IOException("Checkpoint manifest not found: " + checkpointId);
        }
        int restored = 0;
        try {
            JSONObject o = new JSONObject(readUtf8(manifestFile));
            JSONArray files = o.optJSONArray("files");
            if (files == null) return 0;
            for (int i = 0; i < files.length(); i++) {
                JSONObject entry = files.optJSONObject(i);
                if (entry == null) continue;
                String rel = entry.optString("path", "");
                boolean existed = entry.optBoolean("existed", false);
                if (rel.isEmpty()) continue;
                File target = PathSandbox.INSTANCE.resolveSafe(projectRoot, rel);
                if (existed) {
                    File backup = new File(snapDir, "files/" + rel);
                    if (backup.exists()) {
                        File parent = target.getParentFile();
                        if (parent != null && !parent.exists()) parent.mkdirs();
                        copyFile(backup, target);
                        restored++;
                    }
                } else {
                    if (target.exists() && target.delete()) {
                        restored++;
                    }
                }
            }
        } catch (JSONException e) {
            throw new IOException("Invalid checkpoint manifest: " + e.getMessage());
        }
        return restored;
    }

    private String sanitizeId(String id) {
        if (id == null || id.trim().isEmpty()) return "default";
        return id.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void copyFile(File src, File dst) throws IOException {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
        }
    }

    private String readUtf8(File f) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        }
    }

    private void writeUtf8(File f, String content) throws IOException {
        try (OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write(content);
        }
    }
}
