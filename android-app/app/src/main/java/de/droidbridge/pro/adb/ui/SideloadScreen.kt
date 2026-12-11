package de.droidbridge.pro.adb.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.droidbridge.pro.adb.data.LocalApp
import de.droidbridge.pro.adb.data.LocalFiles

@Composable
fun SideloadScreen(state: UiState, vm: MainViewModel) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var fileMode by remember { mutableStateOf(false) }
    var pendingApp by remember { mutableStateOf<LocalApp?>(null) }

    val apkPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.installPickedUri(uri)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (!state.connected) {
            HintCard("Nicht verbunden — bitte zuerst auf dem Tab „Verbinden“ die Verbindung zum Fire TV herstellen.", Icons.Filled.Tv)
        }

        Row(modifier = Modifier.padding(top = 10.dp, bottom = 10.dp)) {
            FilterChip(
                selected = !fileMode,
                onClick = { fileMode = false },
                label = { Text("Installierte Apps") }
            )
            Spacer(Modifier.padding(horizontal = 4.dp))
            FilterChip(
                selected = fileMode,
                onClick = { fileMode = true },
                label = { Text("APK-Datei") }
            )
            Spacer(Modifier.weight(1f))
            if (!fileMode) {
                IconButton(onClick = { vm.loadLocalApps() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Apps neu laden")
                }
            }
        }

        if (fileMode) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("APK-Datei installieren", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Wähle eine .apk-Datei von diesem Gerät aus. Sie wird auf den Fire TV übertragen " +
                            "und dort installiert (Sideload).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)
                    )
                    Button(
                        onClick = {
                            apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.connected
                    ) {
                        Icon(Icons.Filled.FileUpload, contentDescription = null)
                        Text(" APK-Datei auswählen", modifier = Modifier.padding(start = 8.dp))
                    }
                    if (!state.connected) {
                        Text(
                            "Erst verbinden, dann installieren.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Apps auf diesem Handy suchen …") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            when {
                state.localAppsLoading -> {
                    Row(modifier = Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Text(" Lade Apps …", modifier = Modifier.padding(start = 12.dp))
                    }
                }
                state.localApps.isEmpty() -> EmptyState("Keine Apps gefunden.", "Erneut suchen") { vm.loadLocalApps() }
                else -> {
                    val filtered = state.localApps.filter {
                        search.isBlank() ||
                            it.label.contains(search, true) ||
                            it.packageName.contains(search, true)
                    }
                    if (filtered.isEmpty()) {
                        EmptyState("Keine Treffer für „$search“.")
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize().padding(top = 10.dp)) {
                            items(filtered, key = { it.packageName }) { app ->
                                LocalAppRow(app = app) {
                                    if (state.confirmActions) pendingApp = app else vm.installLocalApp(app)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingApp?.let { app ->
        ConfirmDialog(
            title = "Auf Fire TV installieren?",
            text = "„${app.label}“ (${app.packageName}, ${LocalFiles.formatBytes(app.sizeBytes)}) wird auf den Fire TV übertragen und dort installiert.",
            confirmLabel = "Installieren",
            onConfirm = {
                pendingApp = null
                vm.installLocalApp(app)
            },
            onDismiss = { pendingApp = null }
        )
    }
}

@Composable
private fun LocalAppRow(app: LocalApp, onInstallClick: () -> Unit) {
    val context = LocalContext.current
    val icon: Bitmap? = remember(app.packageName) { LocalFiles.loadAppIconBitmap(context, app.packageName) }
    Card(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Image(icon.asImageBitmap(), contentDescription = null, modifier = Modifier.size(44.dp))
            } else {
                LetterAvatar(app.label)
            }
            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                Text(app.label, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "${app.packageName}" + (if (app.versionName.isNotBlank()) "  •  v${app.versionName}" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    LocalFiles.formatBytes(app.sizeBytes) + if (app.isSystemApp) "  •  System-App" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onInstallClick) {
                Icon(Icons.Filled.FileUpload, contentDescription = "Auf Fire TV installieren")
                Text(" Install.")
            }
        }
    }
}
