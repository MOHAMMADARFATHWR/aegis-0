package com.example.ui

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import com.example.ui.state.StatusSheetKind
import com.example.ui.theme.AegisTheme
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
    fun `MainActivity launches and navigates across all 4 destinations without crashing`() {
        composeRule.waitForIdle()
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
}
