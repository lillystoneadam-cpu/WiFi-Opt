package com.wifiopt.app

import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.Inet4Address

data class ConnectionInfo(
    val ssid: String?,
    val bssid: String?,
    val rssi: Int,
    val frequencyMhz: Int,
    val linkSpeedMbps: Int,
    val txSpeedMbps: Int?,
    val rxSpeedMbps: Int?,
    val ipAddress: String?,
    val gateway: String?,
    val dns: List<String>,
    val standard: String,
) {
    val band get() = bandOf(frequencyMhz)
    val channel get() = channelOf(frequencyMhz)
}

data class WifiUiState(
    val aps: List<AccessPoint> = emptyList(),
    val connection: ConnectionInfo? = null,
    val scanning: Boolean = false,
    val lastScanMillis: Long = 0,
    val message: String? = null,
    val wifiEnabled: Boolean = true,
    val locationEnabled: Boolean = true,
)

class WifiViewModel(app: Application) : AndroidViewModel(app) {

    private val wifi = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val location = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _state = MutableStateFlow(WifiUiState())
    val state: StateFlow<WifiUiState> = _state.asStateFlow()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val updated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
            loadResults(if (updated) null else "Android returned cached results (scans are rate-limited to 4 per 2 minutes).")
        }
    }

    init {
        ContextCompat.registerReceiver(
            app, receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(receiver)
    }

    /** Ask Android for a fresh scan. Results arrive through the broadcast receiver. */
    @Suppress("DEPRECATION")
    fun scan() {
        refreshFlags()
        if (!wifi.isWifiEnabled) {
            _state.update { it.copy(message = "WiFi is off. Turn it on to scan.") }
            return
        }
        _state.update { it.copy(scanning = true, message = null) }
        val started = try { wifi.startScan() } catch (e: SecurityException) { false }
        if (!started) {
            // Throttled or not allowed: show whatever Android already has.
            loadResults("Android limited the scan (max 4 scans per 2 minutes), so these are the latest cached results.")
        }
    }

    fun refreshConnection() {
        refreshFlags()
        _state.update { it.copy(connection = readConnection()) }
    }

    private fun refreshFlags() {
        _state.update {
            it.copy(
                wifiEnabled = wifi.isWifiEnabled,
                locationEnabled = LocationManagerCompat.isLocationEnabled(location),
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun loadResults(note: String?) {
        viewModelScope.launch {
            val results = try { wifi.scanResults } catch (e: SecurityException) {
                _state.update { it.copy(scanning = false, message = "Permission needed to read scan results.") }
                return@launch
            }
            val aps = results.map { it.toAccessPoint() }
                .filter { it.frequencyMhz > 0 }
                .sortedByDescending { it.rssi }
            _state.update {
                it.copy(
                    aps = aps,
                    scanning = false,
                    lastScanMillis = System.currentTimeMillis(),
                    connection = readConnection(),
                    message = note ?: if (aps.isEmpty() && !it.locationEnabled)
                        "No networks found. Android needs Location turned on to scan for WiFi." else null,
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readConnection(): ConnectionInfo? {
        val info = wifi.connectionInfo ?: return null
        if (info.networkId == -1 && info.rssi <= -127) return null
        val network = connectivity.activeNetwork
        val caps = network?.let { connectivity.getNetworkCapabilities(it) }
        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val link = connectivity.getLinkProperties(network)
        val ip = link?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress
        val gateway = link?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
        val ssid = info.ssid?.removeSurrounding("\"")?.takeUnless { it == "<unknown ssid>" }
        val standard = if (Build.VERSION.SDK_INT >= 30) standardName(info.wifiStandard) else ""
        return ConnectionInfo(
            ssid = ssid,
            bssid = info.bssid?.takeUnless { it == "02:00:00:00:00:00" },
            rssi = info.rssi,
            frequencyMhz = info.frequency,
            linkSpeedMbps = info.linkSpeed,
            txSpeedMbps = if (Build.VERSION.SDK_INT >= 29) info.txLinkSpeedMbps.takeIf { it > 0 } else null,
            rxSpeedMbps = if (Build.VERSION.SDK_INT >= 29) info.rxLinkSpeedMbps.takeIf { it > 0 } else null,
            ipAddress = ip,
            gateway = gateway,
            dns = link?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList(),
            standard = standard,
        )
    }

    /** The AccessPoint matching the current connection, if it was seen in the scan. */
    fun connectedAp(s: WifiUiState): AccessPoint? {
        val c = s.connection ?: return null
        return s.aps.firstOrNull { c.bssid != null && it.bssid.equals(c.bssid, ignoreCase = true) }
            ?: s.aps.firstOrNull { it.ssid == c.ssid && it.frequencyMhz == c.frequencyMhz }
    }

    /**
     * Suggest a network to Android (API 29+). Android will prefer it when in range.
     * This only changes the phone's preferences, never the router.
     */
    fun suggestNetwork(ssid: String, password: String, wpa3: Boolean): String {
        if (Build.VERSION.SDK_INT < 29) return "Network suggestions need Android 10 or newer."
        val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
        if (password.isNotEmpty()) {
            if (wpa3) builder.setWpa3Passphrase(password) else builder.setWpa2Passphrase(password)
        }
        val status = try {
            wifi.addNetworkSuggestions(listOf(builder.build()))
        } catch (e: IllegalArgumentException) {
            return "Android rejected that network: ${e.message}"
        }
        return when (status) {
            WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS ->
                "Suggested \"$ssid\" to Android. Look for a notification asking you to allow WiFi Opt's suggestions."
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE -> "\"$ssid\" is already suggested."
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_APP_DISALLOWED ->
                "You've blocked suggestions from WiFi Opt. Re-enable them in Settings > Apps > Special access > WiFi control."
            else -> "Android couldn't add the suggestion (code $status)."
        }
    }

    fun clearSuggestions(): String {
        if (Build.VERSION.SDK_INT < 29) return "Needs Android 10 or newer."
        wifi.removeNetworkSuggestions(emptyList())
        return "Removed all networks WiFi Opt suggested."
    }
}

@Suppress("DEPRECATION")
private fun ScanResult.toAccessPoint(): AccessPoint {
    val width = when (channelWidth) {
        ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        // For 80+80, centerFreq0 is the first 80 MHz segment, so treat it as 80 MHz there.
        ScanResult.CHANNEL_WIDTH_80MHZ, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ -> 160
        5 -> 320 // CHANNEL_WIDTH_320MHZ (API 33)
        else -> 20
    }
    val name = if (Build.VERSION.SDK_INT >= 33) {
        wifiSsid?.toString()?.removeSurrounding("\"") ?: ""
    } else SSID ?: ""
    return AccessPoint(
        ssid = name.ifBlank { "(hidden)" },
        bssid = BSSID ?: "",
        rssi = level,
        frequencyMhz = frequency,
        widthMhz = width,
        centerFreqMhz = if (width > 20) centerFreq0 else 0,
        security = securityLabel(capabilities ?: ""),
        capabilities = capabilities ?: "",
        standard = if (Build.VERSION.SDK_INT >= 30) standardName(wifiStandard) else "",
    )
}

fun securityLabel(caps: String): String = when {
    caps.contains("SAE") && caps.contains("PSK") -> "WPA2/WPA3"
    caps.contains("SAE") -> "WPA3"
    caps.contains("EAP") -> "Enterprise"
    caps.contains("RSN") || caps.contains("WPA2") -> "WPA2"
    caps.contains("WPA") -> "WPA"
    caps.contains("WEP") -> "WEP"
    caps.contains("OWE") -> "Enhanced Open"
    else -> "Open"
}

fun standardName(std: Int): String = when (std) {
    1 -> "Legacy"
    4 -> "WiFi 4"
    5 -> "WiFi 5"
    6 -> "WiFi 6"
    7 -> "WiFi 6 (11ad)"
    8 -> "WiFi 7"
    else -> ""
}
