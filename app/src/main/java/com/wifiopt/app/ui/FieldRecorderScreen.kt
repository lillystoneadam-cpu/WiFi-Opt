package com.wifiopt.app.ui

import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.sqrt

/**
 * One-tap field recorder: logs the connected Wi-Fi signal and the magnetic field strength
 * together, with timestamps, as you move, and exports a CSV. Fuses radio and magnetic
 * readings in a single log.
 */
@Composable
fun FieldRecorderScreen() {
    val context = LocalContext.current
    val sensorManager = remember { context.getSystemService(SensorManager::class.java) }
    val mag = remember { sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    val wifi = remember { context.applicationContext.getSystemService(WifiManager::class.java) }

    var field by remember { mutableFloatStateOf(0f) }
    var recording by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(0) }
    var latest by remember { mutableStateOf("") }
    val rows = remember { StringBuilder() }
    var startAt by remember { mutableStateOf(0L) }

    DisposableEffect(mag) {
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                field = try {
                    sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                } catch (_: Throwable) { field }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (mag != null) sensorManager?.registerListener(l, mag, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensorManager?.unregisterListener(l) }
    }

    fun rssi(): Int = try {
        @Suppress("DEPRECATION") val r = wifi?.connectionInfo?.rssi ?: 0
        if (r == 0 || r < -127) 0 else r
    } catch (_: Throwable) { 0 }

    LaunchedEffect(recording) {
        if (!recording) return@LaunchedEffect
        while (recording) {
            val t = (SystemClock.elapsedRealtime() - startAt) / 1000.0
            val r = rssi()
            rows.append("%.1f,%s,%.1f\n".format(t, if (r == 0) "" else r.toString(), field))
            count += 1
            latest = "t=%.1fs   signal=%s   field=%.1f µT"
                .format(t, if (r == 0) "no wifi" else "$r dBm", field)
            delay(500)
        }
    }

    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Field Recorder", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("WI-FI + MAGNETIC LOG → CSV", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary)

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(if (recording) "Recording…" else "Ready",
                    style = MaterialTheme.typography.titleMedium)
                Text("$count samples", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold)
                if (latest.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(latest, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (recording) {
                    recording = false
                } else {
                    rows.setLength(0)
                    rows.append("t_seconds,rssi_dbm,field_ut\n")
                    count = 0; latest = ""
                    startAt = SystemClock.elapsedRealtime()
                    recording = true
                }
            }) { Text(if (recording) "Stop" else "Start recording") }

            OutlinedButton(enabled = !recording && count > 0, onClick = {
                val i = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_SUBJECT, "Wi-Fi + magnetic field log")
                    putExtra(Intent.EXTRA_TEXT, rows.toString())
                }
                context.startActivity(Intent.createChooser(i, "Export CSV"))
            }) { Text("Export CSV") }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            "Records the connected Wi-Fi signal and the magnetic field every half second while " +
                "you walk. Stop when done, then export. " +
                if (mag == null) "This phone has no magnetometer, so the field column stays blank."
                else "Columns: time (s), signal (dBm), field (µT).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
