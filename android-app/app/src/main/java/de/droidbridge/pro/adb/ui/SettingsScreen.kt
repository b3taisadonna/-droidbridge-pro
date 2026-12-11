package de.droidbridge.pro.adb.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(state: UiState, vm: MainViewModel) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        SectionTitle("Allgemein")

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                SettingSwitchRow(
                    title = "Bestätigungsdialoge anzeigen",
                    description = "Vor dem Ausführen von Aktionen um Bestätigung fragen",
                    checked = state.confirmActions,
                    onCheckedChange = { vm.setConfirmActions(it) }
                )
                SettingSwitchRow(
                    title = "ADB Hinweise anzeigen",
                    description = "Zeigt Hinweise zur verwendeten Android Debug Bridge",
                    checked = state.showHints,
                    onCheckedChange = { vm.setShowHints(it) }
                )
            }
        }

        SectionTitle("FireTV Einstellungen")

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("FireTV IP", fontWeight = FontWeight.Medium)
                        Text(
                            state.hostInput.ifBlank { "— (auf dem Tab „Verbinden“ eintragen)" } +
                                "  •  Port ${state.portInput}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SettingSwitchRow(
                    title = "Autoconnect",
                    description = "Automatische Verbindung zum FireTV beim Start",
                    checked = state.autoConnect,
                    onCheckedChange = { vm.setAutoConnect(it) }
                )
                SettingSwitchRow(
                    title = "Temporäre Datei löschen",
                    description = "Die übertragene APK wird nach der Installation auf dem Fire TV gelöscht",
                    checked = state.deleteTempApk,
                    onCheckedChange = { vm.setDeleteTempApk(it) }
                )
            }
        }

        SectionTitle("Aufnahme (Video)")

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Bitrate für screenrecord-Aufnahmen", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(4, 8, 12, 20).forEach { mbps ->
                        FilterChip(
                            selected = state.videoBitRateMbps == mbps,
                            onClick = { vm.setVideoBitRateMbps(mbps) },
                            label = { Text("$mbps Mbit/s") }
                        )
                    }
                }
                Text(
                    "Höhere Bitrate = schärferes Bild, aber größere Dateien.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        SectionTitle("Über diese App")

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("DroidBridge Pro", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Version 3.0.0")
                Text("Android-Geräte (Fire TV, Android TV) per WLAN-ADB verwalten: Apps installieren (Sideload), Dateien übertragen, Apps verwalten, Aufgaben beenden, Screenshots und Videos erstellen, Fernbedienung.")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Die Verbindung läuft ausschließlich lokal im eigenen WLAN (Port 5555). " +
                        "Es werden keine Daten an Dritte übertragen. Beim ersten Verbinden muss der " +
                        "„Zulassen“-Dialog am Fire TV bestätigt werden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Technik: libadb-android (ADB-Protokoll), BouncyCastle, Jetpack Compose. " +
                        "Funktionsumfang orientiert sich an Easy Fire Tools (de.agondev.easyfiretools) — " +
                        "eigene, neu geschriebene Implementierung.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
