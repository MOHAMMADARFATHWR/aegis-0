package com.example.hal

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

data class SolarTimesResult(
    val dateIso: String,
    val solarNoonUtc: String,
    val solarNoonLocal: String,
    val sunriseUtc: String?,
    val sunriseLocal: String?,
    val sunsetUtc: String?,
    val sunsetLocal: String?,
    val civilTwilightEndUtc: String?,
    val civilTwilightEndLocal: String?,
    val sunAzimuthDeg: Double,
    val sunElevationDeg: Double,
    val polarStatus: String,
)

/**
 * Pure-Kotlin Offline NOAA Solar Ephemeris Calculator (§6.10).
 * Computes sunrise, sunset, civil twilight (-6°), solar noon, and current sun azimuth/elevation.
 */
object SolarEphemeris {
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun calculate(
        lat: Double,
        lon: Double,
        date: LocalDate = LocalDate.now(),
        instant: Instant = Instant.now(),
        localZone: ZoneId = ZoneId.systemDefault(),
    ): SolarTimesResult {
        val jdMidnight = julianDay(date.year, date.monthValue, date.dayOfMonth, 12.0)
        val t = (jdMidnight - 2451545.0) / 36525.0

        val geomMeanLonDeg = (280.46646 + t * (36000.76983 + t * 0.0003032)) % 360.0
        val geomMeanAnomDeg = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val eccentEarthOrbit = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)

        val anomRad = Math.toRadians(geomMeanAnomDeg)
        val eqOfCenter = sin(anomRad) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(2.0 * anomRad) * (0.019993 - 0.000101 * t) +
            sin(3.0 * anomRad) * 0.000289

        val sunTrueLon = geomMeanLonDeg + eqOfCenter
        val sunAppLon = sunTrueLon - 0.00569 - 0.00478 * sin(Math.toRadians(125.04 - 1934.136 * t))
        val meanObliq = 23.0 + (26.0 + ((21.448 - t * (46.815 + t * (0.00059 - t * 0.001813)))) / 60.0) / 60.0
        val obliqCorr = meanObliq + 0.00256 * cos(Math.toRadians(125.04 - 1934.136 * t))

        val declRad = asin(sin(Math.toRadians(obliqCorr)) * sin(Math.toRadians(sunAppLon)))
        val varY = tan(Math.toRadians(obliqCorr / 2.0)).let { it * it }
        val eqOfTimeMin = 4.0 * Math.toDegrees(
            varY * sin(2.0 * Math.toRadians(geomMeanLonDeg)) -
                2.0 * eccentEarthOrbit * sin(anomRad) +
                4.0 * eccentEarthOrbit * varY * sin(anomRad) * cos(2.0 * Math.toRadians(geomMeanLonDeg)) -
                0.5 * varY * varY * sin(4.0 * Math.toRadians(geomMeanLonDeg)) -
                1.25 * eccentEarthOrbit * eccentEarthOrbit * sin(2.0 * anomRad),
        )

        val solarNoonMinutesUtc = 720.0 - 4.0 * lon - eqOfTimeMin
        val latRad = Math.toRadians(lat.coerceIn(-89.9, 89.9))

        fun hourAngleDegForZenith(zenithDeg: Double): Double? {
            val cosHa = (
                cos(Math.toRadians(zenithDeg)) / (cos(latRad) * cos(declRad)) -
                    tan(latRad) * tan(declRad)
                )
            if (cosHa > 1.0 || cosHa < -1.0) return null
            return Math.toDegrees(acos(cosHa))
        }

        val sunHa = hourAngleDegForZenith(90.833)
        val civilHa = hourAngleDegForZenith(96.0)

        val polarStatus = when {
            sunHa == null && sin(latRad) * sin(declRad) > 0 -> "MIDNIGHT_SUN"
            sunHa == null -> "POLAR_NIGHT"
            else -> "NORMAL"
        }

        fun formatUtcMinutes(minsUtc: Double?): Pair<String?, String?> {
            if (minsUtc == null) return null to null
            val dayStart = date.atStartOfDay(ZoneOffset.UTC)
            val instantAt = dayStart.toInstant().plusSeconds((minsUtc * 60.0).toLong())
            val utcStr = ZonedDateTime.ofInstant(instantAt, ZoneOffset.UTC).format(timeFmt) + "Z"
            val locStr = ZonedDateTime.ofInstant(instantAt, localZone).format(timeFmt)
            return utcStr to locStr
        }

        val (noonUtc, noonLoc) = formatUtcMinutes(solarNoonMinutesUtc)
        val (sunriseUtc, sunriseLoc) = formatUtcMinutes(sunHa?.let { solarNoonMinutesUtc - 4.0 * it })
        val (sunsetUtc, sunsetLoc) = formatUtcMinutes(sunHa?.let { solarNoonMinutesUtc + 4.0 * it })
        val (twilightUtc, twilightLoc) = formatUtcMinutes(civilHa?.let { solarNoonMinutesUtc + 4.0 * it })

        // Current instantaneous sun azimuth & elevation (supports Signal-Mirror aiming)
        val utcNow = ZonedDateTime.ofInstant(instant, ZoneOffset.UTC)
        val utcMinutesNow = utcNow.hour * 60.0 + utcNow.minute + utcNow.second / 60.0
        val trueSolarTimeMin = ((utcMinutesNow + eqOfTimeMin + 4.0 * lon) % 1440.0 + 1440.0) % 1440.0
        val hourAngleNow = if (trueSolarTimeMin / 4.0 < 0.0) {
            trueSolarTimeMin / 4.0 + 180.0
        } else {
            trueSolarTimeMin / 4.0 - 180.0
        }
        val haRad = Math.toRadians(hourAngleNow)
        val cosZenith = (sin(latRad) * sin(declRad) + cos(latRad) * cos(declRad) * cos(haRad)).coerceIn(-1.0, 1.0)
        val zenithDeg = Math.toDegrees(acos(cosZenith))
        val elevationDeg = 90.0 - zenithDeg

        val azDenom = cos(latRad) * sin(Math.toRadians(zenithDeg))
        val azimuthDeg = if (kotlin.math.abs(azDenom) < 1e-6) {
            180.0
        } else {
            val cosAz = ((sin(latRad) * cosZenith - sin(declRad)) / azDenom).coerceIn(-1.0, 1.0)
            val rawAz = Math.toDegrees(acos(cosAz))
            if (hourAngleNow > 0.0) (rawAz + 180.0) % 360.0 else (540.0 - rawAz) % 360.0
        }

        return SolarTimesResult(
            dateIso = date.toString(),
            solarNoonUtc = noonUtc ?: "--",
            solarNoonLocal = noonLoc ?: "--",
            sunriseUtc = sunriseUtc,
            sunriseLocal = sunriseLoc,
            sunsetUtc = sunsetUtc,
            sunsetLocal = sunsetLoc,
            civilTwilightEndUtc = twilightUtc,
            civilTwilightEndLocal = twilightLoc,
            sunAzimuthDeg = azimuthDeg,
            sunElevationDeg = elevationDeg,
            polarStatus = polarStatus,
        )
    }

    private fun julianDay(year: Int, month: Int, day: Int, hourUtc: Double): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = y / 100
        val b = 2 - a + a / 4
        return kotlin.math.floor(365.25 * (y + 4716)) +
            kotlin.math.floor(30.6001 * (m + 1)) +
            day + (hourUtc / 24.0) + b - 1524.5
    }
}
