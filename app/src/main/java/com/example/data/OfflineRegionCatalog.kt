package com.example.data

import com.example.hal.GeoMath
import java.util.Locale

enum class RegionContinent(val label: String) {
    AMERICAS("Americas"),
    EUROPE("Europe"),
    SOUTH_ASIA("South Asia"),
    ASIA_PACIFIC("Asia-Pacific"),
    MIDDLE_EAST_AFRICA("Middle East & Africa"),
}

data class CatalogRegionPack(
    val id: String,
    val countryName: String,
    val countryIso: String,
    val continent: RegionContinent,
    val regionName: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Double,
    val zoomPreset: OfflineZoomPreset = OfflineZoomPreset.TACTICAL,
    val packVersion: Int = OfflineRegionCatalog.CURRENT_PACK_VERSION,
) {
    val displayTitle: String
        get() = "$countryName — $regionName"

    val estimatedTiles: Long by lazy {
        val bounds = OfflineTileEstimator.computeBounds(centerLat, centerLon, radiusKm)
        OfflineTileEstimator.estimateTileCount(
            bounds = bounds,
            minZoom = zoomPreset.minZoom.toInt(),
            maxZoom = zoomPreset.maxZoom.toInt(),
        )
    }

    val estimatedBytes: Long
        get() = OfflineTileEstimator.estimateBytes(estimatedTiles)

    fun toAreaRequest(): OfflineAreaRequest = OfflineAreaRequest(
        name = displayTitle,
        centerLat = centerLat,
        centerLon = centerLon,
        radiusKm = radiusKm,
        minZoom = zoomPreset.minZoom,
        maxZoom = zoomPreset.maxZoom,
        catalogId = id,
        countryIso = countryIso,
        packVersion = packVersion,
    )
}

/**
 * Curated global country and region metadata catalog inspired by Organic Maps'
 * hierarchical country tree and OsmAnd region indexes.
 *
 * CRITICAL RULE: Zero map tiles are bundled in the APK. This catalog stores only
 * lightweight geographic bounding parameters (~2 KB in memory) so users can discover
 * and pre-cache country/regional packs on demand.
 */
object OfflineRegionCatalog {
    const val CURRENT_PACK_VERSION: Int = 202612

    val allPacks: List<CatalogRegionPack> = listOf(
        // Americas
        CatalogRegionPack(
            id = "us_ca_bay_area",
            countryName = "United States",
            countryIso = "US",
            continent = RegionContinent.AMERICAS,
            regionName = "San Francisco Bay Area",
            centerLat = 37.7749,
            centerLon = -122.4194,
            radiusKm = 15.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "us_ny_metro",
            countryName = "United States",
            countryIso = "US",
            continent = RegionContinent.AMERICAS,
            regionName = "New York Metro",
            centerLat = 40.7128,
            centerLon = -74.0060,
            radiusKm = 14.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "ca_on_toronto",
            countryName = "Canada",
            countryIso = "CA",
            continent = RegionContinent.AMERICAS,
            regionName = "Greater Toronto",
            centerLat = 43.6532,
            centerLon = -79.3832,
            radiusKm = 15.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "br_sp_sao_paulo",
            countryName = "Brazil",
            countryIso = "BR",
            continent = RegionContinent.AMERICAS,
            regionName = "São Paulo Metro",
            centerLat = -23.5505,
            centerLon = -46.6333,
            radiusKm = 15.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        // Europe
        CatalogRegionPack(
            id = "gb_lon_greater_london",
            countryName = "United Kingdom",
            countryIso = "GB",
            continent = RegionContinent.EUROPE,
            regionName = "Greater London",
            centerLat = 51.5074,
            centerLon = -0.1278,
            radiusKm = 14.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "de_be_berlin",
            countryName = "Germany",
            countryIso = "DE",
            continent = RegionContinent.EUROPE,
            regionName = "Berlin & Brandenburg Core",
            centerLat = 52.5200,
            centerLon = 13.4050,
            radiusKm = 14.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "fr_idf_paris",
            countryName = "France",
            countryIso = "FR",
            continent = RegionContinent.EUROPE,
            regionName = "Paris & Île-de-France",
            centerLat = 48.8566,
            centerLon = 2.3522,
            radiusKm = 14.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "es_md_madrid",
            countryName = "Spain",
            countryIso = "ES",
            continent = RegionContinent.EUROPE,
            regionName = "Madrid Metro",
            centerLat = 40.4168,
            centerLon = -3.7038,
            radiusKm = 15.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        // South Asia
        CatalogRegionPack(
            id = "in_ka_bengaluru",
            countryName = "India",
            countryIso = "IN",
            continent = RegionContinent.SOUTH_ASIA,
            regionName = "Bengaluru & Karnataka Core",
            centerLat = 12.9716,
            centerLon = 77.5946,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "in_dl_delhi_ncr",
            countryName = "India",
            countryIso = "IN",
            continent = RegionContinent.SOUTH_ASIA,
            regionName = "New Delhi & NCR",
            centerLat = 28.6139,
            centerLon = 77.2090,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "in_mh_mumbai",
            countryName = "India",
            countryIso = "IN",
            continent = RegionContinent.SOUTH_ASIA,
            regionName = "Mumbai Metropolitan",
            centerLat = 19.0760,
            centerLon = 72.8777,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "in_tn_chennai",
            countryName = "India",
            countryIso = "IN",
            continent = RegionContinent.SOUTH_ASIA,
            regionName = "Chennai & Coastal Corridor",
            centerLat = 13.0827,
            centerLon = 80.2707,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "in_wb_kolkata",
            countryName = "India",
            countryIso = "IN",
            continent = RegionContinent.SOUTH_ASIA,
            regionName = "Kolkata & Hooghly Delta",
            centerLat = 22.5726,
            centerLon = 88.3639,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        // Asia-Pacific
        CatalogRegionPack(
            id = "jp_13_tokyo",
            countryName = "Japan",
            countryIso = "JP",
            continent = RegionContinent.ASIA_PACIFIC,
            regionName = "Tokyo & Kanto Core",
            centerLat = 35.6762,
            centerLon = 139.6503,
            radiusKm = 15.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "sg_singapore",
            countryName = "Singapore",
            countryIso = "SG",
            continent = RegionContinent.ASIA_PACIFIC,
            regionName = "Singapore Island",
            centerLat = 1.3521,
            centerLon = 103.8198,
            radiusKm = 18.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "au_nsw_sydney",
            countryName = "Australia",
            countryIso = "AU",
            continent = RegionContinent.ASIA_PACIFIC,
            regionName = "Sydney Basin",
            centerLat = -33.8688,
            centerLon = 151.2093,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        // Middle East & Africa
        CatalogRegionPack(
            id = "ae_du_dubai",
            countryName = "United Arab Emirates",
            countryIso = "AE",
            continent = RegionContinent.MIDDLE_EAST_AFRICA,
            regionName = "Dubai & Northern Coast",
            centerLat = 25.2048,
            centerLon = 55.2708,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
        CatalogRegionPack(
            id = "ke_nbo_nairobi",
            countryName = "Kenya",
            countryIso = "KE",
            continent = RegionContinent.MIDDLE_EAST_AFRICA,
            regionName = "Nairobi Metro",
            centerLat = -1.2921,
            centerLon = 36.8219,
            radiusKm = 16.0,
            zoomPreset = OfflineZoomPreset.TACTICAL,
        ),
    )

    fun byId(id: String?): CatalogRegionPack? {
        if (id.isNullOrBlank()) return null
        return allPacks.firstOrNull { it.id == id }
    }

    fun search(
        query: String = "",
        continent: RegionContinent? = null,
    ): List<CatalogRegionPack> {
        val normalized = query.trim().lowercase(Locale.ROOT)
        return allPacks.filter { pack ->
            val matchesContinent = continent == null || pack.continent == continent
            val matchesQuery = normalized.isEmpty() ||
                pack.countryName.lowercase(Locale.ROOT).contains(normalized) ||
                pack.regionName.lowercase(Locale.ROOT).contains(normalized) ||
                pack.countryIso.lowercase(Locale.ROOT).contains(normalized) ||
                pack.continent.label.lowercase(Locale.ROOT).contains(normalized)
            matchesContinent && matchesQuery
        }
    }

    fun nearestTo(lat: Double, lon: Double): Pair<CatalogRegionPack, Double>? {
        if (lat == 0.0 && lon == 0.0) return null
        val best = allPacks.minByOrNull { pack ->
            GeoMath.haversineDistanceMeters(lat, lon, pack.centerLat, pack.centerLon)
        } ?: return null
        val distKm = GeoMath.haversineDistanceMeters(lat, lon, best.centerLat, best.centerLon) / 1000.0
        return best to distKm
    }
}
