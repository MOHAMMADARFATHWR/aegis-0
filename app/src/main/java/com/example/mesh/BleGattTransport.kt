package com.example.mesh

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.example.data.AndroidShellPreferences
import com.example.hal.BatteryReliabilityPolicy
import com.example.hal.BleScanRateLimiter
import com.example.ui.state.PowerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Android BLE GATT + Advertiser/Scanner mesh transport (§9.1).
 * Zero Play Services dependency — runs on de-Googled GrapheneOS/LineageOS devices,
 * enforces Android's 5-scan/30s BLE rate limit via [BleScanRateLimiter], duty-cycles scan windows
 * based on the active [PowerProfile] via [BatteryReliabilityPolicy], and honors RF-Silent by
 * immediately stopping GATT server/clients, advertising, and scanning.
 */
class BleGattTransport(
    private val context: Context,
    private val localName: String,
) : MeshTransport {

    override val transportName: String = "BLE GATT Mesh"

    private val _peers = MutableStateFlow<List<MeshPeerInfo>>(emptyList())
    override val peers: Flow<List<MeshPeerInfo>> = _peers.asStateFlow()

    private val _incoming = MutableSharedFlow<RawMeshPacket>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val incoming: Flow<RawMeshPacket> = _incoming.asSharedFlow()

    private val btManager: BluetoothManager? by lazy {
        runCatching { context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager }.getOrNull()
    }
    private val adapter: BluetoothAdapter? get() = btManager?.adapter

    private val discoveredPeers = ConcurrentHashMap<String, MeshPeerInfo>()
    private val deviceMap = ConcurrentHashMap<String, BluetoothDevice>()
    private val activeGattClients = ConcurrentHashMap<String, BluetoothGatt>()

    private val scanScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scanDutyCycleJob: Job? = null
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null

    @Volatile
    private var running = false

    @Volatile
    private var activeScanRunning = false

    private fun hasPerm(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) = Unit
        override fun onStartFailure(errorCode: Int) = Unit
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (characteristic.uuid == CHAR_MESH_RX_UUID && value != null) {
                discoveredPeers[device.address] = MeshPeerInfo(
                    transportPeerId = device.address,
                    displayName = runCatching { device.name }.getOrNull() ?: "BLE-${device.address.takeLast(5)}",
                    rssiDbm = discoveredPeers[device.address]?.rssiDbm ?: -68,
                    lastSeenMs = System.currentTimeMillis(),
                )
                publishPeers()
                _incoming.tryEmit(
                    RawMeshPacket(
                        fromTransportPeerId = device.address,
                        bytes = value,
                        rssiDbm = discoveredPeers[device.address]?.rssiDbm ?: -68,
                    ),
                )
            }
            if (responseNeeded && hasPerm(Manifest.permission.BLUETOOTH_CONNECT)) {
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val addr = device.address ?: return
            deviceMap[addr] = device
            val name = result.scanRecord?.deviceName
                ?: runCatching { device.name }.getOrNull()
                ?: "BLE-${addr.takeLast(5)}"
            discoveredPeers[addr] = MeshPeerInfo(
                transportPeerId = addr,
                displayName = name,
                rssiDbm = result.rssi,
                lastSeenMs = System.currentTimeMillis(),
            )
            publishPeers()
        }
    }

    @SuppressLint("MissingPermission")
    override fun start() {
        if (running) return
        val btAdapter = adapter ?: return
        if (!btAdapter.isEnabled) return
        if (!hasPerm(Manifest.permission.BLUETOOTH_SCAN) ||
            !hasPerm(Manifest.permission.BLUETOOTH_ADVERTISE) ||
            !hasPerm(Manifest.permission.BLUETOOTH_CONNECT)
        ) {
            return
        }
        running = true

        // 1. Open GATT server with AEGIS-0 Mesh RX characteristic
        runCatching {
            val server = btManager?.openGattServer(context, gattServerCallback)
            if (server != null) {
                val service = BluetoothGattService(SERVICE_MESH_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
                val rxChar = BluetoothGattCharacteristic(
                    CHAR_MESH_RX_UUID,
                    BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                    BluetoothGattCharacteristic.PERMISSION_WRITE,
                )
                service.addCharacteristic(rxChar)
                server.addService(service)
                gattServer = server
            }
        }

        // 2. Start BLE advertising
        runCatching {
            val adv = btAdapter.bluetoothLeAdvertiser
            if (adv != null) {
                val settings = AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
                    .setConnectable(true)
                    .setTimeout(0)
                    .build()
                val data = AdvertiseData.Builder()
                    .setIncludeDeviceName(false)
                    .addServiceUuid(ParcelUuid(SERVICE_MESH_UUID))
                    .build()
                adv.startAdvertising(settings, data, advertiseCallback)
                advertiser = adv
            }
        }

        // 3. Start duty-cycled, rate-limited BLE scan filtered on AEGIS-0 service UUID
        startDutyCycledBleScan(btAdapter)
    }

    @SuppressLint("MissingPermission")
    private fun startDutyCycledBleScan(btAdapter: BluetoothAdapter) {
        scanDutyCycleJob?.cancel()
        scanDutyCycleJob = scanScope.launch {
            val filter = ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(SERVICE_MESH_UUID))
                .build()
            val prefs = runCatching { AndroidShellPreferences(context.applicationContext) }.getOrNull()

            while (isActive && running) {
                val profile = prefs?.getPowerProfile() ?: PowerProfile.NORMAL
                val sosActive = prefs?.getPersistedSosNote() != null
                val dutyCycle = BatteryReliabilityPolicy.buildBleDutyCycle(profile, sosActive)
                val admission = BleScanRateLimiter.shared.tryAcquireScanSlot()
                if (!admission.allowed) {
                    delay(admission.waitMs.coerceAtLeast(1_000L))
                    continue
                }

                val sc = runCatching { btAdapter.bluetoothLeScanner }.getOrNull()
                if (sc != null && hasPerm(Manifest.permission.BLUETOOTH_SCAN)) {
                    val scanMode = if (dutyCycle.balancedMode) {
                        ScanSettings.SCAN_MODE_BALANCED
                    } else {
                        ScanSettings.SCAN_MODE_LOW_POWER
                    }
                    val scanSettings = ScanSettings.Builder()
                        .setScanMode(scanMode)
                        .build()
                    runCatching {
                        sc.startScan(listOf(filter), scanSettings, scanCallback)
                        scanner = sc
                        activeScanRunning = true
                    }
                    delay(dutyCycle.scanWindowMs)
                    if (activeScanRunning && hasPerm(Manifest.permission.BLUETOOTH_SCAN)) {
                        runCatching { sc.stopScan(scanCallback) }
                        activeScanRunning = false
                    }
                }
                delay(dutyCycle.restWindowMs)
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun stop() {
        running = false
        scanDutyCycleJob?.cancel()
        scanDutyCycleJob = null
        runCatching {
            if (hasPerm(Manifest.permission.BLUETOOTH_SCAN)) {
                scanner?.stopScan(scanCallback)
            }
        }
        activeScanRunning = false
        runCatching {
            if (hasPerm(Manifest.permission.BLUETOOTH_ADVERTISE)) {
                advertiser?.stopAdvertising(advertiseCallback)
            }
        }
        runCatching {
            if (hasPerm(Manifest.permission.BLUETOOTH_CONNECT)) {
                activeGattClients.values.forEach { gatt ->
                    runCatching {
                        gatt.disconnect()
                        gatt.close()
                    }
                }
                gattServer?.close()
            }
        }
        activeGattClients.clear()
        gattServer = null
        advertiser = null
        scanner = null
        discoveredPeers.clear()
        deviceMap.clear()
        publishPeers()
    }

    @SuppressLint("MissingPermission")
    override suspend fun send(peerId: String, bytes: ByteArray): Result<Unit> {
        if (!running) {
            return Result.failure(IllegalStateException("BleGattTransport stopped or RF-Silent active"))
        }
        if (!hasPerm(Manifest.permission.BLUETOOTH_CONNECT)) {
            return Result.failure(SecurityException("BLUETOOTH_CONNECT denied"))
        }
        val device = deviceMap[peerId]
            ?: return Result.failure(IllegalStateException("BLE peer $peerId not in range"))

        return runCatching {
            val callback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        gatt.discoverServices()
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        activeGattClients.remove(peerId)
                        gatt.close()
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    val rxChar = gatt.getService(SERVICE_MESH_UUID)?.getCharacteristic(CHAR_MESH_RX_UUID)
                    if (rxChar != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeCharacteristic(
                                rxChar,
                                bytes,
                                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            rxChar.value = bytes
                            @Suppress("DEPRECATION")
                            rxChar.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                            @Suppress("DEPRECATION")
                            gatt.writeCharacteristic(rxChar)
                        }
                    } else {
                        gatt.disconnect()
                    }
                }

                override fun onCharacteristicWrite(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    status: Int,
                ) {
                    gatt.disconnect()
                }
            }
            val gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            if (gatt != null) {
                activeGattClients[peerId] = gatt
            }
            Unit
        }
    }

    private fun publishPeers() {
        _peers.value = discoveredPeers.values.sortedByDescending { it.lastSeenMs }
    }

    companion object {
        val SERVICE_MESH_UUID: UUID = UUID.fromString("0000AE01-0000-1000-8000-00805F9B34FB")
        val CHAR_MESH_RX_UUID: UUID = UUID.fromString("0000AE02-0000-1000-8000-00805F9B34FB")
    }
}
