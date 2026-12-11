package de.droidbridge.pro.adb.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.droidbridge.pro.adb.data.RemotePackage
import de.droidbridge.pro.adb.data.RunningProcess

@Composable
fun AppsScreen(state: UiState, vm: MainViewModel) {
    var tasksMode by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var selectedPackage by remember { mutableStateOf<RemotePackage?>(null) }
    var selectedProcess by remember { mutableStateOf<RunningProcess?>(null) }
    var confirmTrimCaches by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row {
            FilterChip(selected = !tasksMode, onClick = { tasksMode = false }, label = { Text("Installiert auf TV") })
            Spacer(Modifier.padding(horizontal = 4.dp))
            FilterChip(selected = tasksMode, onClick = { tasksMode = true }, label = { Text("Laufende Aufgaben") })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                if (tasksMode) vm.refreshProcesses() else vm.refreshPackages()
            }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Aktualisieren")
            }
        }

        if (!state.connected) {
            Spacer(Modifier.padding(top = 12.dp))
            HintCard("Nicht verbunden — bitte zuerst auf dem Tab „Verbinden“ die Verbindung herstellen.", Icons.Filled.Tv)
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(if (tasksMode) "Prozesse suchen …" else "Pakete auf dem Fire TV suchen …") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        )

        if (tasksMode) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Aufgaben beenden entlastet den Fire TV.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { confirmTrimCaches = true }) {
                    Icon(Icons.Filled.CleaningServices, contentDescription = null)
                    Text(" Caches leeren")
                }
            }
            when {
                state.processesLoading -> LoadingRow("Lade laufende Prozesse …")
                !state.connected -> EmptyState("Keine Verbindung.")
                state.runningProcesses.isEmpty() -> EmptyState("Keine Prozesse gefunden.", "Erneut laden") { vm.refreshProcesses() }
                else -> {
                    val filtered = state.runningProcesses.filter {
                        search.isBlank() || it.name.contains(search, true) || it.pid.toString() == search
                    }
                    val appsFirst = filtered.sortedByDescending { it.isAppProcess }
                    LazyColumn(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
                        items(appsFirst, key = { "${it.pid}-${it.name}" }) { process ->
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                onClick = { selectedProcess = process }
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    LetterAvatar(process.packageName)
                                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                                        Text(process.name, fontWeight = FontWeight.Medium)
                                        Text(
                                            "PID ${process.pid}  •  ${process.user}" + if (process.isAppProcess) "  •  App" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Filled.Stop, contentDescription = "Beenden", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "System-Apps anzeigen",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(checked = state.includeSystemApps, onCheckedChange = { vm.setIncludeSystemApps(it) })
            }
            when {
                state.packagesLoading -> LoadingRow("Lade Apps vom Fire TV …")
                !state.connected -> EmptyState("Keine Verbindung.")
                state.remotePackages.isEmpty() -> EmptyState(
                    "Keine Apps gefunden. Ggf. „System-Apps anzeigen“ aktivieren.",
                    "Erneut laden"
                ) { vm.refreshPackages() }
                else -> {
                    val filtered = state.remotePackages.filter {
                        search.isBlank() || it.packageName.contains(search, true)
                    }
                    if (filtered.isEmpty()) {
                        EmptyState("Keine Treffer für „$search“.")
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
                            items(filtered, key = { it.packageName }) { pkg ->
                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    onClick = { selectedPackage = pkg }
                                ) {
                                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        LetterAvatar(pkg.packageName)
                                        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                                            Text(pkg.packageName, fontWeight = FontWeight.Medium)
                                            if (pkg.versionCode >= 0) {
                                                Text(
                                                    "versionCode ${pkg.versionCode}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedPackage?.let { pkg ->
        PackageActionsDialog(
            pkg = pkg,
            confirmActions = state.confirmActions,
            onDismiss = { selectedPackage = null },
            onAction = { action ->
                selectedPackage = null
                vm.packageAction(action, pkg.packageName)
            }
        )
    }

    selectedProcess?.let { process ->
        ConfirmDialog(
            title = "Aufgabe beenden?",
            text = "Prozess ${process.pid} (${process.name}) wird beendet.",
            confirmLabel = "Beenden",
            destructive = true,
            onConfirm = {
                selectedProcess = null
                vm.killProcess(process)
            },
            onDismiss = { selectedProcess = null }
        )
    }

    if (confirmTrimCaches) {
        ConfirmDialog(
            title = "Alle Caches leeren?",
            text = "Auf dem Fire TV werden die Caches aller Apps geleert (pm trim-caches). Das kann einen Moment dauern.",
            confirmLabel = "Caches leeren",
            onConfirm = {
                confirmTrimCaches = false
                vm.trimCaches()
            },
            onDismiss = { confirmTrimCaches = false }
        )
    }
}

@Composable
private fun LoadingRow(text: String) {
    Row(modifier = Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator()
        Text(" $text", modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun PackageActionsDialog(
    pkg: RemotePackage,
    confirmActions: Boolean,
    onDismiss: () -> Unit,
    onAction: (PackageAction) -> Unit
) {
    var pending by remember { mutableStateOf<PackageAction?>(null) }

    fun dispatch(action: PackageAction) {
        val destructive = action == PackageAction.UNINSTALL || action == PackageAction.CLEAR_DATA
        if (destructive && confirmActions) {
            pending = action
        } else {
            onAction(action)
        }
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pkg.packageName) },
        text = {
            Column {
                Text(
                    if (pkg.versionCode >= 0) "versionCode ${pkg.versionCode}" else "Installiert auf dem Fire TV",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { dispatch(PackageAction.START) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text("App starten")
                }
                TextButton(onClick = { dispatch(PackageAction.FORCE_STOP) }) { Text("App beenden (Force Stop)") }
                TextButton(onClick = { dispatch(PackageAction.CLEAR_DATA) }) {
                    Text("App-Daten löschen", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = { dispatch(PackageAction.UNINSTALL) }) {
                    Text("Deinstallieren", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Schließen") } }
    )

    pending?.let { action ->
        val (title, text, label) = when (action) {
            PackageAction.UNINSTALL -> Triple(
                "App deinstallieren?",
                "„${pkg.packageName}“ wird vom Fire TV entfernt — inklusive aller Daten.",
                "Deinstallieren"
            )
            PackageAction.CLEAR_DATA -> Triple(
                "App-Daten löschen?",
                "Alle Daten von „${pkg.packageName}“ werden gelöscht (wie „Daten löschen“ in den Einstellungen).",
                "Daten löschen"
            )
            else -> Triple("", "", "")
        }
        if (title.isNotEmpty()) {
            ConfirmDialog(
                title = title,
                text = text,
                confirmLabel = label,
                destructive = true,
                onConfirm = { onAction(action) },
                onDismiss = { pending = null }
            )
        }
    }
}
