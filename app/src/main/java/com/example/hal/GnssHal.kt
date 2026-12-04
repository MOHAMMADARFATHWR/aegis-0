package com.example.hal

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.ui.state.PowerProfile
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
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

data class GnssLocationRequestConfig(
    val priority: Int,
    val intervalMs: Long,
    val minUpdateIntervalMs: Long,
    val minUpdateDistanceMeters: Float,
)

/**
 * GNSS & Fused Location HAL.
 *
 * Uses [FusedLocationProviderClient] + [LocationRequest] flow as primary location stream when
 * Google Play Services is present, paired with [GnssStatus.Callback] for live satellite metrics.
 * Automatically falls back to raw [LocationManager.GPS_PROVIDER] on de-Googled / AOSP builds.
 */
class GnssHal(private val context: Context) {

    @Volatile
    var latestReading: GnssReading? = null
        private set

    fun hasFineLocationPermission(): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun hasLocationPermission(): Boolean {
        if (hasFineLocationPermission()) return true
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isPlayServicesLocationAvailable(): Boolean {
        return runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) ==
                ConnectionResult.SUCCESS
        }.getOrDefault(false)
    }

    /**
     * Unified location stream: uses [observeFusedLocation] when Play Services is available,
     * falling back to [observeRawGnss] on devices without Play Services.
     */
    fun observeGnss(powerProfile: PowerProfile = PowerProfile.NORMAL): Flow<HalResult<GnssReading>> {
        return if (isPlayServicesLocationAvailable()) {
            observeFusedLocation(powerProfile)
        } else {
            observeRawGnss(powerProfile)
        }
    }

    /**
     * Real-time [LocationRequest] flow backed by [FusedLocationProviderClient] and [LocationCallback],
     * enriched with [GnssStatus.Callback] satellite telemetry when fine location is granted.
     */
    @SuppressLint("MissingPermission")
    fun observeFusedLocation(
        powerProfile: PowerProfile = PowerProfile.NORMAL,
    ): Flow<HalResult<GnssReading>> = callbackFlow {
        if (!hasLocationPermission()) {
            trySend(
                HalResult.PermissionDenied(
                    permission = Manifest.permission.ACCESS_FINE_LOCATION,
                    fix = "Grant Fine Location permission in App Settings.",
                ),
            )
            close()
            return@callbackFlow
        }

        val fusedClient: FusedLocationProviderClient = runCatching {
            LocationServices.getFusedLocationProviderClient(context)
        }.getOrElse { err ->
            trySend(HalResult.Error(err))
            close()
            return@callbackFlow
        }

        val lm = runCatching {
            context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        }.getOrNull()

        var satsUsed = 0
        var satsInView = 0
        var constellationCounts: Map<Int, Int> = emptyMap()

        fun publishLocation(loc: Location) {
            val reading = loc.toGnssReading(
                satsUsed = satsUsed,
                satsInView = satsInView,
                constellations = constellationCounts,
            )
            latestReading = reading
            trySend(HalResult.Ok(reading))
        }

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

        var gnssStatusRegistered = false
        if (lm != null && hasFineLocationPermission()) {
            gnssStatusRegistered = runCatching {
                lm.registerGnssStatusCallback(statusCallback, Handler(Looper.getMainLooper()))
                true
            }.getOrDefault(false)
        }

        val locationRequest = buildLocationRequest(powerProfile)
        var fallbackListener: LocationListener? = null

        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let(::publishLocation)
            }
        }

        fun attachRawGpsFallbackIfEnabled() {
            if (lm == null || !hasFineLocationPermission()) return
            val gpsEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
            if (!gpsEnabled) return
            val config = buildLocationRequestConfig(powerProfile)
            val listener = LocationListener { loc -> publishLocation(loc) }
            fallbackListener = listener
            runCatching {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    config.intervalMs,
                    config.minUpdateDistanceMeters,
                    listener,
                    Looper.getMainLooper(),
                )
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let(::publishLocation)
            }
        }

        runCatching {
            fusedClient.lastLocation
                .addOnSuccessListener { last ->
                    if (last != null) publishLocation(last)
                }
            fusedClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper(),
            ).addOnFailureListener { err ->
                attachRawGpsFallbackIfEnabled()
                if (fallbackListener == null) {
                    trySend(HalResult.Error(err))
                }
            }
        }.onFailure { err ->
            attachRawGpsFallbackIfEnabled()
            if (fallbackListener == null) {
                trySend(HalResult.Error(err))
            }
        }

        awaitClose {
            runCatching { fusedClient.removeLocationUpdates(locationCallback) }
            fallbackListener?.let { listener ->
                runCatching { lm?.removeUpdates(listener) }
            }
            if (gnssStatusRegistered) {
                runCatching { lm?.unregisterGnssStatusCallback(statusCallback) }
            }
        }
    }

    /**
     * Raw GNSS HAL using [LocationManager.GPS_PROVIDER] + [GnssStatus.Callback].
     * Zero Play Services dependency for de-Googled / AOSP devices.
     */
    @SuppressLint("MissingPermission")
    fun observeRawGnss(
        powerProfile: PowerProfile = PowerProfile.NORMAL,
    ): Flow<HalResult<GnssReading>> = callbackFlow {
        if (!hasFineLocationPermission()) {
            trySend(
                HalResult.PermissionDenied(
                    permission = Manifest.permission.ACCESS_FINE_LOCATION,
                    fix = "Grant Fine Location permission in App Settings.",
                ),
            )
            close()
            return@callbackFlow
        }

        val lm = runCatching {
            context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        }.getOrNull()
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
            val reading = loc.toGnssReading(
                satsUsed = satsUsed,
                satsInView = satsInView,
                constellations = constellationCounts,
            )
            latestReading = reading
            trySend(HalResult.Ok(reading))
        }

        val config = buildLocationRequestConfig(powerProfile)

        runCatching {
            lm.registerGnssStatusCallback(statusCallback, Handler(Looper.getMainLooper()))
            lm.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                config.intervalMs,
                config.minUpdateDistanceMeters,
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

    companion object {
        fun buildLocationRequestConfig(powerProfile: PowerProfile): GnssLocationRequestConfig {
            return when (powerProfile) {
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
        }

        fun buildLocationRequest(powerProfile: PowerProfile): LocationRequest {
            val cfg = buildLocationRequestConfig(powerProfile)
            return LocationRequest.Builder(cfg.priority, cfg.intervalMs)
                .setMinUpdateIntervalMillis(cfg.minUpdateIntervalMs)
                .setMinUpdateDistanceMeters(cfg.minUpdateDistanceMeters)
                .setWaitForAccurateLocation(false)
                .build()
        }
    }
}

private fun Location.toGnssReading(
    satsUsed: Int,
    satsInView: Int,
    constellations: Map<Int, Int>,
): GnssReading {
    return GnssReading(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else 99f,
        altitudeMeters = if (hasAltitude()) altitude else 0.0,
        speedMps = if (hasSpeed()) speed else 0f,
        bearingDeg = if (hasBearing()) bearing else 0f,
        fixTimestampMs = time.takeIf { it > 0L } ?: System.currentTimeMillis(),
        satsUsed = satsUsed,
        satsInView = satsInView,
        constellations = constellations,
    )
}
