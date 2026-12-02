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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.FirstAidProtocolCard
import com.example.data.ManualSearchHit
import com.example.data.SurvivalProtocols
import com.example.data.VaultFileStatus
import com.example.data.VaultIndexProgress
import com.example.data.db.RfObservationEntity
import com.example.hal.CheckInTimerState
import com.example.hal.MorseEncoder
import com.example.hal.SolarTimesResult
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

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
    BackHandler { onBackToCommand() }

    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .padding(bottom = if (dockVisible) 88.dp else 8.dp)
            .testTag("intel_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Segmented Sub-Tab Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IntelSubTab.entries.forEach { tab ->
                val selected = intelState.selectedTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(if (selected) AegisShapes.MorphedActive else AegisShapes.Pill)
                        .background(if (selected) colors.primaryTint else colors.surfaceContainerLow)
                        .border(
                            AegisShapes.BorderWidth,
                            if (selected) colors.primary else colors.outlineSubtle,
                            if (selected) AegisShapes.MorphedActive else AegisShapes.Pill,
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 8.dp)
                        .testTag("intel_tab_${tab.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) colors.primary else colors.textPrimary,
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
                onToggleFlagSecure = onToggleFlagSecure,
                onConfigurePins = onConfigurePins,
                onClearPins = onClearPins,
                onExecutePanicWipe = onExecutePanicWipe,
                modifier = Modifier.weight(1f),
            )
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
        // Honest Platform Caveat & Legal Notice (§5.5)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.BentoTile)
                .background(colors.surfaceContainerLow)
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Security, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                Text(
                    text = "Situational Awareness Only — Tracking others' devices may be illegal.",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                )
            }
            Text(
                text = "BLE & Cell are receive-only. Wi-Fi startScan() sends probe requests (throttled 4/2min on Android 9+) and is blocked in RF-Silent mode.",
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
                Text("Clear", style = type.log, color = colors.error)
            }
        }

        if (intelState.isScanningRf) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = colors.primary,
                trackColor = colors.surfaceContainerHigh,
            )
        }

        intelState.rfScanMessage?.let { msg ->
            Text(text = msg, style = type.log, color = colors.warning)
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("rf_observations_list"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${obs.type.uppercase(Locale.US)} • ${obs.label ?: obs.identifier}",
                    style = type.body.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                Text(
                    text = "${obs.identifier} • ${obs.vendor ?: "Unknown OUI/Tower"}",
                    style = type.log,
                    color = colors.textSecondary,
                )
            }
            RssiSparklineCanvas(history = history, modifier = Modifier.size(width = 56.dp, height = 24.dp))
            Text(
                text = " ${obs.rssi} dBm",
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = if (obs.rssi >= -60) colors.primary else colors.secondary,
            )
        }
        if (hasAnomaly) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
        drawPath(path, color = colors.secondary, style = Stroke(width = 2.dp.toPx()))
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

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Controls Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onReindexVault,
                enabled = !intelState.vaultProgress.isIndexing,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_reindex_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" Index Manuals", style = type.log.copy(fontWeight = FontWeight.Bold))
            }
            Button(
                onClick = onOpenProvisioning,
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceContainerHigh, contentColor = colors.textPrimary),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("vault_open_provisioning_button"),
            ) {
                Text("Provision Assets", style = type.log.copy(fontWeight = FontWeight.Bold))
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
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHigh,
                )
            }
        }

        // Direct FTS5 Keyword Search Box (works without LLM!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(AegisShapes.Pill)
                .background(colors.surfaceContainerLow)
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (intelState.vaultSearchQuery.isEmpty()) {
                    Text("Keyword FTS5 search across offline manuals…", style = type.label, color = colors.textSecondary)
                }
                BasicTextField(
                    value = intelState.vaultSearchQuery,
                    onValueChange = onVaultQueryChanged,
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
                                .border(AegisShapes.BorderWidth, colors.secondary, AegisShapes.BentoTile)
                                .padding(10.dp),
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
                            .clip(AegisShapes.Pill)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (file.indexedChunkCount > 0) {
                                    Icon(Icons.Filled.Verified, contentDescription = "Indexed", tint = colors.secondary, modifier = Modifier.size(14.dp))
                                }
                                Text(file.fileName, style = type.body, color = colors.textPrimary)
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
    var expandedProtocolId by remember { mutableStateOf<String?>(null) }
    var morseText by remember { mutableStateOf("SOS") }
    var morseUseTorch by remember { mutableStateOf(true) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showPanicConfirmDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Check-In Dead-Man's Switch Timer (§6.9)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(
                        AegisShapes.BorderWidth,
                        if (intelState.checkInState is CheckInTimerState.GraceAlarm) colors.error else colors.outlineSubtle,
                        AegisShapes.BentoTile,
                    )
                    .padding(12.dp)
                    .testTag("checkin_timer_card"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Timer, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text("Check-In Dead-Man's Switch", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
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
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).testTag("checkin_ok_button"),
                        ) {
                            Text("I'M OK — DISARM TIMER")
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
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp),
                        ) {
                            Text("CANCEL SOS ESCALATION")
                        }
                    }
                    is CheckInTimerState.EscalationBlockedRfSilent -> {
                        Text(s.reason, style = type.log, color = colors.error)
                        Button(onClick = onConfirmCheckInOk) { Text("Acknowledge") }
                    }
                    CheckInTimerState.EscalatedToSos -> {
                        Text("Escalated to SOS Beacon!", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.error)
                        Button(onClick = onConfirmCheckInOk) { Text("Reset") }
                    }
                }
            }
        }

        // 2. Dead Reckoning Stride Calibration (§6.7)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(12.dp),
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

        // 3. Offline NOAA Solar Ephemeris Card (§6.10 & P2 Signal Mirror)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.WbSunny, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                    Text("Offline NOAA Solar & Signal Mirror Aid", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                }
                val s = intelState.solarTimes
                if (s == null) {
                    Text("Acquire GNSS fix for sunrise, sunset, civil twilight & sun azimuth.", style = type.log, color = colors.textSecondary)
                } else {
                    Text(
                        text = "Rise ${s.sunriseLocal ?: "--"} • Noon ${s.solarNoonLocal} • Set ${s.sunsetLocal ?: "--"} • Dusk ${s.civilTwilightEndLocal ?: "--"}",
                        style = type.log,
                        color = colors.primary,
                    )
                    Text(
                        text = "Current Sun Vector: Az ${s.sunAzimuthDeg.toInt()}° • El ${s.sunElevationDeg.toInt()}° (bisect angle between sun and target for mirror)",
                        style = type.log,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        // 4. Water / Food Ration Math (§6.16)
        item {
            val (waterL, kcal) = SurvivalProtocols.computeRations(headcount, days)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("72h+ Water & Ration Planner", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("People: $headcount", style = type.log, color = colors.textPrimary)
                    TextButton(onClick = { headcount = (headcount - 1).coerceAtLeast(1) }) { Text("-") }
                    TextButton(onClick = { headcount = (headcount + 1).coerceAtMost(50) }) { Text("+") }
                    Text("Days: $days", style = type.log, color = colors.textPrimary)
                    TextButton(onClick = { days = (days - 1).coerceAtLeast(1) }) { Text("-") }
                    TextButton(onClick = { days = (days + 1).coerceAtMost(30) }) { Text("+") }
                }
                Text(
                    text = "Minimum Baseline: %.0f L potable water • %,d kcal".format(Locale.US, waterL, kcal),
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.secondary,
                )
            }
        }

        // 4.5. Optical Morse Beacon (§6.14 - zero RF, works in RF-Silent)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(if (intelState.morseLightOn) colors.primary else colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .padding(12.dp)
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
                            style = type.body.copy(fontWeight = FontWeight.Bold),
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
                    Text("Use Rear Torch", style = type.log, color = if (intelState.morseLightOn) colors.onPrimary else colors.textPrimary)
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
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("morse_send_btn"),
                    ) {
                        Text(if (intelState.isSendingMorse) "Stop Pulse" else "Flash Morse")
                    }
                }
            }
        }

        // 5. Offline Static Triage / First-Aid Protocols (§6.15)
        items(SurvivalProtocols.cards, key = { it.id }) { card ->
            val expanded = expandedProtocolId == card.id
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                    .clickable { expandedProtocolId = if (expanded) null else card.id }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.LocalHospital, contentDescription = null, tint = colors.error, modifier = Modifier.size(16.dp))
                        Text(card.title, style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                    }
                    Text(card.urgency, style = type.log, color = colors.error)
                }
                if (expanded) {
                    card.steps.forEachIndexed { idx, step ->
                        Text("${idx + 1}. $step", style = type.label, color = colors.textPrimary)
                    }
                    Text(card.sourceTag, style = type.log, color = colors.textSecondary)
                }
            }
        }

        // 6. Security, Duress Vault & 3s Panic Wipe (§7.7)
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
            .clip(AegisShapes.BentoTile)
            .background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.error.copy(alpha = 0.6f), AegisShapes.BentoTile)
            .padding(12.dp)
            .testTag("security_hardening_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
            Text("Security, Decoy Vault & Panic Wipe", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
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
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("configure_pin_button"),
        ) {
            Text(
                text = if (hasLockPinConfigured) "Update / Clear App & Duress PIN" else "Configure App Lock & Duress PIN",
                style = type.log.copy(fontWeight = FontWeight.Bold),
            )
        }

        // 3.0s Press-and-Hold Panic Wipe trigger (§7.7)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(AegisShapes.Pill)
                .background(colors.errorTint)
                .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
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
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(AegisShapes.Pill)
            .background(if (enabled) colors.surfaceContainerHigh else colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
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
