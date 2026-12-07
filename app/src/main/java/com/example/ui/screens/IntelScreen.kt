package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.FirstAidProtocolCard
import com.example.data.ManualSearchHit
import com.example.data.SurvivalProtocols
import com.example.data.VaultFileStatus
import com.example.data.VaultIndexProgress
import com.example.data.db.RfObservationEntity
import com.example.hal.CheckInTimerState
import com.example.hal.MorseEncoder
import com.example.hal.SolarTimesResult
import com.example.i18n.EmergencyInstructionGuard
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.theme.AegisGradients
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

enum class IntelSubTab(val label: String) {
    RF_SCANNER("RF Scanner"),
    VAULT("Survival Vault"),
    FIELD_TOOLS("Field Tools"),
}

data class IntelUiState(
    val selectedTab: IntelSubTab = IntelSubTab.RF_SCANNER,
    val isScanningRf: Boolean = false,
    val rfObservations: List<RfObservationEntity> = emptyList(),
    val rssiHistory: Map<String, List<Int>> = emptyMap(),
    val rfRetentionHours: Int = 24,
    val rfScanMessage: String? = null,
    val vaultFiles: List<VaultFileStatus> = emptyList(),
    val vaultProgress: VaultIndexProgress = VaultIndexProgress(),
    val vaultSearchQuery: String = "",
    val vaultSearchHits: List<ManualSearchHit> = emptyList(),
    val checkInState: CheckInTimerState = CheckInTimerState.Inactive,
    val checkInIntervalMin: Int = 30,
    val strideMeters: Float = 0.72f,
    val deadReckoningSteps: Int = 0,
    val deadReckoningDistanceM: Double = 0.0,
    val solarTimes: SolarTimesResult? = null,
    val isSendingMorse: Boolean = false,
    val morseLightOn: Boolean = false,
)

@Composable
fun IntelScreen(
    intelState: IntelUiState,
    isRfSilent: Boolean,
    dockVisible: Boolean,
    onBackToCommand: () -> Unit,
    onSelectTab: (IntelSubTab) -> Unit,
    onTriggerRfScan: (types: List<String>) -> Unit,
    onSetRfRetentionHours: (Int) -> Unit,
    onClearRfHistory: () -> Unit,
    onReindexVault: () -> Unit,
    onVaultQueryChanged: (String) -> Unit,
    onDeleteManual: (String) -> Unit,
    onOpenProvisioning: () -> Unit,
    onStartCheckIn: (Int) -> Unit,
    onConfirmCheckInOk: () -> Unit,
    onStrideChanged: (Float) -> Unit,
    flagSecureEnabled: Boolean = false,
    hasLockPinConfigured: Boolean = false,
    isDuressMode: Boolean = false,
    onStartMorse: (text: String, useTorch: Boolean) -> Unit = { _, _ -> },
    onStopMorse: () -> Unit = {},
    onToggleFlagSecure: () -> Unit = {},
    onConfigurePins: (normalPin: String, duressPin: String?) -> Unit = { _, _ -> },
    onClearPins: () -> Unit = {},
    onExecutePanicWipe: (wipeModelsAndMaps: Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var fullScreenMorseText by remember { mutableStateOf<String?>(null) }

    BackHandler {
        if (fullScreenMorseText != null) {
            onStopMorse()
            fullScreenMorseText = null
        } else {
            onBackToCommand()
        }
    }

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .padding(bottom = if (dockVisible) FloatingDockReservedHeight else 10.dp)
                .testTag("intel_screen"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Unified Obsidian Segmented Sub-Tab Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Capsule)
                    .background(AegisGradients.sectionCard(colors))
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IntelSubTab.entries.forEach { tab ->
                    val selected = intelState.selectedTab == tab
                    val localizedTabLabel = when (tab) {
                        IntelSubTab.RF_SCANNER -> strings.intelTabRfScanner
                        IntelSubTab.VAULT -> strings.intelTabVault
                        IntelSubTab.FIELD_TOOLS -> strings.intelTabFieldTools
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(AegisShapes.Capsule)
                            .background(if (selected) colors.primaryTint else Color.Transparent)
                            .then(
                                if (selected) Modifier.border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.55f), AegisShapes.Capsule)
                                else Modifier,
                            )
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 8.dp)
                            .testTag("intel_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = localizedTabLabel,
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) colors.primary else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            when (intelState.selectedTab) {
                IntelSubTab.RF_SCANNER -> RfScannerTabContent(
                    intelState = intelState,
                    isRfSilent = isRfSilent,
                    onTriggerRfScan = onTriggerRfScan,
                    onSetRfRetentionHours = onSetRfRetentionHours,
                    onClearRfHistory = onClearRfHistory,
                    modifier = Modifier.weight(1f),
                )

                IntelSubTab.VAULT -> SurvivalVaultTabContent(
                    intelState = intelState,
                    onReindexVault = onReindexVault,
                    onVaultQueryChanged = onVaultQueryChanged,
                    onDeleteManual = onDeleteManual,
                    onOpenProvisioning = onOpenProvisioning,
                    modifier = Modifier.weight(1f),
                )

                IntelSubTab.FIELD_TOOLS -> FieldToolsTabContent(
                    intelState = intelState,
                    isRfSilent = isRfSilent,
                    flagSecureEnabled = flagSecureEnabled,
                    hasLockPinConfigured = hasLockPinConfigured,
                    isDuressMode = isDuressMode,
                    onStartCheckIn = onStartCheckIn,
                    onConfirmCheckInOk = onConfirmCheckInOk,
                    onStrideChanged = onStrideChanged,
                    onStartMorse = onStartMorse,
                    onStopMorse = onStopMorse,
                    onLaunchFullScreenMorse = { text, useTorch ->
                        fullScreenMorseText = text
                        onStartMorse(text, useTorch)
                    },
                    onToggleFlagSecure = onToggleFlagSecure,
                    onConfigurePins = onConfigurePins,
                    onClearPins = onClearPins,
                    onExecutePanicWipe = onExecutePanicWipe,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Full-Screen Optical Morse Strobe Overlay
        fullScreenMorseText?.let { activeText ->
            FullScreenMorseOverlay(
                morseText = activeText,
                lightOn = intelState.morseLightOn,
                isTransmitting = intelState.isSendingMorse,
                onRestart = { onStartMorse(activeText, false) },
                onStopAndClose = {
                    onStopMorse()
                    fullScreenMorseText = null
                },
            )
        }
    }
}

@Composable
private fun FullScreenMorseOverlay(
    morseText: String,
    lightOn: Boolean,
    isTransmitting: Boolean,
    onRestart: () -> Unit,
    onStopAndClose: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val bgColor = if (lightOn) colors.primary else Color(0xFF000000)
    val fgColor = if (lightOn) colors.onPrimary else colors.textPrimary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .navigationBarsPadding()
            .padding(24.dp)
            .testTag("morse_fullscreen_overlay"),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(id = R.string.morse_fullscreen_title).uppercase(Locale.US),
                style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp),
                color = fgColor.copy(alpha = 0.85f),
            )
            Text(
                text = morseText.uppercase(Locale.US),
                style = type.display.copy(fontSize = 42.sp, fontWeight = FontWeight.Bold),
                color = fgColor,
            )
            Text(
                text = MorseEncoder.encodeToSymbols(morseText),
                style = type.telemetryMedium.copy(letterSpacing = 2.sp),
                color = fgColor.copy(alpha = 0.9f),
            )
            Text(
                text = if (isTransmitting) "OPTICAL PULSE ACTIVE (ZERO-RF)" else "SEQUENCE COMPLETE",
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = fgColor.copy(alpha = 0.8f),
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!isTransmitting) {
                Button(
                    onClick = onRestart,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                    shape = AegisShapes.Capsule,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 56.dp),
                ) {
                    Text("REPEAT PULSE", style = type.label.copy(fontWeight = FontWeight.Bold))
                }
            }
            Button(
                onClick = onStopAndClose,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.error,
                    contentColor = colors.onPrimary,
                ),
                shape = AegisShapes.Capsule,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 56.dp)
                    .testTag("morse_fullscreen_stop_btn"),
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  STOP BEACON", style = type.label.copy(fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun RfScannerTabContent(
    intelState: IntelUiState,
    isRfSilent: Boolean,
    onTriggerRfScan: (List<String>) -> Unit,
    onSetRfRetentionHours: (Int) -> Unit,
    onClearRfHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    val context = LocalContext.current
    var pendingScanTypes by remember { mutableStateOf<List<String>?>(null) }
    val rfPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        pendingScanTypes?.let { types ->
            pendingScanTypes = null
            onTriggerRfScan(types)
        }
    }

    fun launchWithPermissionCheck(types: List<String>) {
        val needed = buildList {
            if ("ble" in types && runCatching {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED
                }.getOrDefault(false)
            ) {
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (("cell" in types || "wifi" in types) && runCatching {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                }.getOrDefault(false)
            ) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        if (needed.isNotEmpty()) {
            pendingScanTypes = types
            rfPermissionLauncher.launch(needed.toTypedArray())
        } else {
            onTriggerRfScan(types)
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val strings = AegisTheme.strings
        // Honest Platform Caveat & Legal Notice
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.BentoTile)
                .background(AegisGradients.elevatedCard(colors))
                .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.BentoTile)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Security, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                Text(
                    text = strings.intelRfLegalTitle,
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                )
            }
            Text(
                text = strings.intelRfLegalDesc,
                style = type.log,
                color = colors.textSecondary,
            )
        }

        // Action Scan Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IntelActionChip(
                icon = Icons.Filled.BluetoothSearching,
                label = if (intelState.isScanningRf) "Scanning…" else "BLE Scan",
                enabled = !intelState.isScanningRf,
                testTag = "rf_scan_ble",
                onClick = { launchWithPermissionCheck(listOf("ble")) },
            )
            IntelActionChip(
                icon = Icons.Filled.CellTower,
                label = "Cell Towers",
                enabled = !intelState.isScanningRf,
                testTag = "rf_scan_cell",
                onClick = { launchWithPermissionCheck(listOf("cell")) },
            )
            IntelActionChip(
                icon = Icons.Filled.Wifi,
                label = if (isRfSilent) "Wi-Fi (RF-SILENT)" else "Wi-Fi",
                enabled = !isRfSilent && !intelState.isScanningRf,
                testTag = "rf_scan_wifi",
                onClick = { launchWithPermissionCheck(listOf("wifi")) },
            )
            IntelActionChip(
                icon = Icons.Filled.DeleteOutline,
                label = "Purge (${intelState.rfRetentionHours}h)",
                enabled = true,
                testTag = "rf_purge_btn",
                onClick = {
                    val next = when (intelState.rfRetentionHours) {
                        1 -> 24
                        24 -> 72
                        else -> 1
                    }
                    onSetRfRetentionHours(next)
                },
            )
            TextButton(onClick = onClearRfHistory, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Clear", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
            }
        }

        if (intelState.isScanningRf) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Capsule),
                color = colors.primary,
                trackColor = colors.surfaceContainerHigh,
            )
        }

        intelState.rfScanMessage?.let { msg ->
            Text(text = msg, style = type.log, color = colors.warning)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("rf_observations_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (intelState.rfObservations.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "No RF observations logged yet. Tap BLE Scan or Cell Towers to inspect local emitters against IEEE OUI & OpenCelliD tables.",
                            style = type.label,
                            color = colors.textSecondary,
                        )
                    }
                }
            } else {
                items(intelState.rfObservations, key = { "${it.type}_${it.identifier}" }) { obs ->
                    val hist = intelState.rssiHistory["${obs.type}:${obs.identifier}"] ?: listOf(obs.rssi)
                    RfObservationRow(obs = obs, history = hist)
                }
            }
        }
    }
}

@Composable
private fun RfObservationRow(
    obs: RfObservationEntity,
    history: List<Int>,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val hasAnomaly = !obs.anomalyReason.isNullOrBlank()
    val rssiTone = if (obs.rssi >= -60) colors.primary else colors.secondary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(if (hasAnomaly) colors.errorTint else colors.surfaceContainerLow)
            .border(
                AegisShapes.BorderWidth,
                if (hasAnomaly) colors.error else colors.outlineSubtle,
                AegisShapes.BentoTile,
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${obs.type.uppercase(Locale.US)} • ${obs.label ?: obs.identifier}",
                    style = type.body.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${obs.identifier} • ${obs.vendor ?: "Unknown OUI/Tower"}",
                    style = type.log,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RssiSparklineCanvas(history = history, modifier = Modifier.size(width = 52.dp, height = 24.dp))
            Box(
                modifier = Modifier
                    .clip(AegisShapes.Capsule)
                    .background(rssiTone.copy(alpha = 0.16f))
                    .border(AegisShapes.BorderWidth, rssiTone.copy(alpha = 0.45f), AegisShapes.Capsule)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "${obs.rssi} dBm",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = rssiTone,
                )
            }
        }
        if (hasAnomaly) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Warning, contentDescription = "Anomaly", tint = colors.error, modifier = Modifier.size(14.dp))
                Text(
                    text = "ANOMALY: ${obs.anomalyReason}",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.error,
                )
            }
        }
    }
}

@Composable
private fun RssiSparklineCanvas(history: List<Int>, modifier: Modifier = Modifier) {
    val colors = AegisTheme.colors
    Canvas(modifier = modifier) {
        if (history.size < 2) return@Canvas
        val path = Path()
        history.forEachIndexed { idx, rssi ->
            val x = (idx.toFloat() / (history.size - 1)) * size.width
            val norm = ((rssi.coerceIn(-105, -35) + 105) / 70f)
            val y = size.height - (norm * size.height)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = colors.secondary, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun SurvivalVaultTabContent(
    intelState: IntelUiState,
    onReindexVault: () -> Unit,
    onVaultQueryChanged: (String) -> Unit,
    onDeleteManual: (String) -> Unit,
    onOpenProvisioning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Controls Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onReindexVault,
                enabled = !intelState.vaultProgress.isIndexing,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                shape = AegisShapes.Capsule,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_reindex_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" Index Manuals", style = type.log.copy(fontWeight = FontWeight.Bold))
            }
            OutlinedButton(
                onClick = onOpenProvisioning,
                shape = AegisShapes.Capsule,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_open_provisioning_button"),
            ) {
                Text("Provision Assets", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
            }
        }

        if (intelState.vaultProgress.isIndexing) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Indexing ${intelState.vaultProgress.currentFile ?: "manuals"} (${intelState.vaultProgress.processedFiles}/${intelState.vaultProgress.totalFiles})…",
                    style = type.log,
                    color = colors.primary,
                )
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(AegisShapes.Capsule),
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHigh,
                )
            }
        }

        // Direct FTS5 Keyword Search Box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(AegisShapes.Capsule)
                .background(colors.surfaceElevated)
                .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.Capsule)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (intelState.vaultSearchQuery.isEmpty()) {
                    Text("Keyword FTS5 search across offline manuals…", style = type.label, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BasicTextField(
                    value = intelState.vaultSearchQuery,
                    onValueChange = onVaultQueryChanged,
                    singleLine = true,
                    textStyle = type.label.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth().testTag("vault_search_input"),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (intelState.vaultSearchQuery.isNotBlank()) {
                if (intelState.vaultSearchHits.isEmpty()) {
                    item {
                        Text(
                            text = "No manual snippets matched '${intelState.vaultSearchQuery}'.",
                            style = type.label,
                            color = colors.textSecondary,
                        )
                    }
                } else {
                    items(intelState.vaultSearchHits) { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(AegisShapes.BentoTile)
                                .background(colors.surfaceContainerLow)
                                .border(AegisShapes.BorderWidth, colors.secondary.copy(alpha = 0.6f), AegisShapes.BentoTile)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "[${hit.source} • ${hit.section} • p.${hit.page}]",
                                style = type.log.copy(fontWeight = FontWeight.Bold),
                                color = colors.secondary,
                            )
                            Text(hit.snippet, style = type.label, color = colors.textPrimary)
                        }
                    }
                }
            } else if (intelState.vaultFiles.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "Vault empty. Add .txt, .md, or .pdf survival manuals via Provision Assets or adb push, then tap Index Manuals.",
                            style = type.label,
                            color = colors.textSecondary,
                        )
                    }
                }
            } else {
                items(intelState.vaultFiles, key = { it.fileName }) { file ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (file.indexedChunkCount > 0) {
                                    Icon(Icons.Filled.Verified, contentDescription = "Indexed", tint = colors.secondary, modifier = Modifier.size(15.dp))
                                }
                                Text(file.fileName, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = "${file.sizeBytes / 1024} KB • ${file.indexedChunkCount} FTS5 chunks",
                                style = type.log,
                                color = colors.textSecondary,
                            )
                        }
                        IconButton(
                            onClick = { onDeleteManual(file.fileName) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete manual", tint = colors.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldToolsTabContent(
    intelState: IntelUiState,
    isRfSilent: Boolean,
    flagSecureEnabled: Boolean,
    hasLockPinConfigured: Boolean,
    isDuressMode: Boolean,
    onStartCheckIn: (Int) -> Unit,
    onConfirmCheckInOk: () -> Unit,
    onStrideChanged: (Float) -> Unit,
    onStartMorse: (text: String, useTorch: Boolean) -> Unit,
    onStopMorse: () -> Unit,
    onLaunchFullScreenMorse: (text: String, useTorch: Boolean) -> Unit,
    onToggleFlagSecure: () -> Unit,
    onConfigurePins: (normalPin: String, duressPin: String?) -> Unit,
    onClearPins: () -> Unit,
    onExecutePanicWipe: (wipeModelsAndMaps: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var headcount by remember { mutableIntStateOf(2) }
    var days by remember { mutableIntStateOf(3) }
    var activeProtocolCard by remember { mutableStateOf<FirstAidProtocolCard?>(null) }
    var morseText by remember { mutableStateOf("SOS") }
    var morseUseTorch by remember { mutableStateOf(true) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showPanicConfirmDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Check-In Dead-Man's Switch Timer
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.CardHero)
                    .background(
                        Brush.verticalGradient(
                            listOf(colors.surfaceElevated, colors.surfaceContainerLow),
                        ),
                    )
                    .border(
                        AegisShapes.BorderWidth,
                        if (intelState.checkInState is CheckInTimerState.GraceAlarm) colors.error else colors.outlineHighlight,
                        AegisShapes.CardHero,
                    )
                    .padding(14.dp)
                    .testTag("checkin_timer_card"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Timer, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text("Check-In Dead-Man's Switch", style = type.title, color = colors.textPrimary)
                }

                when (val s = intelState.checkInState) {
                    CheckInTimerState.Inactive -> {
                        Text(
                            text = "Auto-arms SOS beacon if unconfirmed at deadline (${if (isRfSilent) "SOS blocked while RF-Silent ON" else "with 15s alarm window"}).",
                            style = type.log,
                            color = colors.textSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 30, 60).forEach { mins ->
                                Button(
                                    onClick = { onStartCheckIn(mins) },
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceContainerHigh, contentColor = colors.textPrimary),
                                    shape = AegisShapes.Capsule,
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("${mins}m", style = type.log.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                    }
                    is CheckInTimerState.Armed -> {
                        val m = s.remainingSeconds / 60L
                        val sec = s.remainingSeconds % 60L
                        Text(
                            text = "ARMED • Next check-in due in %02d:%02d".format(Locale.US, m, sec),
                            style = type.telemetryMedium,
                            color = colors.primary,
                        )
                        Button(
                            onClick = onConfirmCheckInOk,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.onPrimary),
                            shape = AegisShapes.Capsule,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).testTag("checkin_ok_button"),
                        ) {
                            Text("I'M OK — DISARM TIMER", fontWeight = FontWeight.Bold)
                        }
                    }
                    is CheckInTimerState.GraceAlarm -> {
                        Text(
                            text = "CHECK-IN EXPIRED! SOS IN ${s.graceSecondsLeft}s",
                            style = type.body.copy(fontWeight = FontWeight.Bold),
                            color = colors.error,
                        )
                        Button(
                            onClick = onConfirmCheckInOk,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onPrimary),
                            shape = AegisShapes.Capsule,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                        ) {
                            Text("CANCEL SOS ESCALATION", fontWeight = FontWeight.Bold)
                        }
                    }
                    is CheckInTimerState.EscalationBlockedRfSilent -> {
                        Text(s.reason, style = type.log, color = colors.error)
                        Button(onClick = onConfirmCheckInOk, shape = AegisShapes.Capsule) { Text("Acknowledge") }
                    }
                    CheckInTimerState.EscalatedToSos -> {
                        Text("Escalated to SOS Beacon!", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.error)
                        Button(onClick = onConfirmCheckInOk, shape = AegisShapes.Capsule) { Text("Reset") }
                    }
                }
            }
        }

        // 2. Dead Reckoning Stride Calibration
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Dead Reckoning Stride: %.2f m • DR Session: %d steps (%.0f m)".format(
                        Locale.US,
                        intelState.strideMeters,
                        intelState.deadReckoningSteps,
                        intelState.deadReckoningDistanceM,
                    ),
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                Slider(
                    value = intelState.strideMeters,
                    onValueChange = onStrideChanged,
                    valueRange = 0.45f..1.10f,
                )
            }
        }

        // 3. Offline NOAA Solar Ephemeris + Horizon Arc Canvas
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.WbSunny, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text("Offline NOAA Solar & Signal Mirror", style = type.title, color = colors.textPrimary)
                }
                val s = intelState.solarTimes
                if (s == null) {
                    Text("Acquire GNSS fix for sunrise, sunset, civil twilight & sun azimuth.", style = type.log, color = colors.textSecondary)
                } else {
                    SolarHorizonArcCanvas(
                        elevationDeg = s.sunElevationDeg,
                        azimuthDeg = s.sunAzimuthDeg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Rise ${s.sunriseLocal ?: "--"}", style = type.log, color = colors.textSecondary)
                        Text("Noon ${s.solarNoonLocal}", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                        Text("Set ${s.sunsetLocal ?: "--"}", style = type.log, color = colors.textSecondary)
                    }
                    Text(
                        text = "Sun Vector: Az ${s.sunAzimuthDeg.toInt()}° • El ${s.sunElevationDeg.toInt()}° • Dusk ${s.civilTwilightEndLocal ?: "--"}",
                        style = type.log,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        // 4. Upgraded 72h+ Water & Ration Planner
        item {
            val (waterL, kcal) = SurvivalProtocols.computeRations(headcount, days)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("72h+ Water & Ration Planner", style = type.title, color = colors.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RationStepperPill(
                        label = "People",
                        value = headcount,
                        onDecrement = { headcount = (headcount - 1).coerceAtLeast(1) },
                        onIncrement = { headcount = (headcount + 1).coerceAtMost(50) },
                        modifier = Modifier.weight(1f),
                    )
                    RationStepperPill(
                        label = "Days",
                        value = days,
                        onDecrement = { days = (days - 1).coerceAtLeast(1) },
                        onIncrement = { days = (days + 1).coerceAtMost(30) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(AegisShapes.Pill)
                            .background(colors.secondaryTint)
                            .border(AegisShapes.BorderWidth, colors.secondary.copy(alpha = 0.45f), AegisShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text("POTABLE WATER", style = type.log, color = colors.secondary)
                        Text(
                            text = String.format(Locale.US, "%.0f L", waterL),
                            style = type.telemetryMedium,
                            color = colors.textPrimary,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(AegisShapes.Pill)
                            .background(colors.primaryTint)
                            .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.45f), AegisShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text("ENERGY BASELINE", style = type.log, color = colors.primary)
                        Text(
                            text = String.format(Locale.US, "%,d kcal", kcal),
                            style = type.telemetryMedium,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }

        // 4.5. Optical Morse Beacon + Full-Screen Strobe Trigger
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(if (intelState.morseLightOn) colors.primary else colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.BentoTile)
                    .padding(14.dp)
                    .testTag("morse_beacon_card"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            Icons.Filled.FlashlightOn,
                            contentDescription = null,
                            tint = if (intelState.morseLightOn) colors.onPrimary else colors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            "Optical Morse Sender (Zero-RF)",
                            style = type.title,
                            color = if (intelState.morseLightOn) colors.onPrimary else colors.textPrimary,
                        )
                    }
                    Text(
                        text = if (morseUseTorch) "Torch + Screen" else "Screen Only",
                        style = type.log,
                        color = if (intelState.morseLightOn) colors.onPrimary else colors.secondary,
                    )
                }
                OutlinedTextField(
                    value = morseText,
                    onValueChange = { morseText = it.take(32) },
                    label = { Text("Morse Text (e.g. SOS)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Pattern: ${MorseEncoder.encodeToSymbols(morseText)}",
                    style = type.log,
                    color = if (intelState.morseLightOn) colors.onPrimary else colors.primary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Rear Torch", style = type.log, color = if (intelState.morseLightOn) colors.onPrimary else colors.textPrimary)
                    Switch(checked = morseUseTorch, onCheckedChange = { morseUseTorch = it })
                    Button(
                        onClick = {
                            if (intelState.isSendingMorse) onStopMorse()
                            else if (morseText.isNotBlank()) onStartMorse(morseText, morseUseTorch)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (intelState.isSendingMorse) colors.error else colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                        shape = AegisShapes.Capsule,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("morse_send_btn"),
                    ) {
                        Text(if (intelState.isSendingMorse) "Stop Pulse" else "Flash Morse", fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = {
                        if (morseText.isNotBlank()) {
                            onLaunchFullScreenMorse(morseText, morseUseTorch)
                        }
                    },
                    shape = AegisShapes.Capsule,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("morse_fullscreen_btn"),
                ) {
                    Icon(Icons.Filled.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Launch Full-Screen Optical Strobe", style = type.log.copy(fontWeight = FontWeight.Bold))
                }
            }
        }

        // 5. Offline Static Triage / First-Aid Protocols (opens Interactive Protocol Sheet)
        item {
            Text(
                text = "OFFLINE TRIAGE & FIRST-AID PROTOCOLS",
                style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
            )
        }
        items(SurvivalProtocols.cards, key = { it.id }) { card ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .clickable { activeProtocolCard = card }
                    .padding(14.dp)
                    .testTag("triage_card_${card.id}"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.errorTint),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.LocalHospital, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(card.title, style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                        Text("${card.steps.size} interactive steps • ${card.sourceTag}", style = type.log, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(AegisShapes.Capsule)
                            .background(colors.errorTint)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(card.urgency, style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Open protocol", tint = colors.textSecondary)
                }
            }
        }

        // 6. Security, Duress Vault & 3s Panic Wipe
        item {
            SecurityHardeningCard(
                flagSecureEnabled = flagSecureEnabled,
                hasLockPinConfigured = hasLockPinConfigured,
                isDuressMode = isDuressMode,
                onToggleFlagSecure = onToggleFlagSecure,
                onOpenPinSetup = { showPinDialog = true },
                onRequestPanicConfirm = { showPanicConfirmDialog = true },
            )
        }
    }

    activeProtocolCard?.let { card ->
        TriageProtocolSheet(
            card = card,
            onDismiss = { activeProtocolCard = null },
        )
    }

    if (showPinDialog) {
        ConfigurePinDialog(
            hasLockPinConfigured = hasLockPinConfigured,
            onDismiss = { showPinDialog = false },
            onSave = { normalPin, duressPin ->
                onConfigurePins(normalPin, duressPin)
                showPinDialog = false
            },
            onClear = {
                onClearPins()
                showPinDialog = false
            },
        )
    }

    if (showPanicConfirmDialog) {
        PanicWipeConfirmDialog(
            onDismiss = { showPanicConfirmDialog = false },
            onConfirmWipe = { wipeAssets ->
                showPanicConfirmDialog = false
                onExecutePanicWipe(wipeAssets)
            },
        )
    }
}

@Composable
private fun SolarHorizonArcCanvas(
    elevationDeg: Double,
    azimuthDeg: Double,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    Canvas(modifier = modifier) {
        val padX = 16.dp.toPx()
        val horizonY = size.height - 14.dp.toPx()
        val arcWidth = (size.width - padX * 2f).coerceAtLeast(10f)
        val arcHeight = (horizonY - 10.dp.toPx()).coerceAtLeast(10f)

        // Horizon baseline
        drawLine(
            color = colors.outlineHighlight,
            start = Offset(padX, horizonY),
            end = Offset(size.width - padX, horizonY),
            strokeWidth = 1.2.dp.toPx(),
        )
        // Daylight semicircle arc
        drawArc(
            color = colors.primary.copy(alpha = 0.35f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(padX, horizonY - arcHeight),
            size = Size(arcWidth, arcHeight * 2f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )

        // Map azimuth (90° E -> 180° S -> 270° W) + elevation to sun dot along arc
        val normAz = ((azimuthDeg - 60.0) / 240.0).coerceIn(0.0, 1.0)
        val angleRad = Math.PI * (1.0 - normAz)
        val rx = arcWidth / 2f
        val ry = arcHeight
        val cx = padX + rx
        val isDay = elevationDeg > 0.0
        val sunX = cx + (rx * cos(angleRad)).toFloat()
        val sunY = if (isDay) {
            horizonY - (ry * sin(angleRad) * (elevationDeg / 90.0).coerceIn(0.15, 1.0)).toFloat()
        } else {
            horizonY + 6.dp.toPx()
        }

        val sunColor = if (isDay) colors.primary else colors.textSecondary
        drawCircle(color = sunColor.copy(alpha = 0.25f), radius = 11.dp.toPx(), center = Offset(sunX, sunY))
        drawCircle(color = sunColor, radius = 5.5.dp.toPx(), center = Offset(sunX, sunY))
    }
}

@Composable
private fun RationStepperPill(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Row(
        modifier = modifier
            .clip(AegisShapes.Capsule)
            .background(colors.surfaceContainerHigh)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onDecrement, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Remove, contentDescription = "Decrease $label", tint = colors.primary, modifier = Modifier.size(18.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = type.log, color = colors.textSecondary)
            Text("$value", style = type.telemetryMedium, color = colors.textPrimary)
        }
        IconButton(onClick = onIncrement, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Add, contentDescription = "Increase $label", tint = colors.primary, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TriageProtocolSheet(
    card: FirstAidProtocolCard,
    onDismiss: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val checkedSteps = remember(card.id) { mutableStateMapOf<Int, Boolean>() }
    val completedCount = card.steps.indices.count { checkedSteps[it] == true }
    val progress = if (card.steps.isEmpty()) 0f else completedCount / card.steps.size.toFloat()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.textPrimary,
        shape = AegisShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .testTag("triage_protocol_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val currentLanguage = AegisTheme.language
            val headerGuard = EmergencyInstructionGuard.resolveInstruction(
                instructionId = "${card.id}_protocol",
                canonicalEnglishText = card.title,
                targetLanguage = currentLanguage,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(id = R.string.triage_viewer_title).uppercase(Locale.US),
                        style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = colors.error,
                    )
                    Text(text = card.title, style = type.heading, color = colors.textPrimary)
                }
                Box(
                    modifier = Modifier
                        .clip(AegisShapes.Capsule)
                        .background(colors.errorTint)
                        .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Capsule)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(card.urgency, style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Pill)
                    .background(colors.warningTint)
                    .border(AegisShapes.BorderWidth, colors.warning.copy(alpha = 0.5f), AegisShapes.Pill)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("triage_review_guard_badge"),
            ) {
                Text(
                    text = "SAFETY REVIEW GUARD: ${headerGuard.reviewBadge}",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.warning,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Checklist Progress", style = type.log, color = colors.textSecondary)
                    Text("$completedCount / ${card.steps.size} done", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.secondary)
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().clip(AegisShapes.Capsule),
                    color = colors.secondary,
                    trackColor = colors.surfaceContainerHigh,
                )
            }

            card.steps.forEachIndexed { idx, step ->
                val done = checkedSteps[idx] == true
                val guardedStep = EmergencyInstructionGuard.resolveInstruction(
                    instructionId = "${card.id}_step_$idx",
                    canonicalEnglishText = step,
                    targetLanguage = currentLanguage,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clip(AegisShapes.BentoTile)
                        .background(if (done) colors.secondaryTint else colors.surfaceContainerHigh)
                        .border(
                            AegisShapes.BorderWidth,
                            if (done) colors.secondary else colors.outlineSubtle,
                            AegisShapes.BentoTile,
                        )
                        .clickable { checkedSteps[idx] = !done }
                        .padding(12.dp)
                        .testTag("triage_step_$idx"),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = if (done) "Step completed" else "Mark step complete",
                        tint = if (done) colors.secondary else colors.primary,
                        modifier = Modifier.padding(top = 2.dp).size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "STEP ${idx + 1}",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = if (done) colors.secondary else colors.primary,
                        )
                        Text(
                            text = guardedStep.text,
                            style = type.body,
                            color = colors.textPrimary,
                        )
                    }
                }
            }

            Text(text = "Reference: ${card.sourceTag}", style = type.log, color = colors.textSecondary)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { checkedSteps.clear() },
                    shape = AegisShapes.Capsule,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Reset Steps", style = type.log.copy(fontWeight = FontWeight.Bold))
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    shape = AegisShapes.Capsule,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Done", style = type.log.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
private fun SecurityHardeningCard(
    flagSecureEnabled: Boolean,
    hasLockPinConfigured: Boolean,
    isDuressMode: Boolean,
    onToggleFlagSecure: () -> Unit,
    onOpenPinSetup: () -> Unit,
    onRequestPanicConfirm: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.CardHero)
            .background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.error.copy(alpha = 0.55f), AegisShapes.CardHero)
            .padding(14.dp)
            .testTag("security_hardening_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
            Text("Security, Decoy Vault & Panic Wipe", style = type.title, color = colors.textPrimary)
        }

        if (isDuressMode) {
            Text(
                text = "Decoy View Active",
                style = type.log,
                color = colors.textSecondary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Screen Capture Shield (FLAG_SECURE)", style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                Text("Blocks screenshots & task-switcher thumbnails", style = type.log, color = colors.textSecondary)
            }
            Switch(
                checked = flagSecureEnabled,
                onCheckedChange = { onToggleFlagSecure() },
                modifier = Modifier.testTag("flag_secure_switch"),
            )
        }

        Button(
            onClick = onOpenPinSetup,
            colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceContainerHigh, contentColor = colors.textPrimary),
            shape = AegisShapes.Capsule,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("configure_pin_button"),
        ) {
            Text(
                text = if (hasLockPinConfigured) "Update / Clear App & Duress PIN" else "Configure App Lock & Duress PIN",
                style = type.log.copy(fontWeight = FontWeight.Bold),
            )
        }

        // 3.0s Press-and-Hold Panic Wipe trigger
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(AegisShapes.Capsule)
                .background(colors.errorTint)
                .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Capsule)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        isHolding = true
                        holdProgress = 0f
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val holdJob = scope.launch {
                            val steps = 30
                            for (s in 1..steps) {
                                delay(100L)
                                holdProgress = s / steps.toFloat()
                                if (s % 10 == 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            isHolding = false
                            holdProgress = 0f
                            onRequestPanicConfirm()
                        }
                        waitForUpOrCancellation()
                        holdJob.cancel()
                        isHolding = false
                        holdProgress = 0f
                    }
                }
                .testTag("panic_wipe_hold_button"),
            contentAlignment = Alignment.Center,
        ) {
            if (isHolding && holdProgress > 0f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(colors.error.copy(alpha = 0.2f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(holdProgress)
                            .background(colors.error.copy(alpha = 0.45f)),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = colors.error, modifier = Modifier.size(20.dp))
                Text(
                    text = if (isHolding) "HOLDING FOR PANIC WIPE…" else "HOLD 3s FOR PANIC WIPE",
                    style = type.label.copy(fontWeight = FontWeight.Bold),
                    color = colors.error,
                )
            }
        }
    }
}

@Composable
private fun ConfigurePinDialog(
    hasLockPinConfigured: Boolean,
    onDismiss: () -> Unit,
    onSave: (normalPin: String, duressPin: String?) -> Unit,
    onClear: () -> Unit,
) {
    var normalPin by remember { mutableStateOf("") }
    var duressPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App Lock & Duress PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Normal PIN unlocks all data. Duress PIN unlocks an empty decoy vault (must differ from Normal PIN).",
                    style = AegisTheme.typography.log,
                )
                OutlinedTextField(
                    value = normalPin,
                    onValueChange = { normalPin = it.take(12) },
                    label = { Text("Normal PIN (4–12 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = duressPin,
                    onValueChange = { duressPin = it.take(12) },
                    label = { Text("Duress PIN (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
                errorMsg?.let { Text(it, color = AegisTheme.colors.error, style = AegisTheme.typography.log) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val n = normalPin.trim()
                    val d = duressPin.trim().takeIf { it.isNotEmpty() }
                    when {
                        n.length < 4 -> errorMsg = "Normal PIN must be at least 4 characters."
                        d != null && d.length < 4 -> errorMsg = "Duress PIN must be at least 4 characters."
                        d != null && d == n -> errorMsg = "Duress PIN must differ from Normal PIN."
                        else -> onSave(n, d)
                    }
                },
            ) { Text("Save PIN") }
        },
        dismissButton = {
            Row {
                if (hasLockPinConfigured) {
                    TextButton(onClick = onClear) { Text("Disable Lock", color = AegisTheme.colors.error) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun PanicWipeConfirmDialog(
    onDismiss: () -> Unit,
    onConfirmWipe: (wipeModelsAndMaps: Boolean) -> Unit,
) {
    var wipeModels by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm Panic Wipe", color = AegisTheme.colors.error) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Irreversibly destroys encrypted DB, Keystore key, mesh identity keys, check-in/SOS state, and logs, then closes AEGIS-0.",
                    style = AegisTheme.typography.label,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clickable { wipeModels = !wipeModels },
                ) {
                    Checkbox(checked = wipeModels, onCheckedChange = { wipeModels = it })
                    Text("Also delete provisioned LLM models & map packs", style = AegisTheme.typography.log)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirmWipe(wipeModels) }) {
                Text("WIPE NOW", color = AegisTheme.colors.error, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun IntelActionChip(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(AegisShapes.Capsule)
            .background(if (enabled) colors.surfaceContainerHigh else colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, if (enabled) colors.outlineHighlight else colors.outlineSubtle, AegisShapes.Capsule)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) colors.primary else colors.textSecondary, modifier = Modifier.size(16.dp))
        Text(label, style = type.log.copy(fontWeight = FontWeight.Bold), color = if (enabled) colors.textPrimary else colors.textSecondary)
    }
}

@Preview(name = "Intel - RF Scanner Anomaly", showBackground = true)
@Composable
private fun PreviewIntelRf() {
    AegisTheme {
        IntelScreen(
            intelState = IntelUiState(
                selectedTab = IntelSubTab.RF_SCANNER,
                rfObservations = listOf(
                    RfObservationEntity(1, "cell", "404-45-1024-8812", "LTE", "Unknown Tower", -56, "New strong unknown cell tower (-56 dBm, absent from local OpenCelliD DB)", 0L, 0L),
                    RfObservationEntity(2, "ble", "A4:C1:38:11:22:33", "SensorTag", "Texas Instruments", -74, null, 0L, 0L),
                ),
            ),
            isRfSilent = false,
            dockVisible = true,
            onBackToCommand = {},
            onSelectTab = {},
            onTriggerRfScan = {},
            onSetRfRetentionHours = {},
            onClearRfHistory = {},
            onReindexVault = {},
            onVaultQueryChanged = {},
            onDeleteManual = {},
            onOpenProvisioning = {},
            onStartCheckIn = {},
            onConfirmCheckInOk = {},
            onStrideChanged = {},
        )
    }
}

@Preview(name = "Intel - Vault Night Red", showBackground = true)
@Composable
private fun PreviewIntelVaultNightRed() {
    AegisTheme(nightRedMode = true) {
        IntelScreen(
            intelState = IntelUiState(
                selectedTab = IntelSubTab.VAULT,
                vaultProgress = VaultIndexProgress(isIndexing = true, currentFile = "FM_21_76.txt", processedFiles = 1, totalFiles = 2),
            ),
            isRfSilent = true,
            dockVisible = true,
            onBackToCommand = {},
            onSelectTab = {},
            onTriggerRfScan = {},
            onSetRfRetentionHours = {},
            onClearRfHistory = {},
            onReindexVault = {},
            onVaultQueryChanged = {},
            onDeleteManual = {},
            onOpenProvisioning = {},
            onStartCheckIn = {},
            onConfirmCheckInOk = {},
            onStrideChanged = {},
        )
    }
}
