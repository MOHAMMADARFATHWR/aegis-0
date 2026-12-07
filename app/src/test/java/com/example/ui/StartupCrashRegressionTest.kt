package com.example.ui

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.MainActivity
import com.example.agent.DeviceCapabilityInspector
import com.example.mesh.MeshForegroundService
import com.example.ui.components.AegisBackdrop
import com.example.ui.components.CompassRingOverlay
import com.example.ui.components.OfflineVectorMapView
import org.junit.Assert.assertTrue
import com.example.ui.screens.IntelSubTab
import com.example.ui.screens.IntelUiState
import com.example.ui.screens.MeshUiState
import com.example.ui.screens.NavUiState
import com.example.ui.state.AegisDestination
import com.example.ui.state.AegisShellState
import com.example.ui.state.AppOperatingMode
import com.example.ui.state.StatusSheetKind
import com.example.ui.theme.AegisTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityStartupTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `MainActivity launches with ModeSelectorOverlay and navigates across all 4 destinations without crashing`() {
        composeRule.waitForIdle()
        // Dismiss first-launch ModeSelectorOverlay if visible
        runCatching {
            composeRule.onNodeWithTag("mode_confirm_button").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("nav_tab_nav").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_mesh").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_intel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_command").performClick()
        composeRule.waitForIdle()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupCrashRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `AegisBackdrop and CompassRingOverlay survive zero-size and NaN inputs`() {
        composeRule.setContent {
            AegisTheme {
                Box(modifier = Modifier.size(0.dp)) {
                    AegisBackdrop()
                    CompassRingOverlay(
                        headingDeg = Double.NaN,
                        trueNorth = true,
                        declinationDeg = null,
                        declinationUnknown = true,
                        calibrationNeeded = false,
                        onToggleTrueMagnetic = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `AegisShellContent renders COMMAND and INTEL without crashing`() {
        composeRule.setContent {
            AegisTheme {
                AegisShellContent(
                    state = AegisShellState(
                        currentDestination = AegisDestination.COMMAND,
                        showSettingsSheet = false,
                    ),
                    navState = NavUiState(),
                    meshState = MeshUiState(),
                    intelState = IntelUiState(selectedTab = IntelSubTab.FIELD_TOOLS),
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
        composeRule.waitForIdle()
    }

    @Test
    fun `AegisShellContent renders MESH, Settings and Status sheets in Night-Red without crashing`() {
        composeRule.setContent {
            AegisTheme(nightRedMode = true) {
                AegisShellContent(
                    state = AegisShellState(
                        currentDestination = AegisDestination.MESH,
                        nightRedMode = true,
                        showSettingsSheet = true,
                        activeToolStatusSheet = StatusSheetKind.entries.first(),
                    ),
                    navState = NavUiState(),
                    meshState = MeshUiState(),
                    intelState = IntelUiState(selectedTab = IntelSubTab.VAULT),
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
        composeRule.waitForIdle()
    }

    @Test
    fun `MeshForegroundService lifecycle actions never crash when keystore or BLE permissions are absent`() {
        val actions = listOf(
            MeshForegroundService.ACTION_SYNC_RF_STATE,
            MeshForegroundService.ACTION_ENABLE_RF_SILENT,
            MeshForegroundService.ACTION_STOP_SOS_BROADCAST,
            MeshForegroundService.ACTION_STOP,
        )
        actions.forEach { action ->
            val controller = Robolectric.buildService(
                MeshForegroundService::class.java,
                Intent(action),
            )
            controller.create().startCommand(0, 1).destroy()
        }
    }

    @Test
    fun `OfflineVectorMapView invokes fallback callback when native MapLibre runtime is unavailable`() {
        var unavailableTriggered = false
        composeRule.setContent {
            AegisTheme {
                OfflineVectorMapView(
                    styleJson = """{"version":8,"sources":{},"layers":[]}""",
                    nightRedMode = false,
                    userLat = 37.7749,
                    userLon = -122.4194,
                    waypoints = emptyList(),
                    trackPoints = emptyList(),
                    onMapUnavailable = { unavailableTriggered = true },
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(unavailableTriggered)
    }

    @Test
    fun `DeviceCapabilityInspector detects emulator environment safely`() {
        // Under Robolectric, Build properties default to robolectric/generic/unknown
        // and must never throw when inspected.
        DeviceCapabilityInspector.isEmulator()
    }

    @Test
    fun `First-launch ModeSelectorOverlay selects Everyday Mode and status pill switches modes cleanly`() {
        var confirmedMode: AppOperatingMode? = null
        composeRule.setContent {
            AegisTheme {
                AegisShellContent(
                    state = AegisShellState(
                        currentDestination = AegisDestination.COMMAND,
                        appOperatingMode = AppOperatingMode.FIELD,
                        hasCompletedModeOnboarding = false,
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
                    onSelectOperatingMode = { confirmedMode = it },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_card_everyday").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mode_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals(AppOperatingMode.EVERYDAY, confirmedMode)
    }

    @Test
    fun `OfflineTileManagerSheet supports country pack discovery, download, integrity verification and update`() {
        var startedRequest: com.example.data.OfflineAreaRequest? = null
        var verifiedRegionId: Long? = null
        var updatedRegionId: Long? = null

        val cachedPack = com.example.data.OfflineRegionSummary(
            regionId = 99L,
            name = "India — Bengaluru & Karnataka Core",
            centerLat = 12.9716,
            centerLon = 77.5946,
            radiusKm = 16.0,
            boundsNorth = 13.11,
            boundsSouth = 12.83,
            boundsEast = 77.74,
            boundsWest = 77.45,
            minZoom = 10.0,
            maxZoom = 15.0,
            completedResources = 640L,
            requiredResources = 640L,
            completedBytes = 14_080_000L,
            status = com.example.data.OfflineCacheStatus.COMPLETE,
            catalogId = "in_ka_bengaluru",
            countryIso = "IN",
            packVersion = com.example.data.OfflineRegionCatalog.CURRENT_PACK_VERSION - 1,
            integrityVerified = true,
            integrityDigest = "8F3A19C2",
        )

        composeRule.setContent {
            AegisTheme {
                com.example.ui.screens.OfflineTileManagerSheet(
                    regions = listOf(cachedPack),
                    isOnline = true,
                    noticeMessage = "Pack verified: India — Bengaluru & Karnataka Core (640/640 resources • SHA-256 8F3A19C2)",
                    userLat = 37.7749,
                    userLon = -122.4194,
                    mapCenterLat = 37.7749,
                    mapCenterLon = -122.4194,
                    onBack = {},
                    onRefresh = {},
                    onStartCache = { startedRequest = it },
                    onPauseRegion = {},
                    onResumeRegion = {},
                    onDeleteRegion = {},
                    onViewRegion = {},
                    onVerifyRegion = { verifiedRegionId = it },
                    onUpdateRegion = { updatedRegionId = it },
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Trigger download from GPS nearest suggested pack (San Francisco Bay Area)
        composeRule.onNodeWithTag("offline_catalog_nearest_download_button").performClick()
        composeRule.waitForIdle()
        assertEquals("us_ca_bay_area", startedRequest?.catalogId)
        assertEquals("US", startedRequest?.countryIso)

        // 2. Filter catalog to South Asia where our cached outdated pack lives, scroll to row, and trigger update
        composeRule.onNodeWithTag("offline_catalog_continent_south_asia").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("offline_tiles_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("offline_catalog_pack_in_ka_bengaluru"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("offline_catalog_update_in_ka_bengaluru").performClick()
        composeRule.waitForIdle()
        assertEquals(99L, updatedRegionId)

        // 3. Scroll LazyColumn to the cached region card and trigger integrity verification
        composeRule.onNodeWithTag("offline_tiles_lazy_column")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("offline_region_card_99"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("offline_region_verify_99").performClick()
        composeRule.waitForIdle()
        assertEquals(99L, verifiedRegionId)
    }

    @Test
    fun `TrustedCircleTripCard supports contact invitation, trip sharing, check-in and honest receipt badges`() {
        var startedTripTriple: Triple<String, Int, Int>? = null
        var dispatchedAlertNote: String? = null
        var toggledLocationPeerId: String? = null

        val contactQueued = com.example.mesh.TrustedContact(
            peerIdHex = "0123456789abcdef",
            displayName = "Ravi Family",
            roleLabel = "Family",
            ed25519PubHex = "a".repeat(64),
            x25519PubHex = "b".repeat(64),
            sasVerified = true,
            shareTripLocation = true,
            lastAlertStatus = com.example.mesh.AlertReceiptStatus.QUEUED_OFFLINE,
        )

        composeRule.setContent {
            AegisTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                ) {
                    com.example.ui.components.TrustedCircleTripCard(
                        contacts = listOf(contactQueued),
                        tripSession = com.example.mesh.TripSafetySession(isActive = false),
                        checkInState = com.example.hal.CheckInTimerState.Inactive,
                        localInviteUri = "aegis0://invite?id=fedcba9876543210&ed=${"c".repeat(64)}&x=${"d".repeat(64)}&name=AEGIS",
                        isRfSilent = false,
                        initiallyExpanded = true,
                        onAddContactByInvite = { _, _, _ -> },
                        onRemoveContact = {},
                        onToggleContactLocationShare = { toggledLocationPeerId = it },
                        onStartTripSharing = { dest, eta, checkIn ->
                            startedTripTriple = Triple(dest, eta, checkIn)
                        },
                        onCheckInTripOk = {},
                        onEndTripSharing = {},
                        onDispatchCircleAlert = { dispatchedAlertNote = it },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Verify honest receipt badge is rendered for queued offline contact
        composeRule.onNodeWithTag("trusted_circle_receipt_0123456789abcdef").assertExists()

        // 2. Toggle per-contact location sharing permission
        composeRule.onNodeWithTag("trusted_circle_toggle_loc_0123456789abcdef")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("0123456789abcdef", toggledLocationPeerId)

        // 3. Start Trip Sharing & Check-In Timer
        composeRule.onNodeWithTag("trip_eta_chip_120").performScrollTo().performClick()
        composeRule.onNodeWithTag("trip_checkin_chip_15").performScrollTo().performClick()
        composeRule.onNodeWithTag("trip_start_sharing_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(Triple("Home / Basecamp", 120, 15), startedTripTriple)

        // 4. Trigger Trusted Circle Emergency Alert
        composeRule.onNodeWithTag("trusted_circle_send_alert_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(dispatchedAlertNote?.contains("URGENT") == true)
    }

    @Test
    fun `FieldSettingsSheet runtime language selector switches across languages and AegisTheme applies RTL for Arabic`() {
        var selectedLanguage = com.example.i18n.AegisLanguage.EN
        var observedLayoutDirection: androidx.compose.ui.unit.LayoutDirection? = null

        composeRule.setContent {
            AegisTheme(appLanguage = com.example.i18n.AegisLanguage.AR) {
                observedLayoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
                com.example.ui.screens.FieldSettingsSheet(
                    state = AegisShellState(
                        appLanguage = com.example.i18n.AegisLanguage.AR,
                        showSettingsSheet = true,
                    ),
                    coordinateFormat = com.example.hal.CoordinateFormat.DD,
                    onBack = {},
                    onToggleImperialUnits = {},
                    onCycleCoordinateFormat = {},
                    onToggleNightRed = {},
                    onSelectPowerProfile = {},
                    onOpenProvisioning = {},
                    onToggleFlagSecure = {},
                    onConfigurePins = { _, _ -> },
                    onClearPins = {},
                    onExecutePanicWipe = {},
                    onSelectLanguage = { selectedLanguage = it },
                )
            }
        }
        composeRule.waitForIdle()

        // Verify Arabic triggers RTL layout direction in AegisTheme
        assertEquals(androidx.compose.ui.unit.LayoutDirection.Rtl, observedLayoutDirection)

        // Open runtime language selector dialog from FieldSettingsSheet and select Kannada (kn)
        composeRule.onNodeWithTag("settings_language_selector_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_language_option_kn").performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.i18n.AegisLanguage.KN, selectedLanguage)
    }

    @Test
    fun `StatusDetailBottomSheet AI_ENGINE and ProvisioningChecklistSheet support AI enable toggle and CPU-GPU backend selector`() {
        var aiEnabled = true
        var selectedBackend: com.example.agent.InferenceBackend? = null

        composeRule.setContent {
            AegisTheme {
                com.example.ui.components.StatusDetailBottomSheet(
                    kind = StatusSheetKind.AI_ENGINE,
                    state = AegisShellState(
                        totalRamMb = 12_288L,
                        availableRamMb = 6_400L,
                        thermalLabel = "Nominal",
                        isAiUserEnabled = aiEnabled,
                        preferredBackendOverride = selectedBackend,
                        modelCompatibilitySummary = "Gemma 4 E4B • GPU delegate • LITERTLM header + SHA-256 verified",
                    ),
                    navState = NavUiState(),
                    meshState = MeshUiState(),
                    onDismiss = {},
                    onSelectPowerProfile = {},
                    onToggleNightRed = {},
                    onOpenProvisioning = {},
                    onNavigateTo = {},
                    onToggleAiEnabled = { aiEnabled = it },
                    onSelectAiBackend = { selectedBackend = it },
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Select Force CPU delegate chip
        composeRule.onNodeWithTag("ai_backend_chip_cpu").performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.agent.InferenceBackend.CPU, selectedBackend)

        // 2. Toggle On-Device AI off from the AI Engine status bottom sheet
        composeRule.onNodeWithTag("ai_sheet_enable_toggle").performClick()
        composeRule.waitForIdle()
        assertEquals(false, aiEnabled)
    }

    @Test
    fun `All 4 ForegroundServices handle Android 14-15 onTimeout cleanly and POWER_PROFILE sheet displays reliability telemetry`() {
        // 1. Verify onTimeout(startId, fgsType) executes safely across all 4 foreground services
        val meshService = Robolectric.buildService(MeshForegroundService::class.java).create().get()
        meshService.onTimeout(1, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)

        val gemmaService = Robolectric.buildService(com.example.data.GemmaDownloadService::class.java).create().get()
        gemmaService.onTimeout(2, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        val tileService = Robolectric.buildService(com.example.data.OfflineTileDownloadService::class.java).create().get()
        tileService.onTimeout(3, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        val vaultService = Robolectric.buildService(com.example.data.VaultIndexForegroundService::class.java).create().get()
        vaultService.onTimeout(4, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        // 2. Verify StatusDetailBottomSheet (POWER_PROFILE) renders GPS/BLE reliability summary and switches profiles
        var selectedProfile = com.example.ui.state.PowerProfile.NORMAL
        composeRule.setContent {
            AegisTheme {
                com.example.ui.components.StatusDetailBottomSheet(
                    kind = StatusSheetKind.POWER_PROFILE,
                    state = AegisShellState(
                        powerProfile = selectedProfile,
                        batteryPct = 28,
                        isSystemBatterySaver = true,
                        gpsSamplingSummary = "Balanced • 5s interval • 2m displacement",
                        bleDutyCycleSummary = "Conserve: 8s scan / 22s rest • 5s DTN relay (<=4 scans/30s)",
                        deviceCompatibilitySummary = "Mid-Range Tier B (6144 MB • Gemma E2B)",
                    ),
                    navState = NavUiState(),
                    meshState = MeshUiState(),
                    onDismiss = {},
                    onSelectPowerProfile = { selectedProfile = it },
                    onToggleNightRed = {},
                    onOpenProvisioning = {},
                    onNavigateTo = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("power_sheet_reliability_summary").assertExists()
        composeRule.onNodeWithTag("power_profile_survival").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.ui.state.PowerProfile.SURVIVAL, selectedProfile)

        // 3. Verify NearbySosBeaconManager bypasses unprovisioned Nearby Messages API (error 2802) in zero-cloud mode
        val appContext = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        org.junit.Assert.assertFalse(com.example.mesh.NearbySosBeaconManager.hasConfiguredNearbyMessagesApiKey(appContext))
        val beaconMgr = com.example.mesh.NearbySosBeaconManager.getInstance(appContext)
        beaconMgr.ensureSubscriptionsActive()

        // 4. Regression test: AegisCommandViewModel must initialize without NullPointerException when EVERYDAY mode is persisted
        val prefs = com.example.data.AndroidShellPreferences(appContext)
        prefs.setAppOperatingMode(AppOperatingMode.EVERYDAY)
        val everydayVm = com.example.ui.state.AegisCommandViewModel(appContext, prefs)
        assertEquals(AppOperatingMode.EVERYDAY, everydayVm.uiState.value.appOperatingMode)
        assertEquals(IntelSubTab.VAULT, everydayVm.intelState.value.selectedTab)
    }

    @Test
    fun `MeshScreen SCAN QR button decodes friend QR bitmap and verifies friend into Mesh and Trusted Circle`() {
        val friendQrUri = "aegis0://peer?id=0123456789abcdef&ed=${"a".repeat(64)}&x=${"b".repeat(64)}&name=Kiran-Mesh&role=Team"

        // 1. Verify end-to-end offline QR encode -> Bitmap -> AegisQrDecoder.decodeBitmap (both standard and Night-Red)
        val standardQrBitmap = com.example.ui.components.AegisQrDecoder.renderQrToBitmap(friendQrUri, sizePx = 420, nightRed = false)
        assertEquals(friendQrUri, com.example.ui.components.AegisQrDecoder.decodeBitmap(standardQrBitmap).getOrThrow())

        val nightRedQrBitmap = com.example.ui.components.AegisQrDecoder.renderQrToBitmap(friendQrUri, sizePx = 420, nightRed = true)
        assertEquals(friendQrUri, com.example.ui.components.AegisQrDecoder.decodeBitmap(nightRedQrBitmap).getOrThrow())

        // 2. Verify MeshScreen SCAN QR button opens PeerQrIdentitySheet on SCAN FRIEND QR tab and adds the friend
        var addedInviteTriple: Triple<String, String?, String>? = null
        composeRule.setContent {
            AegisTheme {
                com.example.ui.screens.MeshScreen(
                    meshState = MeshUiState(
                        localCallsign = "AEGIS-9F2A",
                        localQrPayload = "aegis0://peer?id=fedcba9876543210&ed=${"c".repeat(64)}&x=${"d".repeat(64)}",
                    ),
                    isRfSilent = false,
                    dockVisible = true,
                    emergencyDialAvailable = true,
                    onBackToCommand = {},
                    onSelectChannel = {},
                    onUpdateGroupPassphrase = {},
                    onSelectDirectPeer = {},
                    onToggleIncludeLocation = {},
                    onComposerChanged = {},
                    onSendMessage = {},
                    onVerifyPeer = { _, _ -> },
                    onRangeTestPeer = {},
                    onArmSos = {},
                    onCancelSos = {},
                    onPermissionsUpdated = {},
                    computeSasForPeer = { "482910" },
                    onAddTrustedContactByInvite = { uri, name, role ->
                        addedInviteTriple = Triple(uri, name, role)
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // Tap SCAN QR button next to QR ID on MeshScreen
        composeRule.onNodeWithTag("mesh_scan_qr_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("aegis_qr_scanner_panel").assertExists()

        // Enter/scan the decoded friend QR payload into the scanner panel
        composeRule.onNodeWithTag("qr_scanner_manual_uri_input")
            .performScrollTo()
            .performTextInput(friendQrUri)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("qr_scanner_detected_card").assertExists()
        composeRule.onNodeWithTag("qr_scanner_confirm_add_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(friendQrUri, addedInviteTriple?.first)
    }
}


