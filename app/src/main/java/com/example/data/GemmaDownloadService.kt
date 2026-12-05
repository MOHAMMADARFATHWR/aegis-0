package com.example.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class ModelDownloadStatus(
    val state: String = IDLE,
    val modelId: String? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val remainingSeconds: Long? = null,
    val message: String? = null,
) {
    val progress: Float get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    companion object {
        const val IDLE = "IDLE"
        const val DOWNLOADING = "DOWNLOADING"
        const val VERIFYING = "VERIFYING"
        const val COMPLETE = "COMPLETE"
        const val PAUSED = "PAUSED"
        const val FAILED = "FAILED"
    }
}

/** Resumable Range downloader. The verified `.part` file is atomically promoted to `.litertlm`. */
class GemmaDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null
    @Volatile private var activeConnection: HttpURLConnection? = null
    private lateinit var modelDirectory: File

    override fun onCreate() {
        super.onCreate()
        modelDirectory = File(filesDir, "models").apply { mkdirs() }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                activeConnection?.disconnect()
                downloadJob?.cancel()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val modelId = intent.getStringExtra(EXTRA_MODEL_ID)
                val allowMobile = intent.getBooleanExtra(EXTRA_ALLOW_MOBILE, false)
                if (modelId != null) {
                    prefs().edit().putString(KEY_MODEL, modelId).putBoolean(KEY_ALLOW_MOBILE, allowMobile).apply()
                }
            }
        }
        val spec = GemmaModelCatalog.byId(prefs().getString(KEY_MODEL, null) ?: return START_NOT_STICKY)
            ?: return START_NOT_STICKY
        val allowMobile = prefs().getBoolean(KEY_ALLOW_MOBILE, false)
        val fgOk = runCatching {
            val notif = notification("Preparing ${spec.displayName}", 0, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
            true
        }.getOrDefault(false)
        if (!fgOk) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (downloadJob?.isActive != true) {
            updateStatus(ModelDownloadStatus(ModelDownloadStatus.DOWNLOADING, spec.id, File(modelDirectory, "${spec.fileName}.part").length(), spec.expectedBytes, message = "Preparing secure download…"))
            downloadJob = scope.launch { download(spec, allowMobile) }
        }
        return START_NOT_STICKY
    }

    private suspend fun download(spec: GemmaModelSpec, allowMobile: Boolean) {
        val part = File(modelDirectory, "${spec.fileName}.part")
        val destination = File(modelDirectory, spec.fileName)
        val backup = File(modelDirectory, "${spec.fileName}.previous")
        var connection: HttpURLConnection? = null
        try {
            if (!destination.exists() && backup.exists()) backup.renameTo(destination)
            if (!allowMobile && !isWifiConnected()) error("Wi-Fi is not connected. Choose mobile data or retry on Wi-Fi.")
            val oldBytes = if (destination.exists()) destination.length() else 0L
            val requiredBytes = (spec.expectedBytes - part.length()).coerceAtLeast(0L) + oldBytes + RESERVE_BYTES
            val freeBytes = StatFs(filesDir.absolutePath).availableBytes
            if (freeBytes < requiredBytes) error("Need ${formatBytes(requiredBytes)} free; only ${formatBytes(freeBytes)} is available.")

            if (part.length() > spec.expectedBytes) part.delete()
            val savedEtag = prefs().getString(etagKey(spec), null)
            // A partial file without its validator cannot safely be joined to a new upstream object.
            if (part.length() > 0L && savedEtag.isNullOrBlank()) part.delete()
            connection = (URL(spec.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 45_000
                instanceFollowRedirects = true
                setRequestProperty("Accept-Encoding", "identity")
                if (part.exists() && part.length() > 0L) {
                    setRequestProperty("Range", "bytes=${part.length()}-")
                    setRequestProperty("If-Range", savedEtag)
                }
                connect()
            }
            activeConnection = connection
            val responseCode = connection.responseCode
            val append = part.exists() && part.length() > 0L && responseCode == HttpURLConnection.HTTP_PARTIAL
            if (responseCode !in listOf(HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_PARTIAL)) {
                error("Model server returned HTTP $responseCode.")
            }
            if (append) {
                val range = connection.getHeaderField("Content-Range")
                    ?: error("Model server omitted Content-Range; partial data was not appended.")
                val rangeParts = Regex("^bytes (\\d+)-(\\d+)/(\\d+)$", RegexOption.IGNORE_CASE)
                    .matchEntire(range.trim())?.groupValues
                val actualStart = rangeParts?.get(1)?.toLongOrNull()
                val rangeEnd = rangeParts?.get(2)?.toLongOrNull()
                val rangeTotal = rangeParts?.get(3)?.toLongOrNull()
                if (actualStart == null || actualStart != part.length() || rangeEnd == null || rangeEnd < actualStart || rangeTotal != spec.expectedBytes) {
                    error("Model server resumed at an invalid byte range; partial data was not appended.")
                }
                val responseEtag = connection.getHeaderField("ETag")
                if (!responseEtag.isNullOrBlank() && responseEtag != savedEtag) {
                    part.delete()
                    prefs().edit().remove(etagKey(spec)).apply()
                    error("Model artifact changed upstream. Retry to download a fresh copy.")
                }
            }
            if (part.length() > 0L && responseCode == HttpURLConnection.HTTP_OK) {
                part.delete()
                prefs().edit().remove(etagKey(spec)).apply()
            }
            val responseEtag = connection.getHeaderField("ETag")
            if (!responseEtag.isNullOrBlank()) prefs().edit().putString(etagKey(spec), responseEtag).apply()
            val startBytes = if (append) part.length() else 0L
            updateStatus(ModelDownloadStatus(ModelDownloadStatus.DOWNLOADING, spec.id, startBytes, spec.expectedBytes))
            var lastAt = System.currentTimeMillis()
            var lastBytes = startBytes
            connection.inputStream.use { input ->
                RandomAccessFile(part, "rw").use { output ->
                    output.seek(startBytes)
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (!allowMobile && !isWifiConnected()) error("Wi-Fi connection was lost. Download paused; reconnect to Wi-Fi to resume.")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        val now = System.currentTimeMillis()
                        if (now - lastAt >= 700L) {
                            val downloaded = output.filePointer
                            val speed = ((downloaded - lastBytes) * 1000L / (now - lastAt)).coerceAtLeast(0L)
                            val remaining = if (speed > 0L) (spec.expectedBytes - downloaded).coerceAtLeast(0L) / speed else null
                            val status = ModelDownloadStatus(ModelDownloadStatus.DOWNLOADING, spec.id, downloaded, spec.expectedBytes, speed, remaining)
                            updateStatus(status)
                            updateNotification(spec, status)
                            lastAt = now
                            lastBytes = downloaded
                        }
                    }
                    output.fd.sync()
                }
            }
            val actualSize = part.length()
            if (actualSize != spec.expectedBytes) error("Download is incomplete (${formatBytes(actualSize)} of ${formatBytes(spec.expectedBytes)}). Retry to resume.")
            updateStatus(ModelDownloadStatus(ModelDownloadStatus.VERIFYING, spec.id, actualSize, spec.expectedBytes, message = "Verifying checksum and LiteRT-LM header…"))
            updateNotification(spec, ModelDownloadStatus(ModelDownloadStatus.VERIFYING, spec.id, actualSize, spec.expectedBytes))
            if (!hasLitertLmHeader(part)) error("Downloaded file is not a LiteRT-LM model bundle.")
            if (!sha256(part).equals(spec.sha256, ignoreCase = true)) error("SHA-256 verification failed. The partial file was discarded.")
            if (backup.exists()) backup.delete()
            if (destination.exists() && !destination.renameTo(backup)) error("Could not preserve the previous model during installation.")
            if (!part.renameTo(destination)) {
                if (backup.exists()) backup.renameTo(destination)
                error("Could not finalize the verified model file.")
            }
            backup.delete()
            prefs().edit().remove(etagKey(spec)).apply()
            val marker = File(modelDirectory, "${spec.fileName}.verified")
            val tempMarker = File(modelDirectory, "${spec.fileName}.verified.part")
            RandomAccessFile(tempMarker, "rw").use { markerFile ->
                markerFile.setLength(0L)
                markerFile.write("${GemmaModelCatalog.VERSION}:${spec.sha256}".toByteArray(Charsets.UTF_8))
                markerFile.fd.sync()
            }
            if (marker.exists()) check(marker.delete()) { "Could not replace model verification record." }
            check(tempMarker.renameTo(marker)) { "Could not persist model verification record." }
            updateStatus(ModelDownloadStatus(ModelDownloadStatus.COMPLETE, spec.id, spec.expectedBytes, spec.expectedBytes, message = "Verified and ready for offline use."))
            updateNotification(spec, ModelDownloadStatus(ModelDownloadStatus.COMPLETE, spec.id, spec.expectedBytes, spec.expectedBytes))
            delay(2_000)
        } catch (cancelled: CancellationException) {
            updateStatus(ModelDownloadStatus(ModelDownloadStatus.PAUSED, spec.id, part.length(), spec.expectedBytes, message = "Paused. Your partial download is saved and can resume."))
            throw cancelled
        } catch (error: Throwable) {
            if (error.message?.contains("checksum", ignoreCase = true) == true || error.message?.contains("LiteRT-LM", ignoreCase = true) == true) part.delete()
            val bytes = if (part.exists()) part.length() else 0L
            val wasPaused = downloadJob?.isCancelled == true
            val state = if (wasPaused || (bytes > 0L && error.message?.startsWith("Need ") != true)) ModelDownloadStatus.PAUSED else ModelDownloadStatus.FAILED
            val message = if (wasPaused) "Paused. Your partial download is saved and can resume." else error.message ?: "Download failed."
            updateStatus(ModelDownloadStatus(state, spec.id, bytes, spec.expectedBytes, message = message))
            updateNotification(spec, readStatus())
        } finally {
            connection?.disconnect()
            activeConnection = null
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
        }
    }

    private fun hasLitertLmHeader(file: File): Boolean = file.inputStream().use { input ->
        val magic = ByteArray(8)
        input.read(magic) == magic.size && String(magic, Charsets.US_ASCII) == "LITERTLM"
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isWifiConnected(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun updateStatus(status: ModelDownloadStatus) {
        _statusFlow.value = status
        prefs().edit()
            .putString(KEY_STATE, status.state).putString(KEY_MESSAGE, status.message)
            .putLong(KEY_BYTES, status.downloadedBytes).putLong(KEY_TOTAL, status.totalBytes)
            .putLong(KEY_SPEED, status.bytesPerSecond).putLong(KEY_ETA, status.remainingSeconds ?: -1L)
            .putString(KEY_MODEL, status.modelId ?: prefs().getString(KEY_MODEL, null)).apply()
    }

    private fun readStatus(): ModelDownloadStatus {
        val p = prefs()
        val eta = p.getLong(KEY_ETA, -1L)
        return ModelDownloadStatus(p.getString(KEY_STATE, ModelDownloadStatus.IDLE) ?: ModelDownloadStatus.IDLE,
            p.getString(KEY_MODEL, null), p.getLong(KEY_BYTES, 0L), p.getLong(KEY_TOTAL, 0L), p.getLong(KEY_SPEED, 0L), eta.takeIf { it >= 0L }, p.getString(KEY_MESSAGE, null))
    }

    private fun updateNotification(spec: GemmaModelSpec, status: ModelDownloadStatus) {
        val manager = getSystemService(NotificationManager::class.java)
        val active = status.state == ModelDownloadStatus.DOWNLOADING || status.state == ModelDownloadStatus.VERIFYING
        val title = when (status.state) {
            ModelDownloadStatus.VERIFYING -> "Verifying ${spec.displayName}"
            ModelDownloadStatus.COMPLETE -> "${spec.displayName} ready offline"
            ModelDownloadStatus.PAUSED -> "${spec.displayName} paused"
            ModelDownloadStatus.FAILED -> "${spec.displayName} download issue"
            else -> "Downloading ${spec.displayName}"
        }
        manager.notify(NOTIFICATION_ID, notification(title, (status.progress * 100).toInt(), active))
    }

    private fun notification(title: String, progress: Int, ongoing: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (ongoing) "$progress% • download in progress" else "AEGIS-0 on-device AI model")
            .setProgress(100, progress, false).setOngoing(ongoing).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Gemma model download", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun formatBytes(bytes: Long): String = String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    private fun prefs() = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    override fun onTimeout(startId: Int, fgsType: Int) {
        activeConnection?.disconnect()
        downloadJob?.cancel()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val CHANNEL_ID = "aegis_model_download"
        private const val NOTIFICATION_ID = 7401
        private const val PREFERENCES = "model_download"
        private const val KEY_MODEL = "model"
        private const val KEY_ALLOW_MOBILE = "allow_mobile"
        private const val KEY_STATE = "state"
        private const val KEY_MESSAGE = "message"
        private const val KEY_BYTES = "bytes"
        private const val KEY_TOTAL = "total"
        private const val KEY_SPEED = "speed"
        private const val KEY_ETA = "eta"
        private const val RESERVE_BYTES = 256L * 1024L * 1024L
        const val ACTION_START = "com.example.action.MODEL_DOWNLOAD_START"
        const val ACTION_PAUSE = "com.example.action.MODEL_DOWNLOAD_PAUSE"
        const val EXTRA_MODEL_ID = "model_id"
        const val EXTRA_ALLOW_MOBILE = "allow_mobile"

        private val _statusFlow = MutableStateFlow(ModelDownloadStatus())
        val statusFlow: StateFlow<ModelDownloadStatus> = _statusFlow.asStateFlow()

        fun start(context: Context, spec: GemmaModelSpec, allowMobile: Boolean) {
            val intent = Intent(context, GemmaDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODEL_ID, spec.id)
                putExtra(EXTRA_ALLOW_MOBILE, allowMobile)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        private fun etagKey(spec: GemmaModelSpec): String = "etag_${spec.id}"

        fun pause(context: Context) {
            context.startService(Intent(context, GemmaDownloadService::class.java).setAction(ACTION_PAUSE))
        }

        fun status(context: Context): ModelDownloadStatus = runCatching {
            val p = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val eta = p.getLong(KEY_ETA, -1L)
            ModelDownloadStatus(
                p.getString(KEY_STATE, ModelDownloadStatus.IDLE) ?: ModelDownloadStatus.IDLE,
                p.getString(KEY_MODEL, null),
                p.getLong(KEY_BYTES, 0L),
                p.getLong(KEY_TOTAL, 0L),
                p.getLong(KEY_SPEED, 0L),
                eta.takeIf { it >= 0L },
                p.getString(KEY_MESSAGE, null),
            ).also { _statusFlow.value = it }
        }.getOrDefault(_statusFlow.value)
    }
}
