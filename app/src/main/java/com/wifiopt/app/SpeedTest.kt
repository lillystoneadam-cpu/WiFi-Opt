package com.wifiopt.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import kotlin.coroutines.coroutineContext

data class SpeedResult(
    val routerPingMs: Double? = null,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val phase: String = "",
    val error: String? = null,
)

/**
 * Simple speed test using Cloudflare's public speed-test endpoints
 * (the same ones speed.cloudflare.com uses).
 */
object SpeedTest {
    private const val BASE = "https://speed.cloudflare.com"

    suspend fun run(gateway: String?, onUpdate: (SpeedResult) -> Unit): SpeedResult = withContext(Dispatchers.IO) {
        var r = SpeedResult(phase = "Measuring latency to your router…")
        onUpdate(r)
        try {
            if (gateway != null) {
                r = r.copy(routerPingMs = routerLatency(gateway))
            }
            r = r.copy(phase = "Measuring internet latency…"); onUpdate(r)
            val pings = (1..8).map { timedRequestMs("$BASE/__down?bytes=0") }.sorted()
            val median = pings[pings.size / 2]
            val jitter = pings.zipWithNext { a, b -> b - a }.average()
            r = r.copy(pingMs = median, jitterMs = jitter, phase = "Testing download…"); onUpdate(r)

            r = r.copy(downloadMbps = download { mbps -> onUpdate(r.copy(downloadMbps = mbps)) })
            r = r.copy(phase = "Testing upload…"); onUpdate(r)

            r = r.copy(uploadMbps = upload { mbps -> onUpdate(r.copy(uploadMbps = mbps)) }, phase = "Done")
            onUpdate(r)
            r
        } catch (e: Exception) {
            r = r.copy(phase = "Stopped", error = e.message ?: e.javaClass.simpleName)
            onUpdate(r)
            r
        }
    }

    /**
     * Time a TCP connection to the router's web port. Both "accepted" and "refused" are real
     * round trips over WiFi, so either gives the local WiFi latency.
     */
    private fun routerLatency(gateway: String): Double? {
        val times = mutableListOf<Double>()
        repeat(5) {
            for (port in listOf(80, 443, 53)) {
                val start = System.nanoTime()
                try {
                    Socket().use { it.connect(InetSocketAddress(gateway, port), 1000) }
                } catch (e: java.net.ConnectException) {
                    // Refused still means the router answered.
                } catch (e: Exception) {
                    continue
                }
                times += (System.nanoTime() - start) / 1e6
                break
            }
        }
        return times.sorted().getOrNull(times.size / 2)
    }

    private fun timedRequestMs(url: String): Double {
        val start = System.nanoTime()
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 5000
        c.inputStream.use { it.readBytes() }
        c.disconnect()
        return (System.nanoTime() - start) / 1e6
    }

    /** Download for up to ~10 seconds and report the rate in Mbit/s. */
    private suspend fun download(progress: (Double) -> Unit): Double {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        val start = System.nanoTime()
        val deadline = start + 10_000_000_000L
        while (System.nanoTime() < deadline) {
            val c = URL("$BASE/__down?bytes=25000000").openConnection() as HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 10000
            c.inputStream.use { input ->
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (System.nanoTime() > deadline) break
                    if (total % (1 shl 20) < buf.size) progress(mbps(total, start))
                }
            }
            c.disconnect()
        }
        return mbps(total, start)
    }

    /** Upload in 5 MB chunks for up to ~8 seconds. */
    private suspend fun upload(progress: (Double) -> Unit): Double {
        val chunk = ByteArray(5_000_000) { (it % 251).toByte() }
        var total = 0L
        val start = System.nanoTime()
        val deadline = start + 8_000_000_000L
        while (System.nanoTime() < deadline) {
            coroutineContext.ensureActive()
            val c = URL("$BASE/__up").openConnection() as HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 15000
            c.doOutput = true
            c.requestMethod = "POST"
            c.setFixedLengthStreamingMode(chunk.size)
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.outputStream.use { out ->
                var off = 0
                while (off < chunk.size) {
                    val n = minOf(64 * 1024, chunk.size - off)
                    out.write(chunk, off, n)
                    off += n
                    total += n
                    if (off % (1 shl 20) < 64 * 1024) progress(mbps(total, start))
                }
            }
            c.inputStream.use { it.readBytes() }
            c.disconnect()
        }
        return mbps(total, start)
    }

    private fun mbps(bytes: Long, startNanos: Long): Double {
        val secs = (System.nanoTime() - startNanos) / 1e9
        return if (secs <= 0) 0.0 else bytes * 8 / secs / 1e6
    }
}
