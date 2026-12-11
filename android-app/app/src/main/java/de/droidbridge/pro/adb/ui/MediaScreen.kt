package de.droidbridge.pro.adb.ui

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.droidbridge.pro.adb.data.LocalFiles
import java.io.File

@Composable
fun MediaScreen(state: UiState, vm: MainViewModel) {
    val context = LocalContext.current
    var recordSeconds by remember { mutableStateOf(60) }
    var textInput by remember { mutableStateOf("") }
    var playPauseIsPlaying by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (!state.connected) {
            HintCard("Nicht verbunden — bitte zuerst auf dem Tab „Verbinden“ die Verbindung herstellen.", Icons.Filled.Tv)
        }

        // ---------------------------------------------------------- screenshot
        SectionTitle("Screenshot vom Fire TV")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Button(
                    onClick = { vm.takeScreenshot() },
                    enabled = state.connected && state.transfer == null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null)
                    Text(" Screenshot aufnehmen", modifier = Modifier.padding(start = 8.dp))
                }
                state.lastScreenshot?.let { file ->
                    val bitmap = remember(file.absolutePath) {
                        try { BitmapFactory.decodeFile(file.absolutePath) } catch (_: Exception) { null }
                    }
                    if (bitmap != null) {
                        Spacer(Modifier.height(12.dp))
                        Image(
                            bitmap.asImageBitmap(),
                            contentDescription = "Aktueller Screenshot",
                            modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(8.dp))
                        )
                        Row(modifier = Modifier.padding(top = 8.dp)) {
                            OutlinedButton(onClick = { LocalFiles.openFile(context, file, "image/png") }) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null)
                                Text(" Öffnen")
                            }
                            Spacer(Modifier.padding(horizontal = 4.dp))
                            OutlinedButton(onClick = { LocalFiles.shareFile(context, file, "image/png") }) {
                                Icon(Icons.Filled.Share, contentDescription = null)
                                Text(" Teilen")
                            }
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------- video
        SectionTitle("Video vom Fire TV aufnehmen (screenrecord)")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Aufnahmelänge (wird danach automatisch heruntergeladen):", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 30, 60, 180).forEach { seconds ->
                        FilterChip(
                            selected = recordSeconds == seconds,
                            onClick = { recordSeconds = seconds },
                            label = { Text("${seconds}s") }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Bitrate: ${state.videoBitRateMbps} Mbit/s (in den Einstellungen änderbar)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (state.recording) {
                    Button(
                        onClick = { vm.stopRecording() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = null)
                        Text(" Aufnahme stoppen (${formatDurationSeconds(state.recordingElapsedSeconds)})", modifier = Modifier.padding(start = 8.dp))
                    }
                } else {
                    Button(
                        onClick = { vm.startRecording(recordSeconds) },
                        enabled = state.connected && state.transfer == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Videocam, contentDescription = null)
                        Text(" Aufnahme starten", modifier = Modifier.padding(start = 8.dp))
                    }
                }
                state.lastVideo?.let { file ->
                    val thumbnail = remember(file.absolutePath) {
                        try {
                            val retriever = MediaMetadataRetriever()
                            retriever.setDataSource(file.absolutePath)
                            val frame = retriever.getFrameAtTime(0)
                            retriever.release()
                            frame
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (thumbnail != null) {
                        Spacer(Modifier.height(12.dp))
                        Image(
                            thumbnail.asImageBitmap(),
                            contentDescription = "Video-Vorschau",
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Row(modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = { LocalFiles.openFile(context, file, "video/mp4") }) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null)
                            Text(" Abspielen")
                        }
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        OutlinedButton(onClick = { LocalFiles.shareFile(context, file, "video/mp4") }) {
                            Icon(Icons.Filled.Share, contentDescription = null)
                            Text(" Teilen")
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------- remote control
        SectionTitle("Fernbedienung")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                RemoteKeyRow(
                    items = listOf(
                        RemoteKey(Icons.Filled.KeyboardArrowUp, "Hoch", 19)
                    ),
                    vm = vm,
                    enabled = state.connected
                )
                RemoteKeyRow(
                    items = listOf(
                        RemoteKey(Icons.Filled.KeyboardArrowLeft, "Links", 21),
                        RemoteKey(Icons.Filled.Check, "OK", 23),
                        RemoteKey(Icons.Filled.KeyboardArrowRight, "Rechts", 22)
                    ),
                    vm = vm,
                    enabled = state.connected
                )
                RemoteKeyRow(
                    items = listOf(
                        RemoteKey(Icons.Filled.KeyboardArrowDown, "Runter", 20)
                    ),
                    vm = vm,
                    enabled = state.connected
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RemoteKeyButton(Icons.Filled.Home, "Home", 3, vm, state.connected)
                    RemoteKeyButton(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", 4, vm, state.connected)
                    RemoteKeyButton(Icons.Filled.Menu, "Menü", 82, vm, state.connected)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Play/Pause toggles between KEYCODE_MEDIA_PLAY (126) and KEYCODE_MEDIA_PAUSE (127)
                    Box {
                        androidx.compose.material3.FilledIconButton(
                            onClick = {
                                if (state.connected) {
                                    vm.sendKeyEvent(if (playPauseIsPlaying) 127 else 126)
                                    playPauseIsPlaying = !playPauseIsPlaying
                                }
                            },
                            enabled = state.connected,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(
                                if (playPauseIsPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = "Wiedergabe/Pause"
                            )
                        }
                    }
                    RemoteKeyButton(Icons.Filled.VolumeUp, "Lauter", 24, vm, state.connected)
                    RemoteKeyButton(Icons.Filled.VolumeDown, "Leiser", 25, vm, state.connected)
                    RemoteKeyButton(Icons.Filled.VolumeMute, "Stumm", 164, vm, state.connected)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RemoteKeyButton(Icons.Filled.PowerSettingsNew, "Aufwecken", 224, vm, state.connected)
                    Box {
                        androidx.compose.material3.FilledIconButton(
                            onClick = { if (state.connected) vm.sendKeyEvent(223) },
                            enabled = state.connected,
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Schlafen")
                        }
                    }
                    Text(
                        "Schlafen",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Text an den Fire TV senden") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        vm.sendText(textInput)
                        textInput = ""
                    },
                    enabled = state.connected && textInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Text senden") }
            }
        }

        // ---------------------------------------------------------- touchpad
        SectionTitle("Touchpad")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Tippen = Tippen auf dem Fire TV. Wischen = Wischen auf dem Fire TV.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                var dragStartX by remember { mutableFloatStateOf(0f) }
                var dragStartY by remember { mutableFloatStateOf(0f) }
                Box(
                    modifier = Modifier.fillMaxWidth().height(200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .pointerInput(state.connected) {
                            awaitPointerEventScope {
                                while (true) {
                                    val down = awaitPointerEvent().changes.firstOrNull { it.changedToDown() }
                                    if (down != null && state.connected) {
                                        dragStartX = down.position.x / size.width.toFloat()
                                        dragStartY = down.position.y / size.height.toFloat()
                                        val endX = down.position.x
                                        val endY = down.position.y
                                        var lastX = endX
                                        var lastY = endY
                                        // simple tap vs drag handling with the gesture detectors below is
                                        // replaced by this manual loop: track movement until release
                                        down.consume()
                                        var released = false
                                        while (!released) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull() ?: break
                                            if (change.changedToUp()) {
                                                released = true
                                                val dx = kotlin.math.abs(change.position.x - endX)
                                                val dy = kotlin.math.abs(change.position.y - endY)
                                                if (dx < 24 && dy < 24) {
                                                    vm.sendTap(dragStartX, dragStartY)
                                                } else {
                                                    vm.sendSwipe(
                                                        dragStartX, dragStartY,
                                                        change.position.x / size.width.toFloat(),
                                                        change.position.y / size.height.toFloat()
                                                    )
                                                }
                                            } else {
                                                lastX = change.position.x
                                                lastY = change.position.y
                                                change.consume()
                                            }
                                        }
                                        @Suppress("UNUSED_EXPRESSION") listOf(lastX, lastY)
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Touchpad", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                }
                Text(
                    "Funktioniert am besten in Apps mit Touch-Steuerung (sideloaded Apps).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private data class RemoteKey(val icon: ImageVector, val label: String, val keyCode: Int)

@Composable
private fun RemoteKeyRow(items: List<RemoteKey>, vm: MainViewModel, enabled: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        items.forEach { key ->
            RemoteKeyButton(key.icon, key.label, key.keyCode, vm, enabled)
        }
    }
}

@Composable
private fun RemoteKeyButton(icon: ImageVector, label: String, keyCode: Int, vm: MainViewModel, enabled: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.material3.FilledIconButton(
            onClick = { if (enabled) vm.sendKeyEvent(keyCode) },
            enabled = enabled,
            modifier = Modifier.size(56.dp)
        ) {
            Icon(icon, contentDescription = label)
        }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
