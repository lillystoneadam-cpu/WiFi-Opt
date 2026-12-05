package com.wifiopt.app

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult as BleScanResult
import android.content.Context
import android.location.GnssStatus
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/** One mobile-network cell the phone can hear. Values that Android doesn't report are null. */
data class CellReading(
    val tech: String,            // "5G", "4G", "3G", "2G"
    val registered: Boolean,     // true = the cell the phone is actually using
    val operator: String?,
    val dbm: Int?,               // RSRP for 4G, SS-RSRP for 5G, RSCP/RSSI otherwise
    val quality: Int?,           // RSRQ / SS-RSRQ (dB)
    val sinr: Int?,              // RSSNR / SS-SINR (dB)
    val level: Int,              // Android's 0..4 bars
    val band: String?,
    val channel: Int?,           // EARFCN / NR-ARFCN / UARFCN / ARFCN
    val cellId: String?,
)

data class BleDevice(val address: String, val name: String?, val rssi: Int, val lastSeen: Long)

data class GnssReading(
    val satellites: Int,
    val usedInFix: Int,
    val avgCn0: Double,
    val constellations: Map<String, Int>,
)

/** One second of the live meter. */
data class LiveSample(val t: Long, val wifi: Int?, val lte: Int?, val nr: Int?)

data class SignalsState(
    val cells: List<CellReading> = emptyList(),
    val networkLabel: String = "",     // e.g. "5G (NSA)", "4G LTE"
    val wifiRssi: Int? = null,
    /** Name of the connected WiFi network, when Android reveals it. */
    val wifiSsid: String? = null,
    val ble: List<BleDevice> = emptyList(),
    val bleScanning: Boolean = false,
    val bleMessage: String? = null,
    val gnss: GnssReading? = null,
    val history: List<LiveSample> = emptyList(),
    val message: String? = null,
) {
    val servingLte: CellReading? get() = cells.firstOrNull { it.registered && it.tech == "4G" }
    val servingNr: CellReading? get() = cells.firstOrNull { it.registered && it.tech == "5G" }
        ?: cells.firstOrNull { it.tech == "5G" && it.dbm != null }
    val serving: CellReading? get() = cells.firstOrNull { it.registered }
}

class SignalsViewModel(app: Application) : AndroidViewModel(app) {
    private val tm = app.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val wifi = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val bt = app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(SignalsState())
    val state: StateFlow<SignalsState> = _state.asStateFlow()

    private var liveJob: Job? = null
    private var displayOverride = 0
    private var telephonyCallback: Any? = null

    /** Start polling mobile + WiFi signal once per second. Safe to call repeatedly. */
    fun startLive() {
        if (liveJob?.isActive == true) return
        registerDisplayInfo()
        liveJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                if (tick % 3 == 0) requestCellUpdate() else readCells()
                sample()
                tick++
                delay(1000)
            }
        }
    }

    fun stopLive() { liveJob?.cancel() }

    @Suppress("DEPRECATION")
    private fun sample() {
        val info = wifi.connectionInfo
        val rssi = info?.rssi?.takeIf { it > -127 && it < 0 && info.networkId != -1 }
        val ssid = info?.ssid?.trim('"')?.takeIf { rssi != null && it.isNotBlank() && it != "<unknown ssid>" }
        _state.update { s ->
            val sample = LiveSample(System.currentTimeMillis(), rssi, s.servingLte?.dbm, s.servingNr?.dbm)
            s.copy(wifiRssi = rssi, wifiSsid = ssid, history = (s.history + sample).takeLast(120))
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestCellUpdate() {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                tm.requestCellInfoUpdate(executor, object : TelephonyManager.CellInfoCallback() {
                    override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                        main.post { publishCells(cellInfo) }
                    }
                })
                return
            } catch (e: Exception) { /* fall through */ }
        }
        readCells()
    }

    @SuppressLint("MissingPermission")
    private fun readCells() {
        val infos = try { tm.allCellInfo ?: emptyList() } catch (e: SecurityException) {
            _state.update { it.copy(message = "Location permission is needed to read mobile signal.") }
            return
        }
        publishCells(infos)
    }

    private fun publishCells(infos: List<CellInfo>) {
        val cells = infos.mapNotNull { toReading(it) }.toMutableList()
        // In 5G NSA mode the 5G cell often isn't listed; its strength is in SignalStrength instead.
        if (Build.VERSION.SDK_INT >= 29 && cells.none { it.tech == "5G" }) {
            tm.signalStrength?.cellSignalStrengths?.filterIsInstance<CellSignalStrengthNr>()?.firstOrNull()?.let { nr ->
                val dbm = nr.ssRsrp.valid()
                if (dbm != null) cells += CellReading(
                    "5G", registered = true, operator = tm.networkOperatorName, dbm = dbm,
                    quality = nr.ssRsrq.valid(), sinr = nr.ssSinr.valid(), level = nr.level,
                    band = null, channel = null, cellId = "NSA",
                )
            }
        }
        val sorted = cells.sortedWith(compareByDescending<CellReading> { it.registered }.thenByDescending { it.dbm ?: -200 })
        _state.update { it.copy(cells = sorted, networkLabel = networkLabel(sorted), message = null) }
    }

    private fun networkLabel(cells: List<CellReading>): String {
        if (Build.VERSION.SDK_INT >= 30) {
            when (displayOverride) {
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA -> return "5G (NSA, anchored on 4G)"
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> return "5G+ (high band)"
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO -> return "4G+ (LTE Advanced Pro)"
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA -> return "4G+ (carrier aggregation)"
            }
        }
        return when (cells.firstOrNull { it.registered }?.tech) {
            "5G" -> "5G (standalone)"
            "4G" -> "4G LTE"
            "3G" -> "3G"
            "2G" -> "2G"
            else -> "No mobile service detected"
        }
    }

    private fun registerDisplayInfo() {
        if (Build.VERSION.SDK_INT < 31 || telephonyCallback != null) return
        try {
            val cb = object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener {
                override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) {
                    displayOverride = info.overrideNetworkType
                    _state.update { it.copy(networkLabel = networkLabel(it.cells)) }
                }
            }
            tm.registerTelephonyCallback(executor, cb)
            telephonyCallback = cb
        } catch (e: SecurityException) {
            // Needs Phone permission on some Android versions; the label falls back to cell info.
        }
    }

    // ---------- Bluetooth ----------

    private val bleSeen = mutableMapOf<String, BleDevice>()
    private val bleCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: BleScanResult) {
            val name = try { result.scanRecord?.deviceName ?: result.device.name } catch (e: SecurityException) { null }
            val d = BleDevice(result.device.address, name, result.rssi, System.currentTimeMillis())
            main.post {
                bleSeen[d.address] = d
                _state.update { it.copy(ble = bleSeen.values.sortedByDescending { b -> b.rssi }) }
            }
        }
        override fun onScanFailed(errorCode: Int) {
            main.post { _state.update { it.copy(bleScanning = false, bleMessage = "Bluetooth scan failed (code $errorCode).") } }
        }
    }

    @SuppressLint("MissingPermission")
    fun scanBluetooth() {
        val adapter = bt?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _state.update { it.copy(bleMessage = "Turn Bluetooth on to scan for Bluetooth devices.") }
            return
        }
        val scanner = adapter.bluetoothLeScanner ?: return
        bleSeen.clear()
        try {
            scanner.startScan(bleCallback)
        } catch (e: SecurityException) {
            _state.update { it.copy(bleMessage = "Nearby devices permission is needed to scan Bluetooth.") }
            return
        }
        _state.update { it.copy(bleScanning = true, bleMessage = null, ble = emptyList()) }
        main.postDelayed({
            try { scanner.stopScan(bleCallback) } catch (e: Exception) { }
            _state.update { it.copy(bleScanning = false) }
        }, 10_000)
    }

    // ---------- GPS / GNSS ----------

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            var cn0 = 0.0
            val byType = mutableMapOf<String, Int>()
            for (i in 0 until status.satelliteCount) {
                if (status.usedInFix(i)) used++
                cn0 += status.getCn0DbHz(i)
                val name = constellationName(status.getConstellationType(i))
                byType[name] = (byType[name] ?: 0) + 1
            }
            val n = status.satelliteCount
            _state.update { it.copy(gnss = GnssReading(n, used, if (n > 0) cn0 / n else 0.0, byType)) }
        }
    }
    private val locationListener = LocationListener { }
    private var gnssOn = false

    @SuppressLint("MissingPermission")
    fun startGnss() {
        if (gnssOn) return
        try {
            lm.registerGnssStatusCallback(gnssCallback, main)
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 0f, locationListener, Looper.getMainLooper())
            gnssOn = true
        } catch (e: Exception) {
            _state.update { it.copy(message = "Couldn't start GPS: ${e.message}") }
        }
    }

    fun stopGnss() {
        if (!gnssOn) return
        lm.unregisterGnssStatusCallback(gnssCallback)
        lm.removeUpdates(locationListener)
        gnssOn = false
    }

    override fun onCleared() {
        stopLive(); stopGnss()
        if (Build.VERSION.SDK_INT >= 31) (telephonyCallback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
        executor.shutdown()
    }
}

private fun Int.valid(): Int? = takeIf { it != CellInfo.UNAVAILABLE && it != Int.MAX_VALUE && it != Int.MIN_VALUE }

private fun constellationName(t: Int) = when (t) {
    GnssStatus.CONSTELLATION_GPS -> "GPS"
    GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
    GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
    GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
    GnssStatus.CONSTELLATION_QZSS -> "QZSS"
    GnssStatus.CONSTELLATION_SBAS -> "SBAS"
    else -> "Other"
}

private fun toReading(info: CellInfo): CellReading? {
    return when {
        Build.VERSION.SDK_INT >= 29 && info is CellInfoNr -> {
            val s = info.cellSignalStrength as CellSignalStrengthNr
            val id = info.cellIdentity as android.telephony.CellIdentityNr
            CellReading(
                tech = "5G", registered = info.isRegistered,
                operator = id.operatorAlphaShort?.toString(),
                dbm = s.ssRsrp.valid() ?: s.csiRsrp.valid(),
                quality = s.ssRsrq.valid(), sinr = s.ssSinr.valid(), level = s.level,
                band = if (Build.VERSION.SDK_INT >= 30) id.bands.takeIf { it.isNotEmpty() }?.joinToString { "n$it" } else null,
                channel = id.nrarfcn.valid(),
                cellId = id.nci.takeIf { it != Long.MAX_VALUE && it >= 0 }?.toString(),
            )
        }
        info is CellInfoLte -> {
            val s: CellSignalStrengthLte = info.cellSignalStrength
            val id = info.cellIdentity
            CellReading(
                tech = "4G", registered = info.isRegistered,
                operator = if (Build.VERSION.SDK_INT >= 28) id.operatorAlphaShort?.toString() else null,
                dbm = s.rsrp.valid(), quality = s.rsrq.valid(), sinr = s.rssnr.valid(), level = s.level,
                band = if (Build.VERSION.SDK_INT >= 30) id.bands.takeIf { it.isNotEmpty() }?.joinToString { "B$it" } else null,
                channel = if (Build.VERSION.SDK_INT >= 24) id.earfcn.valid() else null,
                cellId = id.ci.valid()?.toString(),
            )
        }
        info is CellInfoWcdma -> {
            val s = info.cellSignalStrength
            val id = info.cellIdentity
            CellReading(
                tech = "3G", registered = info.isRegistered,
                operator = if (Build.VERSION.SDK_INT >= 28) id.operatorAlphaShort?.toString() else null,
                dbm = s.dbm.valid(), quality = if (Build.VERSION.SDK_INT >= 30) s.ecNo.valid() else null, sinr = null,
                level = s.level, band = null, channel = id.uarfcn.valid(), cellId = id.cid.valid()?.toString(),
            )
        }
        info is CellInfoGsm -> {
            val s = info.cellSignalStrength
            val id = info.cellIdentity
            CellReading(
                tech = "2G", registered = info.isRegistered,
                operator = if (Build.VERSION.SDK_INT >= 28) id.operatorAlphaShort?.toString() else null,
                dbm = s.dbm.valid(), quality = null, sinr = null, level = s.level,
                band = null, channel = id.arfcn.valid(), cellId = id.cid.valid()?.toString(),
            )
        }
        else -> null
    }
}

/** Plain-English grade for a mobile reading (RSRP-style dBm). */
fun cellQuality(dbm: Int?): String = when {
    dbm == null -> "—"
    dbm >= -80 -> "Excellent"
    dbm >= -90 -> "Good"
    dbm >= -100 -> "Fair"
    dbm >= -110 -> "Weak"
    else -> "Very weak"
}
