package com.donzyx.ide.features.editor

import android.os.Bundle
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/**
 * Lightweight, fast, zero-dependency syntax highlighter for Sora Editor 0.23.4
 * supporting Python, C/C++, Web (HTML/CSS/JS/PHP), Kotlin/Java, JSON, XML, and Bash.
 * Works cleanly with both Light and Dark/OLED EditorColorSchemes.
 */
class DonzyxSyntaxLanguage(private val extension: String) : EmptyLanguage() {

    private val analyzer = RegexAnalyzeManager(extension.lowercase())

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    private class RegexAnalyzeManager(private val ext: String) : SimpleAnalyzeManager<Void?>() {
        private val keywords: Set<String> = when (ext) {
            "py" -> setOf(
                "def", "class", "import", "from", "as", "return", "if", "elif", "else",
                "for", "while", "break", "continue", "pass", "try", "except", "finally",
                "with", "lambda", "yield", "async", "await", "and", "or", "not", "in",
                "is", "True", "False", "None", "raise", "global", "nonlocal"
            )
            "cpp", "cc", "cxx", "c", "h", "hpp" -> setOf(
                "int", "long", "short", "char", "float", "double", "bool", "void", "auto",
                "const", "constexpr", "static", "extern", "struct", "class", "public",
                "private", "protected", "virtual", "override", "return", "if", "else",
                "for", "while", "do", "switch", "case", "break", "continue", "namespace",
                "using", "template", "typename", "new", "delete", "nullptr", "true", "false",
                "include", "define", "std", "sizeof", "try", "catch", "throw"
            )
            "kt", "java" -> setOf(
                "package", "import", "class", "interface", "object", "fun", "val", "var",
                "public", "private", "protected", "internal", "override", "open", "abstract",
                "data", "sealed", "enum", "companion", "return", "if", "else", "when", "for",
                "while", "do", "break", "continue", "try", "catch", "finally", "throw",
                "null", "true", "false", "this", "super", "void", "new", "static", "final",
                "suspend", "extends", "implements"
            )
            "php" -> setOf(
                "php", "echo", "print", "function", "class", "public", "private", "protected",
                "return", "if", "elseif", "else", "foreach", "for", "while", "switch", "case",
                "break", "continue", "try", "catch", "finally", "new", "require", "require_once",
                "include", "include_once", "true", "false", "null", "array", "use", "namespace"
            )
            "js", "mjs", "ts", "tsx", "jsx" -> setOf(
                "function", "const", "let", "var", "return", "if", "else", "for", "while",
                "do", "switch", "case", "break", "continue", "try", "catch", "finally",
                "throw", "new", "class", "extends", "import", "export", "default", "from",
                "async", "await", "true", "false", "null", "undefined", "this", "typeof"
            )
            "sh", "bash" -> setOf(
                "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while",
                "case", "esac", "function", "return", "exit", "export", "local", "echo",
                "source", "set", "true", "false"
            )
            else -> emptySet()
        }

        private val isHashComment = ext in setOf("py", "sh", "bash", "yml", "yaml", "toml")
        private val isMarkup = ext in setOf("html", "htm", "xml", "svg", "php")
        private val isCss = ext == "css"

        override fun analyze(text: StringBuilder, delegate: Delegate<Void?>): Styles {
            val styles = Styles()
            val spansBuilder = MappedSpans.Builder()
            val source = text.toString()
            val lines = source.split('\n')

            val kwStyle = TextStyle.makeStyle(EditorColorScheme.KEYWORD, true)
            val strStyle = TextStyle.makeStyle(EditorColorScheme.LITERAL)
            val numStyle = TextStyle.makeStyle(EditorColorScheme.IDENTIFIER_VAR)
            val cmtStyle = TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false)
            val fnStyle = TextStyle.makeStyle(EditorColorScheme.FUNCTION_NAME)
            val opStyle = TextStyle.makeStyle(EditorColorScheme.OPERATOR)
            val annStyle = TextStyle.makeStyle(EditorColorScheme.ANNOTATION)
            val normStyle = TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)

            var inBlockComment = false

            for (lineIdx in lines.indices) {
                if (delegate.isCancelled) break
                val line = lines[lineIdx]
                val len = line.length
                var col = 0

                while (col < len) {
                    if (inBlockComment) {
                        val end = line.indexOf("*/", col)
                        if (end >= 0) {
                            spansBuilder.addIfNeeded(lineIdx, col, cmtStyle)
                            col = end + 2
                            inBlockComment = false
                        } else {
                            spansBuilder.addIfNeeded(lineIdx, col, cmtStyle)
                            col = len
                        }
                        continue
                    }

                    val ch = line[col]
                    when {
                        // C-style line comment //
                        ch == '/' && col + 1 < len && line[col + 1] == '/' && ext != "py" -> {
                            spansBuilder.addIfNeeded(lineIdx, col, cmtStyle)
                            col = len
                        }
                        // Block comment /* ... */
                        ch == '/' && col + 1 < len && line[col + 1] == '*' -> {
                            spansBuilder.addIfNeeded(lineIdx, col, cmtStyle)
                            val end = line.indexOf("*/", col + 2)
                            if (end >= 0) {
                                col = end + 2
                            } else {
                                inBlockComment = true
                                col = len
                            }
                        }
                        // Hash comment # (Python/Bash/YAML) or C++ preprocessor #include
                        ch == '#' && isHashComment -> {
                            spansBuilder.addIfNeeded(lineIdx, col, cmtStyle)
                            col = len
                        }
                        ch == '#' && ext in setOf("cpp", "cc", "cxx", "c", "h", "hpp") -> {
                            spansBuilder.addIfNeeded(lineIdx, col, annStyle)
                            col++
                            while (col < len && (line[col].isLetterOrDigit() || line[col] == '_')) col++
                        }
                        // Annotations @Override / decorators
                        ch == '@' -> {
                            spansBuilder.addIfNeeded(lineIdx, col, annStyle)
                            col++
                            while (col < len && (line[col].isLetterOrDigit() || line[col] == '_' || line[col] == '.')) col++
                        }
                        // HTML/XML tags
                        ch == '<' && isMarkup && col + 1 < len && (line[col + 1].isLetter() || line[col + 1] == '/' || line[col + 1] == '!') -> {
                            spansBuilder.addIfNeeded(lineIdx, col, if (line[col + 1] == '!') cmtStyle else kwStyle)
                            val close = line.indexOf('>', col + 1)
                            col = if (close >= 0) close + 1 else len
                        }
                        // Strings "..." or '...' or `...`
                        ch == '"' || ch == '\'' || ch == '`' -> {
                            spansBuilder.addIfNeeded(lineIdx, col, strStyle)
                            val quote = ch
                            col++
                            while (col < len) {
                                val cur = line[col]
                                if (cur == '\\' && col + 1 < len) {
                                    col += 2
                                    continue
                                }
                                col++
                                if (cur == quote) break
                            }
                        }
                        // Numbers
                        ch.isDigit() -> {
                            spansBuilder.addIfNeeded(lineIdx, col, numStyle)
                            col++
                            while (col < len && (line[col].isLetterOrDigit() || line[col] == '.' || line[col] == '_')) col++
                        }
                        // Identifiers / keywords / function calls
                        ch.isLetter() || ch == '_' || (ch == '$' && ext == "php") -> {
                            val start = col
                            col++
                            while (col < len && (line[col].isLetterOrDigit() || line[col] == '_' || line[col] == '-')) col++
                            val word = line.substring(start, col)
                            val nextNonSpace = line.drop(col).firstOrNull { !it.isWhitespace() }
                            val style = when {
                                word in keywords -> kwStyle
                                isCss && nextNonSpace == ':' -> annStyle
                                nextNonSpace == '(' -> fnStyle
                                else -> normStyle
                            }
                            spansBuilder.addIfNeeded(lineIdx, start, style)
                        }
                        // Operators / punctuation
                        ch in "+-*/%=<>!&|^~?:;,.{}()[]" -> {
                            spansBuilder.addIfNeeded(lineIdx, col, opStyle)
                            col++
                        }
                        else -> {
                            spansBuilder.addIfNeeded(lineIdx, col, normStyle)
                            col++
                        }
                    }
                }
            }

            spansBuilder.addNormalIfNull()
            spansBuilder.determine(lines.size)
            styles.spans = spansBuilder.build()
            return styles
        }
    }

    override fun getInterruptionLevel(): Int = INTERRUPTION_LEVEL_STRONG
}
