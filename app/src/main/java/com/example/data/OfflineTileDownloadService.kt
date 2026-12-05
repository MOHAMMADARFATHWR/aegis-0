package com.example.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps MapLibre offline area tile pre-caching alive while connected
 * and reports tile download progress via a persistent low-priority notification.
 */
class OfflineTileDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = OfflineTileManager.getInstance(applicationContext)
        manager.ensureNetworkObserver()

        when (intent?.action) {
            ACTION_START_CACHE -> {
                val name = intent.getStringExtra(EXTRA_NAME) ?: "Offline Sector"
                val lat = intent.getDoubleExtra(EXTRA_LAT, Double.NaN)
                val lon = intent.getDoubleExtra(EXTRA_LON, Double.NaN)
                val radiusKm = intent.getDoubleExtra(EXTRA_RADIUS_KM, 10.0)
                val minZoom = intent.getDoubleExtra(EXTRA_MIN_ZOOM, 10.0)
                val maxZoom = intent.getDoubleExtra(EXTRA_MAX_ZOOM, 15.0)
                val catalogId = intent.getStringExtra(EXTRA_CATALOG_ID)
                val countryIso = intent.getStringExtra(EXTRA_COUNTRY_ISO)
                val packVersion = intent.getIntExtra(EXTRA_PACK_VERSION, OfflineRegionCatalog.CURRENT_PACK_VERSION)
                if (!lat.isNaN() && !lon.isNaN()) {
                    if (!startForegroundSafe(buildNotification("Pre-caching $name", "Preparing tile pyramid…", 0, ongoing = true))) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    observeDownloadProgress(manager)
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            OsmGraphRepository.getInstance(applicationContext)
                                .downloadAndCacheArea(lat, lon, radiusKm)
                        }
                    }
                    manager.startDownloadRegion(
                        request = OfflineAreaRequest(
                            name = name,
                            centerLat = lat,
                            centerLon = lon,
                            radiusKm = radiusKm,
                            minZoom = minZoom,
                            maxZoom = maxZoom,
                            catalogId = catalogId,
                            countryIso = countryIso,
                            packVersion = packVersion,
                        ),
                        onFailed = {
                            stopForeground(STOP_FOREGROUND_DETACH)
                            stopSelf()
                        },
                    )
                } else {
                    stopSelf()
                }
            }

            ACTION_PAUSE -> {
                val regionId = intent.getLongExtra(EXTRA_REGION_ID, -1L)
                if (regionId >= 0L) manager.pauseRegion(regionId)
            }

            ACTION_RESUME -> {
                val regionId = intent.getLongExtra(EXTRA_REGION_ID, -1L)
                if (regionId >= 0L) {
                    if (!startForegroundSafe(buildNotification("Resuming offline tiles", "Downloading map region…", 0, ongoing = true))) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    observeDownloadProgress(manager)
                    manager.resumeRegion(regionId)
                }
            }

            ACTION_UPDATE -> {
                val regionId = intent.getLongExtra(EXTRA_REGION_ID, -1L)
                if (regionId >= 0L) {
                    if (!startForegroundSafe(buildNotification("Updating offline pack", "Refreshing region tiles…", 0, ongoing = true))) {
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    observeDownloadProgress(manager)
                    val target = manager.regionsFlow.value.firstOrNull { it.regionId == regionId }
                    if (target != null) {
                        scope.launch(Dispatchers.IO) {
                            runCatching {
                                OsmGraphRepository.getInstance(applicationContext)
                                    .downloadAndCacheArea(target.centerLat, target.centerLon, target.radiusKm)
                            }
                        }
                    }
                    manager.updateRegion(
                        regionId = regionId,
                        onFailed = {
                            stopForeground(STOP_FOREGROUND_DETACH)
                            stopSelf()
                        },
                    )
                }
            }

            ACTION_DELETE -> {
                val regionId = intent.getLongExtra(EXTRA_REGION_ID, -1L)
                if (regionId >= 0L) {
                    manager.deleteRegion(regionId)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun observeDownloadProgress(manager: OfflineTileManager) {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            var sawActiveDownload = false
            manager.regionsFlow.collectLatest { regions ->
                val active = regions.filter { it.status == OfflineCacheStatus.DOWNLOADING }
                val notifMgr = getSystemService(NotificationManager::class.java)
                if (active.isNotEmpty()) {
                    sawActiveDownload = true
                    val lead = active.first()
                    val pct = (lead.progress * 100f).toInt().coerceIn(0, 100)
                    val detail = if (lead.requiredResources > 0L) {
                        "${lead.completedResources}/${lead.requiredResources} tiles ($pct%)"
                    } else {
                        "Fetching map tiles…"
                    }
                    notifMgr?.notify(
                        NOTIFICATION_ID,
                        buildNotification("Caching ${lead.name}", detail, pct, ongoing = true),
                    )
                } else if (sawActiveDownload) {
                    val latest = regions.firstOrNull()
                    if (latest?.status == OfflineCacheStatus.COMPLETE) {
                        notifMgr?.notify(
                            NOTIFICATION_ID,
                            buildNotification(
                                "Offline map ready",
                                "${latest.name} (${latest.completedResources} tiles cached)",
                                100,
                                ongoing = false,
                            ),
                        )
                    }
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
    }

    private fun startForegroundSafe(notification: Notification): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrDefault(false)
    }

    private fun buildNotification(
        title: String,
        content: String,
        progressPct: Int,
        ongoing: Boolean,
    ): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(content)
            .setProgress(100, progressPct, ongoing && progressPct == 0)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Offline map tile caching",
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        monitorJob?.cancel()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "aegis_offline_tiles"
        private const val NOTIFICATION_ID = 7402

        const val ACTION_START_CACHE = "com.example.action.OFFLINE_TILES_START"
        const val ACTION_PAUSE = "com.example.action.OFFLINE_TILES_PAUSE"
        const val ACTION_RESUME = "com.example.action.OFFLINE_TILES_RESUME"
        const val ACTION_UPDATE = "com.example.action.OFFLINE_TILES_UPDATE"
        const val ACTION_DELETE = "com.example.action.OFFLINE_TILES_DELETE"

        const val EXTRA_NAME = "region_name"
        const val EXTRA_LAT = "center_lat"
        const val EXTRA_LON = "center_lon"
        const val EXTRA_RADIUS_KM = "radius_km"
        const val EXTRA_MIN_ZOOM = "min_zoom"
        const val EXTRA_MAX_ZOOM = "max_zoom"
        const val EXTRA_CATALOG_ID = "catalog_id"
        const val EXTRA_COUNTRY_ISO = "country_iso"
        const val EXTRA_PACK_VERSION = "pack_version"
        const val EXTRA_REGION_ID = "region_id"

        fun startAreaCache(context: Context, request: OfflineAreaRequest) {
            val intent = Intent(context, OfflineTileDownloadService::class.java).apply {
                action = ACTION_START_CACHE
                putExtra(EXTRA_NAME, request.name)
                putExtra(EXTRA_LAT, request.centerLat)
                putExtra(EXTRA_LON, request.centerLon)
                putExtra(EXTRA_RADIUS_KM, request.radiusKm)
                putExtra(EXTRA_MIN_ZOOM, request.minZoom)
                putExtra(EXTRA_MAX_ZOOM, request.maxZoom)
                request.catalogId?.let { putExtra(EXTRA_CATALOG_ID, it) }
                request.countryIso?.let { putExtra(EXTRA_COUNTRY_ISO, it) }
                putExtra(EXTRA_PACK_VERSION, request.packVersion)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { OfflineTileManager.getInstance(context).startDownloadRegion(request) }
        }

        fun pauseRegion(context: Context, regionId: Long) {
            val intent = Intent(context, OfflineTileDownloadService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_REGION_ID, regionId)
            }
            runCatching { context.startService(intent) }
                .onFailure { OfflineTileManager.getInstance(context).pauseRegion(regionId) }
        }

        fun resumeRegion(context: Context, regionId: Long) {
            val intent = Intent(context, OfflineTileDownloadService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_REGION_ID, regionId)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { OfflineTileManager.getInstance(context).resumeRegion(regionId) }
        }

        fun updateRegion(context: Context, regionId: Long) {
            val intent = Intent(context, OfflineTileDownloadService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_REGION_ID, regionId)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { OfflineTileManager.getInstance(context).updateRegion(regionId) }
        }

        fun deleteRegion(context: Context, regionId: Long) {
            val intent = Intent(context, OfflineTileDownloadService::class.java).apply {
                action = ACTION_DELETE
                putExtra(EXTRA_REGION_ID, regionId)
            }
            runCatching { context.startService(intent) }
                .onFailure { OfflineTileManager.getInstance(context).deleteRegion(regionId) }
        }
    }
}
