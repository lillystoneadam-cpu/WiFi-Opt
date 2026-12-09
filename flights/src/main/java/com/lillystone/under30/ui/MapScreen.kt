package com.lillystone.under30.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lillystone.under30.data.AIRPORTS
import com.lillystone.under30.data.Deal
import com.lillystone.under30.data.FeedParser
import com.lillystone.under30.data.Places
import com.lillystone.under30.data.Repo
import com.lillystone.under30.data.airportGroupOf
import com.lillystone.under30.data.point
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

@Composable
fun MapScreen(open: (String) -> Unit) {
    val ctx = LocalContext.current
    val repo = Repo.get(ctx)
    val feed by repo.feed.collectAsState()
    val tier by repo.tier.collectAsState()
    val excluded by repo.excluded.collectAsState()
    var from by remember { mutableStateOf("ALL") }
    var selected by remember { mutableStateOf<String?>(null) }
    var fitTick by remember { mutableIntStateOf(0) }

    val shown = feed?.deals.orEmpty()
        .filter { FeedParser.isLive(it, tier, excluded) && (from == "ALL" || airportGroupOf(it.from) == from) && it.point() != null }
    // One pin per destination: the cheapest fare there.
    val pins = shown.groupBy { it.to }.values.map { list -> list.minBy { it.price } }
    val chosen = pins.firstOrNull { it.id == selected }

    val mapView = remember {
        Configuration.getInstance().apply {
            load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
            userAgentValue = ctx.packageName
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
        }
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 14.0
            isHorizontalMapRepetitionEnabled = false
            isVerticalMapRepetitionEnabled = false
            controller.setZoom(4.5)
            controller.setCenter(GeoPoint(47.0, 8.0))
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

    val pinKey = pins.joinToString { it.id }
    LaunchedEffect(pinKey, fitTick) { fitAll(mapView, pins) }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize()) { mv ->
            drawPins(mv, pins, selected, onPick = { selected = it }, onClear = { selected = null })
        }

        // Title and airport filter floating over the map.
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)).statusBarsPadding()
                .padding(top = 8.dp, bottom = 4.dp),
        ) {
            Text("Where they go", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineMedium)
            Text(
                "Under £$tier · ${pins.size} destination${if (pins.size == 1) "" else "s"} · tap a price to see the deal",
                Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val opts = listOf("ALL" to "All airports") + AIRPORTS.map { it.code to it.name }
                items(opts) { (code, label) ->
                    FilterChip(
                        selected = from == code,
                        onClick = { from = code; selected = null },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink, selectedLabelColor = Color.White),
                    )
                }
            }
        }

        SmallFloatingActionButton(
            onClick = { selected = null; fitTick++ },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).padding(bottom = if (chosen != null) 120.dp else 0.dp),
            containerColor = Ink, contentColor = Runway,
        ) { Icon(Icons.Filled.ZoomOutMap, "Show all") }

        chosen?.let { d -> PinCard(d, Modifier.align(Alignment.BottomCenter)) { open(d.id) } }
    }
}

@Composable
private fun PinCard(d: Deal, modifier: Modifier, onClick: () -> Unit) {
    val wiki = rememberWiki(d)
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().padding(12.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            DealPhoto(d, wiki, Modifier.size(84.dp).clip(RoundedCornerShape(14.dp)), scrim = false)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(d.city, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${d.fromName} → ${d.country}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text("${dateText(d)} · ${d.airline}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                PricePill(d.price)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Open deal", Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** Rebuilds the routes, departure dots and price pins. */
private fun drawPins(mv: MapView, pins: List<Deal>, selected: String?, onPick: (String) -> Unit, onClear: () -> Unit) {
    val ctx = mv.context
    val dens = ctx.resources.displayMetrics.density
    mv.overlays.clear()
    mv.overlays += MapEventsOverlay(object : MapEventsReceiver {
        override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean { onClear(); return true }
        override fun longPressHelper(p: GeoPoint?): Boolean = false
    })

    val departures = pins.map { it.from }.distinct()
    pins.forEach { d ->
        val a = Places.of(d.from) ?: return@forEach
        val b = d.point() ?: return@forEach
        val isSel = d.id == selected
        val line = Polyline(mv)
        line.setPoints(listOf(GeoPoint(a.first, a.second), GeoPoint(b.first, b.second)))
        line.setGeodesic(true)
        line.outlinePaint.color = if (isSel) Stamp.toArgb() else Ink.copy(alpha = 0.45f).toArgb()
        line.outlinePaint.strokeWidth = (if (isSel) 3.5f else 2f) * dens
        line.outlinePaint.pathEffect = if (isSel) null else DashPathEffect(floatArrayOf(8f * dens, 6f * dens), 0f)
        line.setOnClickListener { _, _, _ -> false }
        mv.overlays += line
    }
    departures.forEach { code ->
        val p = Places.of(code) ?: return@forEach
        mv.overlays += Marker(mv).apply {
            position = GeoPoint(p.first, p.second)
            icon = BitmapDrawable(ctx.resources, pill(ctx, code, Ink.toArgb(), Color.White.toArgb(), tail = false))
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            setOnMarkerClickListener { _, _ -> true }
        }
    }
    // Selected pin last so it sits on top.
    pins.sortedBy { it.id == selected }.forEach { d ->
        val p = d.point() ?: return@forEach
        val isSel = d.id == selected
        mv.overlays += Marker(mv).apply {
            position = GeoPoint(p.first, p.second)
            icon = BitmapDrawable(
                ctx.resources,
                pill(ctx, money(d.price), (if (isSel) Ink else Runway).toArgb(), (if (isSel) Runway else Ink).toArgb(), tail = true),
            )
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            setOnMarkerClickListener { m, map ->
                onPick(d.id)
                map.controller.animateTo(m.position)
                true
            }
        }
    }
    mv.overlays += CopyrightOverlay(ctx)
    mv.invalidate()
}

/** A rounded price label with an optional pointer underneath, drawn to a bitmap for the map. */
private fun pill(ctx: Context, text: String, bg: Int, fg: Int, tail: Boolean): Bitmap {
    val d = ctx.resources.displayMetrics.density
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = (if (tail) 15f else 11f) * d
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = fg
    }
    val tw = tp.measureText(text)
    val w = tw + (if (tail) 22f else 14f) * d
    val h = (if (tail) 30f else 22f) * d
    val t = if (tail) 7f * d else 0f
    val bmp = Bitmap.createBitmap(w.toInt() + 2, (h + t).toInt() + 2, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
    c.drawRoundRect(RectF(1f, 2f, w + 1f, h + 2f), h / 2f, h / 2f, shadow)
    val bgp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
    c.drawRoundRect(RectF(0f, 0f, w, h), h / 2f, h / 2f, bgp)
    if (tail) {
        val path = android.graphics.Path().apply {
            moveTo(w / 2f - t, h - 1f); lineTo(w / 2f + t, h - 1f); lineTo(w / 2f, h + t); close()
        }
        c.drawPath(path, bgp)
    }
    c.drawText(text, (w - tw) / 2f, h / 2f - (tp.descent() + tp.ascent()) / 2f, tp)
    return bmp
}

/** Zooms to show every pin and the airports they leave from. */
private suspend fun fitAll(mv: MapView, pins: List<Deal>) {
    var waited = 0
    while ((mv.width == 0 || mv.height == 0) && waited < 3000) { delay(50); waited += 50 }
    val pts = pins.mapNotNull { it.point() } + pins.mapNotNull { Places.of(it.from) }
    if (pts.isEmpty() || mv.width == 0) return
    val n = pts.maxOf { it.first }; val s = pts.minOf { it.first }
    val e = pts.maxOf { it.second }; val w = pts.minOf { it.second }
    if (n - s < 0.5 && e - w < 0.5) {
        mv.controller.setZoom(7.0); mv.controller.setCenter(GeoPoint((n + s) / 2, (e + w) / 2)); return
    }
    // Extra room at the top for the title and filters floating over the map.
    mv.zoomToBoundingBox(BoundingBox(n + (n - s) * 0.35 + 1.0, e + 1.5, s - 1.0, w - 1.5), false, 40)
}
