package com.donzyx.ide.features.agent

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens

@Composable
fun TaskChecklistCard(
    title: String,
    steps: List<String>,
    activeStepIndex: Int,
    failed: Boolean = false,
    completed: Boolean = false,
    statusDetail: String = "",
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    DonzyxCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = when {
            failed -> c.error.copy(alpha = 0.5f)
            completed -> c.success.copy(alpha = 0.45f)
            else -> c.accent.copy(alpha = 0.4f)
        },
        contentPadding = PaddingValues(DonzyxSpacing.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                failed -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = c.error, modifier = Modifier.size(16.dp))
                completed -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(16.dp))
                else -> CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = c.accent)
            }
            Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, modifier = Modifier.weight(1f))
            if (statusDetail.isNotBlank()) {
                DonzyxBadge(
                    statusDetail,
                    color = if (failed) c.error else if (completed) c.success else c.info
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEachIndexed { idx, label ->
                val isDone = completed || (!failed && idx < activeStepIndex) || (failed && idx < activeStepIndex)
                val isActive = !completed && !failed && idx == activeStepIndex
                val isFail = failed && idx == activeStepIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        isFail -> Icon(Icons.Rounded.ErrorOutline, contentDescription = "Failed", tint = c.error, modifier = Modifier.size(15.dp))
                        isDone -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", tint = c.success, modifier = Modifier.size(15.dp))
                        isActive -> CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = c.accent)
                        else -> Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = "Pending", tint = c.textMuted, modifier = Modifier.size(15.dp))
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            isFail -> c.error
                            isActive -> c.textPrimary
                            isDone -> c.textSecondary
                            else -> c.textMuted
                        },
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

private sealed interface OutputBlock {
    data class Thinking(val text: String, val inProgress: Boolean) : OutputBlock
    data class Summary(val text: String) : OutputBlock
    data class CodeCard(val label: String, val code: String, val isFileEdit: Boolean) : OutputBlock
    data class TextBlock(val text: String) : OutputBlock
}

private fun parseOutputBlocks(raw: String, externalThinking: String = ""): List<OutputBlock> {
    val blocks = mutableListOf<OutputBlock>()
    var working = raw

    // Handle live streaming unclosed <thinking> or <think> block gracefully
    val openMatch = Regex("""<(thinking|think)>""", RegexOption.IGNORE_CASE).find(working)
    if (openMatch != null) {
        val tagName = openMatch.groupValues[1]
        val closeRegex = Regex("""</$tagName>""", RegexOption.IGNORE_CASE)
        if (!closeRegex.containsMatchIn(working.substring(openMatch.range.last + 1))) {
            val before = working.substring(0, openMatch.range.first).trim()
            if (before.isNotEmpty()) blocks.add(OutputBlock.TextBlock(before))
            val partialThink = working.substring(openMatch.range.last + 1).trim()
            blocks.add(OutputBlock.Thinking(partialThink, inProgress = true))
            return blocks
        }
    }

    val tokenRegex = Regex(
        """<(?:thinking|think)>([\s\S]*?)</(?:thinking|think)>|<file_edit\s+path=["']([^"']+)["']\s*>([\s\S]*?)</file_edit>|<summary>([\s\S]*?)</summary>|```([a-zA-Z0-9_+.-]*)\r?\n([\s\S]*?)```""",
        RegexOption.IGNORE_CASE
    )
    var hasInlineThinking = false
    var cursor = 0
    for (match in tokenRegex.findAll(working)) {
        if (match.range.first > cursor) {
            val plain = working.substring(cursor, match.range.first).trim()
            if (plain.isNotEmpty()) blocks.add(OutputBlock.TextBlock(plain))
        }
        when {
            match.groups[1] != null -> {
                val t = match.groupValues[1].trim()
                if (t.isNotEmpty()) {
                    hasInlineThinking = true
                    blocks.add(OutputBlock.Thinking(t, inProgress = false))
                }
            }
            match.groups[2] != null -> {
                val path = match.groupValues[2].trim()
                val code = match.groupValues[3]
                    .replace(Regex("""^\s*```[a-zA-Z0-9_+.-]*\s*\r?\n"""), "")
                    .replace(Regex("""\r?\n\s*```\s*$"""), "")
                    .trim()
                blocks.add(OutputBlock.CodeCard(path, code, isFileEdit = true))
            }
            match.groups[4] != null -> {
                val s = match.groupValues[4].trim()
                if (s.isNotEmpty()) blocks.add(OutputBlock.Summary(s))
            }
            else -> {
                val lang = match.groupValues[5].ifBlank { "code" }
                val code = match.groupValues[6].trim()
                blocks.add(OutputBlock.CodeCard(lang, code, isFileEdit = false))
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < working.length) {
        val tail = working.substring(cursor).trim()
        if (tail.isNotEmpty()) blocks.add(OutputBlock.TextBlock(tail))
    }

    if (!hasInlineThinking && externalThinking.isNotBlank()) {
        blocks.add(0, OutputBlock.Thinking(externalThinking.trim(), inProgress = false))
    }

    return if (blocks.isEmpty() && raw.isNotBlank()) listOf(OutputBlock.TextBlock(raw.trim())) else blocks
}

@Composable
fun FormattedAiMessage(
    rawContent: String,
    onToast: (String, Boolean) -> Unit,
    externalThinking: String = "",
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    val context = LocalContext.current
    val blocks = remember(rawContent, externalThinking) { parseOutputBlocks(rawContent, externalThinking) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            when (block) {
                is OutputBlock.Thinking -> {
                    var expanded by remember(block.inProgress) { mutableStateOf(block.inProgress) }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = c.surfaceElevated.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, c.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expanded = !expanded }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                if (block.inProgress) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = c.accent)
                                } else {
                                    Icon(Icons.Rounded.Psychology, contentDescription = null, tint = c.info, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = if (block.inProgress) "Deep Thinking..." else "Deep Thinking Process",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (block.inProgress) c.accent else c.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (expanded) "Collapse" else "Expand",
                                    tint = c.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            AnimatedVisibility(visible = expanded && block.text.isNotBlank()) {
                                Text(
                                    text = block.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textSecondary,
                                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                                )
                            }
                        }
                    }
                }
                is OutputBlock.Summary -> {
                    Surface(
                        shape = RoundedCornerShape(DonzyxRadii.sm),
                        color = c.success.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, c.success.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Summary", style = MaterialTheme.typography.labelSmall, color = c.success, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(block.text, style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
                        }
                    }
                }
                is OutputBlock.CodeCard -> {
                    val codeLines = remember(block.code) { block.code.lines() }
                    val lineCount = codeLines.size
                    var expanded by remember(block.label, lineCount) { mutableStateOf(false) }
                    val shownLines = if (expanded || lineCount <= 45) codeLines else codeLines.take(45)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0F172A),
                        border = BorderStroke(1.dp, Color(0xFF243247)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF1A2538))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = Color(0xFF93C5FD),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${block.label} • $lineCount line${if (lineCount == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFFF1F5F9),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText(block.label, block.code))
                                        onToast("Copied ${block.label}", false)
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code", tint = Color(0xFFCBD5E1), modifier = Modifier.size(15.dp))
                                }
                                if (lineCount > 45) {
                                    IconButton(
                                        onClick = { expanded = !expanded },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.OpenInFull, contentDescription = if (expanded) "Collapse" else "Expand", tint = Color(0xFFCBD5E1), modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(vertical = 10.dp, horizontal = 8.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier.padding(end = 10.dp)
                                ) {
                                    shownLines.forEachIndexed { idx, _ ->
                                        Text(
                                            text = "${idx + 1}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            lineHeight = 17.sp,
                                            color = Color(0xFF64748B)
                                        )
                                    }
                                }
                                Column {
                                    shownLines.forEach { line ->
                                        Text(
                                            text = highlightCodeLine(line),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            lineHeight = 17.sp
                                        )
                                    }
                                }
                            }
                            if (!expanded && lineCount > 45) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF162033))
                                        .clickable { expanded = true }
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Showing 45 of $lineCount lines — tap to show all",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF93C5FD)
                                    )
                                }
                            }
                        }
                    }
                }
                is OutputBlock.TextBlock -> {
                    val lines = remember(block.text) { block.text.lines() }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        lines.forEach { line ->
                            val trimmed = line.trim()
                            when {
                                trimmed.isEmpty() -> Spacer(Modifier.height(4.dp))
                                trimmed.startsWith("### ") -> Text(
                                    trimmed.removePrefix("### "),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = c.info
                                )
                                trimmed.startsWith("## ") -> Text(
                                    trimmed.removePrefix("## "),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = c.accent
                                )
                                trimmed.startsWith("# ") -> Text(
                                    trimmed.removePrefix("# "),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = c.textPrimary
                                )
                                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text("•", color = c.accent, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        renderInlineBold(trimmed.substring(2), c.textPrimary),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                trimmed.startsWith("---") -> Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .height(1.dp)
                                        .clip(RoundedCornerShape(1.dp))
                                        .background(c.borderSubtle)
                                )
                                else -> Text(
                                    renderInlineBold(trimmed, c.textPrimary),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun highlightCodeLine(line: String) = buildAnnotatedString {
    val trimmed = line.trimStart()
    when {
        trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("/*") || trimmed.startsWith("*") -> {
            withStyle(SpanStyle(color = Color(0xFF6B8A7A))) { append(line) }
        }
        else -> {
            val pattern = Regex("""("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|</?[a-zA-Z0-9_:-]+|\b(if|else|return|function|fun|val|var|class|interface|import|package|public|private|require_once|include|const|let|def|for|while|try|catch|new|async|await|echo|true|false|null)\b)""")
            var cursor = 0
            for (m in pattern.findAll(line)) {
                if (m.range.first > cursor) {
                    withStyle(SpanStyle(color = Color(0xFFE2E8F0))) { append(line.substring(cursor, m.range.first)) }
                }
                val tok = m.value
                val color = when {
                    tok.startsWith("\"") || tok.startsWith("'") -> Color(0xFFFDE68A)
                    tok.startsWith("<") -> Color(0xFF7DD3FC)
                    else -> Color(0xFFC084FC)
                }
                withStyle(SpanStyle(color = color)) { append(tok) }
                cursor = m.range.last + 1
            }
            if (cursor < line.length) {
                withStyle(SpanStyle(color = Color(0xFFE2E8F0))) { append(line.substring(cursor)) }
            }
        }
    }
}

private fun renderInlineBold(text: String, baseColor: Color) = buildAnnotatedString {
    val parts = text.split("**")
    parts.forEachIndexed { idx, part ->
        if (idx % 2 == 1) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = baseColor)) { append(part) }
        } else {
            withStyle(SpanStyle(color = baseColor)) { append(part) }
        }
    }
}

/**
 * Interactive collapsible workspace folder tree rendered inside AI Chat so users can inspect
 * the exact project structure, tap a file to insert @path, or open it directly in the editor.
 */
@Composable
fun WorkspaceFolderTreePanel(
    projectName: String,
    filePaths: List<String>,
    onInsertMention: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    val sorted = remember(filePaths) {
        filePaths.map { it.replace('\\', '/').trimStart('/') }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedWith(compareBy<String> { it.count { ch -> ch == '/' } }.thenBy { it.lowercase() })
    }
    val expandedDirs = remember(projectName) { mutableStateOf(setOf("")) }

    val folders = remember(sorted) {
        val set = LinkedHashSet<String>()
        sorted.forEach { path ->
            val segs = path.split('/')
            for (i in 1 until segs.size) {
                set.add(segs.take(i).joinToString("/"))
            }
        }
        set.toList().sorted()
    }

    val visibleRows = remember(sorted, folders, expandedDirs.value) {
        val out = mutableListOf<Triple<String, String, Boolean>>() // (fullPath, displayName, isDir)
        val seen = HashSet<String>()
        val items = mutableListOf<Pair<String, Boolean>>()
        folders.forEach { items.add(it to true) }
        sorted.forEach { items.add(it to false) }
        items.sortWith(compareBy<Pair<String, Boolean>> { it.first.lowercase() })

        for ((path, isDir) in items) {
            if (!seen.add(path)) continue
            val parent = if (path.contains('/')) path.substringBeforeLast('/') else ""
            if (parent.isNotEmpty() && parent !in expandedDirs.value) continue
            val name = path.substringAfterLast('/')
            out.add(Triple(path, name, isDir))
        }
        out
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.borderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                Text(
                    text = "$projectName/  (${sorted.size} files)",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    fontFamily = FontFamily.Monospace,
                    color = c.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                if (folders.isNotEmpty()) {
                    Text(
                        text = if (expandedDirs.value.size > 1) "Collapse" else "Expand All",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accent,
                        modifier = Modifier.clickable {
                            expandedDirs.value = if (expandedDirs.value.size > 1) setOf("")
                            else (folders + "").toSet()
                        }
                    )
                }
            }
            if (sorted.isEmpty()) {
                Text(
                    text = "Folder is empty — ask Donzyx AI to generate starter files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    visibleRows.take(60).forEach { (fullPath, label, isDir) ->
                        val depth = fullPath.count { it == '/' }
                        val isOpen = fullPath in expandedDirs.value
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (isDir) {
                                        expandedDirs.value = if (isOpen) expandedDirs.value - fullPath
                                        else expandedDirs.value + fullPath
                                    } else {
                                        onInsertMention(fullPath)
                                    }
                                }
                                .padding(start = (depth * 14 + 4).dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                        ) {
                            Text(
                                text = if (isDir) { if (isOpen) "▾" else "▸" } else "·",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isDir) c.accent else c.textMuted
                            )
                            Text(
                                text = if (isDir) "$label/" else label,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isDir) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isDir) c.textPrimary else c.textSecondary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1
                            )
                            if (!isDir) {
                                Text(
                                    text = "Open",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.info,
                                    modifier = Modifier
                                        .clickable { onOpenFile(fullPath) }
                                        .padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                    if (visibleRows.size > 60) {
                        Text(
                            text = "...and ${visibleRows.size - 60} more entries",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textMuted,
                            modifier = Modifier.padding(start = 6.dp, top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Antigravity-style compact summary card listing files created or modified by an assistant turn.
 */
@Composable
fun AntigravityFileChangesCard(
    filePaths: List<String>,
    onOpenFile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    if (filePaths.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.success.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(15.dp))
                Text(
                    text = "Updated ${filePaths.size} file${if (filePaths.size == 1) "" else "s"} in workspace",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = c.textPrimary
                )
            }
            filePaths.forEach { rel ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.surfaceElevated.copy(alpha = 0.7f))
                        .clickable { onOpenFile(rel) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, tint = c.info, modifier = Modifier.size(14.dp))
                    Text(
                        text = rel,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = c.accent
                    )
                }
            }
        }
    }
}
