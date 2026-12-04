package com.wifiopt.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import android.net.wifi.WifiManager
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifiopt.app.AccessPoint
import com.wifiopt.app.Band
import com.wifiopt.app.ChannelAdvisor
import com.wifiopt.app.ChannelScore
import com.wifiopt.app.SpeedResult
import com.wifiopt.app.SpeedTest
import com.wifiopt.app.WifiUiState
import com.wifiopt.app.WifiViewModel
import com.wifiopt.app.signalQuality
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// ---------- shared bits ----------

@Composable
internal fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
internal fun Notice(text: String) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) { Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
internal fun KeyValue(key: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(key, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "—", fontWeight = FontWeight.Medium)
    }
}

internal fun signalColor(rssi: Int): Color = when {
    rssi >= -60 -> Color(0xFF2E7D32)
    rssi >= -70 -> Color(0xFF9E9D24)
    rssi >= -80 -> Color(0xFFEF6C00)
    else -> Color(0xFFC62828)
}

/** Four little bars, like the status-bar icon. */
@Composable
internal fun SignalBars(rssi: Int) {
    val level = when { rssi >= -55 -> 4; rssi >= -67 -> 3; rssi >= -78 -> 2; rssi >= -88 -> 1; else -> 0 }
    val color = signalColor(rssi)
    val off = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.size(28.dp, 20.dp)) {
        val barW = size.width / 5.5f
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRect(
                color = if (i < level) color else off,
                topLeft = Offset(i * barW * 1.45f, size.height - h),
                size = Size(barW, h),
            )
        }
    }
}

internal fun openUrl(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) { /* no browser */ }
}

internal fun openWifiSettings(context: android.content.Context) {
    val intent = if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_WIFI)
    else Intent(Settings.ACTION_WIFI_SETTINGS)
    try { context.startActivity(intent) } catch (e: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
    }
}

// ---------- Permission ----------

@Composable
fun PermissionScreen(onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Allow WiFi scanning", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(
            "Android only lets apps see nearby WiFi networks if they have Location (and on Android 13+, " +
                "Nearby devices) permission. WiFi Opt uses it only to list networks and pick the best channel. " +
                "Nothing is uploaded anywhere.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onGrant) { Text("Grant permission") }
    }
}

// ---------- Scan ----------

@Composable
fun ScanScreen(state: WifiUiState, onScan: () -> Unit) {
    var band by rememberSaveable { mutableStateOf<Band?>(null) }
    var auto by rememberSaveable { mutableStateOf(false) }
    val shown = state.aps.filter { band == null || it.band == band }

    // Auto-refresh: trigger a scan periodically while enabled. Android still rate-limits to
    // ~4 scans / 2 min, so between fresh scans it returns the latest cached results.
    LaunchedEffect(auto) {
        while (auto) { onScan(); delay(12_000) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Nearby networks", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (state.lastScanMillis == 0L) "Not scanned yet"
                    else "${state.aps.size} found · strongest first · " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.lastScanMillis)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.scanning) CircularProgressIndicator(Modifier.size(24.dp))
            else Button(onClick = onScan) { Text("Scan") }
        }

        if (state.connection != null) LiveSignalGraph()

        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = band == null, onClick = { band = null }, label = { Text("All") })
            listOf(Band.GHZ_2_4, Band.GHZ_5, Band.GHZ_6).forEach { b ->
                FilterChip(selected = band == b, onClick = { band = b }, label = { Text(b.label) })
            }
            FilterChip(selected = auto, onClick = { auto = !auto }, label = { Text(if (auto) "Auto ●" else "Auto") })
        }
        if (!state.locationEnabled) Notice("Location is turned off. Android won't return WiFi scan results until it's on.")
        state.message?.let { Notice(it) }
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.bssid + it.frequencyMhz }) { ap -> ApRow(ap, connected = ap.bssid.equals(state.connection?.bssid, true)) }
        }
    }
}

/** A live line graph of the connected network's signal, sampled twice a second. */
@Composable
private fun LiveSignalGraph() {
    val context = LocalContext.current
    val wifi = remember { context.applicationContext.getSystemService(WifiManager::class.java) }
    val history = remember { mutableStateListOf<Int>() }
    LaunchedEffect(Unit) {
        while (true) {
            val r = try {
                @Suppress("DEPRECATION") val v = wifi?.connectionInfo?.rssi ?: 0
                if (v == 0 || v < -127) 0 else v
            } catch (_: Throwable) { 0 }
            if (r != 0) { history.add(r); if (history.size > 60) history.removeAt(0) }
            delay(500)
        }
    }
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            val last = history.lastOrNull()
            Text(
                "Connected signal (live)" + if (last != null) " · $last dBm · ${signalQuality(last)}" else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Canvas(Modifier.fillMaxWidth().height(80.dp)) {
                val n = history.size
                if (n >= 2) {
                    val dx = size.width / (n - 1).toFloat()
                    fun yOf(r: Int) = size.height * (1f - ((r + 90).coerceIn(0, 60) / 60f))
                    for (i in 1 until n) {
                        drawLine(
                            Color(0xFF23D6B8),
                            Offset((i - 1) * dx, yOf(history[i - 1])),
                            Offset(i * dx, yOf(history[i])),
                            strokeWidth = 4f,
                        )
                    }
                }
            }
        }
    }
}

private val OUI = mapOf(
    "00:1A:11" to "Google", "3C:5A:B4" to "Google", "F4:F5:E8" to "Google",
    "B0:39:56" to "Netgear", "A0:40:A0" to "Netgear", "20:E5:2A" to "Netgear",
    "50:C7:BF" to "TP-Link", "C0:06:C3" to "TP-Link", "AC:84:C6" to "TP-Link",
    "00:1D:D8" to "Microsoft", "68:7F:74" to "Cisco", "00:0C:29" to "VMware",
    "E0:91:F5" to "Samsung", "88:36:6C" to "Samsung", "DC:A6:32" to "Raspberry Pi",
    "B8:27:EB" to "Raspberry Pi", "AC:22:0B" to "Asus", "2C:FD:A1" to "Asus",
    "00:1C:DF" to "BT", "F8:8F:CA" to "BT/Plusnet", "A0:63:91" to "Virgin Media",
    "64:7C:34" to "Sky", "F4:92:BF" to "Sky", "00:90:4C" to "TalkTalk",
)

private fun vendorOf(bssid: String): String = OUI[bssid.uppercase().take(8)] ?: ""

@Composable
private fun ApRow(ap: AccessPoint, connected: Boolean) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = if (connected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SignalBars(ap.rssi)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ap.ssid + if (connected) "  (connected)" else "",
                    fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
                Text(
                    listOf(
                        "${ap.band.label} · ch ${ap.channel}",
                        "${ap.widthMhz} MHz",
                        ap.standard,
                        ap.security,
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
                val vendor = vendorOf(ap.bssid)
                Text(
                    ap.bssid + if (vendor.isNotBlank()) " · $vendor" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${ap.rssi} dBm", color = signalColor(ap.rssi), fontWeight = FontWeight.Bold)
                Text(signalQuality(ap.rssi), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---------- Channels ----------

@Composable
fun ChannelsScreen(state: WifiUiState, connected: AccessPoint?, onScan: () -> Unit) {
    val ownSsid = state.connection?.ssid
    val cur = state.connection
    val rec2 = ChannelAdvisor.recommend2g(state.aps, ownSsid, cur?.channel?.takeIf { cur.band == Band.GHZ_2_4 })
    val rec5 = ChannelAdvisor.recommend5g(state.aps, ownSsid, cur?.channel?.takeIf { cur.band == Band.GHZ_5 })
    val tips = ChannelAdvisor.tips(state.aps, connected)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Channel advisor", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (state.scanning) CircularProgressIndicator(Modifier.size(24.dp))
            else OutlinedButton(onClick = onScan) { Text("Rescan") }
        }
        Text(
            "Scores count nearby networks weighted by how strongly you hear them. Your own network" +
                (ownSsid?.let { " (\"$it\")" } ?: "") + " is left out. Scan from where you use WiFi most.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (state.aps.isEmpty()) {
            Notice("No scan data yet. Tap Rescan.")
            return@Column
        }
        SectionCard("2.4 GHz") {
            Text(rec2.summary)
            Spacer(Modifier.height(8.dp))
            ChannelChart(rec2.scores, best = rec2.bestChannel, current = rec2.currentChannel)
        }
        SectionCard("5 GHz") {
            Text(rec5.summary)
            Spacer(Modifier.height(8.dp))
            ChannelChart(rec5.scores, best = rec5.bestChannel, current = rec5.currentChannel)
            Text("Channels marked * are DFS (radar) channels.", style = MaterialTheme.typography.bodySmall)
        }
        if (tips.isNotEmpty()) {
            SectionCard("Tips") {
                tips.forEach { Text("• $it", Modifier.padding(vertical = 3.dp)) }
            }
        }
    }
}

@Composable
private fun ChannelChart(scores: List<ChannelScore>, best: Int?, current: Int?) {
    val max = (scores.maxOfOrNull { it.congestion } ?: 1.0).coerceAtLeast(1.0)
    Column {
        scores.forEach { s ->
            val color = when (s.channel) {
                best -> Color(0xFF2E7D32)
                current -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outline
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${s.channel}${if (s.dfs) "*" else ""}",
                    Modifier.width(40.dp), fontSize = 12.sp,
                    color = if (s.dfs) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                Canvas(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(3.dp))) {
                    val w = (s.congestion / max).toFloat().coerceIn(0.02f, 1f) * size.width
                    drawRect(color, size = Size(w, size.height))
                }
                Text(
                    buildString {
                        append(" ${s.networks}")
                        if (s.channel == best) append(" ✓ best")
                        if (s.channel == current) append(" ← yours")
                    },
                    Modifier.width(90.dp), fontSize = 12.sp,
                )
            }
        }
    }
}

// ---------- Speed ----------

@Composable
fun SpeedScreen(state: WifiUiState, onRefresh: () -> Unit) {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<SpeedResult?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val running = job?.isActive == true

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("Speed & latency", style = MaterialTheme.typography.titleLarge)
        Text(
            "Uses Cloudflare's public speed-test servers. Uses roughly 50–300 MB of data on fast connections.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))
        Row {
            Button(
                enabled = !running,
                onClick = {
                    onRefresh()
                    result = SpeedResult(phase = "Starting…")
                    job = scope.launch {
                        SpeedTest.run(state.connection?.gateway) { r -> result = r }
                        job = null
                    }
                },
            ) { Text(if (running) "Testing…" else "Start test") }
            Spacer(Modifier.width(8.dp))
            if (running) OutlinedButton(onClick = { job?.cancel(); job = null; result = result?.copy(phase = "Cancelled") }) { Text("Stop") }
        }
        if (state.connection == null) Notice("You're not on WiFi right now, so this will test your mobile data connection.")
        result?.let { r ->
            SectionCard(r.phase) {
                KeyValue("Router latency (WiFi only)", r.routerPingMs?.let { "%.0f ms".format(it) })
                KeyValue("Internet latency", r.pingMs?.let { "%.0f ms".format(it) })
                KeyValue("Jitter", r.jitterMs?.let { "%.0f ms".format(it) })
                KeyValue("Download", r.downloadMbps?.let { "%.1f Mbps".format(it) })
                KeyValue("Upload", r.uploadMbps?.let { "%.1f Mbps".format(it) })
                r.error?.let { Text("Error: $it", color = MaterialTheme.colorScheme.error) }
            }
            if (r.phase == "Done") {
                SectionCard("What this means") { speedAdvice(r, state).forEach { Text("• $it", Modifier.padding(vertical = 3.dp)) } }
            }
        }
    }
}

private fun speedAdvice(r: SpeedResult, s: WifiUiState): List<String> {
    val out = mutableListOf<String>()
    val link = s.connection?.linkSpeedMbps
    val router = r.routerPingMs
    if (router != null && router > 20) out += "Latency to your router is high (${router.toInt()} ms). That points to a WiFi problem: weak signal, interference or a busy channel. Check the Channels tab."
    if (router != null && router <= 10 && (r.pingMs ?: 0.0) > 60) out += "WiFi to your router is fine, but internet latency is high. The slowdown is likely your internet provider, not your WiFi."
    if (link != null && r.downloadMbps != null && link > 0 && r.downloadMbps < link * 0.25 && link < 150) {
        out += "Your phone's WiFi link is only $link Mbps. Moving closer to the router or switching to 5 GHz will raise it."
    }
    if (link != null && r.downloadMbps != null && r.downloadMbps < link * 0.25 && link >= 150) {
        out += "Your WiFi link ($link Mbps) is much faster than the measured download, so your internet plan or provider is probably the limit."
    }
    if ((r.jitterMs ?: 0.0) > 30) out += "High jitter can make video calls and gaming choppy. A less crowded channel or a wired connection helps."
    if (out.isEmpty()) out += "Everything looks healthy."
    return out
}

// ---------- My WiFi ----------

@Composable
fun MyWifiScreen(state: WifiUiState, vm: WifiViewModel, hasPermission: Boolean, onRequestPermissions: () -> Unit) {
    val context = LocalContext.current
    val c = state.connection
    val connectedAp = vm.connectedAp(state)
    val rec2 = ChannelAdvisor.recommend2g(state.aps, c?.ssid, c?.channel?.takeIf { c.band == Band.GHZ_2_4 })
    val rec5 = ChannelAdvisor.recommend5g(state.aps, c?.ssid, c?.channel?.takeIf { c.band == Band.GHZ_5 })

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("My WiFi", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { vm.refreshConnection() }) { Text("Refresh") }
        }
        if (!hasPermission) {
            Notice("Without Location permission Android hides your network's name.")
            TextButton(onClick = onRequestPermissions) { Text("Grant permission") }
        }

        SectionCard("Current connection") {
            if (c == null) Text("Not connected to WiFi.")
            else {
                KeyValue("Network", c.ssid ?: "(hidden by Android)")
                KeyValue("Signal", "${c.rssi} dBm · ${signalQuality(c.rssi)}")
                KeyValue("Band / channel", "${c.band.label} · ch ${c.channel}")
                connectedAp?.let { KeyValue("Channel width", "${it.widthMhz} MHz") }
                if (c.standard.isNotBlank()) KeyValue("Standard", c.standard)
                KeyValue("Link speed", "${c.linkSpeedMbps} Mbps")
                if (c.txSpeedMbps != null || c.rxSpeedMbps != null) KeyValue("Tx / Rx", "${c.txSpeedMbps ?: "?"} / ${c.rxSpeedMbps ?: "?"} Mbps")
                connectedAp?.let { KeyValue("Security", it.security) }
                KeyValue("Phone IP", c.ipAddress)
                KeyValue("Router (gateway)", c.gateway)
                KeyValue("DNS", c.dns.joinToString(", ").ifBlank { null })
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { openWifiSettings(context) }) { Text("Open Android WiFi settings") }
        }

        RouterHelper(state, c?.gateway, rec2.bestChannel, rec5.bestChannel, connectedAp)
        SuggestNetworkCard(vm)
    }
}

@Composable
private fun RouterHelper(state: WifiUiState, gateway: String?, best2: Int?, best5: Int?, ap: AccessPoint?) {
    val context = LocalContext.current
    val checked = remember { mutableStateMapOf<Int, Boolean>() }
    SectionCard("Router helper (your own router only)") {
        Text(
            "Changes to the network itself are made on your router. Open its admin page and sign in with the " +
                "router's admin password (often printed on a sticker on the router). Then work through this list.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        Row {
            Button(enabled = gateway != null, onClick = { openUrl(context, "http://$gateway") }) {
                Text(if (gateway != null) "Open http://$gateway" else "Connect to WiFi first")
            }
        }
        if (gateway != null) {
            TextButton(onClick = { openUrl(context, "https://$gateway") }) { Text("Try https://$gateway instead") }
        }
        Spacer(Modifier.height(4.dp))
        val items = buildList {
            if (best2 != null) add("Wireless 2.4 GHz: set Channel to $best2 (not Auto) and Channel width to 20 MHz.")
            if (best5 != null) add("Wireless 5 GHz: set Channel to $best5 and Channel width to 80 MHz.")
            if (ap != null && (ap.security == "WPA" || ap.security == "WEP" || ap.security == "Open"))
                add("Security: change to WPA2-Personal (AES) or WPA2/WPA3 mixed.")
            else add("Security: use WPA2-Personal (AES) or WPA3. Avoid WEP, WPA and TKIP.")
            add("Turn off WPS. It's a common way into home networks.")
            add("Change the router's admin password from the default.")
            add("Update the router firmware (often under Administration or System).")
            add("If there's a Band steering / Smart Connect option, turn it on so devices pick 5 GHz when they can.")
            add("Enable WMM / QoS if available, to keep calls smooth during downloads.")
            add("Place the router high, central and in the open; rescan afterwards to check the signal.")
        }
        items.forEachIndexed { i, text ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked[i] == true, onCheckedChange = { checked[i] = it })
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (state.aps.isEmpty()) Text("Run a scan first so the channel advice is based on your surroundings.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SuggestNetworkCard(vm: WifiViewModel) {
    var ssid by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var wpa3 by rememberSaveable { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    SectionCard("Preferred networks on this phone") {
        Text(
            "Suggest a network you have the password for, so Android prefers it automatically (for example your " +
                "5 GHz network). This only changes this phone.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(ssid, { ssid = it }, label = { Text("Network name (SSID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            pass, { pass = it }, label = { Text("Password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = wpa3, onCheckedChange = { wpa3 = it })
            Spacer(Modifier.width(8.dp))
            Text("Network uses WPA3")
        }
        Row {
            Button(enabled = ssid.isNotBlank(), onClick = { msg = vm.suggestNetwork(ssid.trim(), pass, wpa3); pass = "" }) { Text("Suggest") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { msg = vm.clearSuggestions() }) { Text("Remove all") }
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
