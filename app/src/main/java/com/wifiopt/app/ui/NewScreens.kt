package com.wifiopt.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifiopt.app.AccessPoint
import com.wifiopt.app.Band
import com.wifiopt.app.CellReading
import com.wifiopt.app.LiveSample
import com.wifiopt.app.MapLayer
import com.wifiopt.app.MapPoint
import com.wifiopt.app.Optimiser
import com.wifiopt.app.RiskLevel
import com.wifiopt.app.SecurityRating
import com.wifiopt.app.SettingsAction
import com.wifiopt.app.SignalMapMath
import com.wifiopt.app.SignalMapStore
import com.wifiopt.app.SignalsState
import com.wifiopt.app.SignalsViewModel
import com.wifiopt.app.Status
import com.wifiopt.app.WifiUiState
import com.wifiopt.app.cellQuality

private val WIFI_COLOR = Color(0xFF1E88E5)
private val LTE_COLOR = Color(0xFFFB8C00)
private val NR_COLOR = Color(0xFF8E24AA)

private val WEAK = Color(0xFFD32F2F)
private val MID = Color(0xFFFBC02D)
private val STRONG = Color(0xFF2E7D32)

/** 0 = weak (red) → 0.5 yellow → 1 strong (green). */
private fun heatColor(t: Float): Color =
    if (t < 0.5f) lerp(WEAK, MID, t * 2f) else lerp(MID, STRONG, (t - 0.5f) * 2f)

// ======================================================================
// Signals: live meter + mobile + Bluetooth + GPS
// ======================================================================

@Composable
fun SignalsScreen(wifi: WifiUiState, vm: SignalsViewModel, onScanWifi: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { vm.startLive(); onDispose { vm.stopLive(); vm.stopGnss() } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("All signals", style = MaterialTheme.typography.titleLarge)
        Text("Live readings from every radio your phone exposes to apps. Updates every second.", style = MaterialTheme.typography.bodySmall)
        s.message?.let { Notice(it) }

        SectionCard("Live meter (last 2 minutes)") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendDot(WIFI_COLOR, "WiFi ${s.wifiRssi?.let { "$it dBm" } ?: "—"}")
                LegendDot(LTE_COLOR, "4G ${s.servingLte?.dbm?.let { "$it" } ?: "—"}")
                LegendDot(NR_COLOR, "5G ${s.servingNr?.dbm?.let { "$it" } ?: "—"}")
            }
            Spacer(Modifier.height(6.dp))
            LiveChart(s.history)
            Text("Walk around with this open to see where signal rises and drops.", style = MaterialTheme.typography.bodySmall)
        }

        SectionCard("Mobile network: ${s.networkLabel.ifBlank { "reading…" }}") {
            if (s.cells.isEmpty()) Text("No cells reported yet. A SIM and Location permission are needed.")
            s.cells.take(12).forEach { CellRow(it) }
            if (s.cells.size > 12) Text("+${s.cells.size - 12} more neighbour cells", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "RSRP = signal strength (−80 excellent, −100 fair, −110 weak). RSRQ/SINR = signal quality; " +
                    "high SINR (above 13 dB) means fast data.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        SectionCard("WiFi") {
            val byBand = wifi.aps.groupingBy { it.band }.eachCount()
            KeyValue("Networks heard", wifi.aps.size.toString())
            KeyValue("2.4 / 5 / 6 GHz", "${byBand[Band.GHZ_2_4] ?: 0} / ${byBand[Band.GHZ_5] ?: 0} / ${byBand[Band.GHZ_6] ?: 0}")
            KeyValue("Strongest", wifi.aps.firstOrNull()?.let { "${it.ssid} (${it.rssi} dBm)" })
            KeyValue("Your connection", wifi.connection?.let { "${it.ssid ?: "?"} · ${it.rssi} dBm · ${it.band.label}" })
            TextButton(onClick = onScanWifi) { Text("Rescan WiFi") }
        }

        SectionCard("Bluetooth devices nearby") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (s.bleScanning) "Scanning for 10 seconds…" else "${s.ble.size} devices found",
                    Modifier.weight(1f),
                )
                if (s.bleScanning) CircularProgressIndicator(Modifier.size(20.dp))
                else OutlinedButton(onClick = { vm.scanBluetooth() }) { Text("Scan") }
            }
            s.bleMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            s.ble.take(25).forEach { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(d.name ?: d.address, Modifier.weight(1f), maxLines = 1)
                    Text("${d.rssi} dBm", color = signalColor(d.rssi + 20)) // BLE runs ~20 dB lower than WiFi
                }
            }
            Text("Lots of Bluetooth devices can add a little interference on 2.4 GHz WiFi.", style = MaterialTheme.typography.bodySmall)
        }

        SectionCard("GPS / satellites") {
            val g = s.gnss
            if (g == null) {
                Text("Start to see how many satellites your phone can hear. Works best outdoors or near a window.")
                OutlinedButton(onClick = { vm.startGnss() }) { Text("Start GPS") }
            } else {
                KeyValue("Satellites in view", g.satellites.toString())
                KeyValue("Used for location", g.usedInFix.toString())
                KeyValue("Average strength", "%.0f dB-Hz".format(g.avgCn0))
                KeyValue("Systems", g.constellations.entries.joinToString { "${it.key} ${it.value}" })
                OutlinedButton(onClick = { vm.stopGnss() }) { Text("Stop GPS") }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(text, fontSize = 12.sp)
    }
}

@Composable
private fun LiveChart(history: List<LiveSample>) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val top = -30f; val bottom = -130f
        fun y(v: Int) = ((top - v) / (top - bottom)).coerceIn(0f, 1f) * size.height
        val paint = android.graphics.Paint().apply { color = labelColor; textSize = 26f; isAntiAlias = true }
        for (v in listOf(-50, -70, -90, -110)) {
            drawLine(grid, Offset(0f, y(v)), Offset(size.width, y(v)), strokeWidth = 1f)
            drawContext.canvas.nativeCanvas.drawText("$v", 4f, y(v) - 4f, paint)
        }
        if (history.size < 2) return@Canvas
        val n = 120
        val step = size.width / (n - 1)
        val offset = n - history.size
        fun line(sel: (LiveSample) -> Int?, color: Color) {
            val path = Path()
            var started = false
            history.forEachIndexed { i, smp ->
                val v = sel(smp)
                if (v == null) { started = false; return@forEachIndexed }
                val x = (offset + i) * step
                if (!started) { path.moveTo(x, y(v)); started = true } else path.lineTo(x, y(v))
            }
            drawPath(path, color, style = Stroke(width = 4f))
        }
        line({ it.wifi }, WIFI_COLOR)
        line({ it.lte }, LTE_COLOR)
        line({ it.nr }, NR_COLOR)
    }
}

@Composable
private fun CellRow(c: CellReading) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        colors = if (c.registered) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(10.dp)) {
            Row {
                Text(
                    "${c.tech}${if (c.registered) " · in use" else " · neighbour"}${c.operator?.let { " · $it" } ?: ""}",
                    Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                )
                Text(c.dbm?.let { "$it dBm" } ?: "—", fontWeight = FontWeight.Bold, color = c.dbm?.let { signalColor(it + 30) } ?: Color.Unspecified)
            }
            Text(
                listOfNotNull(
                    cellQuality(c.dbm),
                    c.quality?.let { "RSRQ $it dB" },
                    c.sinr?.let { "SINR $it dB" },
                    c.band?.let { "band $it" },
                    c.channel?.let { "ch $it" },
                    c.cellId?.let { "cell $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

// ======================================================================
// Signal map
// ======================================================================

@Composable
fun MapScreen(vm: SignalsViewModel) {
    var mode by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = mode) {
            Tab(selected = mode == 0, onClick = { mode = 0 }, text = { Text("Street map") })
            Tab(selected = mode == 1, onClick = { mode = 1 }, text = { Text("Floor plan") })
        }
        if (mode == 0) StreetMapPanel(vm) else FloorPlanMap(vm)
    }
}

/** Indoor map: the user taps where they stand on a grid that stands for their floor plan. */
@Composable
private fun FloorPlanMap(vm: SignalsViewModel) {
    val context = LocalContext.current
    val store = remember { SignalMapStore(context) }
    val points = remember { mutableStateListOf<MapPoint>().apply { addAll(store.load()) } }
    var layer by rememberSaveable { mutableStateOf(MapLayer.WIFI) }
    val s by vm.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { vm.startLive(); onDispose { vm.stopLive() } }

    fun persist() = store.save(points.toList())

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("Signal map", style = MaterialTheme.typography.titleLarge)
        Text(
            "Treat the grid as a floor plan of your home. Stand somewhere, tap where you are on the grid, then walk " +
                "to another spot and repeat. Each tap records WiFi, 4G and 5G at that spot. More taps = a more detailed map.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MapLayer.entries.forEach { l ->
                FilterChip(selected = layer == l, onClick = { layer = l }, label = { Text(l.label) })
            }
        }
        Text(
            "Now: WiFi ${s.wifiRssi?.let { "$it dBm" } ?: "—"} · 4G ${s.servingLte?.dbm ?: "—"} · 5G ${s.servingNr?.dbm ?: "—"}",
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(6.dp))
        Heatmap(points, layer) { x, y ->
            points += MapPoint(x, y, s.wifiRssi, s.servingLte?.dbm, s.servingNr?.dbm)
            persist()
        }
        // Legend
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Weak ${layer.weak}", fontSize = 12.sp)
            Canvas(Modifier.weight(1f).height(10.dp).padding(horizontal = 6.dp)) {
                val steps = 40
                for (i in 0 until steps) {
                    drawRect(heatColor(i / (steps - 1f)), Offset(i * size.width / steps, 0f), Size(size.width / steps + 1, size.height))
                }
            }
            Text("${layer.strong} Strong", fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = points.isNotEmpty(), onClick = { points.removeAt(points.lastIndex); persist() }) { Text("Undo") }
            OutlinedButton(enabled = points.isNotEmpty(), onClick = { points.clear(); persist() }) { Text("Clear map") }
        }
        SectionCard("What the map shows") {
            Text(SignalMapMath.summary(points, layer))
            Spacer(Modifier.height(4.dp))
            Text(
                "Colours between your taps are estimated from the nearest measurements and fade out where you haven't measured.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun Heatmap(points: List<MapPoint>, layer: MapLayer, onTap: (Float, Float) -> Unit) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val cols = 30; val rows = 40
    // Pre-compute the colour of each cell; recomputed only when points or layer change.
    val cells = remember(points.size, points.lastOrNull(), layer) {
        Array(rows) { r ->
            Array(cols) { c ->
                val x = (c + 0.5f) / cols; val y = (r + 0.5f) / rows
                val v = SignalMapMath.estimate(points, layer, x, y)
                if (v == null) null else {
                    val conf = SignalMapMath.confidence(points, layer, x, y)
                    heatColor(SignalMapMath.normalise(v, layer)).copy(alpha = 0.12f + 0.78f * conf)
                }
            }
        }
    }
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(0.75f).clip(RoundedCornerShape(8.dp)).background(bg)
            .pointerInput(Unit) {
                detectTapGestures { pos -> onTap(pos.x / size.width, pos.y / size.height) }
            }
    ) {
        val cw = size.width / cols; val ch = size.height / rows
        for (r in 0 until rows) for (c in 0 until cols) {
            cells[r][c]?.let { drawRect(it, Offset(c * cw, r * ch), Size(cw + 0.5f, ch + 0.5f)) }
        }
        // Light grid every 5 cells, like floor tiles.
        for (c in 0..cols step 5) drawLine(gridColor, Offset(c * cw, 0f), Offset(c * cw, size.height), 1f)
        for (r in 0..rows step 5) drawLine(gridColor, Offset(0f, r * ch), Offset(size.width, r * ch), 1f)
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.BLACK; textSize = 28f; isAntiAlias = true; isFakeBoldText = true
        }
        points.forEach { p ->
            val v = p.value(layer)
            val centre = Offset(p.x * size.width, p.y * size.height)
            drawCircle(Color.White, 11f, centre)
            drawCircle(if (v == null) Color.Gray else heatColor(SignalMapMath.normalise(v.toDouble(), layer)), 8f, centre)
            if (v != null) drawContext.canvas.nativeCanvas.drawText("$v", centre.x + 12f, centre.y - 8f, paint)
        }
    }
}

// ======================================================================
// Security
// ======================================================================

@Composable
fun SecurityScreen(wifi: WifiUiState, onScan: () -> Unit) {
    val ranked = remember(wifi.aps) { SecurityRating.rank(wifi.aps) }
    var expanded by remember { mutableStateOf<String?>(null) }
    val counts = ranked.groupingBy { it.level }.eachCount()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Network security", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (wifi.scanning) CircularProgressIndicator(Modifier.size(24.dp)) else OutlinedButton(onClick = onScan) { Text("Rescan") }
        }
        Text(
            "Nearby networks ranked from least to most secure, based on the security they advertise. " +
                "Use it to avoid unsafe networks and to check your own.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (ranked.isEmpty()) { Notice("No scan results yet. Tap Rescan."); return@Column }
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RiskLevel.entries.forEach { l -> Text("${l.label}: ${counts[l] ?: 0}", fontSize = 12.sp, color = riskColor(l)) }
        }
        ranked.forEach { a ->
            val mine = a.ap.ssid == wifi.connection?.ssid
            val key = a.ap.bssid + a.ap.frequencyMhz
            Card(
                onClick = { expanded = if (expanded == key) null else key },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(riskColor(a.level)))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.ap.ssid + if (mine) "  (your network)" else "", fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${a.protocol} · ${a.ap.band.label} · ${a.ap.rssi} dBm", style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(a.level.label, color = riskColor(a.level), fontWeight = FontWeight.Bold)
                            Text("risk ${a.score}/100", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { a.score / 100f }, color = riskColor(a.level),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    if (expanded == key || mine) {
                        Spacer(Modifier.height(6.dp))
                        a.issues.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        Text(a.advice, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        SectionCard("Staying safe on public WiFi") {
            Text("• Prefer your mobile data over Open or WEP networks for banking or logins.")
            Text("• Turn off \"Auto-connect\" for public networks you don't trust.")
            Text("• A hidden network name doesn't make a network secure.")
        }
    }
}

private fun riskColor(l: RiskLevel) = when (l) {
    RiskLevel.CRITICAL -> Color(0xFFB71C1C)
    RiskLevel.HIGH -> Color(0xFFE64A19)
    RiskLevel.MEDIUM -> Color(0xFFF9A825)
    RiskLevel.LOW -> Color(0xFF7CB342)
    RiskLevel.MINIMAL -> Color(0xFF2E7D32)
}

// ======================================================================
// Optimise
// ======================================================================

@Composable
fun OptimiseScreen(
    wifi: WifiUiState,
    signals: SignalsViewModel,
    connectedAp: AccessPoint?,
    onScan: () -> Unit,
    onGoTo: (SettingsAction) -> Unit,
) {
    val s by signals.state.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { signals.startLive(); onDispose { signals.stopLive() } }
    val context = LocalContext.current
    val tips = Optimiser.tips(wifi, s, connectedAp)
    val score = Optimiser.score(tips)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Optimise", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onScan) { Text("Re-check") }
        }
        Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { score / 100f }, modifier = Modifier.size(72.dp), strokeWidth = 8.dp,
                        color = heatColor(score / 100f),
                    )
                    Text("$score", fontWeight = FontWeight.Bold, fontSize = 22.sp)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Connection health", fontWeight = FontWeight.SemiBold)
                    Text(
                        "${tips.count { it.status == Status.BAD }} problems, ${tips.count { it.status == Status.WARN }} improvements. " +
                            "Fix red items first.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        tips.forEach { t ->
            Card(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = when (t.status) {
                        Status.BAD -> Color(0x33D32F2F)
                        Status.WARN -> Color(0x33FBC02D)
                        Status.GOOD -> Color(0x332E7D32)
                        Status.INFO -> MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("${t.category.uppercase()} · ${statusLabel(t.status)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t.title, fontWeight = FontWeight.SemiBold)
                    Text(t.detail, style = MaterialTheme.typography.bodySmall)
                    t.action?.let { a ->
                        TextButton(onClick = {
                            if (!openSettings(context, a, wifi.connection?.gateway)) onGoTo(a)
                        }) { Text(a.label) }
                    }
                }
            }
        }
        Text(
            "Samsung menu names are for One UI on the Galaxy S22 and can differ slightly between versions.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private fun statusLabel(s: Status) = when (s) {
    Status.BAD -> "Fix"; Status.WARN -> "Improve"; Status.GOOD -> "Good"; Status.INFO -> "Tip"
}

/** Opens a system settings screen. Returns false for in-app destinations (tabs). */
private fun openSettings(context: Context, a: SettingsAction, gateway: String?): Boolean {
    val action = when (a) {
        SettingsAction.WIFI -> Settings.ACTION_WIFI_SETTINGS
        SettingsAction.MOBILE_NETWORK -> Settings.ACTION_DATA_ROAMING_SETTINGS
        SettingsAction.WIRELESS -> Settings.ACTION_WIRELESS_SETTINGS
        SettingsAction.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
        SettingsAction.DATA_USAGE -> Settings.ACTION_DATA_USAGE_SETTINGS
        SettingsAction.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY
        SettingsAction.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
        SettingsAction.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
        SettingsAction.SYSTEM_UPDATE -> Settings.ACTION_DEVICE_INFO_SETTINGS
        SettingsAction.ROUTER -> {
            if (gateway != null) openUrl(context, "http://$gateway")
            return gateway != null
        }
        SettingsAction.CHANNELS_TAB, SettingsAction.MAP_TAB -> return false
    }
    return try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: ActivityNotFoundException) {
        try { context.startActivity(Intent(Settings.ACTION_SETTINGS)); true } catch (e2: Exception) { false }
    }
}
