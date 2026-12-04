package com.wifiopt.app.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Remote for an LG webOS TV on the same Wi-Fi, over LG's documented SSAP protocol.
 * First connect shows an "accept this device?" prompt on the TV; once accepted, the
 * client-key is saved and reused. Controls the user's own TV only — no scanning, no takeover.
 */
@Composable
fun TvRemoteScreen() {
    val context = LocalContext.current
    val tv = remember { LgTv(context) }
    var ip by remember { mutableStateOf(tv.savedIp()) }
    var status by remember { mutableStateOf("Not connected.") }
    var ready by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        tv.onStatus = { status = it }
        tv.onReady = { ready = it }
        onDispose { tv.close() }
    }

    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("LG TV Remote", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("WEBOS · YOUR OWN TV", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary)

        Spacer(Modifier.height(10.dp))
        Text(
            "Find the TV's IP on the TV: Settings → Network → Wi-Fi Connection → Advanced. " +
                "Enter it, connect, and accept the prompt on the TV the first time.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = ip, onValueChange = { ip = it },
            label = { Text("TV IP address") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Spacer(Modifier.height(8.dp))
        Button(onClick = { tv.connect(ip) }, modifier = Modifier.fillMaxWidth()) { Text("Connect") }

        Spacer(Modifier.height(8.dp))
        Text(status, color = MaterialTheme.colorScheme.onSurface)

        Spacer(Modifier.height(12.dp))
        RemoteRow(ready, "Vol +" to { tv.cmd("ssap://audio/volumeUp") },
            "Vol -" to { tv.cmd("ssap://audio/volumeDown") }, "Mute" to { tv.mute() })
        RemoteRow(ready, "Ch +" to { tv.cmd("ssap://tv/channelUp") },
            "Ch -" to { tv.cmd("ssap://tv/channelDown") }, "Power" to { tv.cmd("ssap://system/turnOff") })
        RemoteRow(ready, "Play" to { tv.cmd("ssap://media.controls/play") },
            "Pause" to { tv.cmd("ssap://media.controls/pause") }, "Stop" to { tv.cmd("ssap://media.controls/stop") })
        RemoteRow(ready, "Netflix" to { tv.launch("netflix") },
            "YouTube" to { tv.launch("youtube.leanback.v4") }, null)
    }
}

@Composable
private fun RemoteRow(enabled: Boolean, a: Pair<String, () -> Unit>, b: Pair<String, () -> Unit>, c: Pair<String, () -> Unit>?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = a.second, enabled = enabled, modifier = Modifier.weight(1f)) { Text(a.first) }
        OutlinedButton(onClick = b.second, enabled = enabled, modifier = Modifier.weight(1f)) { Text(b.first) }
        if (c != null) OutlinedButton(onClick = c.second, enabled = enabled, modifier = Modifier.weight(1f)) { Text(c.first) }
        else Spacer(Modifier.weight(1f))
    }
}

private class LgTv(context: Context) {
    private val prefs = context.getSharedPreferences("tv", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private var client: OkHttpClient? = null
    private var ws: WebSocket? = null
    private var cmdId = 0
    var onStatus: (String) -> Unit = {}
    var onReady: (Boolean) -> Unit = {}

    fun savedIp(): String = prefs.getString("ip", "") ?: ""

    private fun status(s: String) = main.post { onStatus(s) }
    private fun ready(b: Boolean) = main.post { onReady(b) }

    fun connect(ip: String) {
        if (ip.isBlank()) { status("Enter the TV's IP address."); return }
        prefs.edit().putString("ip", ip).apply()
        ready(false)
        status("Connecting to $ip…")
        ws?.cancel()
        if (client == null) client = buildClient()
        val req = Request.Builder().url("wss://$ip:3001").build()
        ws = client!!.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                status("Connected. Accept the prompt on the TV if it appears…")
                sendRegister()
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val m = JSONObject(text)
                    when (m.optString("type")) {
                        "registered" -> {
                            m.optJSONObject("payload")?.optString("client-key")?.takeIf { it.isNotEmpty() }
                                ?.let { prefs.edit().putString("client-key", it).apply() }
                            ready(true); status("Paired ✓  Ready.")
                        }
                        "error" -> status("TV refused: " + m.optString("error"))
                    }
                } catch (_: Throwable) {}
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ready(false)
                status("Connection failed: ${t.javaClass.simpleName}. Check the IP, that the TV is on, and the same Wi-Fi.")
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                ready(false); status("Disconnected.")
            }
        })
    }

    private fun sendRegister() {
        try {
            val payload = JSONObject()
            payload.put("forcePairing", false)
            payload.put("pairingType", "PROMPT")
            prefs.getString("client-key", null)?.let { payload.put("client-key", it) }
            val manifest = JSONObject()
            manifest.put("manifestVersion", 1)
            manifest.put("appVersion", "1.1")
            val perms = JSONArray()
            listOf("LAUNCH", "LAUNCH_WEBAPP", "CONTROL_AUDIO", "CONTROL_DISPLAY",
                "CONTROL_INPUT_MEDIA_PLAYBACK", "CONTROL_INPUT_TV", "CONTROL_POWER",
                "READ_CURRENT_CHANNEL", "READ_RUNNING_APPS", "READ_TV_CHANNEL_LIST",
                "WRITE_NOTIFICATION_TOAST", "READ_POWER_STATE").forEach { perms.put(it) }
            manifest.put("permissions", perms)
            payload.put("manifest", manifest)
            val msg = JSONObject()
            msg.put("type", "register"); msg.put("id", "register_0"); msg.put("payload", payload)
            ws?.send(msg.toString())
        } catch (_: Throwable) { status("Pairing message failed.") }
    }

    fun cmd(uri: String, payload: JSONObject? = null) {
        try {
            val msg = JSONObject()
            msg.put("type", "request"); msg.put("id", "cmd_" + (++cmdId)); msg.put("uri", uri)
            if (payload != null) msg.put("payload", payload)
            ws?.send(msg.toString())
        } catch (_: Throwable) {}
    }

    private var muted = false
    fun mute() { cmd("ssap://audio/setMute", JSONObject().put("mute", !muted)); muted = !muted }
    fun launch(appId: String) = cmd("ssap://system.launcher/launch", JSONObject().put("id", appId))

    fun close() { try { ws?.cancel() } catch (_: Throwable) {} }

    private fun buildClient(): OkHttpClient {
        return try {
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {}
                override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            }
            val ssl = SSLContext.getInstance("TLS")
            ssl.init(null, arrayOf(trustAll), SecureRandom())
            OkHttpClient.Builder()
                .sslSocketFactory(ssl.socketFactory, trustAll)
                .hostnameVerifier { _, _ -> true }
                .connectTimeout(5, TimeUnit.SECONDS)
                .pingInterval(10, TimeUnit.SECONDS)
                .build()
        } catch (_: Throwable) { OkHttpClient() }
    }
}
