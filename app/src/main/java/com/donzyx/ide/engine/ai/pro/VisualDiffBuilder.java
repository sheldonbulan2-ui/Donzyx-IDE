package com.donzyx.ide.engine.ai.pro;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Computes line-by-line unified diffs (+ added / - removed / context) for Pro Mode multi-file review.
 */
public final class VisualDiffBuilder {
    public enum DiffKind {
        UNCHANGED,
        ADDED,
        REMOVED
    }

    public static class DiffLine {
        public final DiffKind kind;
        public final String text;

        public DiffLine(DiffKind kind, String text) {
            this.kind = kind;
            this.text = text;
        }
    }

    public static class FileDiff {
        public final String path;
        public final String summary;
        public final String originalContent;
        public final String proposedContent;
        public final boolean isNewFile;
        public final int addedLines;
        public final int removedLines;
        public final List<DiffLine> lines;

        public FileDiff(
                String path,
                String summary,
                String originalContent,
                String proposedContent,
                boolean isNewFile,
                int addedLines,
                int removedLines,
                List<DiffLine> lines
        ) {
            this.path = path;
            this.summary = summary;
            this.originalContent = originalContent;
            this.proposedContent = proposedContent;
            this.isNewFile = isNewFile;
            this.addedLines = addedLines;
            this.removedLines = removedLines;
            this.lines = lines;
        }

        public String badgeLabel() {
            return isNewFile ? "NEW FILE" : ("+" + addedLines + " / -" + removedLines);
        }
    }

    private VisualDiffBuilder() {
    }

    public static FileDiff build(
            String path,
            String summary,
            String originalContent,
            String proposedContent,
            boolean isNewFile
    ) {
        String orig = originalContent != null ? originalContent : "";
        String prop = proposedContent != null ? proposedContent : "";

        String[] a = orig.isEmpty() ? new String[0] : orig.split("\\r?\\n", -1);
        String[] b = prop.isEmpty() ? new String[0] : prop.split("\\r?\\n", -1);

        List<DiffLine> diffLines;
        if (a.length * b.length > 250_000) {
            diffLines = fallbackLineDiff(a, b);
        } else {
            diffLines = lcsDiff(a, b);
        }

        int added = 0;
        int removed = 0;
        for (DiffLine dl : diffLines) {
            if (dl.kind == DiffKind.ADDED) added++;
            else if (dl.kind == DiffKind.REMOVED) removed++;
        }

        return new FileDiff(path, summary != null ? summary : "", orig, prop, isNewFile, added, removed, diffLines);
    }

    private static List<DiffLine> lcsDiff(String[] a, String[] b) {
        int n = a.length;
        int m = b.length;
        int[][] dp = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                if (a[i].equals(b[j])) {
                    dp[i][j] = dp[i + 1][j + 1] + 1;
                } else {
                    dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
                }
            }
        }

        List<DiffLine> out = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < n && j < m) {
            if (a[i].equals(b[j])) {
                out.add(new DiffLine(DiffKind.UNCHANGED, a[i]));
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                out.add(new DiffLine(DiffKind.REMOVED, a[i]));
                i++;
            } else {
                out.add(new DiffLine(DiffKind.ADDED, b[j]));
                j++;
            }
        }
        while (i < n) out.add(new DiffLine(DiffKind.REMOVED, a[i++]));
        while (j < m) out.add(new DiffLine(DiffKind.ADDED, b[j++]));
        return out;
    }

    private static List<DiffLine> fallbackLineDiff(String[] a, String[] b) {
        List<DiffLine> out = new ArrayList<>();
        for (String line : Arrays.asList(a)) {
            out.add(new DiffLine(DiffKind.REMOVED, line));
        }
        for (String line : Arrays.asList(b)) {
            out.add(new DiffLine(DiffKind.ADDED, line));
        }
        return Collections.unmodifiableList(out);
    }
}
