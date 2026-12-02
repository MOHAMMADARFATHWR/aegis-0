package com.example.hal

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class CoordinateFormat(val shortLabel: String) {
    DD("DD"),
    DMS("DMS"),
    UTM("UTM"),
    MGRS("MGRS"),
}

data class LatLonBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
)

data class UtmCoordinate(
    val zone: Int,
    val band: Char,
    val hemisphere: Char, // 'N' or 'S'
    val easting: Double,
    val northing: Double,
) {
    fun format(): String = String.format(
        Locale.US,
        "%d%c %06d %07d",
        zone,
        band,
        easting.toInt(),
        northing.toInt(),
    )
}

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_000.0
    private const val WGS84_A = 6_378_137.0
    private const val WGS84_F = 1.0 / 298.257223563
    private const val WGS84_B = WGS84_A * (1.0 - WGS84_F)
    private const val WGS84_E2 = 1.0 - (WGS84_B * WGS84_B) / (WGS84_A * WGS84_A)
    private const val WGS84_EP2 = WGS84_E2 / (1.0 - WGS84_E2)
    private const val UTM_K0 = 0.9996

    // MGRS band letters from -80° to +84° (omitting I and O)
    private const val LAT_BANDS = "CDEFGHJKLMNPQRSTUVWX"
    private const val COL_SETS = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val ROW_LETTERS = "ABCDEFGHJKLMNPQRSTUV"

    fun haversineDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_M * c
    }

    /**
     * WGS84 geodesic distance (Vincenty inverse with Haversine fallback) and initial bearing.
     * Distance accurate to < 0.5m, bearing < 0.1 deg on standard Earth vectors.
     */
    fun geodesicDistanceAndBearing(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double,
    ): Pair<Double, Double> {
        if (abs(lat1 - lat2) < 1e-11 && abs(lon1 - lon2) < 1e-11) {
            return 0.0 to 0.0
        }

        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val u1 = atan((1.0 - WGS84_F) * tan(phi1))
        val u2 = atan((1.0 - WGS84_F) * tan(phi2))
        val l = Math.toRadians(lon2 - lon1)

        val sinU1 = sin(u1)
        val cosU1 = cos(u1)
        val sinU2 = sin(u2)
        val cosU2 = cos(u2)

        var lambda = l
        var iterLimit = 100
        var sinSigma = 0.0
        var cosSigma = 0.0
        var sigma = 0.0
        var sinAlpha = 0.0
        var cosSqAlpha = 0.0
        var cos2SigmaM = 0.0

        while (iterLimit-- > 0) {
            val sinLambda = sin(lambda)
            val cosLambda = cos(lambda)
            sinSigma = sqrt(
                (cosU2 * sinLambda).pow(2) +
                    (cosU1 * sinU2 - sinU1 * cosU2 * cosLambda).pow(2),
            )
            if (sinSigma == 0.0) return 0.0 to 0.0
            cosSigma = sinU1 * sinU2 + cosU1 * cosU2 * cosLambda
            sigma = atan2(sinSigma, cosSigma)
            sinAlpha = cosU1 * cosU2 * sinLambda / sinSigma
            cosSqAlpha = 1.0 - sinAlpha * sinAlpha
            cos2SigmaM = if (cosSqAlpha == 0.0) 0.0 else cosSigma - 2.0 * sinU1 * sinU2 / cosSqAlpha
            val c = (WGS84_F / 16.0) * cosSqAlpha * (4.0 + WGS84_F * (4.0 - 3.0 * cosSqAlpha))
            val prevLambda = lambda
            lambda = l + (1.0 - c) * WGS84_F * sinAlpha * (
                sigma + c * sinSigma * (cos2SigmaM + c * cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM))
                )
            if (abs(lambda - prevLambda) < 1e-12) break
        }

        if (iterLimit <= 0) {
            return haversineDistanceMeters(lat1, lon1, lat2, lon2) to
                initialBearingDegrees(lat1, lon1, lat2, lon2)
        }

        val uSq = cosSqAlpha * (WGS84_A * WGS84_A - WGS84_B * WGS84_B) / (WGS84_B * WGS84_B)
        val bigA = 1.0 + uSq / 16384.0 * (4096.0 + uSq * (-768.0 + uSq * (320.0 - 175.0 * uSq)))
        val bigB = uSq / 1024.0 * (256.0 + uSq * (-128.0 + uSq * (74.0 - 47.0 * uSq)))
        val deltaSigma = bigB * sinSigma * (
            cos2SigmaM + bigB / 4.0 * (
                cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM) -
                    bigB / 6.0 * cos2SigmaM * (-3.0 + 4.0 * sinSigma * sinSigma) * (-3.0 + 4.0 * cos2SigmaM * cos2SigmaM)
                )
            )
        val distanceM = WGS84_B * bigA * (sigma - deltaSigma)
        val fwdAz = atan2(
            cosU2 * sin(lambda),
            cosU1 * sinU2 - sinU1 * cosU2 * cos(lambda),
        )
        val bearingDeg = (Math.toDegrees(fwdAz) + 360.0) % 360.0
        return distanceM to bearingDeg
    }

    fun initialBearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun cardinalDirection(bearingDeg: Double): String {
        val norm = ((bearingDeg % 360.0) + 360.0) % 360.0
        val dirs = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        val idx = ((norm + 11.25) / 22.5).toInt() % 16
        return dirs[idx]
    }

    fun circularAngleDeltaDegrees(aDeg: Double, bDeg: Double): Double {
        val diff = abs(((aDeg - bDeg + 540.0) % 360.0) - 180.0)
        return diff
    }

    fun boundingBox(lat: Double, lon: Double, radiusMeters: Double): LatLonBounds {
        val latDelta = Math.toDegrees(radiusMeters / EARTH_RADIUS_M)
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.01)
        val lonDelta = Math.toDegrees(radiusMeters / (EARTH_RADIUS_M * cosLat))
        return LatLonBounds(
            minLat = (lat - latDelta).coerceAtLeast(-90.0),
            maxLat = (lat + latDelta).coerceAtMost(90.0),
            minLon = (lon - lonDelta).coerceAtLeast(-180.0),
            maxLon = (lon + lonDelta).coerceAtMost(180.0),
        )
    }

    fun formatCoordinate(lat: Double, lon: Double, format: CoordinateFormat): String {
        return when (format) {
            CoordinateFormat.DD -> formatDecimalDegrees(lat, lon)
            CoordinateFormat.DMS -> formatDms(lat, lon)
            CoordinateFormat.UTM -> toUtm(lat, lon).format()
            CoordinateFormat.MGRS -> toMgrs(lat, lon)
        }
    }

    fun formatDecimalDegrees(lat: Double, lon: Double): String {
        val latDir = if (lat >= 0) "N" else "S"
        val lonDir = if (lon >= 0) "E" else "W"
        return String.format(Locale.US, "%.5f°%s  %.5f°%s", abs(lat), latDir, abs(lon), lonDir)
    }

    fun formatDms(lat: Double, lon: Double): String {
        fun single(value: Double, pos: Char, neg: Char): String {
            val dir = if (value >= 0) pos else neg
            val absVal = abs(value)
            val deg = absVal.toInt()
            val minFloat = (absVal - deg) * 60.0
            val min = minFloat.toInt()
            val sec = (minFloat - min) * 60.0
            return String.format(Locale.US, "%d°%02d'%04.1f\"%c", deg, min, sec, dir)
        }
        return "${single(lat, 'N', 'S')}  ${single(lon, 'E', 'W')}"
    }

    fun utmZoneFor(lat: Double, lon: Double): Int {
        val normLon = ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        var zone = floor((normLon + 180.0) / 6.0).toInt() + 1
        // Norway 32V exception
        if (lat >= 56.0 && lat < 64.0 && normLon >= 3.0 && normLon < 12.0) {
            zone = 32
        }
        // Svalbard exceptions
        if (lat >= 72.0 && lat < 84.0) {
            zone = when {
                normLon >= 0.0 && normLon < 9.0 -> 31
                normLon >= 9.0 && normLon < 21.0 -> 33
                normLon >= 21.0 && normLon < 33.0 -> 35
                normLon >= 33.0 && normLon < 42.0 -> 37
                else -> zone
            }
        }
        return zone.coerceIn(1, 60)
    }

    fun latitudeBand(lat: Double): Char {
        if (lat < -80.0) return 'C'
        if (lat >= 84.0) return 'X'
        val idx = floor((lat + 80.0) / 8.0).toInt().coerceIn(0, LAT_BANDS.lastIndex)
        return LAT_BANDS[idx]
    }

    fun toUtm(lat: Double, lon: Double): UtmCoordinate {
        val clampedLat = lat.coerceIn(-80.0, 84.0)
        val zone = utmZoneFor(clampedLat, lon)
        val band = latitudeBand(clampedLat)
        val latRad = Math.toRadians(clampedLat)
        val lonRad = Math.toRadians(lon)
        val lonOriginDeg = (zone - 1) * 6.0 - 180.0 + 3.0
        val lonOriginRad = Math.toRadians(lonOriginDeg)

        val n = WGS84_A / sqrt(1.0 - WGS84_E2 * sin(latRad).pow(2))
        val t = tan(latRad).pow(2)
        val c = WGS84_EP2 * cos(latRad).pow(2)
        val a = cos(latRad) * (lonRad - lonOriginRad)

        val e2 = WGS84_E2
        val e4 = e2 * e2
        val e6 = e4 * e2
        val m = WGS84_A * (
            (1.0 - e2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0) * latRad -
                (3.0 * e2 / 8.0 + 3.0 * e4 / 32.0 + 45.0 * e6 / 1024.0) * sin(2.0 * latRad) +
                (15.0 * e4 / 256.0 + 45.0 * e6 / 1024.0) * sin(4.0 * latRad) -
                (35.0 * e6 / 3072.0) * sin(6.0 * latRad)
            )

        val easting = UTM_K0 * n * (
            a + (1.0 - t + c) * a.pow(3) / 6.0 +
                (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * WGS84_EP2) * a.pow(5) / 120.0
            ) + 500_000.0

        var northing = UTM_K0 * (
            m + n * tan(latRad) * (
                a * a / 2.0 +
                    (5.0 - t + 9.0 * c + 4.0 * c * c) * a.pow(4) / 24.0 +
                    (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * WGS84_EP2) * a.pow(6) / 720.0
                )
            )
        val hemisphere = if (clampedLat >= 0.0) 'N' else 'S'
        if (clampedLat < 0.0) {
            northing += 10_000_000.0
        }
        return UtmCoordinate(zone = zone, band = band, hemisphere = hemisphere, easting = easting, northing = northing)
    }

    fun utmToLatLon(utm: UtmCoordinate): Pair<Double, Double> {
        val x = utm.easting - 500_000.0
        val y = if (utm.hemisphere == 'S' || utm.band < 'N') utm.northing - 10_000_000.0 else utm.northing
        val e1 = (1.0 - sqrt(1.0 - WGS84_E2)) / (1.0 + sqrt(1.0 - WGS84_E2))

        val m = y / UTM_K0
        val e2 = WGS84_E2
        val e4 = e2 * e2
        val e6 = e4 * e2
        val mu = m / (WGS84_A * (1.0 - e2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0))

        val phi1Rad = mu +
            (3.0 * e1 / 2.0 - 27.0 * e1.pow(3) / 32.0) * sin(2.0 * mu) +
            (21.0 * e1 * e1 / 16.0 - 55.0 * e1.pow(4) / 32.0) * sin(4.0 * mu) +
            (151.0 * e1.pow(3) / 96.0) * sin(6.0 * mu)

        val n1 = WGS84_A / sqrt(1.0 - e2 * sin(phi1Rad).pow(2))
        val t1 = tan(phi1Rad).pow(2)
        val c1 = WGS84_EP2 * cos(phi1Rad).pow(2)
        val r1 = WGS84_A * (1.0 - e2) / (1.0 - e2 * sin(phi1Rad).pow(2)).pow(1.5)
        val d = x / (n1 * UTM_K0)

        val latRad = phi1Rad - (n1 * tan(phi1Rad) / r1) * (
            d * d / 2.0 -
                (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * WGS84_EP2) * d.pow(4) / 24.0 +
                (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 252.0 * WGS84_EP2 - 3.0 * c1 * c1) * d.pow(6) / 720.0
            )
        val lonOriginDeg = (utm.zone - 1) * 6.0 - 180.0 + 3.0
        val lonRad = Math.toRadians(lonOriginDeg) + (
            d - (1.0 + 2.0 * t1 + c1) * d.pow(3) / 6.0 +
                (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * WGS84_EP2 + 24.0 * t1 * t1) * d.pow(5) / 120.0
            ) / cos(phi1Rad)

        return Math.toDegrees(latRad) to Math.toDegrees(lonRad)
    }

    fun toMgrs(lat: Double, lon: Double, precision: Int = 5): String {
        val utm = toUtm(lat, lon)
        val set = ((utm.zone - 1) % 6) // 0..5
        val colOffset = (set % 3) * 8
        val colIdx = (floor(utm.easting / 100_000.0).toInt() - 1).coerceIn(0, 7)
        val colLetter = COL_SETS[(colOffset + colIdx) % COL_SETS.length]

        val rowOffset = if (utm.zone % 2 == 0) 5 else 0
        val rowIdx = (floor(utm.northing / 100_000.0).toInt() + rowOffset) % ROW_LETTERS.length
        val rowLetter = ROW_LETTERS[rowIdx]

        val eRem = (utm.easting % 100_000.0).toInt()
        val nRem = (utm.northing % 100_000.0).toInt()
        val divisor = 10.0.pow(5 - precision.coerceIn(1, 5)).toInt()
        val eStr = String.format(Locale.US, "%0${precision}d", eRem / divisor)
        val nStr = String.format(Locale.US, "%0${precision}d", nRem / divisor)
        return "${utm.zone}${utm.band} $colLetter$rowLetter $eStr $nStr"
    }

    fun mgrsToLatLon(mgrs: String): Pair<Double, Double> {
        val compact = mgrs.replace(" ", "").uppercase(Locale.US)
        val match = Regex("""^(\d{1,2})([C-HJ-NP-X])([A-HJ-NP-Z])([A-HJ-NP-V])(\d+)$""")
            .matchEntire(compact)
            ?: throw IllegalArgumentException("Invalid MGRS string: $mgrs")

        val zone = match.groupValues[1].toInt()
        val band = match.groupValues[2][0]
        val colChar = match.groupValues[3][0]
        val rowChar = match.groupValues[4][0]
        val digits = match.groupValues[5]
        require(digits.length % 2 == 0 && digits.length in 2..10) { "Invalid MGRS precision digits" }
        val half = digits.length / 2
        val mult = 10.0.pow(5 - half)
        val eLocal = digits.substring(0, half).toDouble() * mult + mult * 0.5
        val nLocal = digits.substring(half).toDouble() * mult + mult * 0.5

        val set = (zone - 1) % 6
        val colStart = (set % 3) * 8
        val colIndex = COL_SETS.indexOf(colChar) - colStart
        val easting = (colIndex + 1) * 100_000.0 + eLocal

        val rowOffset = if (zone % 2 == 0) 5 else 0
        val rowLetterIdx = (ROW_LETTERS.indexOf(rowChar) - rowOffset + 20) % 20
        val bandMinLat = (LAT_BANDS.indexOf(band) * 8.0) - 80.0
        val approxBandNorthing = toUtm(bandMinLat.coerceIn(-80.0, 80.0), (zone - 1) * 6.0 - 177.0).northing
        val cycleBase = floor(approxBandNorthing / 2_000_000.0) * 2_000_000.0
        var northing = cycleBase + rowLetterIdx * 100_000.0 + nLocal
        if (northing < approxBandNorthing - 100_000.0) {
            northing += 2_000_000.0
        }
        val hemi = if (band >= 'N') 'N' else 'S'
        return utmToLatLon(UtmCoordinate(zone, band, hemi, easting, northing))
    }
}
