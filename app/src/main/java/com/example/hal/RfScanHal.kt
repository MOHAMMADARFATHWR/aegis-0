package com.example.hal

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

data class RawRfSample(
    val type: String,       // "ble", "wifi", "cell"
    val identifier: String, // MAC / BSSID / "mcc-mnc-lac-cid"
    val label: String?,     // Device name / SSID / Radio type
    val rssi: Int,
    val mcc: Int? = null,
    val mnc: Int? = null,
    val lac: Int? = null,
    val cid: Int? = null,
)

/**
 * Receive-only BLE, CellInfo, and (non-RF-Silent) Wi-Fi HAL (§7.2 & §5.5).
 * Explicitly enforces Android permission gates and refuses Wi-Fi active probing under RF-Silent.
 */
class RfScanHal(private val context: Context) {

    private fun hasPermission(permission: String): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    suspend fun scanBle(durationSeconds: Int = 4, balanced: Boolean = false): HalResult<List<RawRfSample>> {
        if (!hasPermission(Manifest.permission.BLUETOOTH_SCAN)) {
            return HalResult.PermissionDenied(
                permission = Manifest.permission.BLUETOOTH_SCAN,
                fix = "Grant Nearby Devices permission to scan passive BLE advertisements.",
            )
        }
        val btManager = runCatching {
            context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        }.getOrNull()
        val adapter = btManager?.adapter
        val scanner = adapter?.bluetoothLeScanner
        if (adapter == null || !adapter.isEnabled || scanner == null) {
            return HalResult.Unavailable("Bluetooth adapter disabled or BLE scanner unavailable.")
        }

        val admission = BleScanRateLimiter.shared.tryAcquireScanSlot()
        if (!admission.allowed) {
            return HalResult.Unavailable(admission.reason)
        }

        val collected = ConcurrentHashMap<String, RawRfSample>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val addr = result.device?.address ?: return
                val name = result.scanRecord?.deviceName
                    ?: runCatching { result.device?.name }.getOrNull()
                collected[addr] = RawRfSample(
                    type = "ble",
                    identifier = addr,
                    label = name,
                    rssi = result.rssi,
                )
            }
        }

        return runCatching {
            val mode = if (balanced) {
                ScanSettings.SCAN_MODE_BALANCED
            } else {
                ScanSettings.SCAN_MODE_LOW_POWER
            }
            val settings = ScanSettings.Builder().setScanMode(mode).build()
            scanner.startScan(emptyList(), settings, callback)
            delay(durationSeconds.coerceIn(1, 15) * 1000L)
            scanner.stopScan(callback)
            HalResult.Ok(collected.values.sortedByDescending { it.rssi })
        }.getOrElse { err ->
            runCatching { scanner.stopScan(callback) }
            HalResult.Error(err)
        }
    }

    @SuppressLint("MissingPermission")
    fun readCellTowers(): HalResult<List<RawRfSample>> {
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            return HalResult.PermissionDenied(
                permission = Manifest.permission.ACCESS_FINE_LOCATION,
                fix = "Grant Fine Location permission to read serving/neighbor cell tower IDs.",
            )
        }
        val tm = runCatching {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull() ?: return HalResult.Unavailable("TelephonyService unavailable on this device.")

        val infos = runCatching { tm.allCellInfo }.getOrNull().orEmpty()
        if (infos.isEmpty()) {
            return HalResult.Ok(emptyList())
        }

        val samples = infos.mapNotNull { info ->
            when (info) {
                is CellInfoLte -> {
                    val id: CellIdentityLte = info.cellIdentity
                    val mcc = id.mccString?.toIntOrNull() ?: return@mapNotNull null
                    val mnc = id.mncString?.toIntOrNull() ?: return@mapNotNull null
                    val tac = id.tac
                    val ci = id.ci
                    if (tac == Int.MAX_VALUE || ci == Int.MAX_VALUE) return@mapNotNull null
                    RawRfSample(
                        type = "cell",
                        identifier = "$mcc-$mnc-$tac-$ci",
                        label = "LTE",
                        rssi = info.cellSignalStrength.dbm,
                        mcc = mcc,
                        mnc = mnc,
                        lac = tac,
                        cid = ci,
                    )
                }
                is CellInfoGsm -> {
                    val id: CellIdentityGsm = info.cellIdentity
                    val mcc = id.mccString?.toIntOrNull() ?: return@mapNotNull null
                    val mnc = id.mncString?.toIntOrNull() ?: return@mapNotNull null
                    if (id.lac == Int.MAX_VALUE || id.cid == Int.MAX_VALUE) return@mapNotNull null
                    RawRfSample(
                        type = "cell",
                        identifier = "$mcc-$mnc-${id.lac}-${id.cid}",
                        label = "GSM",
                        rssi = info.cellSignalStrength.dbm,
                        mcc = mcc,
                        mnc = mnc,
                        lac = id.lac,
                        cid = id.cid,
                    )
                }
                is CellInfoWcdma -> {
                    val id: CellIdentityWcdma = info.cellIdentity
                    val mcc = id.mccString?.toIntOrNull() ?: return@mapNotNull null
                    val mnc = id.mncString?.toIntOrNull() ?: return@mapNotNull null
                    if (id.lac == Int.MAX_VALUE || id.cid == Int.MAX_VALUE) return@mapNotNull null
                    RawRfSample(
                        type = "cell",
                        identifier = "$mcc-$mnc-${id.lac}-${id.cid}",
                        label = "WCDMA",
                        rssi = info.cellSignalStrength.dbm,
                        mcc = mcc,
                        mnc = mnc,
                        lac = id.lac,
                        cid = id.cid,
                    )
                }
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) {
                    val id = info.cellIdentity as? CellIdentityNr ?: return@mapNotNull null
                    val mcc = id.mccString?.toIntOrNull() ?: return@mapNotNull null
                    val mnc = id.mncString?.toIntOrNull() ?: return@mapNotNull null
                    if (id.tac == Int.MAX_VALUE || id.nci == Long.MAX_VALUE) return@mapNotNull null
                    RawRfSample(
                        type = "cell",
                        identifier = "$mcc-$mnc-${id.tac}-${id.nci.toInt()}",
                        label = "5G-NR",
                        rssi = info.cellSignalStrength.dbm,
                        mcc = mcc,
                        mnc = mnc,
                        lac = id.tac,
                        cid = id.nci.toInt(),
                    )
                } else {
                    null
                }
            }
        }
        return HalResult.Ok(samples.sortedByDescending { it.rssi })
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun scanWifi(isRfSilent: Boolean): HalResult<List<RawRfSample>> {
        if (isRfSilent) {
            return HalResult.Unavailable(
                "Wi-Fi scanning transmits active probe requests and is blocked while RF-Silent is ON.",
            )
        }
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            return HalResult.PermissionDenied(
                permission = Manifest.permission.ACCESS_FINE_LOCATION,
                fix = "Grant Fine Location permission to read Wi-Fi scan results.",
            )
        }
        val wm = runCatching {
            context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull() ?: return HalResult.Unavailable("WifiManager unavailable on this device.")

        if (!wm.isWifiEnabled) {
            return HalResult.Unavailable("Wi-Fi radio is disabled.")
        }

        // Note: Android 9+ throttles startScan() to 4 calls per 2 minutes per foreground app.
        runCatching { wm.startScan() }
        val results = runCatching { wm.scanResults }.getOrNull().orEmpty()
        val mapped = results.mapNotNull { sr ->
            val bssid = sr.BSSID ?: return@mapNotNull null
            val ssid = sr.SSID?.takeIf { it.isNotBlank() } ?: "<hidden>"
            RawRfSample(
                type = "wifi",
                identifier = bssid,
                label = ssid,
                rssi = sr.level,
            )
        }.sortedByDescending { it.rssi }
        return HalResult.Ok(mapped)
    }
}
