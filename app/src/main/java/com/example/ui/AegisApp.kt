package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.agent.InferenceBackend
import com.example.agent.LlmEngineState
import com.example.data.GemmaModelCatalog
import com.example.data.OfflineAreaRequest
import com.example.data.OfflineRegionSummary
import com.example.i18n.AegisLanguage
import com.example.mesh.MeshChannel
import com.example.mesh.HazardKind
import com.example.mesh.HazardSeverity
import com.example.mesh.SosEmergencyType
import com.example.ui.components.AegisBackdrop
import com.example.ui.components.FloatingNavDock
import com.example.ui.components.GlobalStatusStrip
import com.example.ui.components.ModeSelectorOverlay
import com.example.ui.components.StatusDetailBottomSheet
import com.example.ui.components.TacticalNavRail
import com.example.ui.screens.ActiveNavigationTarget
import com.example.ui.screens.CommandScreen
import com.example.ui.screens.FieldSettingsSheet
import com.example.ui.screens.IntelScreen
import com.example.ui.screens.IntelSubTab
import com.example.ui.screens.IntelUiState
import com.example.ui.screens.MeshScreen
import com.example.ui.screens.MeshUiState
import com.example.ui.screens.NavScreen
import com.example.ui.screens.NavUiState
import com.example.ui.screens.OfflineTileManagerSheet
import com.example.ui.screens.ProvisioningChecklistSheet
import com.example.ui.state.AegisCommandViewModel
import com.example.ui.state.AegisDestination
import com.example.ui.state.AegisShellState
import com.example.ui.state.AppOperatingMode
import com.example.ui.theme.AegisGradients
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme

@Composable
fun AegisApp(
    viewModel: AegisCommandViewModel,
    state: AegisShellState,
    onFinishAfterPanicWipe: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val navState by viewModel.navState.collectAsStateWithLifecycle()
    val meshState by viewModel.meshState.collectAsStateWithLifecycle()
    val intelState by viewModel.intelState.collectAsStateWithLifecycle()

    AegisShellContent(
        state = state,
        navState = navState,
        meshState = meshState,
        intelState = intelState,
        onNavigate = viewModel::setDestination,
        onOpenStatusSheet = viewModel::openStatusSheet,
        onToggleRfSilent = viewModel::toggleRfSilent,
        onToggleNightRed = viewModel::toggleNightRed,
        onDismissNightRedSuggestion = viewModel::dismissNightRedSuggestion,
        onDismissSafetyBanner = viewModel::dismissSafetyBanner,
        onSelectPowerProfile = viewModel::selectPowerProfile,
        onOpenProvisioning = { viewModel.setShowProvisioningChecklist(true) },
        onCloseProvisioning = { viewModel.setShowProvisioningChecklist(false) },
        onRefreshProvisioning = viewModel::refreshProvisioningAssets,
        onVerifySha256 = viewModel::verifyAssetSha256,
        onPickAssetUri = viewModel::importAssetFromUri,
        onStartModelDownload = viewModel::startModelDownload,
        onPauseModelDownload = viewModel::pauseModelDownload,
        onOpenSettings = { viewModel.setShowSettingsSheet(true) },
        onCloseSettings = { viewModel.setShowSettingsSheet(false) },
        onToggleImperialUnits = viewModel::toggleImperialUnits,
        onComposerChanged = viewModel::updateComposerText,
        onSubmitMessage = viewModel::submitCurrentComposer,
        onQuickChipClick = viewModel::sendQuickPrompt,
        onStopGeneration = viewModel::stopGeneration,
        onAttachImage = viewModel::attachImage,
        onVoiceTranscript = viewModel::appendVoiceTranscript,
        onVoiceListeningChanged = viewModel::setVoiceListening,
        onDockVisibilityChange = viewModel::setDockVisible,
        onToggleTrueMagnetic = viewModel::toggleTrueMagnetic,
        onCycleCoordinateFormat = viewModel::cycleCoordinateFormat,
        onToggleTrackRecording = viewModel::toggleTrackRecording,
        onStartBacktrack = viewModel::startBacktrack,
        onStopNavigation = viewModel::stopNavigation,
        onSelectNavCategory = viewModel::selectNavCategory,
        onSearchNavQueryChanged = viewModel::updateNavSearchQuery,
        onNavigateToTarget = viewModel::navigateToTarget,
        onDropWaypoint = viewModel::dropWaypoint,
        onAddCustomPoi = viewModel::addCustomPoi,
        onSetFollowUserLocation = viewModel::setMapFollowUserLocation,
        onToggleMapHeadingUp = viewModel::toggleMapHeadingUp,
        onOpenOfflineTiles = { viewModel.setShowOfflineTileManager(true) },
        onCloseOfflineTiles = { viewModel.setShowOfflineTileManager(false) },
        onRefreshOfflineTiles = viewModel::refreshOfflineRegions,
        onStartOfflineTileCache = viewModel::startOfflineAreaCache,
        onPauseOfflineRegion = viewModel::pauseOfflineRegion,
        onResumeOfflineRegion = viewModel::resumeOfflineRegion,
        onDeleteOfflineRegion = viewModel::deleteOfflineRegion,
        onVerifyOfflineRegion = viewModel::verifyOfflineRegion,
        onUpdateOfflineRegion = viewModel::updateOfflineRegion,
        onViewOfflineRegion = viewModel::viewOfflineRegionOnMap,
        onDismissTileCacheNotice = viewModel::dismissTileCacheNotice,
        onMapCameraCenterChanged = viewModel::updateMapCameraCenter,
        onLocationPermissionGranted = viewModel::refreshGnssObserver,
        onToggleRoutePickMode = viewModel::toggleRoutePickMode,
        onPickRoutePoint = viewModel::onMapRoutePointTapped,
        onSetRouteStart = viewModel::setRouteStart,
        onSetRouteEnd = viewModel::setRouteEnd,
        onClearWalkingRoute = viewModel::clearWalkingRoute,
        onCacheOsmRoads = viewModel::cacheOsmRoadsForArea,
        onSelectMeshChannel = viewModel::selectMeshChannel,
        onUpdateGroupPassphrase = viewModel::updateGroupPassphrase,
        onSelectDirectPeer = viewModel::selectDirectPeer,
        onToggleMeshIncludeLocation = viewModel::toggleMeshIncludeLocation,
        onMeshComposerChanged = viewModel::updateMeshComposer,
        onSendMeshMessage = viewModel::sendMeshChatMessage,
        onVerifyMeshPeer = viewModel::verifyMeshPeer,
        onRangeTestPeer = viewModel::sendRangeTestPing,
        onArmSos = viewModel::armSosBeacon,
        onCancelSos = viewModel::cancelSosBeacon,
        onSelectSosEmergencyType = viewModel::selectSosEmergencyType,
        onUpdateSosNote = viewModel::updateSosNote,
        onDismissSosAlert = viewModel::dismissDetectedSosAlert,
        onRefreshMeshPermissions = viewModel::refreshMeshPermissions,
        computeSasForPeer = viewModel::computeSasForPeer,
        onAddTrustedContactByInvite = viewModel::addTrustedContactByInvite,
        onRemoveTrustedContact = viewModel::removeTrustedContact,
        onToggleTrustedContactLocation = viewModel::toggleTrustedContactLocationShare,
        onStartTripSharing = viewModel::startTripSharing,
        onCheckInTripOk = viewModel::checkInTripOk,
        onEndTripSharing = viewModel::endTripSharing,
        onDispatchCircleAlert = viewModel::dispatchTrustedCircleAlert,
        onSendHazardReport = viewModel::sendHazardReport,
        onSendRescueTask = viewModel::sendRescueTask,
        onSelectIntelTab = viewModel::selectIntelTab,
        onTriggerRfScan = viewModel::triggerRfScan,
        onSetRfRetentionHours = viewModel::setRfRetentionHours,
        onClearRfHistory = viewModel::clearRfHistory,
        onReindexVault = viewModel::reindexVault,
        onVaultQueryChanged = viewModel::updateVaultSearchQuery,
        onDeleteManual = viewModel::deleteManualFile,
        onStartCheckIn = viewModel::startCheckInTimer,
        onConfirmCheckInOk = viewModel::confirmCheckInOk,
        onStrideChanged = viewModel::updateStrideMeters,
        onExportGpx = viewModel::exportGpxString,
        onImportGpx = viewModel::importGpxXml,
        onStartMorse = viewModel::startMorseBeacon,
        onStopMorse = viewModel::stopMorseBeacon,
        onToggleFlagSecure = viewModel::toggleFlagSecure,
        onConfigurePins = viewModel::configureLockPins,
        onClearPins = viewModel::clearLockPins,
        onExecutePanicWipe = { wipeAssets ->
            viewModel.executePanicWipe(wipeAssets, onFinishAfterPanicWipe)
        },
        onUnlockWithPin = viewModel::unlockWithPin,
        onSelectOperatingMode = viewModel::setAppOperatingMode,
        onReopenModeSelector = viewModel::reopenModeOnboarding,
        onSelectLanguage = viewModel::setAppLanguage,
        onToggleAiEnabled = viewModel::setAiUserEnabled,
        onSelectAiBackend = viewModel::setPreferredAiBackend,
        modifier = modifier,
    )
}

@Composable
fun AegisShellContent(
    state: AegisShellState,
    navState: NavUiState = NavUiState(telemetry = state.telemetry),
    meshState: MeshUiState = MeshUiState(),
    intelState: IntelUiState = IntelUiState(),
    onNavigate: (AegisDestination) -> Unit,
    onOpenStatusSheet: (com.example.ui.state.StatusSheetKind?) -> Unit,
    onToggleRfSilent: () -> Unit,
    onToggleNightRed: () -> Unit,
    onDismissNightRedSuggestion: () -> Unit,
    onDismissSafetyBanner: () -> Unit,
    onSelectPowerProfile: (com.example.ui.state.PowerProfile) -> Unit,
    onOpenProvisioning: () -> Unit,
    onCloseProvisioning: () -> Unit,
    onRefreshProvisioning: () -> Unit,
    onVerifySha256: (String) -> Unit,
    onPickAssetUri: (String, android.net.Uri) -> Unit,
    onStartModelDownload: (String, Boolean) -> Unit = { _, _ -> },
    onPauseModelDownload: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCloseSettings: () -> Unit = {},
    onToggleImperialUnits: () -> Unit = {},
    onComposerChanged: (String) -> Unit,
    onSubmitMessage: () -> Unit,
    onQuickChipClick: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onAttachImage: (ByteArray?) -> Unit,
    onVoiceTranscript: (String) -> Unit,
    onVoiceListeningChanged: (Boolean) -> Unit,
    onDockVisibilityChange: (Boolean) -> Unit,
    onToggleTrueMagnetic: () -> Unit = {},
    onCycleCoordinateFormat: () -> Unit = {},
    onToggleTrackRecording: () -> Unit = {},
    onStartBacktrack: () -> Unit = {},
    onStopNavigation: () -> Unit = {},
    onSelectNavCategory: (String?) -> Unit = {},
    onSearchNavQueryChanged: (String) -> Unit = {},
    onNavigateToTarget: (ActiveNavigationTarget) -> Unit = {},
    onDropWaypoint: (String, String?, Double, Double) -> Unit = { _, _, _, _ -> },
    onAddCustomPoi: (String, String, Double, Double, String?) -> Unit = { _, _, _, _, _ -> },
    onSetFollowUserLocation: (Boolean) -> Unit = {},
    onToggleMapHeadingUp: () -> Unit = {},
    onOpenOfflineTiles: () -> Unit = {},
    onCloseOfflineTiles: () -> Unit = {},
    onRefreshOfflineTiles: () -> Unit = {},
    onStartOfflineTileCache: (OfflineAreaRequest) -> Unit = {},
    onPauseOfflineRegion: (Long) -> Unit = {},
    onResumeOfflineRegion: (Long) -> Unit = {},
    onDeleteOfflineRegion: (Long) -> Unit = {},
    onVerifyOfflineRegion: (Long) -> Unit = {},
    onUpdateOfflineRegion: (Long) -> Unit = {},
    onViewOfflineRegion: (OfflineRegionSummary) -> Unit = {},
    onDismissTileCacheNotice: () -> Unit = {},
    onMapCameraCenterChanged: (Double, Double) -> Unit = { _, _ -> },
    onLocationPermissionGranted: () -> Unit = {},
    onToggleRoutePickMode: () -> Unit = {},
    onPickRoutePoint: (Double, Double) -> Unit = { _, _ -> },
    onSetRouteStart: (Double, Double, String?) -> Unit = { _, _, _ -> },
    onSetRouteEnd: (Double, Double, String?) -> Unit = { _, _, _ -> },
    onClearWalkingRoute: () -> Unit = {},
    onCacheOsmRoads: (Double, Double, Double) -> Unit = { _, _, _ -> },
    onSelectMeshChannel: (MeshChannel) -> Unit = {},
    onUpdateGroupPassphrase: (String) -> Unit = {},
    onSelectDirectPeer: (String?) -> Unit = {},
    onToggleMeshIncludeLocation: () -> Unit = {},
    onMeshComposerChanged: (String) -> Unit = {},
    onSendMeshMessage: () -> Unit = {},
    onVerifyMeshPeer: (String, Boolean) -> Unit = { _, _ -> },
    onRangeTestPeer: (String) -> Unit = {},
    onArmSos: (String) -> Unit = {},
    onCancelSos: () -> Unit = {},
    onSelectSosEmergencyType: (SosEmergencyType) -> Unit = {},
    onUpdateSosNote: (String) -> Unit = {},
    onDismissSosAlert: (String) -> Unit = {},
    onRefreshMeshPermissions: () -> Unit = {},
    computeSasForPeer: (String) -> String? = { null },
    onAddTrustedContactByInvite: (String, String?, String) -> Unit = { _, _, _ -> },
    onRemoveTrustedContact: (String) -> Unit = {},
    onToggleTrustedContactLocation: (String) -> Unit = {},
    onStartTripSharing: (String, Int, Int) -> Unit = { _, _, _ -> },
    onCheckInTripOk: () -> Unit = {},
    onEndTripSharing: () -> Unit = {},
    onDispatchCircleAlert: (String) -> Unit = {},
    onSendHazardReport: (HazardKind, HazardSeverity, String) -> Unit = { _, _, _ -> },
    onSendRescueTask: (String, String, String) -> Unit = { _, _, _ -> },
    onSelectIntelTab: (IntelSubTab) -> Unit = {},
    onTriggerRfScan: (List<String>) -> Unit = {},
    onSetRfRetentionHours: (Int) -> Unit = {},
    onClearRfHistory: () -> Unit = {},
    onReindexVault: () -> Unit = {},
    onVaultQueryChanged: (String) -> Unit = {},
    onDeleteManual: (String) -> Unit = {},
    onStartCheckIn: (Int) -> Unit = {},
    onConfirmCheckInOk: () -> Unit = {},
    onStrideChanged: (Float) -> Unit = {},
    onExportGpx: () -> String = { "" },
    onImportGpx: (String) -> Unit = {},
    onStartMorse: (String, Boolean) -> Unit = { _, _ -> },
    onStopMorse: () -> Unit = {},
    onToggleFlagSecure: () -> Unit = {},
    onConfigurePins: (String, String?) -> Unit = { _, _ -> },
    onClearPins: () -> Unit = {},
    onExecutePanicWipe: (Boolean) -> Unit = {},
    onUnlockWithPin: (String) -> Unit = {},
    onSelectOperatingMode: (AppOperatingMode) -> Unit = {},
    onReopenModeSelector: () -> Unit = {},
    onSelectLanguage: (AegisLanguage) -> Unit = {},
    onToggleAiEnabled: (Boolean) -> Unit = {},
    onSelectAiBackend: (InferenceBackend?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        val useSideRail = maxWidth >= 680.dp
        val bottomDockVisible = !useSideRail && state.dockVisible

        AegisBackdrop(
            operatingMode = state.appOperatingMode,
            isSosArmed = state.isSosArmed,
        )

        Column(modifier = Modifier.fillMaxSize()) {
            GlobalStatusStrip(
                state = state,
                onOpenSheet = { onOpenStatusSheet(it) },
                onToggleRfSilent = onToggleRfSilent,
                onOpenSettings = onOpenSettings,
                onToggleOperatingMode = {
                    val nextMode = if (state.appOperatingMode == AppOperatingMode.EVERYDAY) {
                        AppOperatingMode.FIELD
                    } else {
                        AppOperatingMode.EVERYDAY
                    }
                    onSelectOperatingMode(nextMode)
                },
            )

            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (useSideRail) {
                    TacticalNavRail(
                        currentDestination = state.currentDestination,
                        isSosArmed = state.isSosArmed,
                        onNavigate = onNavigate,
                        operatingMode = state.appOperatingMode,
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (state.currentDestination) {
                        AegisDestination.COMMAND -> CommandScreen(
                            state = state,
                            onOpenStatusSheet = { onOpenStatusSheet(it) },
                            onOpenProvisioning = onOpenProvisioning,
                            onEnableNightRed = onToggleNightRed,
                            onDismissNightRedSuggestion = onDismissNightRedSuggestion,
                            onDismissSafetyBanner = onDismissSafetyBanner,
                            onComposerChanged = onComposerChanged,
                            onSubmitMessage = onSubmitMessage,
                            onQuickChipClick = onQuickChipClick,
                            onStopGeneration = onStopGeneration,
                            onAttachImage = onAttachImage,
                            onVoiceTranscript = onVoiceTranscript,
                            onVoiceListeningChanged = onVoiceListeningChanged,
                            onDockVisibilityChange = onDockVisibilityChange,
                            dockVisible = bottomDockVisible,
                        )

                        AegisDestination.NAV -> NavScreen(
                            navState = navState,
                            nightRedMode = state.nightRedMode,
                            useImperialUnits = state.useImperialUnits,
                            dockVisible = bottomDockVisible,
                            onBackToCommand = { onNavigate(AegisDestination.COMMAND) },
                            onToggleTrueMagnetic = onToggleTrueMagnetic,
                            onCycleCoordinateFormat = onCycleCoordinateFormat,
                            onToggleTrackRecording = onToggleTrackRecording,
                            onStartBacktrack = onStartBacktrack,
                            onStopNavigation = onStopNavigation,
                            onSelectCategory = onSelectNavCategory,
                            onSearchQueryChanged = onSearchNavQueryChanged,
                            onNavigateToTarget = onNavigateToTarget,
                            onDropWaypoint = onDropWaypoint,
                            onOpenProvisioning = onOpenProvisioning,
                            onAddCustomPoi = onAddCustomPoi,
                            onSetFollowUserLocation = onSetFollowUserLocation,
                            onToggleMapHeadingUp = onToggleMapHeadingUp,
                            onOpenOfflineTiles = onOpenOfflineTiles,
                            onMapCameraCenterChanged = onMapCameraCenterChanged,
                            onLocationPermissionGranted = onLocationPermissionGranted,
                            onToggleRoutePickMode = onToggleRoutePickMode,
                            onPickRoutePoint = onPickRoutePoint,
                            onSetRouteStart = onSetRouteStart,
                            onSetRouteEnd = onSetRouteEnd,
                            onClearWalkingRoute = onClearWalkingRoute,
                            onExportGpx = onExportGpx,
                            onImportGpx = onImportGpx,
                        )

                        AegisDestination.MESH -> MeshScreen(
                            meshState = meshState,
                            isRfSilent = state.isRfSilent,
                            dockVisible = bottomDockVisible,
                            emergencyDialAvailable = state.emergencyDialAvailable,
                            onBackToCommand = { onNavigate(AegisDestination.COMMAND) },
                            onSelectChannel = onSelectMeshChannel,
                            onUpdateGroupPassphrase = onUpdateGroupPassphrase,
                            onSelectDirectPeer = onSelectDirectPeer,
                            onToggleIncludeLocation = onToggleMeshIncludeLocation,
                            onComposerChanged = onMeshComposerChanged,
                            onSendMessage = onSendMeshMessage,
                            onVerifyPeer = onVerifyMeshPeer,
                            onRangeTestPeer = onRangeTestPeer,
                            onArmSos = onArmSos,
                            onCancelSos = onCancelSos,
                            onSelectSosEmergencyType = onSelectSosEmergencyType,
                            onUpdateSosNote = onUpdateSosNote,
                            onDismissSosAlert = onDismissSosAlert,
                            onPermissionsUpdated = onRefreshMeshPermissions,
                            computeSasForPeer = computeSasForPeer,
                            onAddTrustedContactByInvite = onAddTrustedContactByInvite,
                            onRemoveTrustedContact = onRemoveTrustedContact,
                            onToggleTrustedContactLocation = onToggleTrustedContactLocation,
                            onStartTripSharing = onStartTripSharing,
                            onCheckInTripOk = onCheckInTripOk,
                            onEndTripSharing = onEndTripSharing,
                            onDispatchCircleAlert = onDispatchCircleAlert,
                            onSendHazardReport = onSendHazardReport,
                            onSendRescueTask = onSendRescueTask,
                            initiallyExpandTrustedCircle = true,
                        )

                        AegisDestination.INTEL -> IntelScreen(
                            intelState = intelState,
                            isRfSilent = state.isRfSilent,
                            dockVisible = bottomDockVisible,
                            onBackToCommand = { onNavigate(AegisDestination.COMMAND) },
                            onSelectTab = onSelectIntelTab,
                            onTriggerRfScan = onTriggerRfScan,
                            onSetRfRetentionHours = onSetRfRetentionHours,
                            onClearRfHistory = onClearRfHistory,
                            onReindexVault = onReindexVault,
                            onVaultQueryChanged = onVaultQueryChanged,
                            onDeleteManual = onDeleteManual,
                            onOpenProvisioning = onOpenProvisioning,
                            onStartCheckIn = onStartCheckIn,
                            onConfirmCheckInOk = onConfirmCheckInOk,
                            onStrideChanged = onStrideChanged,
                            flagSecureEnabled = state.flagSecureEnabled,
                            hasLockPinConfigured = state.hasLockPinConfigured,
                            isDuressMode = state.isDuressMode,
                            onStartMorse = onStartMorse,
                            onStopMorse = onStopMorse,
                            onToggleFlagSecure = onToggleFlagSecure,
                            onConfigurePins = onConfigurePins,
                            onClearPins = onClearPins,
                            onExecutePanicWipe = onExecutePanicWipe,
                        )
                    }
                }
            }
        }

        if (!useSideRail) {
            FloatingNavDock(
                currentDestination = state.currentDestination,
                visible = state.dockVisible,
                isSosArmed = state.isSosArmed,
                onNavigate = onNavigate,
                operatingMode = state.appOperatingMode,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        state.activeToolStatusSheet?.let { kind ->
            StatusDetailBottomSheet(
                kind = kind,
                state = state,
                navState = navState,
                meshState = meshState,
                onDismiss = { onOpenStatusSheet(null) },
                onSelectPowerProfile = onSelectPowerProfile,
                onToggleNightRed = onToggleNightRed,
                onOpenProvisioning = onOpenProvisioning,
                onNavigateTo = onNavigate,
                onOpenSettings = onOpenSettings,
                onToggleAiEnabled = onToggleAiEnabled,
                onSelectAiBackend = onSelectAiBackend,
            )
        }

        if (state.showSettingsSheet) {
            FieldSettingsSheet(
                state = state,
                coordinateFormat = navState.coordinateFormat,
                onBack = onCloseSettings,
                onToggleImperialUnits = onToggleImperialUnits,
                onCycleCoordinateFormat = onCycleCoordinateFormat,
                onToggleNightRed = onToggleNightRed,
                onSelectPowerProfile = onSelectPowerProfile,
                onOpenProvisioning = onOpenProvisioning,
                onToggleFlagSecure = onToggleFlagSecure,
                onConfigurePins = onConfigurePins,
                onClearPins = onClearPins,
                onExecutePanicWipe = onExecutePanicWipe,
                onSelectOperatingMode = onSelectOperatingMode,
                onReopenModeSelector = onReopenModeSelector,
                onSelectLanguage = onSelectLanguage,
                onToggleAiEnabled = onToggleAiEnabled,
            )
        }

        if (state.showProvisioningChecklist) {
            ProvisioningChecklistSheet(
                assets = state.provisioningAssets,
                isLoading = state.isLoadingAssets,
                onBack = onCloseProvisioning,
                onRefresh = onRefreshProvisioning,
                onVerifySha256 = onVerifySha256,
                onPickAssetUri = onPickAssetUri,
                downloadStatus = state.modelDownloadStatus,
                recommendedModel = GemmaModelCatalog.byId(state.recommendedModelId.orEmpty()),
                aiAvailable = state.deviceTier.llmSupported,
                isAiUserEnabled = state.isAiUserEnabled,
                thermalLabel = state.thermalLabel,
                compatibilitySummary = state.modelCompatibilitySummary,
                availableModelStorageBytes = state.availableModelStorageBytes,
                onStartModelDownload = onStartModelDownload,
                onPauseModelDownload = onPauseModelDownload,
                onToggleAiEnabled = onToggleAiEnabled,
            )
        }

        if (navState.showOfflineTileManager) {
            OfflineTileManagerSheet(
                regions = navState.cachedRegions,
                isOnline = navState.isMapNetworkOnline,
                noticeMessage = navState.tileCacheNotice,
                userLat = navState.telemetry.latitude,
                userLon = navState.telemetry.longitude,
                mapCenterLat = navState.mapCenterLat,
                mapCenterLon = navState.mapCenterLon,
                onBack = onCloseOfflineTiles,
                onRefresh = onRefreshOfflineTiles,
                onStartCache = onStartOfflineTileCache,
                onPauseRegion = onPauseOfflineRegion,
                onResumeRegion = onResumeOfflineRegion,
                onDeleteRegion = onDeleteOfflineRegion,
                onViewRegion = onViewOfflineRegion,
                onVerifyRegion = onVerifyOfflineRegion,
                onUpdateRegion = onUpdateOfflineRegion,
                onDismissNotice = onDismissTileCacheNotice,
                graphStats = navState.offlineGraphStats,
                onCacheRoads = onCacheOsmRoads,
            )
        }

        if (!state.hasCompletedModeOnboarding && !state.isLockedWithPin) {
            ModeSelectorOverlay(
                initialMode = state.appOperatingMode,
                onConfirmMode = onSelectOperatingMode,
            )
        }

        if (state.isLockedWithPin) {
            PinLockOverlay(
                errorMessage = state.pinUnlockError,
                onUnlock = onUnlockWithPin,
            )
        }
    }
}

@Composable
private fun PinLockOverlay(
    errorMessage: String?,
    onUnlock: (String) -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings
    var pinInput by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            }
            .padding(24.dp)
            .testTag("pin_lock_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        AegisBackdrop()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clip(AegisShapes.CardHero)
                .background(AegisGradients.elevatedCard(colors))
                .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(colors.primaryTint)
                    .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = strings.pinLockTitle,
                    tint = colors.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strings.pinLockKicker,
                    style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                    color = colors.primary,
                )
                Text(
                    text = strings.pinLockTitle,
                    style = type.heading,
                    color = colors.textPrimary,
                )
            }
            Text(
                text = strings.pinLockDesc,
                style = type.label,
                color = colors.textSecondary,
            )
            OutlinedTextField(
                value = pinInput,
                onValueChange = { next ->
                    if (next.length <= 12 && next.all { it.isDigit() }) {
                        pinInput = next
                    }
                },
                label = { Text(strings.pinLockLabel) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pin_lock_input"),
            )
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.error,
                    modifier = Modifier.testTag("pin_lock_error"),
                )
            }
            Button(
                onClick = { onUnlock(pinInput) },
                enabled = pinInput.length >= 4,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                ),
                shape = AegisShapes.Pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .testTag("pin_unlock_button"),
            ) {
                Text(
                    text = strings.pinUnlockButton,
                    style = type.body.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Preview(name = "AegisShell - Tactical Dark", showBackground = true)
@Composable
private fun PreviewAegisShellTactical() {
    AegisTheme {
        AegisShellContent(
            state = AegisShellState(
                llmState = LlmEngineState.Ready("model", InferenceBackend.GPU),
                batteryPct = 82,
            ),
            onNavigate = {},
            onOpenStatusSheet = {},
            onToggleRfSilent = {},
            onToggleNightRed = {},
            onDismissNightRedSuggestion = {},
            onDismissSafetyBanner = {},
            onSelectPowerProfile = {},
            onOpenProvisioning = {},
            onCloseProvisioning = {},
            onRefreshProvisioning = {},
            onVerifySha256 = {},
            onPickAssetUri = { _, _ -> },
            onComposerChanged = {},
            onSubmitMessage = {},
            onQuickChipClick = {},
            onStopGeneration = {},
            onAttachImage = {},
            onVoiceTranscript = {},
            onVoiceListeningChanged = {},
            onDockVisibilityChange = {},
        )
    }
}

@Preview(name = "AegisShell - Night Red", showBackground = true)
@Composable
private fun PreviewAegisShellNightRed() {
    AegisTheme(nightRedMode = true) {
        AegisShellContent(
            state = AegisShellState(
                nightRedMode = true,
                isRfSilent = true,
                batteryPct = 14,
            ),
            onNavigate = {},
            onOpenStatusSheet = {},
            onToggleRfSilent = {},
            onToggleNightRed = {},
            onDismissNightRedSuggestion = {},
            onDismissSafetyBanner = {},
            onSelectPowerProfile = {},
            onOpenProvisioning = {},
            onCloseProvisioning = {},
            onRefreshProvisioning = {},
            onVerifySha256 = {},
            onPickAssetUri = { _, _ -> },
            onComposerChanged = {},
            onSubmitMessage = {},
            onQuickChipClick = {},
            onStopGeneration = {},
            onAttachImage = {},
            onVoiceTranscript = {},
            onVoiceListeningChanged = {},
            onDockVisibilityChange = {},
        )
    }
}
