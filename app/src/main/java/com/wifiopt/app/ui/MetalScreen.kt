package com.wifiopt.app.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Ferromagnetic metal detector built on the phone's magnetometer, with a Matrix-style
 * live readout. Hard physical limit (no transmit coil in a phone): it detects only iron,
 * steel and nickel, at a few centimetres. Aluminium, copper and gold are invisible to it.
 *
 * It uses the uncalibrated magnetometer where available (the calibrated one cancels the very
 * distortion we want), compares the full 3-axis field vector to a slowly-learned baseline,
 * and sets the alert threshold just above the measured noise floor.
 */

private val MODE_NAMES = listOf("Normal", "High", "Max")
private val MODE_FULL = floatArrayOf(80f, 40f, 20f)   // µT that fills the display
private val MODE_FLOOR = floatArrayOf(6f, 3f, 1.5f)   // minimum alert threshold

private class MetalCore {
    val baseline = FloatArray(3)
    val current = FloatArray(3)
    var primed = false
    var noise = 0.5f
    var peak = 0f
    var lastVibrate = 0L
}

private class Rain {
    var cols = 0
    var rows = 0
    lateinit var head: FloatArray
    lateinit var speed: FloatArray
    fun ensure(c: Int, r: Int) {
        if (c == cols && r == rows) return
        cols = c; rows = r
        head = FloatArray(c) { -Random.nextInt(r.coerceAtLeast(1)).toFloat() }
        speed = FloatArray(c) { 0.2f + Random.nextFloat() }
    }
    fun advance(intensity: Float) {
        if (cols == 0) return
        val step = 0.25f + 1.4f * intensity
        for (i in 0 until cols) {
            head[i] += speed[i] * step
            if (head[i] > rows + 2 && Random.nextFloat() < 0.04f + 0.1f * intensity) {
                head[i] = -Random.nextInt((rows / 2).coerceAtLeast(1)).toFloat()
            }
        }
    }
}

private const val GLYPHS = "0123456789ABCDEFﾊﾐﾋｰｳｼﾅﾓﾆｻﾜﾂｵﾘｱﾎﾃ<>*/+=:#"

@Composable
fun MetalScreen() {
    val context = LocalContext.current
    val sensorManager = remember { context.getSystemService(SensorManager::class.java) }
    val sensor = remember {
        (if (Build.VERSION.SDK_INT >= 26)
            sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED) else null)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    }
    val uncalibrated = remember {
        Build.VERSION.SDK_INT >= 26 &&
            sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED) != null
    }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }
    val core = remember { MetalCore() }

    var mode by remember { mutableIntStateOf(2) }      // start at Max
    var sound by remember { mutableStateOf(true) }
    var wall by remember { mutableStateOf(false) }
    var deviation by remember { mutableFloatStateOf(0f) }
    var intensity by remember { mutableFloatStateOf(0f) }
    var metal by remember { mutableStateOf(false) }
    var threshold by remember { mutableFloatStateOf(MODE_FLOOR[2]) }
    var rezero by remember { mutableIntStateOf(0) }

    val tone = remember { Tone() }

    DisposableEffect(sensor, mode) {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
                if (!core.primed) {
                    core.current[0] = x; core.current[1] = y; core.current[2] = z
                    core.baseline[0] = x; core.baseline[1] = y; core.baseline[2] = z
                    core.primed = true
                    return
                }
                for (i in 0..2) {
                    val v = e.values[i]
                    core.current[i] += 0.35f * (v - core.current[i])
                }
                val dx = core.current[0] - core.baseline[0]
                val dy = core.current[1] - core.baseline[1]
                val dz = core.current[2] - core.baseline[2]
                val dev = sqrt(dx * dx + dy * dy + dz * dz)
                val th = maxOf(MODE_FLOOR[mode], core.noise * 4f)
                val isMetal = dev >= th
                if (isMetal) {
                    core.peak = maxOf(core.peak, dev)
                } else {
                    for (i in 0..2) core.baseline[i] += 0.02f * (core.current[i] - core.baseline[i])
                    core.noise += 0.05f * (dev - core.noise)
                    if (core.noise < 0.2f) core.noise = 0.2f
                }
                deviation = dev
                threshold = th
                metal = isMetal
                intensity = min(1f, dev / MODE_FULL[mode])

                if (isMetal && vibrator != null &&
                    SystemClock.elapsedRealtime() - core.lastVibrate > 400) {
                    core.lastVibrate = SystemClock.elapsedRealtime()
                    try {
                        vibrator.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
                    } catch (_: Exception) { }
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sensorManager?.registerListener(
            listener, sensor, SensorManager.SENSOR_DELAY_FASTEST)
        onDispose { sensorManager?.unregisterListener(listener) }
    }

    // Re-zero: clear the primed state so the next reading becomes the new baseline.
    LaunchedEffect(rezero) {
        if (rezero > 0) { core.primed = false; core.peak = 0f }
    }

    // Audio tone, started/stopped with the screen; frequency/volume follow proximity.
    DisposableEffect(Unit) {
        tone.start()
        onDispose { tone.stop() }
    }
    LaunchedEffect(deviation, sound, threshold) {
        if (sound && deviation > threshold * 0.5f) {
            tone.set(300.0 + 900.0 * intensity, min(1f, 0.15f + 0.85f * intensity).toDouble())
        } else {
            tone.mute()
        }
    }

    // Matrix animation frame driver.
    val rain = remember { Rain() }
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            rain.advance(intensity)
            frame++
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            if (wall) "Wall Scanner" else "Metal Detector",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "MAGNETOMETER · FERROUS METAL ONLY",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )

        if (sensor == null) {
            Text(
                "\nThis phone has no magnetometer, so the metal detector can't run.",
                color = MaterialTheme.colorScheme.error,
            )
            return@Column
        }

        Spacer(Modifier.height(10.dp))
        MatrixCanvas(
            frame = frame,
            rain = rain,
            intensity = intensity,
            main = "%.0f".format(deviation),
            sub = if (metal) "µT — METAL" else "µT above background",
            color = metalColor(intensity),
            modifier = Modifier.fillMaxWidth().weight(1f),
        )

        Spacer(Modifier.height(8.dp))
        Text(
            if (metal)
                "%s likely — %.1f µT (peak %.1f)."
                    .format(if (wall) "Metal in wall" else "Ferrous metal", deviation, core.peak)
            else
                "Clear — %.1f µT (threshold %.1f).".format(deviation, threshold),
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(8.dp))
        Button(onClick = { rezero++ }, modifier = Modifier.fillMaxWidth()) {
            Text("Re-zero (hold clear of metal)")
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MODE_NAMES.forEachIndexed { i, name ->
                FilterChip(selected = mode == i, onClick = { mode = i }, label = { Text(name) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = sound, onClick = { sound = !sound },
                label = { Text(if (sound) "Sound on" else "Sound off") })
            FilterChip(selected = wall, onClick = { wall = !wall },
                label = { Text(if (wall) "Wall mode" else "Open mode") })
        }

        Text(
            "\nFinds iron, steel and nickel within a few cm — up to ~15–25 cm for large steel. " +
                "Cannot detect aluminium, copper, gold or brass (a phone has no transmit coil). " +
                "Magnets, speakers and metal cases interfere. " +
                if (uncalibrated) "Using the uncalibrated sensor for maximum sensitivity."
                else "This phone exposes only the calibrated sensor, which limits sensitivity.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MatrixCanvas(
    frame: Int,
    rain: Rain,
    intensity: Float,
    main: String,
    sub: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val paint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.LEFT
        }
    }
    val bigPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    Canvas(modifier) {
        frameTick(frame) // referenced so the draw re-runs each frame
        val w = size.width; val h = size.height
        val cell = (w / 26f).coerceAtLeast(14f)
        val cols = (w / cell).toInt().coerceAtLeast(1)
        val rows = (h / cell).toInt().coerceAtLeast(1)
        rain.ensure(cols, rows)
        paint.textSize = cell

        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.drawColor(android.graphics.Color.BLACK)
            val green = (120 + 135 * intensity).toInt()
            val trail = 10
            for (i in 0 until cols) {
                val headRow = rain.head[i]
                for (k in 0 until trail) {
                    val row = headRow - k
                    if (row < 0 || row > rows) continue
                    val ch = GLYPHS[Random.nextInt(GLYPHS.length)].toString()
                    if (k == 0) {
                        paint.color = android.graphics.Color.rgb(180, 255, 200)
                    } else {
                        val a = (255 * (1f - k / trail.toFloat())).toInt().coerceIn(0, 255)
                        paint.color = android.graphics.Color.argb(a, 0, green, (green * 0.4f).toInt())
                    }
                    nc.drawText(ch, i * cell, row * cell, paint)
                }
            }
            bigPaint.color = color.toArgb()
            bigPaint.textSize = cell * 2.6f
            nc.drawText(main, w / 2f, h / 2f, bigPaint)
            bigPaint.color = android.graphics.Color.rgb(175, 235, 203)
            bigPaint.textSize = cell * 0.9f
            nc.drawText(sub, w / 2f, h / 2f + cell * 1.8f, bigPaint)
        }
    }
}

/** No-op that consumes the frame counter so the Canvas redraws each animation frame. */
private fun frameTick(@Suppress("UNUSED_PARAMETER") frame: Int) {}

/** Teal (clear) → red (lots of metal). */
private fun metalColor(frac: Float): Color =
    lerp(Color(0xFF23D6B8), Color(0xFFFF5A5F), frac.coerceIn(0f, 1f))

/** A continuous sine tone whose frequency and volume can be changed live. */
private class Tone {
    private val sr = 44100
    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var freq = 0.0
    @Volatile private var vol = 0.0

    fun start() {
        if (running) return
        val min = AudioTrack.getMinBufferSize(
            sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sr)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(min)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .apply { play() }
        } catch (_: Exception) {
            track = null; return
        }
        running = true
        thread = Thread {
            val buf = ShortArray(1024)
            var phase = 0.0
            while (running) {
                val f = freq; val v = vol
                for (i in buf.indices) {
                    if (v <= 0 || f <= 0) { buf[i] = 0; continue }
                    phase += 2 * Math.PI * f / sr
                    if (phase > 2 * Math.PI) phase -= 2 * Math.PI
                    buf[i] = (Math.sin(phase) * 32767 * v * 0.6).toInt().toShort()
                }
                try { track?.write(buf, 0, buf.size) } catch (_: Exception) { break }
            }
        }.also { it.start() }
    }

    fun set(f: Double, v: Double) { freq = f; vol = v }
    fun mute() { vol = 0.0 }

    fun stop() {
        running = false
        try { thread?.join(200) } catch (_: InterruptedException) {}
        thread = null
        try { track?.stop(); track?.release() } catch (_: Exception) {}
        track = null
    }
}
