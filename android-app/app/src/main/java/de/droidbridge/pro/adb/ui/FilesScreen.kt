package de.droidbridge.pro.adb.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.droidbridge.pro.adb.data.LocalFiles
import de.droidbridge.pro.adb.data.RemoteFile

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(state: UiState, vm: MainViewModel) {
    val context = LocalContext.current
    var downloadMode by remember { mutableStateOf(true) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var fileForRename by remember { mutableStateOf<RemoteFile?>(null) }
    var fileForDelete by remember { mutableStateOf<RemoteFile?>(null) }
    var fileForActions by remember { mutableStateOf<RemoteFile?>(null) }

    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.uploadPickedUri(uri)
    }

    LaunchedEffect(state.connected) {
        if (state.connected) vm.refreshRemoteFiles()
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = downloadMode, onClick = { downloadMode = true }, label = { Text("Herunterladen") })
            Spacer(Modifier.padding(horizontal = 4.dp))
            FilterChip(selected = !downloadMode, onClick = { downloadMode = false }, label = { Text("Hochladen") })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showCreateFolder = true }, enabled = state.connected) {
                Icon(Icons.Filled.CreateNewFolder, contentDescription = "Neuer Ordner")
            }
            IconButton(onClick = { vm.refreshRemoteFiles() }, enabled = state.connected) {
                Icon(Icons.Filled.Refresh, contentDescription = "Aktualisieren")
            }
        }

        Card(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.navigateUp() }, enabled = state.connected) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Nach oben")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (downloadMode) "FireTV:" else "Ziel auf FireTV:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(state.remotePath, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                IconButton(
                    onClick = { uploadPicker.launch(arrayOf("*/*")) },
                    enabled = state.connected
                ) {
                    Icon(Icons.Filled.Upload, contentDescription = "Datei hochladen")
                }
            }
        }

        if (!state.connected) {
            Spacer(Modifier.padding(top = 12.dp))
            HintCard("Nicht verbunden — bitte zuerst auf dem Tab „Verbinden“ die Verbindung herstellen.", Icons.Filled.Tv)
        } else if (state.lastDownloadedFile != null) {
            Card(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                        Text("Heruntergeladen: ${state.lastDownloadedName}", fontWeight = FontWeight.Medium)
                        Text("Gespeichert in Downloads/DroidBridge", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = {
                        state.lastDownloadedFile?.let { LocalFiles.openFile(context, it, LocalFiles.mimeTypeFor(it.name)) }
                    }) { Icon(Icons.Filled.OpenInNew, contentDescription = "Öffnen") }
                    IconButton(onClick = {
                        state.lastDownloadedFile?.let { LocalFiles.shareFile(context, it, LocalFiles.mimeTypeFor(it.name)) }
                    }) { Icon(Icons.Filled.Share, contentDescription = "Teilen") }
                }
            }
        }

        when {
            !state.connected -> EmptyState("Keine Verbindung zum Fire TV.")
            state.remoteFilesLoading -> Row(modifier = Modifier.padding(top = 20.dp)) {
                CircularProgressIndicator()
                Text(" Lade Ordnerinhalt …", modifier = Modifier.padding(start = 12.dp))
            }
            state.remoteFiles.isEmpty() -> EmptyState(
                "Dieser Ordner ist leer oder konnte nicht gelesen werden.",
                "Erneut laden"
            ) { vm.refreshRemoteFiles() }
            else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(top = 10.dp)) {
                items(state.remoteFiles, key = { it.path }) { file ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                            .combinedClickable(
                                onClick = {
                                    if (file.isDirectory) vm.navigateTo(file.path)
                                    else if (downloadMode) fileForActions = file else fileForActions = file
                                },
                                onLongClick = { fileForActions = file }
                            )
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            FileIcon(file.name, file.isDirectory)
                            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(file.name, fontWeight = FontWeight.Medium)
                                val meta = buildString {
                                    if (!file.isDirectory) append(LocalFiles.formatBytes(file.size))
                                    val date = formatDateTime(file.modifiedSeconds)
                                    if (date.isNotBlank()) {
                                        if (isNotEmpty()) append("  •  ")
                                        append(date)
                                    }
                                }
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (!file.isDirectory) {
                                IconButton(onClick = { vm.downloadRemoteFile(file) }) {
                                    Icon(Icons.Filled.Download, contentDescription = "Herunterladen")
                                }
                            } else {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolder) {
        TextInputDialog(
            title = "Neuer Ordner in ${state.remotePath}",
            confirmLabel = "Erstellen",
            onConfirm = { name ->
                showCreateFolder = false
                vm.createRemoteFolder(name)
            },
            onDismiss = { showCreateFolder = false }
        )
    }

    fileForRename?.let { file ->
        TextInputDialog(
            title = "Umbenennen",
            initialValue = file.name,
            confirmLabel = "Umbenennen",
            onConfirm = { name ->
                fileForRename = null
                vm.renameRemoteFile(file, name)
            },
            onDismiss = { fileForRename = null }
        )
    }

    fileForDelete?.let { file ->
        ConfirmDialog(
            title = "Datei löschen?",
            text = "„${file.name}“ wird endgültig auf dem Fire TV gelöscht.",
            confirmLabel = "Löschen",
            destructive = true,
            onConfirm = {
                fileForDelete = null
                vm.deleteRemoteFile(file)
            },
            onDismiss = { fileForDelete = null }
        )
    }

    fileForActions?.let { file ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { fileForActions = null },
            title = { Text(file.name) },
            text = {
                Text(
                    buildString {
                        append(file.path)
                        if (!file.isDirectory) append("\n${LocalFiles.formatBytes(file.size)}")
                    }
                )
            },
            confirmButton = {
                if (!file.isDirectory) {
                    TextButton(onClick = {
                        fileForActions = null
                        vm.downloadRemoteFile(file)
                    }) { Text("Herunterladen") }
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        fileForActions = null
                        fileForRename = file
                    }) { Text("Umbenennen") }
                    TextButton(onClick = {
                        fileForActions = null
                        if (state.confirmActions) fileForDelete = file else vm.deleteRemoteFile(file)
                    }) {
                        Text("Löschen", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        )
    }
}
