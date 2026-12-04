package com.wifiopt.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifiopt.app.ui.ChannelsScreen
import com.wifiopt.app.ui.MyWifiScreen
import com.wifiopt.app.ui.PermissionScreen
import com.wifiopt.app.ui.ScanScreen
import com.wifiopt.app.ui.SpeedScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme(primary = Color(0xFF90CAF9))
                else lightColorScheme(primary = Color(0xFF1565C0))
            ) { App() }
        }
    }
}

val REQUIRED_PERMISSIONS: Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
}.toTypedArray()

private enum class Tab(val label: String) { SCAN("Scan"), CHANNELS("Channels"), SPEED("Speed"), MY_WIFI("My WiFi") }

@Composable
private fun App(vm: WifiViewModel = viewModel()) {
    val context = LocalContext.current
    fun hasPermissions() = REQUIRED_PERMISSIONS
        .filter { it != Manifest.permission.ACCESS_COARSE_LOCATION }
        .all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    var granted by remember { mutableStateOf(hasPermissions()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasPermissions()
        if (granted) vm.scan()
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(granted) { if (granted) vm.scan() else vm.refreshConnection() }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.SCAN -> Icons.Filled.Search
                                    Tab.CHANNELS -> Icons.Filled.Build
                                    Tab.SPEED -> Icons.Filled.PlayArrow
                                    Tab.MY_WIFI -> Icons.Filled.Home
                                },
                                contentDescription = null,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            val needsPerms = Tab.entries[tab] in setOf(Tab.SCAN, Tab.CHANNELS)
            if (!granted && needsPerms) {
                PermissionScreen { launcher.launch(REQUIRED_PERMISSIONS) }
            } else when (Tab.entries[tab]) {
                Tab.SCAN -> ScanScreen(state, onScan = vm::scan)
                Tab.CHANNELS -> ChannelsScreen(state, vm.connectedAp(state), onScan = vm::scan)
                Tab.SPEED -> SpeedScreen(state, onRefresh = vm::refreshConnection)
                Tab.MY_WIFI -> MyWifiScreen(state, vm, granted, onRequestPermissions = { launcher.launch(REQUIRED_PERMISSIONS) })
            }
        }
    }
}
