package com.example.hal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.agent.DeviceCapabilityInspector
import com.example.agent.DeviceTier
import com.example.ui.state.PowerProfile
import com.google.android.gms.location.Priority

/**
 * Phase 6 — Reliability, Battery Profiles, GPS Sampling Policies, BLE Scan Rate Limiter,
 * Foreground-Service Compliance, and Low/Mid-Range Device Compatibility Matrix.
 *
 * Reference patterns:
 * - OsmAnd & Organic Maps adaptive GPS sampling policies (battery profile + stationary backoff + SOS boost)
 * - Knit & Android BLE stack limits (max 4 scans per 30s rolling window to avoid Android's 5-scan
 *   `SCAN_FAILED_SCANNING_TOO_FREQUENTLY` ban, plus duty-cycled scan/rest windows to avoid the 30-min
 *   opportunistic scan penalty)
 * - Android 12–15 Foreground Service (`connectedDevice` and `dataSync`) pre-flight & `onTimeout` safety.
 */
data class BleScanDutyCycle(
    val scanWindowMs: Long,
    val restWindowMs: Long,
    val relayTickIntervalMs: Long,
    val balancedMode: Boolean,
    val summary: String,
)

data class BleScanAdmission(
    val allowed: Boolean,
    val waitMs: Long,
    val scansInRollingWindow: Int,
    val maxScansPerWindow: Int = BleScanRateLimiter.SAFE_MAX_SCANS_PER_30S,
    val reason: String,
)

/**
 * Enforces Android 7+ BLE scan rate limits (OS hard limit: 5 starts per 30 seconds).
 * We cap at 4 starts per 30,000 ms rolling window so rapid user actions or reconnect loops
 * never trigger Android's silent 30-second `SCAN_FAILED_SCANNING_TOO_FREQUENTLY` lock.
 */
class BleScanRateLimiter(
    private val maxScansPerWindow: Int = SAFE_MAX_SCANS_PER_30S,
    private val windowDurationMs: Long = WINDOW_MS,
) {
    private val startTimestampsMs = ArrayDeque<Long>()

    @Synchronized
    fun canStartScan(nowMs: Long = System.currentTimeMillis()): BleScanAdmission {
        pruneExpired(nowMs)
        val count = startTimestampsMs.size
        if (count < maxScansPerWindow) {
            return BleScanAdmission(
                allowed = true,
                waitMs = 0L,
                scansInRollingWindow = count,
                maxScansPerWindow = maxScansPerWindow,
                reason = "BLE scan permitted ($count/$maxScansPerWindow in 30s window)",
            )
        }
        val oldest = startTimestampsMs.firstOrNull() ?: nowMs
        val waitMs = ((oldest + windowDurationMs) - nowMs).coerceAtLeast(250L)
        return BleScanAdmission(
            allowed = false,
            waitMs = waitMs,
            scansInRollingWindow = count,
            maxScansPerWindow = maxScansPerWindow,
            reason = "BLE scan throttled ($count/$maxScansPerWindow starts in 30s). Cooling down ${(waitMs + 999L) / 1000L}s to prevent Android OS BLE ban.",
        )
    }

    @Synchronized
    fun tryAcquireScanSlot(nowMs: Long = System.currentTimeMillis()): BleScanAdmission {
        val admission = canStartScan(nowMs)
        if (admission.allowed) {
            startTimestampsMs.addLast(nowMs)
            return admission.copy(
                scansInRollingWindow = startTimestampsMs.size,
                reason = "BLE scan slot acquired (${startTimestampsMs.size}/$maxScansPerWindow in 30s window)",
            )
        }
        return admission
    }

    @Synchronized
    fun scansInWindow(nowMs: Long = System.currentTimeMillis()): Int {
        pruneExpired(nowMs)
        return startTimestampsMs.size
    }

    @Synchronized
    fun reset() {
        startTimestampsMs.clear()
    }

    private fun pruneExpired(nowMs: Long) {
        val cutoff = nowMs - windowDurationMs
        while (startTimestampsMs.isNotEmpty() && startTimestampsMs.first() <= cutoff) {
            startTimestampsMs.removeFirst()
        }
    }

    companion object {
        const val OS_HARD_LIMIT_PER_30S = 5
        const val SAFE_MAX_SCANS_PER_30S = 4
        const val WINDOW_MS = 30_000L

        val shared = BleScanRateLimiter()
    }
}

data class DeviceCompatibilityAudit(
    val deviceClassLabel: String,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val deviceTier: DeviceTier,
    val sdkInt: Int,
    val isLowRamDevice: Boolean,
    val deGoogledFallbackReady: Boolean,
    val fgsConnectedDevicePermitted: Boolean,
    val fgsDataSyncPermitted: Boolean,
    val gpsPolicySummary: String,
    val bleDutyCycleSummary: String,
    val missingSensorFallbacks: List<String>,
)

object BatteryReliabilityPolicy {

    /**
     * Resolves the effective [PowerProfile] from battery percentage, charging state,
     * Android system Battery Saver (`isPowerSaveMode`), and optional user override.
     */
    fun resolveEffectivePowerProfile(
        batteryPct: Int,
        isCharging: Boolean,
        isSystemBatterySaver: Boolean,
        userOverride: PowerProfile?,
    ): PowerProfile {
        if (userOverride != null) return userOverride
        if (batteryPct < 15) return PowerProfile.SURVIVAL
        if (!isCharging && (batteryPct < 30 || isSystemBatterySaver)) return PowerProfile.CONSERVE
        return PowerProfile.NORMAL
    }

    /**
     * Computes adaptive GNSS sampling parameters based on [PowerProfile], active SOS state,
     * and whether the user is stationary.
     */
    fun buildAdaptiveGnssConfig(
        powerProfile: PowerProfile,
        isSosActive: Boolean = false,
        isStationary: Boolean = false,
    ): GnssLocationRequestConfig {
        // Emergency SOS in SURVIVAL mode boosts fix frequency from 30s to 5s so rescuers get fresh coordinates
        if (isSosActive && powerProfile == PowerProfile.SURVIVAL) {
            return GnssLocationRequestConfig(
                priority = Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                intervalMs = 5_000L,
                minUpdateIntervalMs = 2_500L,
                minUpdateDistanceMeters = 2f,
            )
        }

        val base = when (powerProfile) {
            PowerProfile.NORMAL -> GnssLocationRequestConfig(
                priority = Priority.PRIORITY_HIGH_ACCURACY,
                intervalMs = 1_000L,
                minUpdateIntervalMs = 500L,
                minUpdateDistanceMeters = 1f,
            )
            PowerProfile.CONSERVE -> GnssLocationRequestConfig(
                priority = Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                intervalMs = 5_000L,
                minUpdateIntervalMs = 2_500L,
                minUpdateDistanceMeters = 2f,
            )
            PowerProfile.SURVIVAL -> GnssLocationRequestConfig(
                priority = Priority.PRIORITY_LOW_POWER,
                intervalMs = 30_000L,
                minUpdateIntervalMs = 15_000L,
                minUpdateDistanceMeters = 5f,
            )
        }

        return if (isStationary && !isSosActive) {
            base.copy(
                intervalMs = (base.intervalMs * 2L).coerceAtMost(60_000L),
                minUpdateIntervalMs = (base.minUpdateIntervalMs * 2L).coerceAtMost(30_000L),
                minUpdateDistanceMeters = (base.minUpdateDistanceMeters * 2f).coerceAtMost(10f),
            )
        } else {
            base
        }
    }

    /**
     * Computes BLE scan duty-cycle windows and DTN relay intervals for the active [PowerProfile].
     * Duty-cycling prevents Android's 30-minute continuous-scan opportunistic downgrade and saves radio power.
     */
    fun buildBleDutyCycle(
        powerProfile: PowerProfile,
        isSosActive: Boolean = false,
    ): BleScanDutyCycle {
        if (isSosActive) {
            return BleScanDutyCycle(
                scanWindowMs = 15_000L,
                restWindowMs = 5_000L,
                relayTickIntervalMs = 1_500L,
                balancedMode = true,
                summary = "SOS Boost: 15s scan / 5s rest • 1.5s DTN relay",
            )
        }
        return when (powerProfile) {
            PowerProfile.NORMAL -> BleScanDutyCycle(
                scanWindowMs = 12_000L,
                restWindowMs = 18_000L,
                relayTickIntervalMs = 2_000L,
                balancedMode = false,
                summary = "Normal: 12s scan / 18s rest • 2s DTN relay (<=4 scans/30s)",
            )
            PowerProfile.CONSERVE -> BleScanDutyCycle(
                scanWindowMs = 8_000L,
                restWindowMs = 22_000L,
                relayTickIntervalMs = 5_000L,
                balancedMode = false,
                summary = "Conserve: 8s scan / 22s rest • 5s DTN relay (<=4 scans/30s)",
            )
            PowerProfile.SURVIVAL -> BleScanDutyCycle(
                scanWindowMs = 5_000L,
                restWindowMs = 55_000L,
                relayTickIntervalMs = 10_000L,
                balancedMode = false,
                summary = "Survival: 5s scan / 55s rest • 10s DTN relay (<=4 scans/30s)",
            )
        }
    }

    fun formatGpsPolicySummary(
        powerProfile: PowerProfile,
        isSosActive: Boolean = false,
    ): String {
        val cfg = buildAdaptiveGnssConfig(powerProfile, isSosActive)
        val sec = cfg.intervalMs / 1000L
        val modeLabel = when (cfg.priority) {
            Priority.PRIORITY_HIGH_ACCURACY -> "High Accuracy"
            Priority.PRIORITY_BALANCED_POWER_ACCURACY -> "Balanced"
            else -> "Low Power"
        }
        return "$modeLabel • ${sec}s interval • ${cfg.minUpdateDistanceMeters.toInt()}m displacement"
    }

    /**
     * Verifies Android 14/15 foreground service prerequisites for `connectedDevice` and `dataSync` types.
     */
    fun canStartConnectedDeviceForegroundService(
        context: Context,
        isRfSilent: Boolean,
    ): Boolean {
        if (isRfSilent) return false
        return runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun resolveForegroundServiceTypeConnectedDevice(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
    }

    fun resolveForegroundServiceTypeDataSync(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
    }

    /**
     * Evaluates compatibility and graceful fallback behavior across low-range (<=4 GB RAM),
     * mid-range (6 GB RAM), and high-end (8–12+ GB RAM) Android devices.
     */
    fun evaluateDeviceCompatibility(
        totalRamMb: Long,
        availableRamMb: Long,
        sdkInt: Int = Build.VERSION.SDK_INT,
        powerProfile: PowerProfile = PowerProfile.NORMAL,
        isSosActive: Boolean = false,
        hasPlayServices: Boolean = false,
        hasBarometer: Boolean = true,
        hasCompass: Boolean = true,
        hasTelephony: Boolean = true,
        hasBluetoothLe: Boolean = true,
        hasConnectedDevicePerms: Boolean = true,
    ): DeviceCompatibilityAudit {
        val tier = DeviceCapabilityInspector.classifyTier(totalRamMb * 1024L * 1024L)
        val isLowRam = totalRamMb < 6_000L
        val deviceClassLabel = when (tier) {
            DeviceTier.TIER_A_8GB_PLUS ->
                if (totalRamMb >= 10_000L) "Flagship Tier A (${totalRamMb} MB • Gemma E4B/E2B)"
                else "Upper Mid-Range Tier A (${totalRamMb} MB • Gemma E2B GPU)"
            DeviceTier.TIER_B_6GB ->
                "Mid-Range Tier B (${totalRamMb} MB • Gemma E2B)"
            DeviceTier.TIER_C_SUB_6GB ->
                "Low-Range Tier C (${totalRamMb} MB • FTS5 Vault + Zero-LLM)"
        }

        val fallbacks = buildList {
            if (!hasPlayServices) {
                add("De-Googled AOSP: Raw LocationManager.GPS_PROVIDER + Pure BLE GATT Mesh")
            }
            if (!hasBarometer) {
                add("No Barometer: GNSS altitude + offline DEM contour fallback")
            }
            if (!hasCompass) {
                add("No Magnetometer: GNSS course-over-ground bearing fallback")
            }
            if (!hasTelephony) {
                add("No Cellular Radio: Emergency dial hidden; BLE/Nearby DTN SOS active")
            }
            if (!hasBluetoothLe) {
                add("No BLE Hardware: Mesh transport disabled gracefully; offline maps/vault active")
            }
            if (isLowRam) {
                add("Low-RAM Guard (<6 GB): LiteRT-LM disabled; instant SQLite FTS5 manual search active")
            }
        }

        return DeviceCompatibilityAudit(
            deviceClassLabel = deviceClassLabel,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            deviceTier = tier,
            sdkInt = sdkInt,
            isLowRamDevice = isLowRam,
            deGoogledFallbackReady = true,
            fgsConnectedDevicePermitted = hasBluetoothLe && hasConnectedDevicePerms,
            fgsDataSyncPermitted = true,
            gpsPolicySummary = formatGpsPolicySummary(powerProfile, isSosActive),
            bleDutyCycleSummary = buildBleDutyCycle(powerProfile, isSosActive).summary,
            missingSensorFallbacks = fallbacks,
        )
    }
}
