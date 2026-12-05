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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import com.wifiopt.app.ui.MapScreen
import com.wifiopt.app.ui.OptimiseScreen
import com.wifiopt.app.ui.SecurityScreen
import com.wifiopt.app.ui.SignalsScreen
import com.wifiopt.app.ui.ToolsScreen
import com.wifiopt.app.ui.MyWifiScreen
import com.wifiopt.app.ui.PermissionScreen
import com.wifiopt.app.ui.ScanScreen
import com.wifiopt.app.ui.SpeedScreen

private val PremiumDark = darkColorScheme(
    primary = Color(0xFF23D6B8),
    onPrimary = Color(0xFF05201B),
    secondary = Color(0xFF7FB2FF),
    background = Color(0xFF0B1420),
    onBackground = Color(0xFFEAF2FB),
    surface = Color(0xFF16273F),
    onSurface = Color(0xFFEAF2FB),
    surfaceVariant = Color(0xFF1E3350),
    onSurfaceVariant = Color(0xFF9DB2C9),
    outline = Color(0xFF34506F),
)

private val PremiumLight = lightColorScheme(
    primary = Color(0xFF00897B),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF1565C0),
    background = Color(0xFFF5F8FB),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE3E9F0),
    onSurfaceVariant = Color(0xFF52627A),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) PremiumDark else PremiumLight) { App() }
        }
    }
}

val REQUIRED_PERMISSIONS: Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    add(Manifest.permission.READ_PHONE_STATE)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_SCAN)
}.toTypedArray()

/** Permissions without which the core features can't work at all. */
private val CORE_PERMISSIONS = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
}

private enum class AppTab(val label: String) { WIFI("WiFi"), SIGNALS("Signals"), MAP("Map"), SECURITY("Security"), OPTIMISE("Optimise"), METAL("Tools") }
private val WIFI_PAGES = listOf("Networks", "Channels", "Speed", "My WiFi")

@Composable
private fun App(vm: WifiViewModel = viewModel(), signals: SignalsViewModel = viewModel()) {
    val context = LocalContext.current
    fun hasPermissions() = CORE_PERMISSIONS
        .all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    var granted by remember { mutableStateOf(hasPermissions()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasPermissions()
        if (granted) vm.scan()
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var wifiPage by rememberSaveable { mutableIntStateOf(0) }
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(granted) { if (granted) vm.scan() else vm.refreshConnection() }

    Scaffold(
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = {
                            Icon(
                                when (t) {
                                    AppTab.WIFI -> Icons.Filled.Search
                                    AppTab.SIGNALS -> Icons.Filled.Info
                                    AppTab.MAP -> Icons.Filled.LocationOn
                                    AppTab.SECURITY -> Icons.Filled.Lock
                                    AppTab.OPTIMISE -> Icons.Filled.Star
                                    AppTab.METAL -> Icons.Filled.Settings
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
            val current = AppTab.entries[tab]
            val needsPerms = current != AppTab.OPTIMISE && current != AppTab.METAL &&
                !(current == AppTab.WIFI && wifiPage >= 2)
            if (!granted && needsPerms) {
                PermissionScreen { launcher.launch(REQUIRED_PERMISSIONS) }
            } else when (current) {
                AppTab.WIFI -> Column {
                    TabRow(selectedTabIndex = wifiPage) {
                        WIFI_PAGES.forEachIndexed { i, label ->
                            Tab(selected = wifiPage == i, onClick = { wifiPage = i }, text = { Text(label) })
                        }
                    }
                    when (wifiPage) {
                        0 -> ScanScreen(state, onScan = vm::scan)
                        1 -> ChannelsScreen(state, vm.connectedAp(state), onScan = vm::scan)
                        2 -> SpeedScreen(state, onRefresh = vm::refreshConnection)
                        else -> MyWifiScreen(state, vm, granted, onRequestPermissions = { launcher.launch(REQUIRED_PERMISSIONS) })
                    }
                }
                AppTab.SIGNALS -> SignalsScreen(state, signals, onScanWifi = vm::scan)
                AppTab.MAP -> MapScreen(signals)
                AppTab.SECURITY -> SecurityScreen(state, onScan = vm::scan)
                AppTab.OPTIMISE -> OptimiseScreen(
                    state, signals, vm.connectedAp(state),
                    onScan = { vm.scan() },
                    onGoTo = { a ->
                        when (a) {
                            SettingsAction.CHANNELS_TAB -> { tab = AppTab.WIFI.ordinal; wifiPage = 1 }
                            SettingsAction.MAP_TAB -> tab = AppTab.MAP.ordinal
                            SettingsAction.ROUTER -> { tab = AppTab.WIFI.ordinal; wifiPage = 3 }
                            else -> {}
                        }
                    },
                )
                AppTab.METAL -> ToolsScreen()
            }
        }
    }
}
