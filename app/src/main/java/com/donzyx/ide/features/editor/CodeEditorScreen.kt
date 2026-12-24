package com.donzyx.ide.features.editor

import android.graphics.Typeface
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.security.PathSandbox
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxBadge
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.core.ui.theme.StackColors
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Multi-stack code editor powered by Sora Editor (io.github.Rosemoe.sora-editor:editor)
 * matching References (15) Web, (16) Python, and (17) C++.
 */
@Composable
fun CodeEditorScreen(
    projectId: String,
    initialFile: String,
    onBack: () -> Unit,
    onOpenExplorer: (String) -> Unit,
    onRunStack: (ProjectEntity, String) -> Unit,
    onAskAi: () -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())
    val project = remember(projectId, allProjects, settings.activeProjectId) {
        allProjects.firstOrNull { it.id == projectId }
            ?: allProjects.firstOrNull { it.id == settings.activeProjectId }
            ?: allProjects.firstOrNull()
    }
    val rootDir = remember(project) { project?.let { File(it.rootPath) } ?: container.projectStorageManager.rootProjectsDir }

    val openTabs = remember { mutableStateListOf<String>() }
    var activeTab by remember { mutableStateOf("") }
    var dirty by remember { mutableStateOf(false) }
    var showFindDialog by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var showAiCard by remember { mutableStateOf(false) }

    val editorRef = remember { mutableStateOf<CodeEditor?>(null) }

    // Seed initial tab
    LaunchedEffect(project, initialFile) {
        val targetRel = initialFile.ifBlank { project?.entryFile.orEmpty() }
        if (targetRel.isNotBlank() && targetRel !in openTabs) {
            openTabs.add(targetRel)
        }
        if (activeTab.isEmpty() && openTabs.isNotEmpty()) {
            activeTab = openTabs.first()
        }
    }

    // Load file + apply matching syntax highlighter into Sora Editor on tab switch
    LaunchedEffect(activeTab, rootDir) {
        val editor = editorRef.value ?: return@LaunchedEffect
        if (activeTab.isBlank()) return@LaunchedEffect
        val text = withContext(Dispatchers.IO) {
            runCatching {
                val f = PathSandbox.resolveSafe(rootDir, activeTab)
                if (f.exists() && f.isFile) f.readText(Charsets.UTF_8) else ""
            }.getOrDefault("")
        }
        editor.setEditorLanguage(DonzyxSyntaxLanguage(activeTab.substringAfterLast('.', "")))
        editor.setText(text)
        dirty = false
    }

    DisposableEffect(Unit) {
        onDispose {
            editorRef.value?.release()
            editorRef.value = null
        }
    }

    fun saveCurrent() {
        val editor = editorRef.value ?: return
        if (activeTab.isBlank()) return
        val content = editor.text.toString()
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val f = PathSandbox.resolveSafe(rootDir, activeTab)
                    f.parentFile?.mkdirs()
                    f.writeText(content, Charsets.UTF_8)
                }
            }
            if (res.isSuccess) {
                dirty = false
                onToast("Saved $activeTab", false)
            } else {
                onToast("Save failed: ${res.exceptionOrNull()?.message}", true)
            }
        }
    }

    val stack = project?.stack ?: when (activeTab.substringAfterLast('.', "").lowercase()) {
        "py" -> "PYTHON"
        "cpp", "h", "hpp", "c" -> "CPP"
        "kt", "java", "xml", "gradle" -> "APK"
        else -> "WEB"
    }
    val stackColor = StackColors.colorFor(stack)
    val badgeLabel = when (stack) {
        "PYTHON" -> "Python 3.11"
        "CPP" -> project?.cppStandard ?: "C++20"
        "APK" -> "Android APK"
        else -> "Full Web"
    }
    val symbolKeys = when (stack) {
        "PYTHON" -> listOf("def ", "import ", ":", "    ", "(", ")", "[]", "return ", "print()")
        "CPP" -> listOf("#include ", "std::", "cout", "vector", ";", "<<", "&&", "{}", "()")
        else -> listOf("<>", "{}", "[]", "()", "\"\"", ";", "$", "    ", "=>")
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = (activeTab.substringAfterLast('/').ifEmpty { "No File Open" }) + if (dirty) " •" else "",
            subtitle = "${project?.name ?: "Workspace"}  [$badgeLabel]",
            onBack = onBack,
            actions = {
                IconButton(onClick = { editorRef.value?.undo() }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", tint = c.textSecondary)
                }
                IconButton(onClick = { editorRef.value?.redo() }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo", tint = c.textSecondary)
                }
                IconButton(onClick = { showFindDialog = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = "Find & Replace", tint = c.textSecondary)
                }
                IconButton(onClick = { saveCurrent() }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Save, contentDescription = "Save", tint = if (dirty) c.warning else c.textPrimary)
                }
                IconButton(onClick = { showAiCard = !showAiCard }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI Suggest", tint = c.accent)
                }
                IconButton(
                    onClick = {
                        saveCurrent()
                        project?.let { onRunStack(it, activeTab) } ?: onToast("Create or select a project first", true)
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Run", tint = c.success)
                }
            }
        )

        // Multi-tab bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            openTabs.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .clickable { activeTab = tab }
                        .background(if (selected) c.background else Color.Transparent)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            tab.substringAfterLast('/'),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) c.textPrimary else c.textSecondary
                        )
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close tab",
                            tint = c.textMuted,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable {
                                    openTabs.remove(tab)
                                    if (activeTab == tab) activeTab = openTabs.lastOrNull().orEmpty()
                                }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (selected) c.accent else Color.Transparent)
                    )
                }
            }
            IconButton(
                onClick = { project?.let { onOpenExplorer(it.id) } ?: onOpenExplorer("active") },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Rounded.Folder, contentDescription = "Open File", tint = c.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        HorizontalDivider(color = c.borderSubtle)

        // Real Sora CodeEditor view
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    CodeEditor(ctx).apply {
                        typefaceText = Typeface.MONOSPACE
                        setTextSize(settings.fontSizePt.toFloat())
                        setLineNumberEnabled(settings.showLineNumbers)
                        isWordwrap = false
                        setLineSpacing(0f, settings.lineSpacing)
                        colorScheme = buildSoraScheme(c)
                        subscribeAlways(ContentChangeEvent::class.java) {
                            dirty = true
                        }
                        editorRef.value = this
                    }
                },
                update = { ed ->
                    ed.setTextSize(settings.fontSizePt.toFloat())
                    ed.setLineNumberEnabled(settings.showLineNumbers)
                    ed.setLineSpacing(0f, settings.lineSpacing)
                    ed.colorScheme = buildSoraScheme(c)
                }
            )

            // Optional AI inline assistant card
            androidx.compose.animation.AnimatedVisibility(
                visible = showAiCard,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(DonzyxSpacing.md)
            ) {
                DonzyxCard(
                    highlighted = true,
                    backgroundColor = c.surface.copy(alpha = 0.96f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                        Text("Donzyx AI Assistant", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                        Spacer(Modifier.weight(1f))
                        DonzyxBadge(badgeLabel, color = stackColor)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open AI Chat with ${activeTab.substringAfterLast('/')} context to generate edits, explain errors, or produce a unified diff.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary
                    )
                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
                        DonzyxButton("Ask Donzyx AI", onClick = { showAiCard = false; onAskAi() })
                        DonzyxButton("Dismiss", variant = ButtonVariant.Secondary, onClick = { showAiCard = false })
                    }
                }
            }
        }

        // Stack-specific status strip for C++ mode (matching Reference 17)
        if (stack == "CPP") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.surface)
                    .padding(horizontal = DonzyxSpacing.md, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${project?.buildSystem ?: "CMake"} • ${project?.cppStandard ?: "C++20"}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.weight(1f))
                DonzyxButton(
                    text = "Compile & Run",
                    onClick = { saveCurrent(); project?.let { onRunStack(it, activeTab) } },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Bottom symbol bar matching References (15)-(17)
        HorizontalDivider(color = c.borderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            symbolKeys.forEach { sym ->
                Surface(
                    shape = RoundedCornerShape(DonzyxRadii.sm),
                    color = c.surfaceElevated,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.clickable {
                        editorRef.value?.insertText(sym, sym.length)
                    }
                ) {
                    Text(
                        text = if (sym == "    ") "TAB" else sym.trim(),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(DonzyxRadii.sm),
                color = c.accentSoft,
                border = BorderStroke(1.dp, c.accent.copy(alpha = 0.5f)),
                modifier = Modifier.clickable { showAiCard = !showAiCard }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("AI", style = MaterialTheme.typography.labelMedium, color = c.accent)
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.accent, modifier = Modifier.size(14.dp))
                }
            }
        }
    }

    if (showFindDialog) {
        AlertDialog(
            onDismissRequest = { showFindDialog = false },
            title = { Text("Find & Replace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DonzyxTextField(value = findQuery, onValueChange = { findQuery = it }, label = "Find")
                    DonzyxTextField(value = replaceText, onValueChange = { replaceText = it }, label = "Replace with")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showFindDialog = false
                    val ed = editorRef.value ?: return@TextButton
                    if (findQuery.isNotEmpty()) {
                        val updated = ed.text.toString().replace(findQuery, replaceText)
                        ed.setText(updated)
                        dirty = true
                        onToast("Replaced occurrences of \"$findQuery\"", false)
                    }
                }) { Text("Replace All") }
            },
            dismissButton = { TextButton(onClick = { showFindDialog = false }) { Text("Close") } }
        )
    }
}

private fun buildSoraScheme(c: com.donzyx.ide.core.ui.theme.DonzyxColorPalette): EditorColorScheme =
    EditorColorScheme().apply {
        if (c.isDark) {
            val bg = c.background.toArgb()
            val gutter = c.surface.toArgb()
            setColor(EditorColorScheme.WHOLE_BACKGROUND, bg)
            setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, gutter)
            setColor(EditorColorScheme.LINE_NUMBER, Color(0xFF64748B).toArgb())
            setColor(EditorColorScheme.LINE_NUMBER_CURRENT, c.accent.toArgb())
            setColor(EditorColorScheme.LINE_DIVIDER, Color(0xFF1E293B).toArgb())
            setColor(EditorColorScheme.CURRENT_LINE, Color(0xFF1E293B).copy(alpha = 0.55f).toArgb())
            setColor(EditorColorScheme.TEXT_NORMAL, Color(0xFFE2E8F0).toArgb())
            setColor(EditorColorScheme.KEYWORD, Color(0xFFC084FC).toArgb())
            setColor(EditorColorScheme.LITERAL, Color(0xFF4ADE80).toArgb())
            setColor(EditorColorScheme.IDENTIFIER_VAR, Color(0xFFFBBF24).toArgb())
            setColor(EditorColorScheme.COMMENT, Color(0xFF64748B).toArgb())
            setColor(EditorColorScheme.FUNCTION_NAME, Color(0xFF38BDF8).toArgb())
            setColor(EditorColorScheme.OPERATOR, Color(0xFFFB7185).toArgb())
            setColor(EditorColorScheme.ANNOTATION, Color(0xFF22D3EE).toArgb())
            setColor(EditorColorScheme.IDENTIFIER_NAME, Color(0xFFE2E8F0).toArgb())
            setColor(EditorColorScheme.SELECTION_INSERT, c.accent.toArgb())
            setColor(EditorColorScheme.SELECTION_HANDLE, c.accent.toArgb())
            setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, c.accent.copy(alpha = 0.35f).toArgb())
        } else {
            // Crisp high-contrast Light Mode palette (no dark-on-dark invisible code!)
            setColor(EditorColorScheme.WHOLE_BACKGROUND, Color(0xFFFFFFFF).toArgb())
            setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, Color(0xFFF8FAFC).toArgb())
            setColor(EditorColorScheme.LINE_NUMBER, Color(0xFF64748B).toArgb())
            setColor(EditorColorScheme.LINE_NUMBER_CURRENT, c.accent.toArgb())
            setColor(EditorColorScheme.LINE_DIVIDER, Color(0xFFE2E8F0).toArgb())
            setColor(EditorColorScheme.CURRENT_LINE, Color(0xFFEEF2FF).toArgb())
            setColor(EditorColorScheme.TEXT_NORMAL, Color(0xFF0F172A).toArgb())
            setColor(EditorColorScheme.KEYWORD, Color(0xFF7C3AED).toArgb())
            setColor(EditorColorScheme.LITERAL, Color(0xFF047857).toArgb())
            setColor(EditorColorScheme.IDENTIFIER_VAR, Color(0xFFB45309).toArgb())
            setColor(EditorColorScheme.COMMENT, Color(0xFF64748B).toArgb())
            setColor(EditorColorScheme.FUNCTION_NAME, Color(0xFF0369A1).toArgb())
            setColor(EditorColorScheme.OPERATOR, Color(0xFFDC2626).toArgb())
            setColor(EditorColorScheme.ANNOTATION, Color(0xFF0E7490).toArgb())
            setColor(EditorColorScheme.IDENTIFIER_NAME, Color(0xFF0F172A).toArgb())
            setColor(EditorColorScheme.SELECTION_INSERT, c.accent.toArgb())
            setColor(EditorColorScheme.SELECTION_HANDLE, c.accent.toArgb())
            setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, c.accent.copy(alpha = 0.22f).toArgb())
        }
    }
