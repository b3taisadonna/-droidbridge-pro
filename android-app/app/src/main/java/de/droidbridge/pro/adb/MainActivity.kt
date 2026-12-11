package de.droidbridge.pro.adb

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import de.droidbridge.pro.adb.data.LocalFiles
import de.droidbridge.pro.adb.ui.AppsScreen
import de.droidbridge.pro.adb.ui.ConnectScreen
import de.droidbridge.pro.adb.ui.FilesScreen
import de.droidbridge.pro.adb.ui.MainViewModel
import de.droidbridge.pro.adb.ui.MediaScreen
import de.droidbridge.pro.adb.ui.SettingsScreen
import de.droidbridge.pro.adb.ui.SideloadScreen

private enum class Tab(val label: String) {
    CONNECT("Verbinden"),
    SIDELOAD("Sideload"),
    FILES("Dateien"),
    APPS("Apps"),
    MEDIA("Aufzeichnen")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val viewModel: MainViewModel = ViewModelProvider(this)[MainViewModel::class.java]
        setContent {
            DroidBridgeTheme {
                DroidBridgeApp(viewModel)
            }
        }
    }
}

@Composable
private fun DroidBridgeTheme(content: @Composable () -> Unit) {
    val orange = Color(0xFFF57C00)
    val colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) {
        darkColorScheme(
            primary = orange,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF4E2A00),
            secondary = Color(0xFFFFB74D)
        )
    } else {
        lightColorScheme(
            primary = orange,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFFFE0B2),
            secondary = Color(0xFFE65100),
            errorContainer = Color(0xFFFFE0B2)
        )
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DroidBridgeApp(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.CONNECT) }
    var showSettings by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (showSettings) "Einstellungen" else "DroidBridge Pro")
                        val subtitle = when {
                            showSettings -> "Fire TV · Allgemein · Aufnahme"
                            state.connected && state.deviceInfo != null ->
                                "${state.deviceInfo!!.displayName} • ${state.deviceInfo!!.host}"
                            else -> "Fire TV · WLAN-ADB · Sideload"
                        }
                        Text(subtitle, style = MaterialTheme.typography.bodySmall)
                    }
                },
                navigationIcon = {
                    if (showSettings) {
                        IconButton(onClick = { showSettings = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                        }
                    }
                },
                actions = {
                    if (!showSettings) {
                        IconButton(onClick = {
                            when (tab) {
                                Tab.CONNECT -> vm.scanNetwork()
                                Tab.SIDELOAD -> vm.loadLocalApps()
                                Tab.FILES -> vm.refreshRemoteFiles()
                                Tab.APPS -> {
                                    vm.refreshPackages()
                                    vm.refreshProcesses()
                                }
                                Tab.MEDIA -> Unit
                            }
                        }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Aktualisieren / Scannen")
                        }
                    }
                    IconButton(onClick = { showSettings = !showSettings }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Einstellungen")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = {
            if (!showSettings) {
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == Tab.CONNECT,
                        onClick = { tab = Tab.CONNECT },
                        icon = { Icon(Icons.Filled.Tv, contentDescription = null) },
                        label = { Text(Tab.CONNECT.label) }
                    )
                    NavigationBarItem(
                        selected = tab == Tab.SIDELOAD,
                        onClick = { tab = Tab.SIDELOAD },
                        icon = { Icon(Icons.Filled.Smartphone, contentDescription = null) },
                        label = { Text(Tab.SIDELOAD.label) }
                    )
                    NavigationBarItem(
                        selected = tab == Tab.FILES,
                        onClick = { tab = Tab.FILES },
                        icon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                        label = { Text(Tab.FILES.label) }
                    )
                    NavigationBarItem(
                        selected = tab == Tab.APPS,
                        onClick = { tab = Tab.APPS },
                        icon = { Icon(Icons.Filled.Apps, contentDescription = null) },
                        label = { Text(Tab.APPS.label) }
                    )
                    NavigationBarItem(
                        selected = tab == Tab.MEDIA,
                        onClick = { tab = Tab.MEDIA },
                        icon = { Icon(Icons.Filled.Videocam, contentDescription = null) },
                        label = { Text(Tab.MEDIA.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                showSettings -> SettingsScreen(state, vm)
                tab == Tab.CONNECT -> ConnectScreen(state, vm)
                tab == Tab.SIDELOAD -> SideloadScreen(state, vm)
                tab == Tab.FILES -> FilesScreen(state, vm)
                tab == Tab.APPS -> AppsScreen(state, vm)
                tab == Tab.MEDIA -> MediaScreen(state, vm)
            }
        }
    }

    state.transfer?.let { transfer ->
        AlertDialog(
            onDismissRequest = { /* transfers/installs cannot be dismissed while running */ },
            title = { Text(transfer.title) },
            text = {
                Column {
                    if (transfer.phase.isNotBlank()) {
                        Text(transfer.phase)
                        Spacer(Modifier.height(10.dp))
                    }
                    if (transfer.fraction >= 0f) {
                        LinearProgressIndicator(progress = { transfer.fraction }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Text(LocalFiles.formatBytes(transfer.doneBytes))
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (transfer.totalBytes > 0) "${(transfer.fraction * 100).toInt()} %" else ""
                            )
                            if (transfer.totalBytes > 0) {
                                Text(" / ${LocalFiles.formatBytes(transfer.totalBytes)}")
                            }
                        }
                    } else {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            Text(" Bitte warten …", modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }
}
