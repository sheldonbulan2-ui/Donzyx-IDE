package com.donzyx.ide.features.explorer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.donzyx.ide.LocalAppContainer
import com.donzyx.ide.core.data.database.ProjectEntity
import com.donzyx.ide.core.ui.components.ButtonVariant
import com.donzyx.ide.core.ui.components.DonzyxButton
import com.donzyx.ide.core.ui.components.DonzyxCard
import com.donzyx.ide.core.ui.components.DonzyxEmptyState
import com.donzyx.ide.core.ui.components.DonzyxTextField
import com.donzyx.ide.core.ui.components.DonzyxTopBar
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens
import com.donzyx.ide.core.ui.theme.StackColors
import com.donzyx.ide.engine.explorer.FileWorkspaceManager
import com.donzyx.ide.engine.explorer.WorkspaceEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FileExplorerScreen(
    projectId: String,
    onBack: () -> Unit,
    onOpenFile: (String, String) -> Unit,
    onToast: (String, Boolean) -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsStore.settings.collectAsState(
        initial = com.donzyx.ide.core.data.datastore.AppSettings()
    )
    val allProjects by container.database.projectDao().observeAll().collectAsState(initial = emptyList())

    val project: ProjectEntity? = remember(projectId, allProjects, settings.activeProjectId) {
        allProjects.firstOrNull { it.id == projectId }
            ?: allProjects.firstOrNull { it.id == settings.activeProjectId }
            ?: allProjects.firstOrNull()
    }
    val rootDir = remember(project) {
        project?.let { File(it.rootPath) } ?: container.projectStorageManager.rootProjectsDir
    }

    var search by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf("src", "app", "assets", "include")) }
    var refreshTick by remember { mutableStateOf(0) }
    var entries by remember { mutableStateOf<List<WorkspaceEntry>>(emptyList()) }
    var selectedFile by remember { mutableStateOf<WorkspaceEntry?>(null) }

    var showNewFileDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newNameText by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<WorkspaceEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<WorkspaceEntry?>(null) }

    LaunchedEffect(rootDir, settings.showHiddenFiles, expanded, search, refreshTick) {
        entries = withContext(Dispatchers.IO) {
            FileWorkspaceManager.listTree(rootDir, settings.showHiddenFiles, expanded, search)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.background)) {
        DonzyxTopBar(
            title = "File Explorer",
            subtitle = project?.let { container.projectStorageManager.getDisplayPath(it.name) } ?: "Phone Storage/donzyxideprojects",
            onBack = onBack,
            actions = {
                IconButton(onClick = { scope.launch { container.settingsStore.setShowHiddenFiles(!settings.showHiddenFiles) } }) {
                    Icon(
                        if (settings.showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = "Toggle dotfiles",
                        tint = c.textSecondary
                    )
                }
                IconButton(onClick = { newNameText = ""; showNewFolderDialog = true }) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New Folder", tint = c.textPrimary)
                }
                IconButton(onClick = { newNameText = ""; showNewFileDialog = true }) {
                    Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = "New File", tint = c.textPrimary)
                }
            }
        )
        Column(modifier = Modifier.padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm)) {
            DonzyxTextField(value = search, onValueChange = { search = it }, label = "Search files", placeholder = "Filter filenames...")
        }
        DonzyxCard(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = DonzyxSpacing.lg),
            contentPadding = PaddingValues(vertical = DonzyxSpacing.sm)
        ) {
            if (entries.isEmpty()) {
                DonzyxEmptyState("Empty folder", "Create a new file or folder using the buttons below.")
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(entries, key = { it.relativePath }) { entry ->
                        var menuOpen by remember { mutableStateOf(false) }
                        val isSelected = selectedFile?.relativePath == entry.relativePath
                        val extColor = when (entry.file.extension.lowercase()) {
                            "php", "html", "css", "js", "ts" -> StackColors.Web
                            "kt", "java", "xml", "gradle" -> StackColors.Apk
                            "py" -> StackColors.Python
                            "cpp", "h", "hpp", "c", "cmake" -> StackColors.Cpp
                            else -> c.textSecondary
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) c.accentSoft else Color.Transparent)
                                .clickable {
                                    if (entry.isDirectory) {
                                        expanded = if (entry.relativePath in expanded) expanded - entry.relativePath else expanded + entry.relativePath
                                    } else {
                                        selectedFile = entry
                                        if (project != null) onOpenFile(project.id, entry.relativePath)
                                    }
                                }
                                .padding(start = (12 + entry.depth * 18).dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (entry.isDirectory) {
                                Icon(
                                    if (entry.relativePath in expanded) Icons.Rounded.ExpandMore else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = c.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(18.dp))
                            } else {
                                Spacer(Modifier.width(18.dp))
                                Icon(
                                    if (entry.file.extension.lowercase() in listOf("php", "py", "cpp", "kt", "java", "js", "html", "css")) Icons.Rounded.Code else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = extColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(entry.name, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
                            if (!entry.isDirectory) {
                                Text(FileWorkspaceManager.formatSize(entry.sizeBytes), style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                            }
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "File options", tint = c.textMuted, modifier = Modifier.size(16.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (!entry.isDirectory && project != null) {
                                        DropdownMenuItem(text = { Text("Open in Editor") }, onClick = { menuOpen = false; onOpenFile(project.id, entry.relativePath) })
                                    }
                                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; newNameText = entry.name; renameTarget = entry })
                                    DropdownMenuItem(text = { Text("Delete", color = c.error) }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = c.error) }, onClick = { menuOpen = false; deleteTarget = entry })
                                }
                            }
                        }
                    }
                }
            }
        }
        Surface(color = c.surface, border = BorderStroke(1.dp, c.borderSubtle)) {
            Column(modifier = Modifier.padding(DonzyxSpacing.md)) {
                Text(
                    "${project?.name ?: "Workspace"} • ${entries.size} visible items",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textMuted,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                    DonzyxButton("+ File", variant = ButtonVariant.Secondary, onClick = { newNameText = ""; showNewFileDialog = true }, modifier = Modifier.weight(1f))
                    DonzyxButton("+ Folder", variant = ButtonVariant.Secondary, onClick = { newNameText = ""; showNewFolderDialog = true }, modifier = Modifier.weight(1f))
                    DonzyxButton("Editor", onClick = {
                        val file = selectedFile?.relativePath ?: project?.entryFile.orEmpty()
                        if (project != null) onOpenFile(project.id, file)
                    }, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (showNewFileDialog || showNewFolderDialog) {
        val isFolder = showNewFolderDialog
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false; showNewFolderDialog = false },
            title = { Text(if (isFolder) "New Folder" else "New File") },
            text = {
                DonzyxTextField(
                    value = newNameText,
                    onValueChange = { newNameText = it },
                    label = "Relative Path / Name",
                    placeholder = if (isFolder) "components" else "app.js"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val targetName = newNameText.trim()
                    showNewFileDialog = false; showNewFolderDialog = false
                    if (targetName.isNotEmpty()) {
                        val res = if (isFolder) FileWorkspaceManager.createFolder(rootDir, targetName)
                        else FileWorkspaceManager.createFile(rootDir, targetName)
                        if (res.isSuccess) { refreshTick++; onToast("Created $targetName", false) }
                        else onToast(res.exceptionOrNull()?.message ?: "Failed", true)
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFileDialog = false; showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename ${target.name}") },
            text = { DonzyxTextField(value = newNameText, onValueChange = { newNameText = it }, label = "New name") },
            confirmButton = {
                TextButton(onClick = {
                    renameTarget = null
                    val res = FileWorkspaceManager.rename(rootDir, target.relativePath, newNameText)
                    if (res.isSuccess) { refreshTick++; onToast("Renamed", false) }
                    else onToast(res.exceptionOrNull()?.message ?: "Failed", true)
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    deleteTarget?.let { victim ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${victim.name}?") },
            text = { Text("This action permanently deletes ${victim.relativePath} from disk.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    val res = FileWorkspaceManager.delete(rootDir, victim.relativePath)
                    if (res.isSuccess) { refreshTick++; onToast("Deleted ${victim.name}", false) }
                    else onToast(res.exceptionOrNull()?.message ?: "Failed", true)
                }) { Text("Delete", color = c.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}
