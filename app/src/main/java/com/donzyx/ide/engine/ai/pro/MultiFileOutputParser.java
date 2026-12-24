package com.donzyx.ide.engine.ai.pro;

import com.donzyx.ide.engine.ai.pipeline.StrictOutputParser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts and validates multiple `<file_edit path="...">...</file_edit>` + `<summary>...</summary>`
 * blocks using {@link StrictOutputParser} so zero placeholders or truncated files slip through.
 */
public final class MultiFileOutputParser {
    private static final Pattern BLOCK_PATTERN = Pattern.compile(
            "(<file_edit\\s+path\\s*=\\s*\"[^\"]+\"\\s*>[\\s\\S]*?</file_edit>(?:\\s*<summary>[\\s\\S]*?</summary>)?)",
            Pattern.CASE_INSENSITIVE
    );

    public static class ParsedFileEdit {
        public final String path;
        public final String code;
        public final String summary;

        public ParsedFileEdit(String path, String code, String summary) {
            this.path = path;
            this.code = code;
            this.summary = summary;
        }
    }

    public static class MultiParseResult {
        public final boolean valid;
        public final List<ParsedFileEdit> edits;
        public final String failureReason;

        private MultiParseResult(boolean valid, List<ParsedFileEdit> edits, String failureReason) {
            this.valid = valid;
            this.edits = edits;
            this.failureReason = failureReason;
        }

        public static MultiParseResult ok(List<ParsedFileEdit> edits) {
            return new MultiParseResult(true, edits, "");
        }

        public static MultiParseResult fail(String reason) {
            return new MultiParseResult(false, new ArrayList<>(), reason);
        }
    }

    private MultiFileOutputParser() {
    }

    public static MultiParseResult parseAll(String rawResponse) {
        if (rawResponse == null || rawResponse.trim().isEmpty()) {
            return MultiParseResult.fail("Empty AI response.");
        }

        List<ParsedFileEdit> edits = new ArrayList<>();
        Matcher matcher = BLOCK_PATTERN.matcher(rawResponse);
        while (matcher.find()) {
            String block = matcher.group(1);
            StrictOutputParser.ParseResult one = StrictOutputParser.parseAndValidate(block);
            if (!one.valid) {
                return MultiParseResult.fail(one.failureReason);
            }
            edits.add(new ParsedFileEdit(one.path, one.code, one.summary));
        }

        if (edits.isEmpty()) {
            StrictOutputParser.ParseResult fallback = StrictOutputParser.parseAndValidate(rawResponse);
            if (!fallback.valid) {
                return MultiParseResult.fail(fallback.failureReason);
            }
            edits.add(new ParsedFileEdit(fallback.path, fallback.code, fallback.summary));
        }

        return MultiParseResult.ok(edits);
    }
}
