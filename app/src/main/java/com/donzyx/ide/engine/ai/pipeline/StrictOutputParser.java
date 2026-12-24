package com.donzyx.ide.engine.ai.pipeline;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses strict `<file_edit path="...">...</file_edit>` + `<summary>...</summary>` outputs
 * and enforces the Quality Gate so truncated or placeholder code NEVER overwrites user files.
 */
public final class StrictOutputParser {
    private static final Pattern OPEN_TAG = Pattern.compile("<file_edit\\s+path\\s*=\\s*\"([^\"]+)\"\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOSE_TAG = Pattern.compile("</file_edit>", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUMMARY_TAG = Pattern.compile("<summary>([\\s\\S]*?)</summary>", Pattern.CASE_INSENSITIVE);
    private static final Pattern FENCE_LINE = Pattern.compile("^\\s*```[a-zA-Z0-9_+.-]*\\s*$");

    private static final List<String> BANNED_PATTERNS = Arrays.asList(
            "// ... rest of code",
            "//... rest of code",
            "... rest of code",
            "/* existing code */",
            "// existing code",
            "// todo: implement",
            "//todo: implement",
            "/* todo: implement */",
            "// ... existing",
            "/* ... existing"
    );

    public static class ParseResult {
        public final boolean valid;
        public final String path;
        public final String code;
        public final String summary;
        public final String failureReason;

        private ParseResult(boolean valid, String path, String code, String summary, String failureReason) {
            this.valid = valid;
            this.path = path;
            this.code = code;
            this.summary = summary;
            this.failureReason = failureReason;
        }

        public static ParseResult ok(String path, String code, String summary) {
            return new ParseResult(true, path, code, summary, "");
        }

        public static ParseResult fail(String reason) {
            return new ParseResult(false, "", "", "", reason);
        }
    }

    private StrictOutputParser() {
    }

    public static ParseResult parseAndValidate(String rawResponse) {
        if (rawResponse == null || rawResponse.trim().isEmpty()) {
            return ParseResult.fail("Empty AI response.");
        }

        String cleaned = stripOuterMarkdownFences(rawResponse.trim());
        Matcher openMatcher = OPEN_TAG.matcher(cleaned);
        if (!openMatcher.find()) {
            return ParseResult.fail("Missing <file_edit path=\"...\"> opening tag.");
        }
        String path = openMatcher.group(1).trim().replace('\\', '/');
        int contentStart = openMatcher.end();

        Matcher closeMatcher = CLOSE_TAG.matcher(cleaned);
        if (!closeMatcher.find(contentStart)) {
            return ParseResult.fail("Truncated output: missing closing </file_edit> tag.");
        }
        int contentEnd = closeMatcher.start();

        String rawCode = cleaned.substring(contentStart, contentEnd);
        String code = stripInnerMarkdownFences(rawCode).trim();
        if (code.isEmpty()) {
            return ParseResult.fail("Quality Gate failed: extracted code block is empty.");
        }

        String lowerCode = code.toLowerCase(Locale.US);
        for (String banned : BANNED_PATTERNS) {
            if (lowerCode.contains(banned)) {
                return ParseResult.fail("Quality Gate failed: banned placeholder detected (\"" + banned + "\"). Output complete code only.");
            }
        }

        String summary = "";
        Matcher sumMatcher = SUMMARY_TAG.matcher(cleaned);
        if (sumMatcher.find()) {
            summary = sumMatcher.group(1).trim();
        }
        if (summary.isEmpty()) {
            summary = "Updated " + path + " cleanly.";
        }

        return ParseResult.ok(path, code, summary);
    }

    private static String stripOuterMarkdownFences(String text) {
        String[] lines = text.split("\\r?\\n");
        if (lines.length >= 2 && FENCE_LINE.matcher(lines[0]).matches() && FENCE_LINE.matcher(lines[lines.length - 1]).matches()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < lines.length - 1; i++) {
                sb.append(lines[i]).append('\n');
            }
            return sb.toString();
        }
        return text;
    }

    private static String stripInnerMarkdownFences(String rawCode) {
        String[] lines = rawCode.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (FENCE_LINE.matcher(line).matches()) {
                continue;
            }
            sb.append(line).append('\n');
        }
        return sb.toString();
    }
}
