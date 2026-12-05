package com.example.hal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.atomic.AtomicInteger

data class PowerThermalStatus(
    val batteryPct: Int,
    val isCharging: Boolean,
    val drainPctPerHour: Float?,
    val estimatedHoursRemaining: Float?,
    val thermalStatus: Int,
    val thermalSevere: Boolean,
    val isSystemBatterySaver: Boolean = false,
)

/**
 * Pure-Kotlin Battery Drain Rate Tracker (§7.9):
 * Computes drain rate %/hr and remaining runtime exclusively from observed samples (never guessed).
 */
class BatteryDrainTracker {
    private data class Sample(val timeMs: Long, val pct: Int)

    private val history = ArrayDeque<Sample>()

    fun recordSample(pct: Int, isCharging: Boolean, nowMs: Long = System.currentTimeMillis()): Pair<Float?, Float?> {
        if (isCharging) {
            history.clear()
            return null to null
        }
        val prev = history.lastOrNull()
        if (prev == null || prev.pct != pct) {
            history.addLast(Sample(nowMs, pct))
            while (history.size > 24) history.removeFirst()
        }
        val first = history.firstOrNull() ?: return null to null
        val elapsedHours = (nowMs - first.timeMs) / 3_600_000f
        val deltaPct = (first.pct - pct).toFloat()
        if (elapsedHours < 0.05f || deltaPct <= 0f) {
            return null to null
        }
        val rate = (deltaPct / elapsedHours).coerceIn(0.5f, 80f)
        val remHours = (pct / rate).coerceAtLeast(0.1f)
        return rate to remHours
    }
}

class PowerThermalHal(private val context: Context) {

    fun observePowerAndThermal(): Flow<PowerThermalStatus> = callbackFlow {
        val bm = runCatching { context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager }.getOrNull()
        val pm = runCatching { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }.getOrNull()
        val tracker = BatteryDrainTracker()

        val currentThermal = AtomicInteger(
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
                } else {
                    0
                }
            }.getOrDefault(0),
        )

        fun emitSnapshot(intent: Intent? = null) {
            val pctFromIntent = if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) (level * 100) / scale else null
            } else {
                null
            }
            val pct = pctFromIntent ?: runCatching {
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
            }.getOrNull() ?: 100

            val statusFromIntent = if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            } else {
                -1
            }
            val charging = if (statusFromIntent != -1) {
                statusFromIntent == BatteryManager.BATTERY_STATUS_CHARGING ||
                    statusFromIntent == BatteryManager.BATTERY_STATUS_FULL
            } else {
                runCatching { bm?.isCharging == true }.getOrDefault(false)
            }

            val (rate, rem) = tracker.recordSample(pct, charging)
            val thermalVal = currentThermal.get()
            val severe = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                thermalVal >= PowerManager.THERMAL_STATUS_SEVERE
            val batterySaver = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)
            trySend(
                PowerThermalStatus(
                    batteryPct = pct,
                    isCharging = charging,
                    drainPctPerHour = rate,
                    estimatedHoursRemaining = rem,
                    thermalStatus = thermalVal,
                    thermalSevere = severe,
                    isSystemBatterySaver = batterySaver,
                ),
            )
        }

        val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                emitSnapshot(intent)
            }
        }

        val thermalListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PowerManager.OnThermalStatusChangedListener { status ->
                currentThermal.set(status)
                emitSnapshot()
            }
        } else {
            null
        }

        val registeredBattery = runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            ContextCompat.registerReceiver(
                context,
                batteryReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.isSuccess

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
            runCatching { pm?.addThermalStatusListener(thermalListener) }
        }

        emitSnapshot()

        awaitClose {
            if (registeredBattery) {
                runCatching { context.unregisterReceiver(batteryReceiver) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
                runCatching { pm?.removeThermalStatusListener(thermalListener) }
            }
        }
    }
}
