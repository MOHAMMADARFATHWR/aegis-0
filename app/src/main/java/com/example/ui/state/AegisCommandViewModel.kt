package com.example.ui.state

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.AdaptiveGemmaManager
import com.example.agent.AegisToolRegistry
import com.example.agent.AgentTurnEvent
import com.example.agent.DeviceCapabilityInspector
import com.example.agent.DoomsdayAgent
import com.example.agent.InferenceBackend
import com.example.agent.LiteRtLlmEngine
import com.example.agent.LlmEngine
import com.example.agent.LlmEngineState
import com.example.agent.LlmFailureReason
import com.example.agent.ToolExecutionOutcome
import com.example.data.AndroidShellPreferences
import com.example.data.GpxCodec
import com.example.data.GemmaDownloadService
import com.example.data.GemmaModelCatalog
import com.example.data.ModelDownloadStatus
import com.example.data.ManualVaultRepository
import com.example.data.OfflineAreaRequest
import com.example.data.OfflineMapRepo
import com.example.data.OfflineRegionSummary
import com.example.data.OfflineTileDownloadService
import com.example.data.OfflineTileManager
import com.example.data.OsmGraphRepository
import com.example.data.OsmRouteResult
import com.example.data.PinUnlockOutcome
import com.example.data.PmTilesValidation
import com.example.data.ProvisioningRepository
import com.example.data.RfIntelRepository
import com.example.data.RouteCoord
import com.example.data.SecurityHardeningManager
import com.example.data.ShellPreferences
import com.example.data.VaultIndexForegroundService
import com.example.data.db.AegisDatabase
import com.example.data.db.TrackPointEntity
import com.example.hal.BaroHal
import com.example.hal.BatteryReliabilityPolicy
import com.example.hal.CheckInTimerManager
import com.example.hal.CompassHal
import com.example.hal.CompassReading
import com.example.hal.CoordinateFormat
import com.example.hal.DeadReckoningIntegrator
import com.example.hal.FlashlightMorseController
import com.example.hal.GeoMath
import com.example.hal.GnssHal
import com.example.hal.GnssReading
import com.example.hal.HalResult
import com.example.hal.Phase5HardwareBridge
import com.example.hal.PowerThermalHal
import com.example.hal.RfScanHal
import com.example.hal.SolarEphemeris
import com.example.hal.StepHal
import com.example.mesh.AlertReceiptStatus
import com.example.mesh.MeshChannel
import com.example.mesh.MeshForegroundService
import com.example.mesh.FieldOperationsCodec
import com.example.mesh.HazardKind
import com.example.mesh.HazardSeverity
import com.example.mesh.MeshRepository
import com.example.mesh.MeshTransportFactory
import com.example.mesh.NearbySosBeaconManager
import com.example.mesh.SosEmergencyPacket
import com.example.mesh.SosEmergencyType
import com.example.mesh.SosPayload
import com.example.mesh.SosState
import com.example.mesh.SosStateMachine
import com.example.mesh.TripSafetySession
import com.example.mesh.TrustedCircleInviteCodec
import com.example.mesh.TrustedContact
import com.example.i18n.AegisLanguage
import com.example.ui.screens.ActiveNavigationTarget
import com.example.ui.screens.IntelSubTab
import com.example.ui.screens.IntelUiState
import com.example.ui.screens.MeshUiState
import com.example.ui.screens.NavUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class AegisCommandViewModel @JvmOverloads constructor(
    application: Application,
    private val prefs: ShellPreferences = AndroidShellPreferences(application),
    private val provisioningRepo: ProvisioningRepository = ProvisioningRepository(application),
    private val llmEngine: LlmEngine = LiteRtLlmEngine(),
    injectedOfflineMapRepo: OfflineMapRepo? = null,
) : AndroidViewModel(application), SensorEventListener {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val offlineMapRepo: OfflineMapRepo? = injectedOfflineMapRepo ?: runCatching {
        val db = AegisDatabase.getInstance(application)
        OfflineMapRepo(application, db, provisioningRepo)
    }.getOrNull()

    private val offlineTileManager: OfflineTileManager? = runCatching {
        OfflineTileManager.getInstance(application)
    }.getOrNull()

    private val osmGraphRepo: OsmGraphRepository? = runCatching {
        OsmGraphRepository.getInstance(application)
    }.getOrNull()

    private val meshRepo: MeshRepository? = runCatching {
        MeshRepository.getOrCreate(application)
    }.getOrNull()

    private val nearbySosManager: NearbySosBeaconManager? = runCatching {
        NearbySosBeaconManager.getInstance(application)
    }.getOrNull()

    private val rfScanHal = RfScanHal(application)
    private val rfIntelRepo: RfIntelRepository? = runCatching {
        RfIntelRepository(application, AegisDatabase.getInstance(application), provisioningRepo)
    }.getOrNull()
    private val manualVaultRepo: ManualVaultRepository? = runCatching {
        ManualVaultRepository.getOrCreate(application, provisioningRepo)
    }.getOrNull()
    private val stepHal = StepHal(application)
    private val powerThermalHal = PowerThermalHal(application)
    private val deadReckoningIntegrator = DeadReckoningIntegrator(prefs.getStrideMeters().toDouble())

    @Volatile
    private var latestGnss: GnssReading? = null

    @Volatile
    private var latestCompass: CompassReading? = null

    private var activeTrackId: String = "track_default"
    private var backtrackQueue: List<TrackPointEntity> = emptyList()
    private var backtrackIndex: Int = 0
    private var lastPoiQueryCoords: Pair<Double, Double>? = null
    private var powerProfileExplicitlyOverridden: Boolean = prefs.getPowerProfile() != null
    private var thermalDowngradeTriggered: Boolean = false

    private val hardwareBridge = Phase5HardwareBridge(
        context = application,
        provisioningRepo = provisioningRepo,
        isRfSilentProvider = { _uiState.value.isRfSilent },
        telemetryProvider = { _uiState.value.telemetry },
        gnssReadingProvider = { latestGnss },
        compassReadingProvider = { latestCompass },
        trueNorthProvider = { _navState.value.trueNorth },
        offlineMapRepoProvider = { offlineMapRepo },
        meshRepositoryProvider = { meshRepo },
        rfScanHal = rfScanHal,
        rfIntelRepoProvider = { rfIntelRepo },
        manualVaultRepoProvider = { manualVaultRepo },
        rfRetentionHoursProvider = { _intelState.value.rfRetentionHours },
    )

    private val toolRegistry = AegisToolRegistry(
        hardwareBridge = hardwareBridge,
        isRfSilentProvider = { _uiState.value.isRfSilent },
        confirmTransmit = { channel, text, priority ->
            requestUserTransmitConfirmation(channel, text, priority)
        },
    )

    private val agent = DoomsdayAgent(
        engine = llmEngine,
        toolRegistry = toolRegistry,
    )

    private val _uiState = MutableStateFlow(buildInitialState(application).copy(modelDownloadStatus = GemmaDownloadService.status(application)))
    val uiState: StateFlow<AegisShellState> = _uiState.asStateFlow()

    private val _navState = MutableStateFlow(
        NavUiState(
            telemetry = _uiState.value.telemetry,
            isRecordingTrack = prefs.isActiveTrackRecording(),
        ),
    )
    val navState: StateFlow<NavUiState> = _navState.asStateFlow()

    private val _meshState = MutableStateFlow(buildInitialMeshState(application))
    val meshState: StateFlow<MeshUiState> = _meshState.asStateFlow()

    private val _intelState = MutableStateFlow(
        IntelUiState(
            selectedTab = if (prefs.getAppOperatingMode() == AppOperatingMode.EVERYDAY) {
                IntelSubTab.VAULT
            } else {
                IntelSubTab.RF_SCANNER
            },
            rfRetentionHours = prefs.getRfRetentionHours(),
            checkInIntervalMin = prefs.getCheckInIntervalMinutes(),
            strideMeters = prefs.getStrideMeters(),
        ),
    )
    val intelState: StateFlow<IntelUiState> = _intelState.asStateFlow()

    private val sosStateMachine = SosStateMachine(
        scope = viewModelScope,
        isRfSilentProvider = { _uiState.value.isRfSilent },
        payloadFactory = { note ->
            val tel = _uiState.value.telemetry
            val g = latestGnss
            SosPayload(
                nodeIdHex = meshRepo?.crypto?.identity?.nodeIdHex ?: "local",
                timestampMs = System.currentTimeMillis(),
                lat = g?.latitude ?: tel.latitude,
                lon = g?.longitude ?: tel.longitude,
                accuracyMeters = g?.accuracyMeters ?: tel.accuracyMeters,
                fixAgeSeconds = g?.fixAgeSeconds() ?: tel.fixAgeSeconds,
                batteryPct = _uiState.value.batteryPct,
                note = note,
            )
        },
        onTransmitSos = { payload ->
            val repo = meshRepo
            val sosPacket = SosEmergencyPacket.fromSosPayload(
                payload = payload,
                callsign = repo?.crypto?.identity?.shortCallsign() ?: _meshState.value.localCallsign,
                emergencyType = _meshState.value.sosEmergencyType,
            )
            runCatching { nearbySosManager?.publishEmergencyPacket(sosPacket) }
            if (repo == null) {
                runCatching { MeshForegroundService.startSosBroadcast(getApplication(), sosPacket) }
                0
            } else {
                repo.queueOutboundMessage(
                    channel = MeshChannel.PUBLIC,
                    text = sosPacket.formatWireSummary(),
                    priority = "sos",
                    lat = payload.lat,
                    lon = payload.lon,
                    accuracyM = payload.accuracyMeters,
                    batteryPct = payload.batteryPct,
                )
                runCatching { MeshForegroundService.startSosBroadcast(getApplication(), sosPacket) }
                repo.livePeers.value.size
            }
        },
        onHapticTick = { triggerHapticPulse(80L) },
    )

    private val checkInTimerManager = CheckInTimerManager(
        scope = viewModelScope,
        prefs = prefs,
        isRfSilentProvider = { _uiState.value.isRfSilent },
        onHapticAlarm = { triggerHapticPulse(200L) },
        onEscalateToSos = {
            armSosBeacon("Missed check-in timer auto-SOS")
            dispatchTrustedCircleAlert("AUTO-SOS: Check-in timer expired without confirmation")
        },
    )

    private val cachedHashes = mutableMapOf<String, String>()
    private var activeTurnJob: Job? = null
    private var gnssObserverJob: Job? = null
    private var poiQueryJob: Job? = null
    private var routeJob: Job? = null
    private var morseJob: Job? = null
    private var lowLightPromptShown = false

    private val morseController = FlashlightMorseController(application)

    private val sensorManager = runCatching {
        application.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }.getOrNull()
    private val lightSensor = runCatching {
        sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    }.getOrNull()

    private val gnssHal = GnssHal(application)
    private val compassHal = CompassHal(application) {
        latestGnss?.let { Triple(it.latitude, it.longitude, it.altitudeMeters) }
    }
    private val baroHal = BaroHal(application)

    init {
        observeEngineState()
        runCatching { refreshSystemReadings() }
        runCatching { refreshProvisioningAssets() }
        observeModelDownload()
        observeOfflineTileManager()
        observeOsmGraphStats()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { offlineMapRepo?.ensureStarterPoisSeeded() }
            runCatching { osmGraphRepo?.refreshStats() }
        }
        runCatching { refreshNavMapPack() }
        observeCompassHal()
        observeGnssHal(_uiState.value.powerProfile)
        observeBaroHal()
        observeWaypointsAndTrack()
        observeMeshAndSos()
        observePhase5Telemetry()
        runCatching { checkInTimerManager.restoreIfPersisted() }
        runCatching { restorePersistedSosIfActive() }
        if (!prefs.isRfSilent() && hasBleMeshPermissions(application)) {
            runCatching { MeshForegroundService.syncWithRfState(application) }
            runCatching { nearbySosManager?.ensureSubscriptionsActive() }
        }
        runCatching { registerAmbientLightIfAvailable() }
        runCatching { autoInitializeModelIfReady() }
    }

    private fun restorePersistedSosIfActive() {
        val savedSosNote = prefs.getPersistedSosNote() ?: return
        if (!prefs.isRfSilent()) {
            sosStateMachine.armAndStartCountdown(savedSosNote)
        }
    }

    private fun buildInitialState(app: Application): AegisShellState {
        val rfSilent = prefs.isRfSilent()
        val nightRed = prefs.isNightRedMode()
        val hasTelephony = runCatching {
            app.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        }.getOrDefault(false)
        val speechAvailable = runCatching {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(app)
        }.getOrDefault(false)
        val batteryPct = hardwareBridge.readBatteryPct()
        val profile = prefs.getPowerProfile() ?: autoProfileForBattery(batteryPct)
        val hasPin = prefs.getNormalPinHash() != null

        val initialMode = prefs.getAppOperatingMode()
        return AegisShellState(
            isRfSilent = rfSilent,
            nightRedMode = nightRed,
            batteryPct = batteryPct,
            powerProfile = profile,
            telemetry = TelemetrySnapshot(
                barometerAvailable = hardwareBridge.hasBarometer(),
            ),
            isOnDeviceSpeechAvailable = speechAvailable,
            emergencyDialAvailable = hasTelephony,
            flagSecureEnabled = prefs.isFlagSecureEnabled(),
            hasLockPinConfigured = hasPin,
            isLockedWithPin = hasPin,
            isDuressMode = prefs.isDuressVaultActive(),
            useImperialUnits = prefs.isImperialUnits(),
            appOperatingMode = initialMode,
            hasCompletedModeOnboarding = prefs.hasCompletedModeOnboarding(),
            appLanguage = prefs.getAppLanguage(),
            isAiUserEnabled = prefs.isAiUserEnabled(),
            preferredBackendOverride = prefs.getPreferredAiBackend(),
            selectedModelId = prefs.getSelectedModelId(),
        )
    }

    private fun autoProfileForBattery(batteryPct: Int): PowerProfile {
        return when {
            batteryPct < 15 -> PowerProfile.SURVIVAL
            batteryPct < 30 -> PowerProfile.CONSERVE
            else -> PowerProfile.NORMAL
        }
    }

    private fun observeEngineState() {
        viewModelScope.launch {
            agent.engineState.collect { engineState ->
                val banner = when (engineState) {
                    is LlmEngineState.Loading ->
                        "Loading Gemma 4 (${engineState.backend.name})…"
                    is LlmEngineState.Ready ->
                        if (engineState.fellBackToCpu) {
                            "GPU delegate unavailable — fell back to CPU (slower)"
                        } else {
                            null
                        }
                    is LlmEngineState.Failed -> engineState.message
                    LlmEngineState.Unloaded,
                    LlmEngineState.Closing,
                    is LlmEngineState.Generating -> _uiState.value.modelBannerMessage
                }
                _uiState.update {
                    it.copy(
                        llmState = engineState,
                        modelBannerMessage = banner,
                    )
                }
            }
        }
    }

    private fun observeCompassHal() {
        viewModelScope.launch {
            runCatching {
                compassHal.observeHeading()
                    .catch { emit(HalResult.Error(it)) }
                    .collect { result ->
                        when (result) {
                            is HalResult.Ok -> {
                                val r = result.data
                                latestCompass = r
                                val trueNorth = _navState.value.trueNorth
                                val activeDeg = if (trueNorth) r.trueDeg else r.magDeg
                                val cardinal = GeoMath.cardinalDirection(activeDeg)
                                _uiState.update { shell ->
                                    val updatedTel = shell.telemetry.copy(
                                        headingDeg = activeDeg,
                                        headingCardinal = cardinal,
                                        headingTrueNorth = trueNorth,
                                        compassCalNeeded = r.calibrationNeeded,
                                        compassUnavailable = false,
                                    )
                                    _navState.update { nav ->
                                        nav.copy(
                                            telemetry = updatedTel,
                                            compassDeclinationDeg = r.declinationDeg,
                                            compassDeclinationUnknown = r.declinationUnknown,
                                        )
                                    }
                                    shell.copy(telemetry = updatedTel)
                                }
                            }
                            is HalResult.Unavailable -> {
                                _uiState.update { shell ->
                                    val updatedTel = shell.telemetry.copy(compassUnavailable = true)
                                    _navState.update { it.copy(telemetry = updatedTel) }
                                    shell.copy(telemetry = updatedTel)
                                }
                            }
                            is HalResult.PermissionDenied,
                            is HalResult.Error -> Unit
                        }
                    }
            }
        }
    }

    private fun observeGnssHal(powerProfile: PowerProfile) {
        gnssObserverJob?.cancel()
        gnssObserverJob = viewModelScope.launch {
            runCatching {
                gnssHal.observeGnss(
                    powerProfile = powerProfile,
                    isSosActive = _uiState.value.isSosArmed,
                )
                    .catch { emit(HalResult.Error(it)) }
                    .collect { result ->
                        when (result) {
                            is HalResult.Ok -> {
                                val g = result.data
                                latestGnss = g
                                deadReckoningIntegrator.anchorOnGnssFix(g.latitude, g.longitude)
                                _intelState.update {
                                    it.copy(
                                        deadReckoningSteps = 0,
                                        deadReckoningDistanceM = 0.0,
                                        solarTimes = runCatching { SolarEphemeris.calculate(g.latitude, g.longitude) }.getOrNull(),
                                    )
                                }
                                _uiState.update { shell ->
                                    val updatedTel = shell.telemetry.copy(
                                        latitude = g.latitude,
                                        longitude = g.longitude,
                                        accuracyMeters = g.accuracyMeters,
                                        altitudeMeters = g.altitudeMeters,
                                        satsUsed = g.satsUsed,
                                        satsInView = g.satsInView,
                                        fixAgeSeconds = g.fixAgeSeconds(),
                                        mode = TelemetryMode.GNSS,
                                    )
                                    _navState.update { nav ->
                                        nav.copy(
                                            telemetry = updatedTel,
                                            walkingSpeedMps = if (g.speedMps > 0.3f) g.speedMps else 1.3f,
                                        )
                                    }
                                    shell.copy(telemetry = updatedTel)
                                }
                                if (_navState.value.isRecordingTrack) {
                                    val heading = latestCompass?.trueDeg ?: g.bearingDeg.toDouble()
                                    launch(Dispatchers.IO) {
                                        offlineMapRepo?.maybeRecordTrackPoint(
                                            trackId = activeTrackId,
                                            lat = g.latitude,
                                            lon = g.longitude,
                                            altM = g.altitudeMeters,
                                            bearingDeg = heading,
                                        )
                                    }
                                }
                                advanceBacktrackIfReached(g.latitude, g.longitude)
                                maybeRefreshPoisForMove(g.latitude, g.longitude)
                            }
                            is HalResult.PermissionDenied -> {
                                _uiState.update { shell ->
                                    val updatedTel = shell.telemetry.copy(mode = TelemetryMode.PERMISSION_DENIED)
                                    _navState.update { it.copy(telemetry = updatedTel) }
                                    shell.copy(telemetry = updatedTel)
                                }
                            }
                            is HalResult.Unavailable -> {
                                _uiState.update { shell ->
                                    val updatedTel = shell.telemetry.copy(mode = TelemetryMode.NO_FIX)
                                    _navState.update { it.copy(telemetry = updatedTel) }
                                    shell.copy(telemetry = updatedTel)
                                }
                            }
                            is HalResult.Error -> Unit
                        }
                    }
            }
        }
    }

    private fun observeBaroHal() {
        viewModelScope.launch {
            runCatching {
                baroHal.observeBarometer()
                    .catch { emit(HalResult.Error(it)) }
                    .collect { result ->
                        when (result) {
                            is HalResult.Ok -> {
                                val b = result.data
                                _uiState.update { shell ->
                                    val updatedTel = shell.telemetry.copy(
                                        barometerAvailable = true,
                                        pressureHpa = b.pressureHpa,
                                        pressureTrend3hHpa = b.trend3hHpa,
                                        stormDropWarning = b.stormDropWarning,
                                    )
                                    _navState.update { it.copy(telemetry = updatedTel) }
                                    shell.copy(telemetry = updatedTel)
                                }
                            }
                            is HalResult.Unavailable -> {
                                _uiState.update { shell ->
                                    val updatedTel = shell.telemetry.copy(barometerAvailable = false)
                                    _navState.update { it.copy(telemetry = updatedTel) }
                                    shell.copy(telemetry = updatedTel)
                                }
                            }
                            is HalResult.PermissionDenied,
                            is HalResult.Error -> Unit
                        }
                    }
            }
        }
    }

    private fun observeWaypointsAndTrack() {
        val repo = offlineMapRepo ?: return
        viewModelScope.launch {
            runCatching {
                repo.observeWaypoints().collect { wps ->
                    val filtered = if (_uiState.value.isDuressMode) emptyList() else wps
                    _navState.update { it.copy(waypoints = filtered) }
                }
            }
        }
        viewModelScope.launch {
            runCatching {
                repo.observeTrack(activeTrackId).collect { pts ->
                    val filtered = if (_uiState.value.isDuressMode) emptyList() else pts
                    _navState.update { it.copy(trackPoints = filtered) }
                }
            }
        }
    }

    private fun observeOfflineTileManager() {
        val mgr = offlineTileManager ?: return
        runCatching { mgr.ensureNetworkObserver() }
        // Defer mgr.refreshRegions() until NAV or OfflineTileManagerSheet opens so
        // native MapLibre/EGL libraries are not eagerly loaded on cold app startup.
        viewModelScope.launch {
            runCatching {
                mgr.regionsFlow.collect { regions ->
                    _navState.update { it.copy(cachedRegions = regions) }
                }
            }
        }
        viewModelScope.launch {
            runCatching {
                mgr.isOnlineFlow.collect { online ->
                    _navState.update { it.copy(isMapNetworkOnline = online) }
                }
            }
        }
        viewModelScope.launch {
            runCatching {
                mgr.lastNoticeFlow.collect { notice ->
                    _navState.update { it.copy(tileCacheNotice = notice) }
                }
            }
        }
    }

    private fun observeOsmGraphStats() {
        val repo = osmGraphRepo ?: return
        viewModelScope.launch {
            runCatching {
                repo.graphStatsFlow.collect { stats ->
                    _navState.update { it.copy(offlineGraphStats = stats) }
                }
            }
        }
    }

    fun refreshNavMapPack() {
        val cachedStyle = runCatching {
            offlineTileManager?.loadCachedStyleJson(_uiState.value.nightRedMode)
        }.getOrNull()
        val repo = offlineMapRepo
        if (repo == null) {
            _navState.update { it.copy(cachedStyleJson = cachedStyle) }
            return
        }
        val validation = runCatching { repo.validatePmTiles() }
            .getOrElse { PmTilesValidation.Invalid("PMTiles validation error") }
        val styleJson = if (validation is PmTilesValidation.Valid) {
            runCatching {
                repo.loadStyleJson(validation.path, _uiState.value.nightRedMode)
            }.getOrNull()
        } else {
            null
        }
        _navState.update {
            it.copy(
                pmTilesValidation = validation,
                styleJson = styleJson,
                cachedStyleJson = cachedStyle,
            )
        }
        refreshNearbyPois()
    }

    private fun maybeRefreshPoisForMove(lat: Double, lon: Double) {
        val prev = lastPoiQueryCoords
        if (prev == null || GeoMath.haversineDistanceMeters(prev.first, prev.second, lat, lon) >= 150.0) {
            lastPoiQueryCoords = lat to lon
            refreshNearbyPois()
        }
    }

    fun refreshNearbyPois() {
        val repo = offlineMapRepo ?: return
        val category = _navState.value.selectedCategory
        if (category == "waypoints") return
        val tel = _uiState.value.telemetry
        val lat = tel.latitude ?: return
        val lon = tel.longitude ?: return

        poiQueryJob?.cancel()
        poiQueryJob = viewModelScope.launch {
            _navState.update { it.copy(isLoadingPois = true, poiErrorMessage = null) }
            val result = repo.queryNearbyPois(
                category = category,
                centerLat = lat,
                centerLon = lon,
                radiusMeters = 50_000,
                limit = 20,
            )
            result.fold(
                onSuccess = { pois ->
                    _navState.update {
                        it.copy(
                            nearbyPois = pois,
                            isLoadingPois = false,
                            poiErrorMessage = null,
                        )
                    }
                },
                onFailure = { err ->
                    _navState.update {
                        it.copy(
                            nearbyPois = emptyList(),
                            isLoadingPois = false,
                            poiErrorMessage = if (err.message == "no_data_pack") {
                                "No offline POIs seeded yet. Tap +POI to add one or push intel/aegis_intel.db."
                            } else {
                                err.message
                            },
                        )
                    }
                },
            )
        }
    }

    fun toggleTrueMagnetic() {
        val nextTrueNorth = !_navState.value.trueNorth
        val r = latestCompass
        _uiState.update { shell ->
            val updatedTel = if (r != null) {
                val deg = if (nextTrueNorth) r.trueDeg else r.magDeg
                shell.telemetry.copy(
                    headingDeg = deg,
                    headingCardinal = GeoMath.cardinalDirection(deg),
                    headingTrueNorth = nextTrueNorth,
                )
            } else {
                shell.telemetry.copy(headingTrueNorth = nextTrueNorth)
            }
            _navState.update { it.copy(trueNorth = nextTrueNorth, telemetry = updatedTel) }
            shell.copy(telemetry = updatedTel)
        }
    }

    fun cycleCoordinateFormat() {
        _navState.update { nav ->
            val values = CoordinateFormat.entries
            val next = values[(nav.coordinateFormat.ordinal + 1) % values.size]
            nav.copy(coordinateFormat = next)
        }
    }

    fun toggleTrackRecording() {
        _navState.update { nav ->
            val next = !nav.isRecordingTrack
            prefs.setActiveTrackRecording(next)
            if (next && latestGnss != null) {
                val g = latestGnss!!
                val heading = latestCompass?.trueDeg ?: g.bearingDeg.toDouble()
                viewModelScope.launch(Dispatchers.IO) {
                    offlineMapRepo?.maybeRecordTrackPoint(
                        trackId = activeTrackId,
                        lat = g.latitude,
                        lon = g.longitude,
                        altM = g.altitudeMeters,
                        bearingDeg = heading,
                    )
                }
            }
            nav.copy(isRecordingTrack = next)
        }
    }

    fun startBacktrack() {
        val pts = _navState.value.trackPoints
        if (pts.size < 2) return
        val reversed = pts.asReversed()
        backtrackQueue = reversed
        backtrackIndex = 0
        val firstTarget = reversed.first()
        _navState.update {
            it.copy(
                isBacktracking = true,
                activeTarget = ActiveNavigationTarget(
                    label = "Breadcrumb #${firstTarget.seq}",
                    lat = firstTarget.lat,
                    lon = firstTarget.lon,
                    isBacktrack = true,
                ),
            )
        }
    }

    private fun advanceBacktrackIfReached(lat: Double, lon: Double) {
        if (!_navState.value.isBacktracking || backtrackQueue.isEmpty()) return
        val currentTarget = backtrackQueue.getOrNull(backtrackIndex) ?: return
        val dist = GeoMath.haversineDistanceMeters(lat, lon, currentTarget.lat, currentTarget.lon)
        if (dist <= 15.0) {
            if (backtrackIndex < backtrackQueue.lastIndex) {
                backtrackIndex++
                val nextPt = backtrackQueue[backtrackIndex]
                _navState.update {
                    it.copy(
                        activeTarget = ActiveNavigationTarget(
                            label = "Breadcrumb #${nextPt.seq}",
                            lat = nextPt.lat,
                            lon = nextPt.lon,
                            isBacktrack = true,
                        ),
                    )
                }
            } else {
                stopNavigation()
            }
        }
    }

    fun stopNavigation() {
        backtrackQueue = emptyList()
        backtrackIndex = 0
        clearWalkingRoute()
        _navState.update { it.copy(isBacktracking = false, activeTarget = null) }
    }

    fun selectNavCategory(category: String?) {
        _navState.update { it.copy(selectedCategory = category) }
        refreshNearbyPois()
    }

    fun updateNavSearchQuery(query: String) {
        _navState.update { it.copy(searchQuery = query) }
    }

    fun navigateToTarget(target: ActiveNavigationTarget) {
        val tel = _uiState.value.telemetry
        val userLat = latestGnss?.latitude ?: tel.latitude
        val userLon = latestGnss?.longitude ?: tel.longitude
        val defaultStart = if (userLat != null && userLon != null) {
            RouteCoord(userLat, userLon, "My GPS")
        } else {
            null
        }
        val effectiveStart = _navState.value.routeStart ?: defaultStart
        val effectiveEnd = RouteCoord(target.lat, target.lon, target.label)

        _navState.update {
            it.copy(
                isBacktracking = target.isBacktrack,
                activeTarget = target,
                routeStart = effectiveStart,
                routeEnd = effectiveEnd,
                isPickRoutePointsMode = false,
            )
        }
        if (effectiveStart != null && !target.isBacktrack) {
            recomputeWalkingRoute()
        }
    }

    fun toggleRoutePickMode() {
        _navState.update { current ->
            val enabling = !current.isPickRoutePointsMode
            if (enabling && current.routeEnd != null) {
                routeJob?.cancel()
                current.copy(
                    isPickRoutePointsMode = true,
                    routeStart = null,
                    routeEnd = null,
                    walkingRoute = null,
                    isCalculatingRoute = false,
                    routeStatusMessage = null,
                )
            } else {
                current.copy(isPickRoutePointsMode = enabling)
            }
        }
    }

    fun onMapRoutePointTapped(lat: Double, lon: Double) {
        val current = _navState.value
        if (current.routeStart == null) {
            _navState.update {
                it.copy(
                    routeStart = RouteCoord(lat, lon, "Point A"),
                    walkingRoute = null,
                    routeStatusMessage = null,
                    isPickRoutePointsMode = true,
                )
            }
        } else {
            val end = RouteCoord(lat, lon, "Point B")
            _navState.update {
                it.copy(
                    routeEnd = end,
                    activeTarget = ActiveNavigationTarget("Point B", lat, lon),
                    isBacktracking = false,
                    isPickRoutePointsMode = false,
                )
            }
            recomputeWalkingRoute()
        }
    }

    fun setRouteStart(lat: Double, lon: Double, label: String? = null) {
        val start = RouteCoord(lat, lon, label ?: "Point A")
        _navState.update {
            it.copy(
                routeStart = start,
                routeStatusMessage = null,
            )
        }
        if (_navState.value.routeEnd != null) {
            recomputeWalkingRoute()
        }
    }

    fun setRouteEnd(lat: Double, lon: Double, label: String? = null) {
        val tel = _uiState.value.telemetry
        val userLat = latestGnss?.latitude ?: tel.latitude
        val userLon = latestGnss?.longitude ?: tel.longitude
        val fallbackStart = if (userLat != null && userLon != null) {
            RouteCoord(userLat, userLon, "My GPS")
        } else {
            null
        }
        val effectiveStart = _navState.value.routeStart ?: fallbackStart
        val effectiveLabel = label ?: "Point B"
        val end = RouteCoord(lat, lon, effectiveLabel)

        _navState.update {
            it.copy(
                routeStart = effectiveStart,
                routeEnd = end,
                activeTarget = ActiveNavigationTarget(effectiveLabel, lat, lon),
                isBacktracking = false,
                isPickRoutePointsMode = false,
                routeStatusMessage = if (effectiveStart == null) {
                    "Set Start (Point A) or acquire GNSS fix to route."
                } else {
                    null
                },
            )
        }
        if (effectiveStart != null) {
            recomputeWalkingRoute()
        }
    }

    fun clearWalkingRoute() {
        routeJob?.cancel()
        _navState.update {
            it.copy(
                routeStart = null,
                routeEnd = null,
                walkingRoute = null,
                isCalculatingRoute = false,
                routeStatusMessage = null,
                isPickRoutePointsMode = false,
            )
        }
    }

    fun cacheOsmRoadsForArea(centerLat: Double, centerLon: Double, radiusKm: Double) {
        if (_uiState.value.isRfSilent) {
            _navState.update {
                it.copy(tileCacheNotice = "RF-Silent enabled: network OSM road download disabled.")
            }
            return
        }
        val repo = osmGraphRepo ?: return
        viewModelScope.launch {
            repo.downloadAndCacheArea(centerLat, centerLon, radiusKm)
        }
    }

    private fun recomputeWalkingRoute() {
        val repo = osmGraphRepo ?: return
        val start = _navState.value.routeStart ?: return
        val end = _navState.value.routeEnd ?: return
        val allowOnlineFallback = !_uiState.value.isRfSilent
        val walkSpeed = _navState.value.walkingSpeedMps
        routeJob?.cancel()
        routeJob = viewModelScope.launch {
            _navState.update {
                it.copy(
                    isCalculatingRoute = true,
                    routeStatusMessage = null,
                    walkingRoute = null,
                )
            }
            when (
                val result = repo.calculateWalkingRoute(
                    startLat = start.lat,
                    startLon = start.lon,
                    endLat = end.lat,
                    endLon = end.lon,
                    walkingSpeedMps = walkSpeed,
                    allowOnlineFallback = allowOnlineFallback,
                )
            ) {
                is OsmRouteResult.Success -> {
                    _navState.update {
                        it.copy(
                            walkingRoute = result.route.copy(
                                startPoint = start,
                                endPoint = end,
                            ),
                            isCalculatingRoute = false,
                            routeStatusMessage = null,
                        )
                    }
                }
                is OsmRouteResult.NoCoveringGraph -> {
                    _navState.update {
                        it.copy(
                            walkingRoute = null,
                            isCalculatingRoute = false,
                            routeStatusMessage = result.reason,
                        )
                    }
                }
                is OsmRouteResult.NoPathFound -> {
                    _navState.update {
                        it.copy(
                            walkingRoute = null,
                            isCalculatingRoute = false,
                            routeStatusMessage = result.reason,
                        )
                    }
                }
            }
        }
    }

    fun dropWaypoint(name: String, note: String?, lat: Double, lon: Double) {
        val repo = offlineMapRepo ?: return
        viewModelScope.launch {
            repo.addWaypoint(name = name, note = note, lat = lat, lon = lon)
        }
    }

    fun addCustomPoi(name: String, category: String, lat: Double, lon: Double, note: String?) {
        val repo = offlineMapRepo ?: return
        viewModelScope.launch {
            repo.addCustomPoi(
                name = name,
                category = category,
                lat = lat,
                lon = lon,
                metadata = note,
            )
            _navState.update { it.copy(selectedCategory = category) }
            refreshNearbyPois()
        }
    }

    fun setMapFollowUserLocation(follow: Boolean) {
        _navState.update { it.copy(followUserLocation = follow) }
    }

    fun toggleMapHeadingUp() {
        _navState.update { it.copy(rotateMapWithHeading = !it.rotateMapWithHeading) }
    }

    fun setShowOfflineTileManager(show: Boolean) {
        _navState.update { it.copy(showOfflineTileManager = show) }
        if (show) {
            refreshOfflineRegions()
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { osmGraphRepo?.refreshStats() }
            }
        }
    }

    fun refreshOfflineRegions() {
        runCatching { offlineTileManager?.refreshRegions() }
    }

    fun startOfflineAreaCache(request: OfflineAreaRequest) {
        runCatching { OfflineTileDownloadService.startAreaCache(getApplication(), request) }
    }

    fun pauseOfflineRegion(regionId: Long) {
        runCatching { OfflineTileDownloadService.pauseRegion(getApplication(), regionId) }
    }

    fun resumeOfflineRegion(regionId: Long) {
        runCatching { OfflineTileDownloadService.resumeRegion(getApplication(), regionId) }
    }

    fun deleteOfflineRegion(regionId: Long) {
        runCatching { OfflineTileDownloadService.deleteRegion(getApplication(), regionId) }
    }

    fun verifyOfflineRegion(regionId: Long) {
        runCatching { offlineTileManager?.verifyRegionIntegrity(regionId) }
    }

    fun updateOfflineRegion(regionId: Long) {
        runCatching { OfflineTileDownloadService.updateRegion(getApplication(), regionId) }
    }

    fun viewOfflineRegionOnMap(region: OfflineRegionSummary) {
        _uiState.update {
            it.copy(
                currentDestination = AegisDestination.NAV,
                dockVisible = true,
            )
        }
        _navState.update { nav ->
            nav.copy(
                showOfflineTileManager = false,
                followUserLocation = false,
                focusRegionSeq = nav.focusRegionSeq + 1,
                focusRegionLat = region.centerLat,
                focusRegionLon = region.centerLon,
            )
        }
    }

    fun dismissTileCacheNotice() {
        runCatching { offlineTileManager?.clearNotice() }
    }

    fun updateMapCameraCenter(lat: Double, lon: Double) {
        _navState.update { it.copy(mapCenterLat = lat, mapCenterLon = lon) }
    }

    fun refreshGnssObserver() {
        observeGnssHal(_uiState.value.powerProfile)
    }

    fun refreshSystemReadings() {
        val app = getApplication<Application>()
        val battery = hardwareBridge.readBatteryPct()
        val modelFile = provisioningRepo.resolveModelFile(_uiState.value.deviceTier)
        val preFlight = runCatching {
            DeviceCapabilityInspector.inspectPreFlight(
                context = app,
                modelPath = modelFile.absolutePath,
            )
        }.getOrNull()
        val thermal = runCatching {
            (app.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus
        }.getOrNull() ?: PowerManager.THERMAL_STATUS_NONE
        val autoProfile = prefs.getPowerProfile() ?: autoProfileForBattery(battery)
        val totalRamMb = preFlight?.totalRamMb ?: _uiState.value.totalRamMb
        val availableRamMb = preFlight?.availableRamMb ?: _uiState.value.availableRamMb
        val policy = AdaptiveGemmaManager.evaluateAdaptivePolicy(
            isAiUserEnabled = _uiState.value.isAiUserEnabled,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            thermalStatus = thermal,
            powerProfile = autoProfile,
            userSelectedModelId = _uiState.value.selectedModelId,
            backendOverride = _uiState.value.preferredBackendOverride,
        )
        val targetSpec = policy.recommendedModel ?: GemmaModelCatalog.E2B
        val targetFile = java.io.File(provisioningRepo.modelDirectory(), targetSpec.fileName)
        val compat = AdaptiveGemmaManager.checkModelCompatibility(
            file = if (targetFile.exists()) targetFile else modelFile,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
        )
        val deviceAudit = BatteryReliabilityPolicy.evaluateDeviceCompatibility(
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            powerProfile = autoProfile,
            isSosActive = _uiState.value.isSosArmed,
            hasPlayServices = gnssHal.isPlayServicesLocationAvailable(),
            hasBarometer = hardwareBridge.hasBarometer(),
            hasCompass = !_uiState.value.telemetry.compassUnavailable,
            hasTelephony = _uiState.value.emergencyDialAvailable,
        )
        _uiState.update {
            it.copy(
                batteryPct = battery,
                powerProfile = autoProfile,
                deviceTier = preFlight?.deviceTier ?: policy.deviceTier,
                totalRamMb = totalRamMb,
                availableRamMb = availableRamMb,
                thermalStatus = thermal,
                thermalLabel = policy.thermalLabel,
                recommendedModelId = policy.recommendedModel?.id,
                modelCompatibilitySummary = if (!it.isAiUserEnabled) {
                    policy.reasonSummary
                } else {
                    "${policy.reasonSummary} • ${compat.summary}"
                },
                gpsSamplingSummary = deviceAudit.gpsPolicySummary,
                bleDutyCycleSummary = deviceAudit.bleDutyCycleSummary,
                deviceCompatibilitySummary = deviceAudit.deviceClassLabel,
                availableModelStorageBytes = runCatching {
                    android.os.StatFs(provisioningRepo.modelDirectory().absolutePath).availableBytes
                }.getOrDefault(0L),
                telemetry = it.telemetry.copy(
                    barometerAvailable = hardwareBridge.hasBarometer(),
                ),
            )
        }
    }

    private fun observeModelDownload() {
        GemmaDownloadService.status(getApplication())
        viewModelScope.launch {
            var previousState = _uiState.value.modelDownloadStatus.state
            GemmaDownloadService.statusFlow.collect { status ->
                _uiState.update { it.copy(modelDownloadStatus = status) }
                if (status.state == ModelDownloadStatus.COMPLETE && previousState != ModelDownloadStatus.COMPLETE) {
                    refreshProvisioningAssets()
                    autoInitializeModelIfReady()
                }
                previousState = status.state
            }
        }
    }

    fun startModelDownload(modelId: String, allowMobileData: Boolean) {
        if (!_uiState.value.isAiUserEnabled) {
            _uiState.update {
                it.copy(modelBannerMessage = "Enable On-Device AI first before downloading a Gemma model.")
            }
            return
        }
        val spec = GemmaModelCatalog.byId(modelId) ?: return
        if (!_uiState.value.deviceTier.llmSupported) {
            _uiState.update { it.copy(modelBannerMessage = "Gemma is unavailable on this memory tier. All offline survival tools remain available.") }
            return
        }
        prefs.setSelectedModelId(spec.id)
        _uiState.update { it.copy(selectedModelId = spec.id) }
        GemmaDownloadService.start(getApplication(), spec, allowMobileData)
    }

    fun pauseModelDownload() {
        GemmaDownloadService.pause(getApplication())
    }

    fun refreshProvisioningAssets() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAssets = true) }
            val assets = provisioningRepo.scanAssets(
                tier = _uiState.value.deviceTier,
                cachedHashes = cachedHashes,
            )
            _uiState.update {
                it.copy(
                    provisioningAssets = assets,
                    isLoadingAssets = false,
                )
            }
        }
    }

    fun autoInitializeModelIfReady() {
        viewModelScope.launch {
            if (!_uiState.value.isAiUserEnabled) {
                appScope.launch { agent.shutdown() }
                _uiState.update {
                    it.copy(
                        llmState = LlmEngineState.Unloaded,
                        modelBannerMessage = "On-device AI disabled by user. Offline maps, compass, SOS, mesh, and manuals remain active.",
                        modelCompatibilitySummary = "On-device AI disabled by user. Offline maps, SOS, mesh, and manuals remain active.",
                    )
                }
                return@launch
            }
            if (_uiState.value.powerProfile == PowerProfile.SURVIVAL) {
                _uiState.update {
                    it.copy(modelBannerMessage = "Survival power profile (<15%): Gemma 4 unloaded to save battery.")
                }
                return@launch
            }
            val app = getApplication<Application>()
            val tier = _uiState.value.deviceTier
            var modelFile = provisioningRepo.resolveModelFile(tier)
            var preFlight = runCatching {
                DeviceCapabilityInspector.inspectPreFlight(
                    context = app,
                    modelPath = modelFile.absolutePath,
                )
            }.getOrNull() ?: return@launch
            val thermal = runCatching {
                (app.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus
            }.getOrNull() ?: PowerManager.THERMAL_STATUS_NONE

            val policy = AdaptiveGemmaManager.evaluateAdaptivePolicy(
                isAiUserEnabled = _uiState.value.isAiUserEnabled,
                totalRamMb = preFlight.totalRamMb,
                availableRamMb = preFlight.availableRamMb,
                thermalStatus = thermal,
                powerProfile = _uiState.value.powerProfile,
                userSelectedModelId = _uiState.value.selectedModelId,
                backendOverride = _uiState.value.preferredBackendOverride,
            )
            if (!policy.aiAllowed) {
                appScope.launch { agent.shutdown() }
                _uiState.update {
                    it.copy(
                        totalRamMb = preFlight.totalRamMb,
                        availableRamMb = preFlight.availableRamMb,
                        thermalStatus = thermal,
                        thermalLabel = policy.thermalLabel,
                        modelBannerMessage = policy.reasonSummary,
                        modelCompatibilitySummary = policy.reasonSummary,
                    )
                }
                return@launch
            }

            if (modelFile.name.contains("E4B", ignoreCase = true) &&
                !DeviceCapabilityInspector.shouldUseE4B(preFlight.totalRamMb, preFlight.availableRamMb, thermal)) {
                modelFile = java.io.File(modelFile.parentFile, "gemma-4-E2B-it.litertlm")
                preFlight = runCatching {
                    DeviceCapabilityInspector.inspectPreFlight(app, modelFile.absolutePath)
                }.getOrNull() ?: return@launch
                _uiState.update { it.copy(modelBannerMessage = "Adaptive AI selected Gemma E2B to preserve memory and thermal headroom.") }
            }

            val compatReport = AdaptiveGemmaManager.checkModelCompatibility(
                file = modelFile,
                totalRamMb = preFlight.totalRamMb,
                availableRamMb = preFlight.availableRamMb,
            )
            _uiState.update {
                it.copy(
                    totalRamMb = preFlight.totalRamMb,
                    availableRamMb = preFlight.availableRamMb,
                    thermalStatus = thermal,
                    thermalLabel = policy.thermalLabel,
                    recommendedModelId = policy.recommendedModel?.id ?: it.recommendedModelId,
                    modelCompatibilitySummary = "${policy.reasonSummary} • ${compatReport.summary}",
                )
            }

            val modelIntegrity = provisioningRepo.verifyCatalogModelForInference(modelFile)
            if (modelIntegrity.isFailure) {
                val message = "Model verification failed: ${modelIntegrity.exceptionOrNull()?.message ?: "unknown error"}"
                _uiState.update {
                    it.copy(
                        llmState = LlmEngineState.Failed(LlmFailureReason.MODEL_MISSING, message),
                        modelBannerMessage = message,
                    )
                }
                return@launch
            }
            if (!preFlight.ok) {
                val reason = preFlight.failureReason ?: LlmFailureReason.MODEL_MISSING
                _uiState.update {
                    it.copy(
                        llmState = LlmEngineState.Failed(reason, preFlight.message),
                        modelBannerMessage = preFlight.message,
                    )
                }
                return@launch
            }

            val cachePath = runCatching { app.cacheDir.absolutePath }.getOrNull()
            agent.initialize(
                modelPath = modelFile.absolutePath,
                preferredBackend = policy.preferredBackend,
                thinkingTokenBudget = policy.thinkingTokenBudget,
                cacheDir = cachePath,
            )
        }
    }

    fun setAiUserEnabled(enabled: Boolean) {
        prefs.setAiUserEnabled(enabled)
        _uiState.update {
            it.copy(
                isAiUserEnabled = enabled,
                modelBannerMessage = if (enabled) {
                    null
                } else {
                    "On-device AI disabled by user. Offline maps, compass, SOS, mesh, and manuals remain active."
                },
                modelCompatibilitySummary = if (enabled) {
                    it.modelCompatibilitySummary
                } else {
                    "On-device AI disabled by user. Offline maps, SOS, mesh, and manuals remain active."
                },
            )
        }
        if (!enabled) {
            runCatching { pauseModelDownload() }
            appScope.launch { agent.shutdown() }
            _uiState.update { it.copy(llmState = LlmEngineState.Unloaded) }
        } else {
            runCatching { refreshSystemReadings() }
            runCatching { autoInitializeModelIfReady() }
        }
    }

    fun setPreferredAiBackend(backend: InferenceBackend?) {
        prefs.setPreferredAiBackend(backend)
        _uiState.update { it.copy(preferredBackendOverride = backend) }
        runCatching { refreshSystemReadings() }
        if (_uiState.value.isAiUserEnabled) {
            runCatching { autoInitializeModelIfReady() }
        }
    }

    fun setDestination(destination: AegisDestination) {
        _uiState.update {
            it.copy(
                currentDestination = destination,
                dockVisible = true,
            )
        }
        when (destination) {
            AegisDestination.NAV -> {
                refreshNavMapPack()
                refreshOfflineRegions()
            }
            AegisDestination.INTEL -> {
                refreshVaultFiles()
                refreshSolarTimesFromCurrentCoords()
            }
            else -> Unit
        }
    }

    fun handleMemoryPressure() {
        val state = _uiState.value.llmState
        if (state is LlmEngineState.Generating || state is LlmEngineState.Ready) {
            appScope.launch { agent.shutdown() }
            _uiState.update { it.copy(modelBannerMessage = "Memory pressure: Gemma unloaded. Navigation, mesh, and offline tools remain ready.") }
        }
    }

    fun setDockVisible(visible: Boolean) {
        _uiState.update { state ->
            state.copy(dockVisible = if (state.isSosArmed) true else visible)
        }
    }

    fun openStatusSheet(kind: StatusSheetKind?) {
        _uiState.update { it.copy(activeToolStatusSheet = kind) }
    }

    fun setShowProvisioningChecklist(show: Boolean) {
        _uiState.update { it.copy(showProvisioningChecklist = show) }
        if (show) refreshProvisioningAssets()
    }

    fun setShowSettingsSheet(show: Boolean) {
        _uiState.update { it.copy(showSettingsSheet = show) }
    }

    fun toggleImperialUnits() {
        val next = !_uiState.value.useImperialUnits
        prefs.setImperialUnits(next)
        _uiState.update { it.copy(useImperialUnits = next) }
    }

    fun setAppOperatingMode(mode: AppOperatingMode) {
        prefs.setAppOperatingMode(mode)
        prefs.setCompletedModeOnboarding(true)
        _uiState.update {
            it.copy(
                appOperatingMode = mode,
                hasCompletedModeOnboarding = true,
            )
        }
        if (mode == AppOperatingMode.EVERYDAY && _intelState.value.selectedTab == IntelSubTab.RF_SCANNER) {
            _intelState.update { it.copy(selectedTab = IntelSubTab.VAULT) }
        }
    }

    fun reopenModeOnboarding() {
        _uiState.update { it.copy(hasCompletedModeOnboarding = false) }
    }

    fun setAppLanguage(language: AegisLanguage) {
        prefs.setAppLanguage(language)
        _uiState.update { it.copy(appLanguage = language) }
    }

    fun dismissSafetyBanner() {
        _uiState.update { it.copy(showSafetyBanner = false) }
    }

    fun toggleRfSilent() {
        val next = !_uiState.value.isRfSilent
        prefs.setRfSilent(next)
        _uiState.update { it.copy(isRfSilent = next) }
        if (next) {
            prefs.setPersistedSosNote(null)
            sosStateMachine.onRfSilentEnabled()
            runCatching { nearbySosManager?.stopAllForRfSilent() }
            runCatching { MeshForegroundService.stopForRfSilent(getApplication()) }
        } else {
            runCatching { nearbySosManager?.ensureSubscriptionsActive() }
            runCatching { MeshForegroundService.syncWithRfState(getApplication()) }
        }
    }

    private fun buildInitialMeshState(app: Application): MeshUiState {
        val hasPerms = hasBleMeshPermissions(app)
        val isDozeExempt = MeshForegroundService.isIgnoringBatteryOptimizations(app)
        val transportLabel = if (MeshTransportFactory.isPlayServicesAvailable(app)) {
            "Nearby P2P_CLUSTER"
        } else {
            "BLE GATT Mesh"
        }
        val duress = prefs.isDuressVaultActive()
        val persistedContacts = if (duress) {
            emptyList()
        } else {
            TrustedCircleInviteCodec.decodeContactsJson(prefs.getTrustedContactsJson())
        }
        val persistedTrip = if (duress) {
            TripSafetySession()
        } else {
            TrustedCircleInviteCodec.decodeTripSessionJson(prefs.getActiveTripSessionJson())
        }
        val identity = meshRepo?.crypto?.identity
        return MeshUiState(
            localCallsign = identity?.shortCallsign() ?: "AEGIS-LOCAL",
            localQrPayload = identity?.qrSharePayload().orEmpty(),
            localInviteUri = identity?.let { TrustedCircleInviteCodec.createInviteUri(it) }.orEmpty(),
            transportLabel = transportLabel,
            permissionsGranted = hasPerms,
            isBatteryOptimizationExempt = isDozeExempt,
            trustedContacts = persistedContacts,
            tripSession = persistedTrip,
            allowFieldReports = !duress && meshRepo != null,
        )
    }

    private fun hasBleMeshPermissions(context: Context): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    private fun observeMeshAndSos() {
        val repo = meshRepo
        if (repo != null) {
            viewModelScope.launch {
                _meshState.value.trustedContacts.forEach { contact ->
                    runCatching { repo.registerTrustedContactKeys(contact) }
                }
            }
            viewModelScope.launch {
                runCatching {
                    repo.observePeers().collect { peerList ->
                        _meshState.update { it.copy(peers = peerList) }
                        _uiState.update { it.copy(meshPeerCount = peerList.size) }
                    }
                }
            }
            viewModelScope.launch {
                runCatching {
                    repo.observeMessages().collect { msgs ->
                        val visible = if (_uiState.value.isDuressMode) emptyList() else msgs
                        _meshState.update { current ->
                            val reconciled = TrustedCircleInviteCodec.reconcileReceiptStatuses(
                                contacts = current.trustedContacts,
                                messages = visible,
                            )
                            if (reconciled != current.trustedContacts && !_uiState.value.isDuressMode) {
                                prefs.setTrustedContactsJson(TrustedCircleInviteCodec.encodeContactsJson(reconciled))
                            }
                            current.copy(
                                messages = visible,
                                trustedContacts = reconciled,
                            )
                        }
                        val hazardReports = FieldOperationsCodec.parseHazards(visible)
                        _navState.update { it.copy(fieldHazards = hazardReports) }
                    }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(5 * 60 * 1000L)
                _navState.update { current ->
                    current.copy(fieldHazards = FieldOperationsCodec.parseHazards(_meshState.value.messages))
                }
            }
        }
        nearbySosManager?.let { mgr ->
            viewModelScope.launch {
                mgr.state.collect { beaconState ->
                    _meshState.update { it.copy(nearbyBeaconState = beaconState) }
                }
            }
        }
        viewModelScope.launch {
            sosStateMachine.state.collect { sos ->
                val armed = sos is SosState.Armed ||
                    sos is SosState.Countdown ||
                    sos is SosState.Broadcasting ||
                    sos is SosState.Retrying ||
                    sos is SosState.Acked
                val wasArmed = _uiState.value.isSosArmed
                _meshState.update { it.copy(sosState = sos) }
                _uiState.update { shell ->
                    shell.copy(
                        isSosArmed = armed,
                        dockVisible = if (armed) true else shell.dockVisible,
                        gpsSamplingSummary = BatteryReliabilityPolicy.formatGpsPolicySummary(shell.powerProfile, armed),
                        bleDutyCycleSummary = BatteryReliabilityPolicy.buildBleDutyCycle(shell.powerProfile, armed).summary,
                    )
                }
                if (armed != wasArmed && _uiState.value.powerProfile == PowerProfile.SURVIVAL) {
                    observeGnssHal(_uiState.value.powerProfile)
                }
            }
        }
    }

    fun selectMeshChannel(channel: MeshChannel) {
        _meshState.update { it.copy(selectedChannel = channel) }
    }

    fun updateGroupPassphrase(passphrase: String) {
        meshRepo?.setGroupPassphrase(passphrase)
        _meshState.update { it.copy(groupPassphrase = passphrase) }
    }

    fun selectDirectPeer(peerId: String?) {
        _meshState.update { it.copy(selectedDirectPeerId = peerId) }
    }

    fun toggleMeshIncludeLocation() {
        _meshState.update { it.copy(includeLocation = !it.includeLocation) }
    }

    fun updateMeshComposer(text: String) {
        _meshState.update { it.copy(composerText = text.take(240), sendError = null) }
    }

    fun sendMeshChatMessage() {
        val current = _meshState.value
        val text = current.composerText.trim()
        if (text.isEmpty() || _uiState.value.isRfSilent) return
        val repo = meshRepo ?: return
        _meshState.update { it.copy(sendError = null) }
        viewModelScope.launch {
            runCatching {
                val tel = _uiState.value.telemetry
                val g = latestGnss
                val includeLoc = current.includeLocation
                repo.queueOutboundMessage(
                    channel = current.selectedChannel,
                    text = text,
                    priority = "normal",
                    targetPeerIdHex = current.selectedDirectPeerId,
                    lat = if (includeLoc) g?.latitude ?: tel.latitude else null,
                    lon = if (includeLoc) g?.longitude ?: tel.longitude else null,
                    accuracyM = if (includeLoc) g?.accuracyMeters ?: tel.accuracyMeters else null,
                )
                MeshForegroundService.syncWithRfState(getApplication())
            }.onSuccess {
                _meshState.update { state -> if (state.composerText.trim() == text) state.copy(composerText = "", sendError = null) else state.copy(sendError = null) }
            }.onFailure { error ->
                _meshState.update { it.copy(sendError = error.message ?: "Message blocked by mesh security policy.") }
            }
        }
    }

    fun sendHazardReport(kind: HazardKind, severity: HazardSeverity, detail: String) {
        val repo = meshRepo ?: return
        if (_uiState.value.isRfSilent || _uiState.value.isDuressMode) return
        val location = latestGnss
        val telemetry = _uiState.value.telemetry
        val lat = location?.latitude ?: telemetry.latitude
        val lon = location?.longitude ?: telemetry.longitude
        viewModelScope.launch {
            runCatching {
                repo.queueOutboundMessage(
                    channel = MeshChannel.PUBLIC,
                    text = FieldOperationsCodec.encodeHazard(kind, severity, detail),
                    priority = "high",
                    lat = lat,
                    lon = lon,
                    accuracyM = location?.accuracyMeters ?: telemetry.accuracyMeters,
                )
                MeshForegroundService.syncWithRfState(getApplication())
            }.onFailure { error ->
                _meshState.update { it.copy(sendError = error.message ?: "Hazard report could not be queued.") }
            }
        }
    }

    fun sendRescueTask(status: String, zone: String, detail: String) {
        val repo = meshRepo ?: return
        if (_uiState.value.isRfSilent || _uiState.value.isDuressMode) return
        val location = latestGnss
        val telemetry = _uiState.value.telemetry
        val lat = location?.latitude ?: telemetry.latitude
        val lon = location?.longitude ?: telemetry.longitude
        viewModelScope.launch {
            runCatching {
                repo.queueOutboundMessage(
                    channel = MeshChannel.GROUP,
                    text = FieldOperationsCodec.encodeRescueTask(status, zone, detail),
                    priority = "high",
                    lat = lat,
                    lon = lon,
                    accuracyM = location?.accuracyMeters ?: telemetry.accuracyMeters,
                )
                MeshForegroundService.syncWithRfState(getApplication())
            }.onFailure { error ->
                _meshState.update { it.copy(sendError = error.message ?: "Rescue task could not be queued. Configure the shared group key.") }
            }
        }
    }

    fun verifyMeshPeer(peerId: String, verified: Boolean) {
        val repo = meshRepo ?: return
        viewModelScope.launch {
            repo.verifyPeerOutOfBand(peerId, verified)
        }
    }

    fun sendRangeTestPing(peerId: String) {
        val repo = meshRepo ?: return
        if (_uiState.value.isRfSilent) return
        viewModelScope.launch {
            repo.queueOutboundMessage(
                channel = MeshChannel.DIRECT,
                text = "RANGE_PING from ${repo.crypto.identity.shortCallsign()}",
                priority = "normal",
                targetPeerIdHex = peerId,
            )
            runCatching { MeshForegroundService.syncWithRfState(getApplication()) }
        }
    }

    fun selectSosEmergencyType(emergencyType: SosEmergencyType) {
        _meshState.update { curr ->
            val isDefaultOrBlank = curr.sosNote.isBlank() ||
                curr.sosNote == "Need assistance" ||
                SosEmergencyType.entries.any { it.defaultNote == curr.sosNote }
            curr.copy(
                sosEmergencyType = emergencyType,
                sosNote = if (isDefaultOrBlank) emergencyType.defaultNote else curr.sosNote,
            )
        }
    }

    fun updateSosNote(note: String) {
        _meshState.update { it.copy(sosNote = note.take(120)) }
    }

    fun dismissDetectedSosAlert(msgIdHex: String) {
        nearbySosManager?.dismissAlert(msgIdHex)
    }

    fun armSosBeacon(note: String = _meshState.value.sosNote) {
        val effectiveNote = note.trim().ifBlank { _meshState.value.sosEmergencyType.defaultNote }
        if (!prefs.isRfSilent()) {
            prefs.setPersistedSosNote(effectiveNote)
        }
        sosStateMachine.armAndStartCountdown(effectiveNote)
    }

    fun cancelSosBeacon() {
        prefs.setPersistedSosNote(null)
        sosStateMachine.cancelOrStop()
        runCatching { nearbySosManager?.stopPublishing() }
        runCatching { MeshForegroundService.stopSosBroadcast(getApplication()) }
    }

    fun refreshMeshPermissions() {
        val app = getApplication<Application>()
        _meshState.update {
            it.copy(
                permissionsGranted = hasBleMeshPermissions(app),
                isBatteryOptimizationExempt = MeshForegroundService.isIgnoringBatteryOptimizations(app),
            )
        }
        if (!_uiState.value.isRfSilent) {
            runCatching { MeshForegroundService.syncWithRfState(app) }
            runCatching { nearbySosManager?.ensureSubscriptionsActive() }
        }
    }

    fun computeSasForPeer(publicKeyHex: String): String? {
        return meshRepo?.shortAuthStringForPeer(publicKeyHex)
    }

    fun addTrustedContactByInvite(
        inviteUri: String,
        customName: String? = null,
        role: String = "Family",
    ) {
        val parsed = TrustedCircleInviteCodec.parseInviteUri(
            rawInvite = inviteUri,
            overrideName = customName,
            overrideRole = role,
        )
        parsed.fold(
            onSuccess = { newContact ->
                val updated = (listOf(newContact) + _meshState.value.trustedContacts.filterNot {
                    it.peerIdHex.equals(newContact.peerIdHex, ignoreCase = true)
                }).take(16)
                prefs.setTrustedContactsJson(TrustedCircleInviteCodec.encodeContactsJson(updated))
                _meshState.update { it.copy(trustedContacts = updated, sendError = null) }
                viewModelScope.launch {
                    runCatching { meshRepo?.registerTrustedContactKeys(newContact) }
                }
            },
            onFailure = { err ->
                _meshState.update {
                    it.copy(sendError = err.message ?: "Invalid Trusted Circle invitation URI.")
                }
            },
        )
    }

    fun removeTrustedContact(peerIdHex: String) {
        val updated = _meshState.value.trustedContacts.filterNot {
            it.peerIdHex.equals(peerIdHex, ignoreCase = true)
        }
        prefs.setTrustedContactsJson(TrustedCircleInviteCodec.encodeContactsJson(updated))
        _meshState.update { it.copy(trustedContacts = updated) }
    }

    fun toggleTrustedContactLocationShare(peerIdHex: String) {
        val updated = _meshState.value.trustedContacts.map { contact ->
            if (contact.peerIdHex.equals(peerIdHex, ignoreCase = true)) {
                contact.copy(shareTripLocation = !contact.shareTripLocation)
            } else {
                contact
            }
        }
        prefs.setTrustedContactsJson(TrustedCircleInviteCodec.encodeContactsJson(updated))
        _meshState.update { it.copy(trustedContacts = updated) }
    }

    fun startTripSharing(
        destination: String,
        etaMinutes: Int,
        checkInMinutes: Int,
    ) {
        val now = System.currentTimeMillis()
        val cleanDest = destination.trim().ifBlank { "Active Trip" }.take(48)
        val clampedEta = etaMinutes.coerceIn(5, 1440)
        val clampedCheckIn = checkInMinutes.coerceIn(5, 720)

        startCheckInTimer(clampedCheckIn)

        val session = TripSafetySession(
            isActive = true,
            destinationLabel = cleanDest,
            etaMinutes = clampedEta,
            checkInIntervalMinutes = clampedCheckIn,
            startedAtMs = now,
            etaEpochMs = now + clampedEta * 60_000L,
            shareLocationEnabled = true,
            lastBroadcastAtMs = now,
            lastStatusSummary = "Sharing trip to $cleanDest (ETA ${clampedEta}m • Check-in every ${clampedCheckIn}m)",
        )
        prefs.setActiveTripSessionJson(TrustedCircleInviteCodec.encodeTripSessionJson(session))
        _meshState.update { it.copy(tripSession = session) }

        queueTrustedCircleBroadcast(
            text = "[TRIP START] En route to $cleanDest (ETA ${clampedEta}m, check-in ${clampedCheckIn}m)",
            priority = "normal",
            requireLocationConsent = true,
        )
    }

    fun checkInTripOk() {
        val currentSession = _meshState.value.tripSession
        val interval = if (currentSession.isActive) {
            currentSession.checkInIntervalMinutes
        } else {
            _intelState.value.checkInIntervalMin
        }
        startCheckInTimer(interval)
        val now = System.currentTimeMillis()
        if (currentSession.isActive) {
            val updatedSession = currentSession.copy(
                lastBroadcastAtMs = now,
                lastStatusSummary = "Checked in OK for ${currentSession.destinationLabel} • Next check-in in ${interval}m",
            )
            prefs.setActiveTripSessionJson(TrustedCircleInviteCodec.encodeTripSessionJson(updatedSession))
            _meshState.update { it.copy(tripSession = updatedSession) }
        }
        queueTrustedCircleBroadcast(
            text = "[CHECK-IN OK] Safe on route (${currentSession.destinationLabel.ifBlank { "Active Trip" }})",
            priority = "normal",
            requireLocationConsent = true,
        )
    }

    fun endTripSharing() {
        val prevDest = _meshState.value.tripSession.destinationLabel.ifBlank { "Trip" }
        confirmCheckInOk()
        prefs.setActiveTripSessionJson(null)
        _meshState.update {
            it.copy(
                tripSession = TripSafetySession(
                    isActive = false,
                    lastStatusSummary = "Arrived safely at $prevDest.",
                ),
            )
        }
        queueTrustedCircleBroadcast(
            text = "[TRIP ARRIVED] Completed trip to $prevDest safely.",
            priority = "normal",
            requireLocationConsent = true,
        )
    }

    fun dispatchTrustedCircleAlert(note: String) {
        val cleanNote = note.trim().ifBlank { "Need Trusted Circle emergency assistance" }.take(160)
        queueTrustedCircleBroadcast(
            text = "[CIRCLE ALERT] $cleanNote",
            priority = "sos",
            requireLocationConsent = false,
        )
    }

    private fun queueTrustedCircleBroadcast(
        text: String,
        priority: String,
        requireLocationConsent: Boolean,
    ) {
        val contacts = _meshState.value.trustedContacts
        if (contacts.isEmpty()) return
        val rfSilent = _uiState.value.isRfSilent
        val repo = meshRepo
        val now = System.currentTimeMillis()

        if (rfSilent || repo == null) {
            val blocked = contacts.map { c ->
                c.copy(
                    lastAlertStatus = AlertReceiptStatus.BLOCKED_RF_SILENT_OR_UNVERIFIED,
                    lastAlertTimestampMs = now,
                )
            }
            prefs.setTrustedContactsJson(TrustedCircleInviteCodec.encodeContactsJson(blocked))
            _meshState.update { it.copy(trustedContacts = blocked) }
            return
        }

        val tel = _uiState.value.telemetry
        val g = latestGnss
        val lat = g?.latitude ?: tel.latitude
        val lon = g?.longitude ?: tel.longitude
        val acc = g?.accuracyMeters ?: tel.accuracyMeters
        val bat = _uiState.value.batteryPct

        viewModelScope.launch {
            val updatedContacts = contacts.map { contact ->
                val eligible = if (requireLocationConsent) {
                    contact.shareTripLocation || contact.receiveEmergencyAlerts
                } else {
                    contact.receiveEmergencyAlerts
                }
                if (!eligible) return@map contact
                if (!contact.sasVerified || !contact.hasValidCryptoKeys) {
                    return@map contact.copy(
                        lastAlertStatus = AlertReceiptStatus.BLOCKED_RF_SILENT_OR_UNVERIFIED,
                        lastAlertTimestampMs = now,
                    )
                }

                runCatching {
                    repo.registerTrustedContactKeys(contact)
                    val includeCoords = contact.shareTripLocation && lat != null && lon != null
                    repo.queueOutboundMessage(
                        channel = MeshChannel.DIRECT,
                        text = text,
                        priority = priority,
                        targetPeerIdHex = contact.peerIdHex,
                        lat = if (includeCoords) lat else null,
                        lon = if (includeCoords) lon else null,
                        accuracyM = if (includeCoords) acc else null,
                        batteryPct = bat,
                    )
                }.fold(
                    onSuccess = { entity ->
                        contact.copy(
                            lastAlertMsgIdHex = entity.msgId,
                            lastAlertStatus = AlertReceiptStatus.fromDeliveryStateLabel(entity.state),
                            lastAlertTimestampMs = now,
                        )
                    },
                    onFailure = {
                        contact.copy(
                            lastAlertStatus = AlertReceiptStatus.BLOCKED_RF_SILENT_OR_UNVERIFIED,
                            lastAlertTimestampMs = now,
                        )
                    },
                )
            }
            prefs.setTrustedContactsJson(TrustedCircleInviteCodec.encodeContactsJson(updatedContacts))
            _meshState.update { it.copy(trustedContacts = updatedContacts) }
            runCatching { MeshForegroundService.syncWithRfState(getApplication()) }
        }
    }

    @Suppress("DEPRECATION")
    private fun triggerHapticPulse(durationMs: Long) {
        runCatching {
            val app = getApplication<Application>()
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }

    fun toggleNightRed() {
        val next = !_uiState.value.nightRedMode
        prefs.setNightRedMode(next)
        _uiState.update {
            it.copy(
                nightRedMode = next,
                suggestNightRedLowLight = false,
            )
        }
        refreshNavMapPack()
    }

    fun dismissNightRedSuggestion() {
        _uiState.update { it.copy(suggestNightRedLowLight = false) }
    }

    fun selectPowerProfile(profile: PowerProfile) {
        powerProfileExplicitlyOverridden = true
        prefs.setPowerProfile(profile)
        val sosArmed = _uiState.value.isSosArmed
        _uiState.update {
            it.copy(
                powerProfile = profile,
                gpsSamplingSummary = BatteryReliabilityPolicy.formatGpsPolicySummary(profile, sosArmed),
                bleDutyCycleSummary = BatteryReliabilityPolicy.buildBleDutyCycle(profile, sosArmed).summary,
            )
        }
        observeGnssHal(profile)
        if (profile == PowerProfile.SURVIVAL) {
            appScope.launch { agent.shutdown() }
            _uiState.update {
                it.copy(modelBannerMessage = "Survival profile active: Gemma 4 unloaded to conserve battery.")
            }
        }
    }

    // --- Phase 5 & 6: Passive RF, Survival Vault, Dead Reckoning, Check-In, Thermal & Battery Observers ---

    private fun observePhase5Telemetry() {
        rfIntelRepo?.let { repo ->
            viewModelScope.launch {
                runCatching {
                    repo.observeObservations().collect { list ->
                        val visible = if (_uiState.value.isDuressMode) emptyList() else list
                        _intelState.update { it.copy(rfObservations = visible) }
                    }
                }
            }
            viewModelScope.launch {
                runCatching {
                    repo.rssiHistory.collect { hist ->
                        _intelState.update { it.copy(rssiHistory = hist) }
                    }
                }
            }
        }

        manualVaultRepo?.let { vault ->
            viewModelScope.launch {
                var wasIndexing = false
                vault.progress.collect { prog ->
                    _intelState.update { it.copy(vaultProgress = prog) }
                    if (wasIndexing && !prog.isIndexing) {
                        refreshVaultFiles()
                    }
                    wasIndexing = prog.isIndexing
                }
            }
            refreshVaultFiles()
        }

        viewModelScope.launch {
            checkInTimerManager.state.collect { timerState ->
                _intelState.update { it.copy(checkInState = timerState) }
                _meshState.update { it.copy(checkInState = timerState) }
            }
        }

        viewModelScope.launch {
            runCatching {
                stepHal.observeSteps()
                    .catch { emit(HalResult.Error(it)) }
                    .collect { res ->
                        if (res is HalResult.Ok) {
                            val gnssStaleOrLost = latestGnss == null || (latestGnss?.fixAgeSeconds() ?: 999L) > 10L
                            if (gnssStaleOrLost) {
                                val heading = latestCompass?.trueDeg ?: _uiState.value.telemetry.headingDeg ?: 0.0
                                val drFix = deadReckoningIntegrator.advanceOneStep(
                                    headingDeg = heading,
                                    overrideStrideMeters = _intelState.value.strideMeters.toDouble(),
                                )
                                if (drFix != null) {
                                    _intelState.update {
                                        it.copy(
                                            deadReckoningSteps = drFix.stepCountSinceFix,
                                            deadReckoningDistanceM = drFix.distanceDrMeters,
                                        )
                                    }
                                    _uiState.update { shell ->
                                        val updatedTel = shell.telemetry.copy(
                                            latitude = drFix.latitude,
                                            longitude = drFix.longitude,
                                            accuracyMeters = drFix.estimatedErrorMeters.toFloat(),
                                            mode = TelemetryMode.ESTIMATED,
                                        )
                                        _navState.update { it.copy(telemetry = updatedTel) }
                                        shell.copy(telemetry = updatedTel)
                                    }
                                }
                            }
                        }
                    }
            }
        }

        viewModelScope.launch {
            runCatching {
                powerThermalHal.observePowerAndThermal().collect { status ->
                    val label = AdaptiveGemmaManager.formatThermalLabel(status.thermalStatus)
                    _uiState.update {
                        it.copy(
                            batteryPct = status.batteryPct,
                            estimatedDrainPctPerHour = status.drainPctPerHour,
                            thermalStatus = status.thermalStatus,
                            thermalLabel = label,
                            isSystemBatterySaver = status.isSystemBatterySaver,
                        )
                    }
                    if (!powerProfileExplicitlyOverridden) {
                        val targetProfile = BatteryReliabilityPolicy.resolveEffectivePowerProfile(
                            batteryPct = status.batteryPct,
                            isCharging = status.isCharging,
                            isSystemBatterySaver = status.isSystemBatterySaver,
                            userOverride = prefs.getPowerProfile(),
                        )
                        if (targetProfile != _uiState.value.powerProfile) {
                            val sosArmed = _uiState.value.isSosArmed
                            _uiState.update {
                                it.copy(
                                    powerProfile = targetProfile,
                                    gpsSamplingSummary = BatteryReliabilityPolicy.formatGpsPolicySummary(targetProfile, sosArmed),
                                    bleDutyCycleSummary = BatteryReliabilityPolicy.buildBleDutyCycle(targetProfile, sosArmed).summary,
                                )
                            }
                            observeGnssHal(targetProfile)
                            if (targetProfile == PowerProfile.SURVIVAL) {
                                appScope.launch { agent.shutdown() }
                                _uiState.update {
                                    it.copy(modelBannerMessage = "Auto-Survival (<15%): Gemma 4 unloaded to save battery.")
                                }
                            }
                        }
                    }
                    if (status.thermalStatus <= PowerManager.THERMAL_STATUS_LIGHT) {
                        thermalDowngradeTriggered = false
                    }
                    if (status.thermalSevere && !thermalDowngradeTriggered) {
                        val readyState = _uiState.value.llmState as? LlmEngineState.Ready
                        if (readyState != null) {
                            thermalDowngradeTriggered = true
                            appScope.launch { agent.shutdown() }
                            _uiState.update {
                                it.copy(modelBannerMessage = "Thermal limit reached: Gemma unloaded to cool the device. Offline navigation and emergency tools remain available.")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun refreshSolarTimesFromCurrentCoords() {
        val tel = _uiState.value.telemetry
        val lat = latestGnss?.latitude ?: tel.latitude ?: return
        val lon = latestGnss?.longitude ?: tel.longitude ?: return
        val solar = runCatching { SolarEphemeris.calculate(lat, lon) }.getOrNull()
        _intelState.update { it.copy(solarTimes = solar) }
    }

    fun selectIntelTab(tab: IntelSubTab) {
        _intelState.update { it.copy(selectedTab = tab) }
        if (tab == IntelSubTab.VAULT) refreshVaultFiles()
        if (tab == IntelSubTab.FIELD_TOOLS) refreshSolarTimesFromCurrentCoords()
    }

    fun triggerRfScan(types: List<String>) {
        if (_intelState.value.isScanningRf) return
        viewModelScope.launch {
            _intelState.update { it.copy(isScanningRf = true, rfScanMessage = null) }
            when (val outcome = hardwareBridge.scanLocalRfOsint(durationSeconds = 4, types = types)) {
                is ToolExecutionOutcome.Success -> {
                    val count = outcome.data.optInt("count", 0)
                    val note = outcome.data.optString("note").takeIf { it.isNotBlank() }
                    _intelState.update {
                        it.copy(
                            isScanningRf = false,
                            rfScanMessage = note ?: "Scan complete: $count observation${if (count == 1) "" else "s"} logged.",
                        )
                    }
                }
                is ToolExecutionOutcome.Failure -> {
                    _intelState.update {
                        it.copy(
                            isScanningRf = false,
                            rfScanMessage = listOfNotNull(outcome.message, outcome.fixAction).joinToString(" "),
                        )
                    }
                }
            }
        }
    }

    fun setRfRetentionHours(hours: Int) {
        prefs.setRfRetentionHours(hours)
        _intelState.update { it.copy(rfRetentionHours = hours) }
        val cutoff = System.currentTimeMillis() - hours * 3_600_000L
        viewModelScope.launch {
            rfIntelRepo?.purgeOlderThan(cutoff)
        }
    }

    fun clearRfHistory() {
        viewModelScope.launch {
            rfIntelRepo?.clearAll()
            _intelState.update { it.copy(rfScanMessage = "RF observation history cleared.") }
        }
    }

    fun refreshVaultFiles() {
        val vault = manualVaultRepo ?: return
        viewModelScope.launch {
            val files = vault.listManualFiles()
            _intelState.update { it.copy(vaultFiles = files) }
        }
    }

    fun reindexVault() {
        val vault = manualVaultRepo ?: return
        val app = getApplication<Application>()
        VaultIndexForegroundService.startIndexing(app)
        viewModelScope.launch {
            delay(250L)
            if (!vault.progress.value.isIndexing) {
                vault.indexAllManuals()
            }
            refreshVaultFiles()
        }
    }

    fun updateVaultSearchQuery(query: String) {
        _intelState.update { it.copy(vaultSearchQuery = query) }
        val vault = manualVaultRepo ?: return
        if (query.isBlank()) {
            _intelState.update { it.copy(vaultSearchHits = emptyList()) }
            return
        }
        viewModelScope.launch {
            val hits = vault.searchManuals(query, topK = 5).getOrDefault(emptyList())
            _intelState.update { it.copy(vaultSearchHits = hits) }
        }
    }

    fun deleteManualFile(fileName: String) {
        val vault = manualVaultRepo ?: return
        viewModelScope.launch {
            vault.deleteManual(fileName)
            refreshVaultFiles()
            refreshProvisioningAssets()
        }
    }

    fun startCheckInTimer(intervalMinutes: Int) {
        _intelState.update { it.copy(checkInIntervalMin = intervalMinutes) }
        checkInTimerManager.startOrReset(intervalMinutes)
    }

    fun confirmCheckInOk() {
        checkInTimerManager.confirmOkAndDisarm()
    }

    fun updateStrideMeters(stride: Float) {
        val clamped = stride.coerceIn(0.45f, 1.10f)
        prefs.setStrideMeters(clamped)
        _intelState.update { it.copy(strideMeters = clamped) }
    }

    // --- Phase 6 Hardening: Morse Beacon, GPX Export/Import, Security/Duress, & Panic Wipe ---

    fun startMorseBeacon(text: String, useTorch: Boolean) {
        morseJob?.cancel()
        _intelState.update { it.copy(isSendingMorse = true, morseLightOn = false) }
        morseJob = viewModelScope.launch {
            morseController.streamMorse(text = text, useFlashlight = useTorch)
                .collect { lit ->
                    _intelState.update { it.copy(morseLightOn = lit) }
                }
            _intelState.update { it.copy(isSendingMorse = false, morseLightOn = false) }
        }
    }

    fun stopMorseBeacon() {
        morseJob?.cancel()
        morseJob = null
        morseController.setTorchSafely(false)
        _intelState.update { it.copy(isSendingMorse = false, morseLightOn = false) }
    }

    fun exportGpxString(): String {
        val nav = _navState.value
        return GpxCodec.exportGpx(nav.waypoints, nav.trackPoints)
    }

    fun importGpxXml(xml: String) {
        val repo = offlineMapRepo ?: return
        val wps = GpxCodec.importWaypoints(xml).getOrNull().orEmpty()
        if (wps.isEmpty()) return
        viewModelScope.launch {
            wps.forEach { wp ->
                repo.addWaypoint(name = wp.name, note = wp.note, lat = wp.lat, lon = wp.lon)
            }
        }
    }

    fun toggleFlagSecure() {
        val next = !_uiState.value.flagSecureEnabled
        prefs.setFlagSecureEnabled(next)
        _uiState.update { it.copy(flagSecureEnabled = next) }
    }

    fun configureLockPins(normalPin: String, duressPin: String?) {
        SecurityHardeningManager.configurePins(prefs, normalPin, duressPin)
        _uiState.update {
            it.copy(
                hasLockPinConfigured = true,
                isLockedWithPin = false,
                isDuressMode = false,
                pinUnlockError = null,
            )
        }
        _meshState.update { it.copy(allowFieldReports = meshRepo != null) }
    }

    fun clearLockPins() {
        SecurityHardeningManager.clearPins(prefs)
        _uiState.update {
            it.copy(
                hasLockPinConfigured = false,
                isLockedWithPin = false,
                isDuressMode = false,
                pinUnlockError = null,
            )
        }
        _meshState.update { it.copy(allowFieldReports = meshRepo != null) }
    }

    fun unlockWithPin(candidate: String) {
        when (SecurityHardeningManager.evaluateUnlock(prefs, candidate)) {
            PinUnlockOutcome.NORMAL -> {
                _uiState.update {
                    it.copy(isLockedWithPin = false, isDuressMode = false, pinUnlockError = null)
                }
                _meshState.update { it.copy(allowFieldReports = meshRepo != null) }
            }
            PinUnlockOutcome.DURESS -> {
                _uiState.update {
                    it.copy(
                        isLockedWithPin = false,
                        isDuressMode = true,
                        pinUnlockError = null,
                        chatItems = emptyList(),
                    )
                }
                _meshState.update { it.copy(allowFieldReports = false, messages = emptyList(), trustedContacts = emptyList()) }
                _navState.update { it.copy(waypoints = emptyList(), trackPoints = emptyList()) }
                _meshState.update { it.copy(messages = emptyList()) }
                _intelState.update { it.copy(rfObservations = emptyList()) }
            }
            PinUnlockOutcome.INVALID -> {
                _uiState.update { it.copy(pinUnlockError = "Invalid PIN") }
            }
            PinUnlockOutcome.LOCKED_OUT -> {
                val seconds = ((prefs.getPinLockoutUntilMs() - System.currentTimeMillis()).coerceAtLeast(0L) + 999L) / 1000L
                _uiState.update { it.copy(pinUnlockError = "Too many attempts. Try again in ${seconds.coerceAtLeast(1L)} seconds.") }
            }
        }
    }

    fun executePanicWipe(wipeModelsAndMaps: Boolean, onWipeComplete: () -> Unit) {
        viewModelScope.launch {
            stopMorseBeacon()
            sosStateMachine.cancelOrStop()
            val report = SecurityHardeningManager.executePanicWipe(
                context = getApplication(),
                prefs = prefs,
                provisioningRepo = provisioningRepo,
                wipeProvisionedModelsAndMaps = wipeModelsAndMaps,
                beforeDeleteHook = { agent.shutdown() },
            )
            _uiState.value = buildInitialState(getApplication())
            _navState.value = NavUiState()
            _meshState.value = MeshUiState()
            _intelState.value = IntelUiState()
            if (report.complete) {
                onWipeComplete()
            } else {
                _uiState.update { it.copy(modelBannerMessage = "Wipe incomplete: ${report.failures.joinToString("; ")}") }
            }
        }
    }

    fun updateComposerText(text: String) {
        _uiState.update { it.copy(composerText = text) }
    }

    fun attachImage(bytes: ByteArray?) {
        _uiState.update { it.copy(pendingImageBytes = bytes) }
    }

    fun appendVoiceTranscript(transcript: String) {
        _uiState.update { state ->
            val combined = listOf(state.composerText.trim(), transcript.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            state.copy(composerText = combined, isVoiceListening = false)
        }
    }

    fun setVoiceListening(listening: Boolean) {
        _uiState.update { it.copy(isVoiceListening = listening) }
    }

    fun verifyAssetSha256(assetId: String) {
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    provisioningAssets = state.provisioningAssets.map { item ->
                        if (item.id == assetId) item.copy(isHashing = true) else item
                    },
                )
            }
            val result = provisioningRepo.computeSha256(assetId, _uiState.value.deviceTier)
            result.onSuccess { sha ->
                cachedHashes[assetId] = sha
            }
            val refreshed = provisioningRepo.scanAssets(_uiState.value.deviceTier, cachedHashes)
            _uiState.update { it.copy(provisioningAssets = refreshed) }
        }
    }

    fun importAssetFromUri(assetId: String, uri: Uri) {
        viewModelScope.launch {
            provisioningRepo.importFromUri(assetId, uri, _uiState.value.deviceTier)
            refreshProvisioningAssets()
            refreshNavMapPack()
            if (assetId == ProvisioningRepository.ASSET_LLM_MODEL) {
                autoInitializeModelIfReady()
            } else if (assetId == ProvisioningRepository.ASSET_MANUALS) {
                reindexVault()
            }
        }
    }

    fun sendQuickPrompt(prompt: String) {
        submitUserMessage(prompt)
    }

    fun submitCurrentComposer() {
        val text = _uiState.value.composerText.trim()
        val img = _uiState.value.pendingImageBytes
        if (text.isEmpty() && img == null) return
        val effectivePrompt = text.ifEmpty {
            "Identify this image in a survival context (plant, wound, or gauge). Include safety caveats."
        }
        _uiState.update { it.copy(composerText = "", pendingImageBytes = null) }
        submitUserMessage(effectivePrompt, img)
    }

    fun submitUserMessage(prompt: String, imageBytes: ByteArray? = null) {
        if (activeTurnJob?.isActive == true) return

        val userItem = ChatItem.UserMessage(
            id = "u_${UUID.randomUUID()}",
            text = prompt,
            hasImageAttachment = imageBytes != null,
        )
        val assistantId = "a_${UUID.randomUUID()}"
        val hadImage = imageBytes != null

        _uiState.update {
            it.copy(
                chatItems = it.chatItems + userItem + ChatItem.AssistantMessage(
                    id = assistantId,
                    text = "",
                    isStreaming = true,
                    isThinking = true,
                ),
            )
        }

        if (!_uiState.value.isAiUserEnabled) {
            _uiState.update { state ->
                state.copy(
                    chatItems = state.chatItems.map { item ->
                        if (item.id == assistantId) {
                            ChatItem.AssistantMessage(
                                id = assistantId,
                                text = "",
                                isStreaming = false,
                                isThinking = false,
                                errorMessage = "On-device AI is currently disabled. You can re-enable it in Field Settings or the AI status sheet, or use offline Maps, SOS, Mesh, and Manuals FTS5 search directly.",
                                fixAction = "Open Provisioning",
                            )
                        } else {
                            item
                        }
                    },
                )
            }
            return
        }

        if (_uiState.value.llmState !is LlmEngineState.Ready) {
            val missingReason = (_uiState.value.llmState as? LlmEngineState.Failed)?.message
                ?: "Gemma 4 is not loaded yet. Open Provisioning Checklist or wait for initialization."
            _uiState.update { state ->
                state.copy(
                    chatItems = state.chatItems.map { item ->
                        if (item.id == assistantId) {
                            ChatItem.AssistantMessage(
                                id = assistantId,
                                text = "",
                                isStreaming = false,
                                isThinking = false,
                                errorMessage = missingReason,
                                fixAction = "Open Provisioning",
                            )
                        } else {
                            item
                        }
                    },
                )
            }
            return
        }

        activeTurnJob = viewModelScope.launch {
            val collectedCitations = mutableListOf<RagCitation>()
            var currentToolCardId: String? = null
            var thinkingTimerJob: Job? = null
            val startedThinkingMs = System.currentTimeMillis()

            thinkingTimerJob = launch {
                while (true) {
                    delay(200)
                    val elapsed = (System.currentTimeMillis() - startedThinkingMs) / 1000f
                    updateAssistant(assistantId) { msg ->
                        if (msg.isThinking) msg.copy(thinkingElapsedSec = elapsed) else msg
                    }
                }
            }

            try {
                agent.runTurn(prompt, imageBytes).collect { event ->
                    when (event) {
                        is AgentTurnEvent.ThinkingDelta -> {
                            updateAssistant(assistantId) { msg ->
                                msg.copy(
                                    isThinking = true,
                                    thinkingElapsedSec = event.elapsedMs / 1000f,
                                )
                            }
                        }

                        is AgentTurnEvent.TextDelta -> {
                            thinkingTimerJob.cancel()
                            updateAssistant(assistantId) { msg ->
                                msg.copy(
                                    isThinking = false,
                                    text = msg.text + event.text,
                                )
                            }
                        }

                        is AgentTurnEvent.ToolStarted -> {
                            val cardId = "tc_${UUID.randomUUID()}"
                            currentToolCardId = cardId
                            val card = ChatItem.ToolCard(
                                id = cardId,
                                call = GlassBoxToolCall(
                                    id = cardId,
                                    toolName = event.toolName,
                                    argsJson = event.argsJson,
                                    summary = "Executing ${event.toolName}…",
                                ),
                            )
                            insertToolCardBeforeAssistant(assistantId, card)
                        }

                        is AgentTurnEvent.ToolFinished -> {
                            val cardId = currentToolCardId
                            val rec = event.record
                            if (rec.toolName == "search_manuals" && rec.ok) {
                                collectedCitations.addAll(parseCitations(rec.resultJson))
                            }
                            val summary = summarizeToolResult(rec.toolName, rec.ok, rec.errorCode, rec.resultJson)
                            if (cardId != null) {
                                _uiState.update { state ->
                                    state.copy(
                                        chatItems = state.chatItems.map { item ->
                                            if (item is ChatItem.ToolCard && item.id == cardId) {
                                                item.copy(
                                                    call = item.call.copy(
                                                        resultJson = rec.resultJson,
                                                        summary = summary,
                                                        latencyMs = rec.latencyMs,
                                                        isComplete = true,
                                                        ok = rec.ok,
                                                        errorCode = rec.errorCode,
                                                        fixAction = rec.fixAction,
                                                    ),
                                                )
                                            } else {
                                                item
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        is AgentTurnEvent.ToolLoopStopped -> {
                            updateAssistant(assistantId) { msg ->
                                msg.copy(
                                    isThinking = false,
                                    text = listOf(msg.text.trim(), event.reason)
                                        .filter { it.isNotEmpty() }
                                        .joinToString("\n\n"),
                                )
                            }
                        }

                        is AgentTurnEvent.Completed -> {
                            thinkingTimerJob.cancel()
                            val backend = (_uiState.value.llmState as? LlmEngineState.Ready)?.backend
                            val finalMsgText = event.fullText.ifBlank {
                                (_uiState.value.chatItems.find { it.id == assistantId } as? ChatItem.AssistantMessage)?.text.orEmpty()
                            }
                            val needsUnverifiedVaultTag = needsVaultVerificationTag(finalMsgText, collectedCitations)
                            updateAssistant(assistantId) { msg ->
                                msg.copy(
                                    text = finalMsgText,
                                    isStreaming = false,
                                    isThinking = false,
                                    tokensPerSec = event.tokensPerSec,
                                    backendUsed = backend,
                                    citations = collectedCitations.distinct(),
                                    showUnverifiedVaultTag = needsUnverifiedVaultTag,
                                    showPlantCaveat = hadImage,
                                )
                            }
                        }

                        is AgentTurnEvent.Failed -> {
                            thinkingTimerJob.cancel()
                            updateAssistant(assistantId) { msg ->
                                msg.copy(
                                    isStreaming = false,
                                    isThinking = false,
                                    errorMessage = event.message,
                                )
                            }
                        }
                    }
                }
            } finally {
                thinkingTimerJob.cancel()
            }
        }
    }

    fun stopGeneration() {
        viewModelScope.launch {
            agent.stopGeneration()
            activeTurnJob?.cancel()
            _uiState.update { state ->
                state.copy(
                    chatItems = state.chatItems.map { item ->
                        if (item is ChatItem.AssistantMessage && item.isStreaming) {
                            item.copy(isStreaming = false, isThinking = false)
                        } else {
                            item
                        }
                    },
                )
            }
        }
    }

    private suspend fun requestUserTransmitConfirmation(
        channel: String,
        text: String,
        priority: String,
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        _uiState.update {
            it.copy(
                pendingTransmitConfirmation = PendingTransmitConfirmation(
                    channel = channel,
                    text = text,
                    priority = priority,
                    onDecision = { approved ->
                        _uiState.update { state -> state.copy(pendingTransmitConfirmation = null) }
                        deferred.complete(approved)
                    },
                ),
            )
        }
        return deferred.await()
    }

    private fun updateAssistant(
        assistantId: String,
        transform: (ChatItem.AssistantMessage) -> ChatItem.AssistantMessage,
    ) {
        _uiState.update { state ->
            state.copy(
                chatItems = state.chatItems.map { item ->
                    if (item is ChatItem.AssistantMessage && item.id == assistantId) {
                        transform(item)
                    } else {
                        item
                    }
                },
            )
        }
    }

    private fun insertToolCardBeforeAssistant(assistantId: String, card: ChatItem.ToolCard) {
        _uiState.update { state ->
            val mutable = state.chatItems.toMutableList()
            val idx = mutable.indexOfFirst { it.id == assistantId }
            if (idx >= 0) {
                mutable.add(idx, card)
            } else {
                mutable.add(card)
            }
            state.copy(chatItems = mutable)
        }
    }

    private fun summarizeToolResult(
        toolName: String,
        ok: Boolean,
        errorCode: String?,
        resultJson: String,
    ): String {
        if (!ok) return "Error: ${errorCode ?: "failed"}"
        return runCatching {
            val root = JSONObject(resultJson)
            val data = root.optJSONObject("data") ?: return@runCatching "OK"
            when (toolName) {
                "get_compass_heading" ->
                    "${data.optInt("heading_deg")}° ${data.optString("cardinal")}"
                "get_device_telemetry" ->
                    "Sats ${data.optInt("sats_used")}/${data.optInt("sats_view")} • ${data.optInt("battery_pct")}%"
                "query_offline_map" -> {
                    val count = data.optJSONArray("results")?.length() ?: 0
                    "$count result${if (count == 1) "" else "s"}"
                }
                "record_waypoint" ->
                    "Saved ${data.optString("name", "WP")}"
                "search_manuals" -> {
                    val count = data.optJSONArray("citations")?.length() ?: 0
                    "$count citation${if (count == 1) "" else "s"}"
                }
                "scan_local_rf_osint" -> {
                    val count = data.optInt("count", 0)
                    "$count emitter${if (count == 1) "" else "s"}"
                }
                "get_sun_times" ->
                    "Rise ${data.optString("sunrise_local", "--")} / Set ${data.optString("sunset_local", "--")}"
                else -> "OK"
            }
        }.getOrDefault("OK")
    }

    private fun parseCitations(resultJson: String): List<RagCitation> {
        return runCatching {
            val root = JSONObject(resultJson)
            val arr = root.optJSONObject("data")?.optJSONArray("citations") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        RagCitation(
                            source = obj.optString("source", "Vault"),
                            section = obj.optString("section", ""),
                            page = obj.optInt("page", 0),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun needsVaultVerificationTag(text: String, citations: List<RagCitation>): Boolean {
        if (citations.isNotEmpty() || text.isBlank()) return false
        val lower = text.lowercase()
        val sensitiveTerms = listOf(
            "wound", "bleed", "tourniquet", "burn", "hypothermia",
            "plant", "berry", "mushroom", "edible", "forag", "boil", "bleach", "dosage",
        )
        return sensitiveTerms.any { it in lower }
    }

    private fun registerAmbientLightIfAvailable() {
        lightSensor?.let { sensor ->
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_LIGHT) {
            val lux = event.values.firstOrNull() ?: return
            if (lux < 5f && !_uiState.value.nightRedMode && !lowLightPromptShown) {
                lowLightPromptShown = true
                _uiState.update { it.copy(suggestNightRedLowLight = true) }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onCleared() {
        super.onCleared()
        gnssObserverJob?.cancel()
        poiQueryJob?.cancel()
        routeJob?.cancel()
        morseJob?.cancel()
        morseController.setTorchSafely(false)
        sensorManager?.unregisterListener(this)
        // Shutdown must run on application scope so viewModelScope cancellation does not abort close().
        appScope.launch {
            agent.shutdown()
        }
    }
}
