package com.wifiopt.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RadialGradient
import android.graphics.Shader
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wifiopt.app.Coverage
import com.wifiopt.app.GeoMath
import com.wifiopt.app.GeoReading
import com.wifiopt.app.GeoSignalStore
import com.wifiopt.app.MapLayer
import com.wifiopt.app.SignalMapMath
import com.wifiopt.app.SignalsViewModel
import org.osmdroid.config.Configuration
import kotlinx.coroutines.delay
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.ScaleBarOverlay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Readings worse than this GPS accuracy are not recorded automatically. */
private const val AUTO_MAX_ACCURACY_M = 25f

/**
 * Street-map heat map: each reading is pinned to the phone's GPS position on OpenStreetMap,
 * so walking around builds a map of where WiFi, 4G and 5G are strong or weak.
 */
@Composable
fun StreetMapPanel(vm: SignalsViewModel) {
    val context = LocalContext.current
    val store = remember { GeoSignalStore(context) }
    val readings = remember { mutableStateListOf<GeoReading>().apply { addAll(store.load()) } }
    var layer by rememberSaveable { mutableStateOf(MapLayer.WIFI) }
    var ssidFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var auto by rememberSaveable { mutableStateOf(false) }
    var autoEvery by rememberSaveable { mutableStateOf(10) }
    var location by remember { mutableStateOf<Location?>(null) }
    var selected by remember { mutableStateOf<GeoReading?>(null) }
    var menu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var centreOn by remember { mutableStateOf<GeoPoint?>(null) }
    var fitAll by remember { mutableStateOf(0) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val text = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } ?: ""
            val incoming = GeoSignalStore.parseImport(text)
            if (incoming.isEmpty()) {
                Toast.makeText(context, "No readings found in that file", Toast.LENGTH_LONG).show()
            } else {
                val merged = GeoSignalStore.merge(readings.toList(), incoming)
                val added = merged.size - readings.size
                readings.clear(); readings.addAll(merged)
                store.save(merged)
                fitAll++
                Toast.makeText(context, "Imported $added new reading${if (added == 1) "" else "s"} (${incoming.size - added} already here)", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Couldn't import: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    val s by vm.state.collectAsStateWithLifecycle()

    DisposableEffect(Unit) { vm.startLive(); onDispose { vm.stopLive() } }
    LocationUpdates { location = it }

    // Keep the screen on while recording automatically, so a walk isn't cut short.
    val view = LocalView.current
    DisposableEffect(auto) {
        view.keepScreenOn = auto
        onDispose { view.keepScreenOn = false }
    }

    fun persist() = store.save(readings.toList())
    fun record(loc: Location): Boolean {
        if (s.wifiRssi == null && s.servingLte?.dbm == null && s.servingNr?.dbm == null) return false
        readings += GeoReading(loc.latitude, loc.longitude, loc.accuracy, s.wifiRssi, s.wifiSsid, s.servingLte?.dbm, s.servingNr?.dbm)
        persist()
        return true
    }

    // Auto: add a reading every [autoEvery] metres walked, when the GPS fix is good enough.
    LaunchedEffect(location, auto) {
        val loc = location ?: return@LaunchedEffect
        if (!auto || loc.accuracy > AUTO_MAX_ACCURACY_M) return@LaunchedEffect
        val last = readings.lastOrNull()
        if (last == null || GeoMath.distance(last.lat, last.lon, loc.latitude, loc.longitude) >= autoEvery) record(loc)
    }

    val ssids = remember(readings.size) { readings.mapNotNull { it.ssid }.distinct().sorted() }
    val shown = readings.filter { layer != MapLayer.WIFI || ssidFilter == null || it.ssid == ssidFilter }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.zIndex(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MapLayer.entries.forEach { l -> FilterChip(selected = layer == l, onClick = { layer = l }, label = { Text(l.label) }) }
                if (layer == MapLayer.WIFI && ssids.size > 1) {
                    FilterChip(selected = ssidFilter == null, onClick = { ssidFilter = null }, label = { Text("All networks") })
                    ssids.forEach { n -> FilterChip(selected = ssidFilter == n, onClick = { ssidFilter = n }, label = { Text(n) }) }
                }
            }
            val gps = location?.let { "GPS ±${it.accuracy.toInt()} m" } ?: "Waiting for GPS…"
            Text(
                "$gps · WiFi ${s.wifiRssi?.let { "$it dBm${s.wifiSsid?.let { n -> " ($n)" } ?: ""}" } ?: "—"} · " +
                    "4G ${s.servingLte?.dbm ?: "—"} · 5G ${s.servingNr?.dbm ?: "—"}",
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
            )
            if (location != null && location!!.accuracy > AUTO_MAX_ACCURACY_M) {
                Text(
                    "GPS is rough here (±${location!!.accuracy.toInt()} m). Indoors it can be tens of metres out; " +
                        "for room-by-room use the Floor plan tab.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
                )
            }
        }

        SignalStreetMap(
            readings = shown, layer = layer, me = location, centreOn = centreOn, fitAll = fitAll,
            onCentred = { centreOn = null }, onTap = { selected = it },
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
        )

        Column(Modifier.zIndex(1f).background(MaterialTheme.colorScheme.surface).heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(enabled = location != null, onClick = {
                    val loc = location ?: return@Button
                    if (!record(loc)) Toast.makeText(context, "No signal to record right now", Toast.LENGTH_SHORT).show()
                }) { Text("Record here") }
                FilterChip(selected = auto, onClick = { auto = !auto }, label = { Text(if (auto) "Auto: on" else "Auto") })
                IconButton(enabled = location != null, onClick = { location?.let { centreOn = GeoPoint(it.latitude, it.longitude) } }) {
                    Icon(Icons.Filled.LocationOn, "Centre on me")
                }
                TextButton(enabled = readings.isNotEmpty(), onClick = { fitAll++ }) { Text("Show all") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Undo last reading") }, enabled = readings.isNotEmpty(), onClick = {
                        readings.removeAt(readings.lastIndex); persist(); menu = false
                    })
                    DropdownMenuItem(text = { Text("Export GeoJSON (Google Earth, QGIS)") }, enabled = readings.isNotEmpty(), onClick = {
                        export(context, "geojson", "application/geo+json", GeoSignalStore.toGeoJson(readings)); menu = false
                    })
                    DropdownMenuItem(text = { Text("Export CSV (spreadsheet)") }, enabled = readings.isNotEmpty(), onClick = {
                        export(context, "csv", "text/csv", GeoSignalStore.toCsv(readings)); menu = false
                    })
                    DropdownMenuItem(text = { Text("Show all mapped areas") }, enabled = readings.isNotEmpty(), onClick = {
                        fitAll++; menu = false
                    })
                    DropdownMenuItem(text = { Text("Import readings (GeoJSON or CSV)") }, onClick = {
                        importer.launch(arrayOf("*/*")); menu = false
                    })
                    DropdownMenuItem(text = { Text("Clear all readings") }, enabled = readings.isNotEmpty(), onClick = {
                        confirmClear = true; menu = false
                    })
                }
            }
            if (auto) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Record every", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
                    listOf(5, 10, 25, 50).forEach { m ->
                        FilterChip(selected = autoEvery == m, onClick = { autoEvery = m }, label = { Text("$m m") })
                    }
                }
                Text("Walk around: a reading is added every $autoEvery m when GPS is within ±${AUTO_MAX_ACCURACY_M.toInt()} m. The screen stays on.",
                    style = MaterialTheme.typography.labelSmall)
            }

            selected?.let { r ->
                val fmt = SimpleDateFormat("d MMM HH:mm", Locale.UK)
                SectionCard("Reading ${fmt.format(Date(r.time))}") {
                    Text("WiFi ${r.wifi?.let { "$it dBm" } ?: "none"}${r.ssid?.let { " ($it)" } ?: ""} · 4G ${r.lte?.let { "$it dBm" } ?: "none"} · 5G ${r.nr?.let { "$it dBm" } ?: "none"}")
                    Text("GPS accuracy ±${r.accuracy.toInt()} m · ${GeoMath.coverage(r.value(layer), layer).label} ${layer.label}",
                        style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { readings.remove(r); persist(); selected = null }) { Text("Delete") }
                        TextButton(onClick = { selected = null }) { Text("Close") }
                    }
                }
            }

            SectionCard("Coverage") {
                Text(GeoMath.summary(shown, layer))
                Legend(layer)
                val weak = remember(shown.size, layer, ssidFilter) { GeoMath.weakAreas(shown, layer) }
                if (weak.isNotEmpty()) {
                    Spacer(Modifier.padding(2.dp))
                    Text("Weak ${layer.label} areas (tap to show):", style = MaterialTheme.typography.labelLarge)
                    weak.take(5).forEachIndexed { i, a ->
                        TextButton(onClick = { centreOn = GeoPoint(a.lat, a.lon) }) {
                            Text("${i + 1}. Down to ${a.worst} dBm · ${a.readings} reading${if (a.readings == 1) "" else "s"}")
                        }
                    }
                    Text(
                        if (layer == MapLayer.WIFI) "Fix weak WiFi areas by moving the router towards them, or adding a mesh node or extender halfway."
                        else "In weak mobile areas turn on WiFi Calling; a different network may be stronger there.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text("Map © OpenStreetMap contributors. Readings stay on this phone unless you export them.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear all ${readings.size} readings?") },
        text = { Text("This deletes the street-map readings from this phone. Export them first if you want to keep them.") },
        confirmButton = { TextButton(onClick = { readings.clear(); persist(); selected = null; confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Legend(layer: MapLayer) {
    Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Coverage.STRONG to 1f, Coverage.OK to 0.5f, Coverage.WEAK to 0f).forEach { (c, t) ->
            Row {
                Text("●", color = Color(GeoMath.heatArgb(t)))
                Spacer(Modifier.width(3.dp))
                Text(c.label, style = MaterialTheme.typography.labelMedium)
            }
        }
        Text("(${layer.weak} … ${layer.strong} dBm)", style = MaterialTheme.typography.labelSmall)
    }
}

/** GPS (and network) location while this screen is open. */
@SuppressLint("MissingPermission")
@Composable
private fun LocationUpdates(onLocation: (Location) -> Unit) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var best: Location? = null
        val listener = LocationListener { loc ->
            val b = best
            // A network fix only replaces a GPS fix if the GPS one is old or much less accurate.
            if (b == null || loc.provider == LocationManager.GPS_PROVIDER || loc.time - b.time > 10_000 || loc.accuracy < b.accuracy) {
                best = loc
                onLocation(loc)
            }
        }
        try {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
                if (lm.isProviderEnabled(p)) {
                    lm.getLastKnownLocation(p)?.let { listener.onLocationChanged(it) }
                    lm.requestLocationUpdates(p, 1000L, 0f, listener, Looper.getMainLooper())
                }
            }
        } catch (e: SecurityException) {
            Toast.makeText(context, "Location permission is needed for the street map", Toast.LENGTH_LONG).show()
        } catch (e: IllegalArgumentException) { /* provider missing on this phone */ }
        onDispose { lm.removeUpdates(listener) }
    }
}

/** The OpenStreetMap view with the heat overlay. */
@Composable
private fun SignalStreetMap(
    readings: List<GeoReading>,
    layer: MapLayer,
    me: Location?,
    centreOn: GeoPoint?,
    fitAll: Int,
    onCentred: () -> Unit,
    onTap: (GeoReading) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val overlay = remember { HeatOverlay() }
    var placed by remember { mutableStateOf(false) }
    val mapView = remember {
        Configuration.getInstance().apply {
            load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
            userAgentValue = context.packageName
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 4.0
            maxZoomLevel = 20.0
            controller.setZoom(6.0)
            controller.setCenter(GeoPoint(52.5, -1.9))
            overlays += overlay
            overlays += ScaleBarOverlay(this).apply { setAlignBottom(true) }
            overlays += CopyrightOverlay(context)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        mapView.onResume()
        onDispose { lifecycle.removeObserver(obs); mapView.onPause(); mapView.onDetach() }
    }

    // First view: zoomed to fit every mapped reading, otherwise where the phone is.
    LaunchedEffect(readings.isNotEmpty(), me != null) {
        if (placed) return@LaunchedEffect
        if (readings.isNotEmpty()) {
            fitReadings(mapView, readings, animate = false)
            placed = true
        } else if (me != null) {
            mapView.controller.setZoom(18.0)
            mapView.controller.setCenter(GeoPoint(me.latitude, me.longitude))
            placed = true
        }
    }
    // "Show all" button and after an import.
    LaunchedEffect(fitAll) {
        if (fitAll > 0 && readings.isNotEmpty()) { fitReadings(mapView, readings, animate = true); placed = true }
    }
    LaunchedEffect(centreOn) {
        centreOn?.let {
            if (mapView.zoomLevelDouble < 17) mapView.controller.setZoom(18.0)
            mapView.controller.animateTo(it)
            onCentred()
        }
    }

    AndroidView(factory = { mapView }, modifier = modifier) { mv ->
        overlay.readings = readings
        overlay.layer = layer
        overlay.me = me
        overlay.onTap = onTap
        mv.invalidate()
    }
}

/** Zooms and moves the map so every reading is on screen. */
private suspend fun fitReadings(mapView: MapView, readings: List<GeoReading>, animate: Boolean) {
    // The map can't fit a box until it has been laid out.
    var waited = 0
    while ((mapView.width == 0 || mapView.height == 0) && waited < 3000) { delay(50); waited += 50 }
    val lats = readings.map { it.lat }; val lons = readings.map { it.lon }
    val n = lats.max(); val s = lats.min(); val e = lons.max(); val w = lons.min()
    // A single spot (or readings all within a few metres) gets a street-level view.
    if (GeoMath.distance(n, w, s, e) < 30 || mapView.width == 0) {
        mapView.controller.setZoom(18.0)
        mapView.controller.setCenter(GeoPoint((n + s) / 2, (e + w) / 2))
        return
    }
    val pad = 0.0001 // ~10 m, so edge blobs aren't cut off
    mapView.zoomToBoundingBox(BoundingBox(n + pad, e + pad, s - pad, w - pad), animate, 80)
    if (mapView.zoomLevelDouble > 19.0) mapView.controller.setZoom(19.0)
}

/** Draws each reading as a soft coloured blob (radius in metres), plus dots and your position. */
private class HeatOverlay : Overlay() {
    var readings: List<GeoReading> = emptyList()
    var layer = MapLayer.WIFI
    var me: Location? = null
    var onTap: ((GeoReading) -> Unit)? = null

    private val blob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; color = android.graphics.Color.BLACK; isFakeBoldText = true }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 30f; color = android.graphics.Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 6f; isFakeBoldText = true
    }
    private val pt = Point()

    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val proj = map.projection
        val zoom = map.zoomLevelDouble
        val mpp = GeoMath.metresPerPixel(map.mapCenter.latitude, zoom)
        val radius = (BLOB_METRES / mpp).toFloat().coerceIn(12f, 400f)
        val w = map.width; val h = map.height

        // Strong first, weak last, so weak spots (what you're looking for) stay visible on top.
        val withValue = readings.filter { it.value(layer) != null }.sortedByDescending { it.value(layer) }
        for (r in withValue) {
            proj.toPixels(GeoPoint(r.lat, r.lon), pt)
            if (pt.x < -radius || pt.y < -radius || pt.x > w + radius || pt.y > h + radius) continue
            val t = SignalMapMath.normalise(r.value(layer)!!.toDouble(), layer)
            blob.shader = RadialGradient(
                pt.x.toFloat(), pt.y.toFloat(), radius,
                intArrayOf(GeoMath.heatArgb(t, 170), GeoMath.heatArgb(t, 110), GeoMath.heatArgb(t, 0)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), radius, blob)
        }
        blob.shader = null

        val labels = zoom >= 18.5
        for (r in readings) {
            proj.toPixels(GeoPoint(r.lat, r.lon), pt)
            if (pt.x < -20 || pt.y < -20 || pt.x > w + 20 || pt.y > h + 20) continue
            val v = r.value(layer)
            dot.color = android.graphics.Color.WHITE
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 9f, dot)
            dot.color = if (v == null) android.graphics.Color.GRAY else GeoMath.heatArgb(SignalMapMath.normalise(v.toDouble(), layer))
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 6.5f, dot)
            if (labels && v != null) {
                c.drawText("$v", pt.x + 12f, pt.y - 10f, halo)
                c.drawText("$v", pt.x + 12f, pt.y - 10f, label)
            }
        }

        me?.let { loc ->
            proj.toPixels(GeoPoint(loc.latitude, loc.longitude), pt)
            dot.color = 0x301E88E5
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), (loc.accuracy / mpp).toFloat().coerceAtMost(2000f), dot)
            dot.color = android.graphics.Color.WHITE
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 13f, dot)
            dot.color = 0xFF1E88E5.toInt()
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 9f, dot)
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, map: MapView): Boolean {
        val proj = map.projection
        var best: GeoReading? = null
        var bestD = 48f * 48f
        for (r in readings) {
            proj.toPixels(GeoPoint(r.lat, r.lon), pt)
            val dx = pt.x - e.x; val dy = pt.y - e.y
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = r }
        }
        best?.let { onTap?.invoke(it); return true }
        return false
    }

    companion object {
        /** Each reading colours roughly this many metres around it. */
        const val BLOB_METRES = 12.0
    }
}

/** Writes the export to the app's cache and opens the share sheet. */
private fun export(context: Context, ext: String, mime: String, text: String) {
    try {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.UK).format(Date())
        val file = File(dir, "signal-map-$stamp.$ext").apply { writeText(text) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Signal map $stamp")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Export signal map").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "Couldn't export: ${e.message}", Toast.LENGTH_LONG).show()
    }
}
