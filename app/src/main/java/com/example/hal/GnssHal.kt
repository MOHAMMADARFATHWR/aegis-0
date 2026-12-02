package com.example.hal

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.ui.state.PowerProfile
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class GnssReading(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val altitudeMeters: Double,
    val speedMps: Float,
    val bearingDeg: Float,
    val fixTimestampMs: Long,
    val satsUsed: Int,
    val satsInView: Int,
    val constellations: Map<Int, Int>,
) {
    fun fixAgeSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        return ((nowMs - fixTimestampMs) / 1000L).coerceAtLeast(0L)
    }
}

/**
 * Raw GNSS HAL using LocationManager.GPS_PROVIDER + GnssStatus.Callback.
 * Zero dependency on Google Play Services FusedLocationProvider (runs on GrapheneOS/LineageOS).
 */
class GnssHal(private val context: Context) {

    @Volatile
    var latestReading: GnssReading? = null
        private set

    @SuppressLint("MissingPermission")
    fun observeGnss(powerProfile: PowerProfile = PowerProfile.NORMAL): Flow<HalResult<GnssReading>> = callbackFlow {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            trySend(
                HalResult.PermissionDenied(
                    permission = Manifest.permission.ACCESS_FINE_LOCATION,
                    fix = "Grant Fine Location permission in App Settings.",
                ),
            )
            close()
            return@callbackFlow
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null || !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            trySend(HalResult.Unavailable("GPS_PROVIDER disabled or unavailable on device"))
            close()
            return@callbackFlow
        }

        var satsUsed = 0
        var satsInView = 0
        var constellationCounts: Map<Int, Int> = emptyMap()

        val statusCallback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                var used = 0
                val counts = mutableMapOf<Int, Int>()
                val total = status.satelliteCount
                for (i in 0 until total) {
                    if (status.usedInFix(i)) used++
                    val cType = status.getConstellationType(i)
                    counts[cType] = (counts[cType] ?: 0) + 1
                }
                satsUsed = used
                satsInView = total
                constellationCounts = counts
                latestReading?.let { prev ->
                    val updated = prev.copy(
                        satsUsed = satsUsed,
                        satsInView = satsInView,
                        constellations = constellationCounts,
                    )
                    latestReading = updated
                    trySend(HalResult.Ok(updated))
                }
            }
        }

        val locationListener = LocationListener { loc: Location ->
            val reading = GnssReading(
                latitude = loc.latitude,
                longitude = loc.longitude,
                accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else 99f,
                altitudeMeters = if (loc.hasAltitude()) loc.altitude else 0.0,
                speedMps = if (loc.hasSpeed()) loc.speed else 0f,
                bearingDeg = if (loc.hasBearing()) loc.bearing else 0f,
                fixTimestampMs = loc.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
                satsUsed = satsUsed,
                satsInView = satsInView,
                constellations = constellationCounts,
            )
            latestReading = reading
            trySend(HalResult.Ok(reading))
        }

        val minTimeMs = when (powerProfile) {
            PowerProfile.NORMAL -> 1_000L
            PowerProfile.CONSERVE -> 5_000L
            PowerProfile.SURVIVAL -> 30_000L
        }

        runCatching {
            lm.registerGnssStatusCallback(statusCallback, android.os.Handler(Looper.getMainLooper()))
            lm.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                minTimeMs,
                1f,
                locationListener,
                Looper.getMainLooper(),
            )
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { last ->
                locationListener.onLocationChanged(last)
            }
        }.onFailure { t ->
            trySend(HalResult.Error(t))
        }

        awaitClose {
            runCatching {
                lm.unregisterGnssStatusCallback(statusCallback)
                lm.removeUpdates(locationListener)
            }
        }
    }
}
