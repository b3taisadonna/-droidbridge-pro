package de.droidbridge.pro.adb.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ConnectScreen(state: UiState, vm: MainViewModel) {
    var confirmReboot by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // ---------------------------------------------------------- status card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (state.connected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(12.dp).clip(CircleShape)
                            .background(if (state.connected) Color(0xFF2E7D32) else Color(0xFF9E9E9E))
                    )
                    Text(
                        text = if (state.connected) "Verbunden" else "Nicht verbunden",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Filled.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                if (state.connected && state.deviceInfo != null) {
                    val info = state.deviceInfo
                    Spacer(Modifier.height(8.dp))
                    Text(info.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        "${info.host}:${info.port}  •  Android ${info.androidVersion} (SDK ${info.sdk})  •  ${info.screenSizeLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row {
                        OutlinedButton(onClick = { vm.disconnect() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.PowerSettingsNew, contentDescription = null)
                            Text(" Trennen", modifier = Modifier.padding(start = 6.dp))
                        }
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        OutlinedButton(onClick = { confirmReboot = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Text(" Neu starten", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { vm.wakeDevice() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Fire TV aufwecken")
                    }
                } else {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Verbinde dich mit deinem Fire TV oder einem anderen Android-Gerät über WLAN-ADB (Port 5555).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.showHints && !state.connected) {
            Spacer(Modifier.height(12.dp))
            HintCard(
                "Tipp: Am Fire TV unter Einstellungen → Mein Fire TV → Entwickleroptionen „ADB-Debugging“ und " +
                    "„Apps aus unbekannten Quellen“ aktivieren. Falls die Entwickleroptionen fehlen, " +
                    "7× auf den Gerätenamen unter „Info“ drücken."
            )
        }

        // ---------------------------------------------------------- manual connect
        SectionTitle("Verbinden (Stecker-Symbol wie im Original)")

        OutlinedTextField(
            value = state.hostInput,
            onValueChange = { vm.onHostChange(it) },
            label = { Text("FireTV IP-Adresse") },
            placeholder = { Text("z. B. 192.168.178.42") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = state.portInput,
            onValueChange = { vm.onPortChange(it) },
            label = { Text("ADB-Port") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))

        Button(
            onClick = { vm.connect() },
            enabled = !state.connecting && !state.connected,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.connecting) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp))
                Text(" Verbinde …", modifier = Modifier.padding(start = 8.dp))
            } else {
                Icon(Icons.Filled.ElectricalServices, contentDescription = null)
                Text(" Mit Fire TV verbinden", modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (state.connecting) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Warte auf die Bestätigung am Fire TV: Dort erscheint ein Dialog — bitte „Zulassen“ " +
                    "mit der Fernbedienung bestätigen (ggf. „Immer zulassen“ anhaken).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(14.dp))
        OutlinedButton(
            onClick = { vm.scanNetwork() },
            enabled = !state.scanning,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Radar, contentDescription = null)
            Text(if (state.scanning) " Scanne …" else " Netzwerk scannen", modifier = Modifier.padding(start = 8.dp))
        }
        if (state.scanning || state.scanProgress.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.scanProgress,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.scanResults.forEach { host ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clickable { vm.connectToScanned(host) }
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.padding(start = 12.dp)) {
                        Text("ADB-Gerät gefunden", fontWeight = FontWeight.Medium)
                        Text("$host:${state.portInput}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("Verbinden", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ---------------------------------------------------------- saved devices
        if (state.savedDevices.isNotEmpty()) {
            SectionTitle("Gespeicherte Geräte")
            state.savedDevices.forEach { device ->
                Card(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).clickable {
                            vm.onHostChange(device.host)
                            vm.onPortChange(device.port.toString())
                            vm.connect(device.host, device.port)
                        }) {
                            Text(
                                device.label.ifBlank { "Android-Gerät" },
                                fontWeight = FontWeight.Medium
                            )
                            Text("${device.host}:${device.port}", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { vm.removeSavedDevice(device) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Gerät vergessen")
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------- quick start
        SectionTitle("Schnellstart")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                QuickStartStep(1, "ADB-Debugging & „Apps aus unbekannten Quellen“ am Fire TV aktivieren (Einstellungen → Mein Fire TV → Entwickleroptionen).")
                QuickStartStep(2, "Handy/Tablet und Fire TV müssen im selben WLAN sein.")
                QuickStartStep(3, "Oben „Netzwerk scannen“ tippen oder die IP-Adresse des Fire TV eingeben (Einstellungen → Mein Fire TV → Info → Netzwerk).")
                QuickStartStep(4, "„Mit Fire TV verbinden“ tippen und den „Zulassen“-Dialog am TV bestätigen.")
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmReboot) {
        ConfirmDialog(
            title = "Fire TV neu starten?",
            text = "Das Gerät wird jetzt neu gestartet. Die Verbindung wird dabei getrennt.",
            confirmLabel = "Neu starten",
            destructive = true,
            onConfirm = {
                confirmReboot = false
                vm.rebootDevice()
            },
            onDismiss = { confirmReboot = false }
        )
    }
}

@Composable
private fun QuickStartStep(number: Int, text: String) {
    Row(modifier = Modifier.padding(bottom = 10.dp)) {
        Box(
            modifier = Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text("$number", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Text(text, modifier = Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
