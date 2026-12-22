package com.donzyx.ide.core.security

/**
 * Strips API keys, OAuth tokens, bearer credentials, Git PATs, and key-value secrets
 * before any text is written to logs, crash dumps, or UI toasts.
 */
object SecretRedactor {
    private val patterns = listOf(
        // OpenAI / OpenRouter / Groq / Anthropic / GitHub / Google API keys
        Regex("""sk-[A-Za-z0-9_\-]{12,}"""),
        Regex("""sk-ant-[A-Za-z0-9_\-]{12,}"""),
        Regex("""sk-or-v1-[A-Za-z0-9]{16,}"""),
        Regex("""gsk_[A-Za-z0-9]{16,}"""),
        Regex("""csk-[A-Za-z0-9_\-]{12,}"""),
        Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""gh[pousr]_[A-Za-z0-9]{16,}"""),
        Regex("""github_pat_[A-Za-z0-9_]{20,}"""),
        Regex("""glpat-[A-Za-z0-9_\-]{16,}"""),
        // Bearer / Authorization headers
        Regex("""(?i)(Bearer\s+)[A-Za-z0-9._\-+/=]{8,}"""),
        // JSON or query secrets
        Regex("""(?i)("?(?:api[_-]?key|token|secret|password|authorization|pat|client_secret)"?\s*[:=]\s*"?)([A-Za-z0-9._\-+/=]{8,})("?)""")
    )

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var result = input
        for (pattern in patterns) {
            result = when {
                pattern.pattern.startsWith("(?i)(Bearer") ->
                    pattern.replace(result) { "${it.groupValues[1]}[REDACTED]" }
                pattern.pattern.startsWith("(?i)(\"?(?:api") ->
                    pattern.replace(result) { "${it.groupValues[1]}[REDACTED]${it.groupValues[3]}" }
                else -> pattern.replace(result, "[REDACTED]")
            }
        }
        return result
    }
}
