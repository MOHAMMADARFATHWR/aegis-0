package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.InferenceBackend
import com.example.agent.LlmEngineState
import com.example.agent.LlmFailureReason
import com.example.hal.CoordinateFormat
import com.example.hal.GeoMath
import com.example.ui.screens.MeshUiState
import com.example.ui.screens.NavUiState
import com.example.ui.state.AegisDestination
import com.example.ui.state.AegisShellState
import com.example.ui.state.AppOperatingMode
import com.example.ui.state.PowerProfile
import com.example.ui.state.StatusSheetKind
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import com.example.ui.theme.AegisGradients
import com.example.ui.theme.AegisMotion
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.AegisUnitFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GlobalStatusStrip(
    state: AegisShellState,
    onOpenSheet: (StatusSheetKind) -> Unit,
    onToggleRfSilent: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onToggleOperatingMode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings
    val reducedMotion = AegisTheme.reducedMotion

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(AegisGradients.statusStrip(colors, state.isRfSilent))
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AnimatedVisibility(visible = state.isRfSilent) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.Capsule)
                    .background(colors.error.copy(alpha = 0.16f))
                    .border(AegisShapes.BorderWidth, colors.error.copy(alpha = 0.65f), AegisShapes.Capsule)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("rf_silent_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.BluetoothDisabled,
                    contentDescription = strings.rfSilentLabel,
                    tint = colors.error,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = strings.rfSilentBanner,
                    style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
                    color = colors.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isEveryday = state.appOperatingMode == AppOperatingMode.EVERYDAY
                StatusPill(
                    icon = if (isEveryday) Icons.Filled.Shield else Icons.Filled.Terminal,
                    label = if (isEveryday) strings.everydayBadge else strings.fieldBadge,
                    tint = if (isEveryday) colors.secondary else colors.primary,
                    bg = if (isEveryday) colors.secondaryTint else colors.primaryTint,
                    borderColor = if (isEveryday) colors.secondary.copy(alpha = 0.45f) else colors.primary.copy(alpha = 0.45f),
                    contentDesc = if (isEveryday) strings.everydayModeTitle else strings.fieldModeTitle,
                    testTag = "pill_operating_mode",
                    onClick = onToggleOperatingMode,
                )

                val gnssLocked = state.telemetry.mode == TelemetryMode.GNSS
                StatusPill(
                    icon = if (gnssLocked) Icons.Filled.GpsFixed else Icons.Filled.GpsNotFixed,
                    label = if (gnssLocked) "${state.telemetry.satsUsed}" else "0",
                    tint = if (gnssLocked) colors.secondary else colors.textSecondary,
                    bg = if (gnssLocked) colors.secondaryTint else colors.surfaceContainerHigh,
                    borderColor = if (gnssLocked) colors.secondary.copy(alpha = 0.4f) else colors.outlineSubtle,
                    contentDesc = if (gnssLocked) "GNSS locked, ${state.telemetry.satsUsed} satellites" else "GNSS no fix",
                    testTag = "pill_gnss",
                    onClick = { onOpenSheet(StatusSheetKind.GNSS) },
                )

                val (aiLabel, aiTint, aiBg, aiBorder) = if (!state.isAiUserEnabled) {
                    Quad(strings.aiDisabledPill, colors.textSecondary, colors.surfaceContainerHigh, colors.outlineSubtle)
                } else {
                    when (val llm = state.llmState) {
                        is LlmEngineState.Ready -> Quad(
                            llm.backend.name,
                            colors.secondary,
                            colors.secondaryTint,
                            colors.secondary.copy(alpha = 0.4f),
                        )
                        is LlmEngineState.Loading -> Quad(strings.aiLoadPill, colors.primary, colors.primaryTint, colors.primary.copy(alpha = 0.4f))
                        is LlmEngineState.Generating -> Quad(strings.aiGenPill, colors.primary, colors.primaryTint, colors.primary.copy(alpha = 0.4f))
                        is LlmEngineState.Failed -> Quad(strings.aiOffPill, colors.error, colors.errorTint, colors.error.copy(alpha = 0.45f))
                        LlmEngineState.Unloaded, LlmEngineState.Closing ->
                            Quad(strings.aiIdlePill, colors.textSecondary, colors.surfaceContainerHigh, colors.outlineSubtle)
                    }
                }
                StatusPill(
                    icon = Icons.Filled.Memory,
                    label = aiLabel,
                    tint = aiTint,
                    bg = aiBg,
                    borderColor = aiBorder,
                    contentDesc = "AI engine status: $aiLabel",
                    testTag = "pill_ai",
                    onClick = { onOpenSheet(StatusSheetKind.AI_ENGINE) },
                )

                val hasPeers = state.meshPeerCount > 0 && !state.isRfSilent
                StatusPill(
                    icon = Icons.Filled.Hub,
                    label = "${state.meshPeerCount}",
                    tint = if (hasPeers) colors.secondary else colors.textSecondary,
                    bg = if (hasPeers) colors.secondaryTint else colors.surfaceContainerHigh,
                    borderColor = if (hasPeers) colors.secondary.copy(alpha = 0.4f) else colors.outlineSubtle,
                    contentDesc = "Mesh peers: ${state.meshPeerCount}",
                    testTag = "pill_peers",
                    onClick = { onOpenSheet(StatusSheetKind.MESH_PEERS) },
                )

                val batteryTint = when {
                    state.batteryPct < 15 -> colors.error
                    state.batteryPct < 30 -> colors.warning
                    else -> colors.textPrimary
                }
                val batteryBg = when {
                    state.batteryPct < 15 -> colors.errorTint
                    state.batteryPct < 30 -> colors.warningTint
                    else -> colors.surfaceContainerHigh
                }
                val batteryBorder = when {
                    state.batteryPct < 15 -> colors.error.copy(alpha = 0.45f)
                    state.batteryPct < 30 -> colors.warning.copy(alpha = 0.45f)
                    else -> colors.outlineSubtle
                }
                StatusPill(
                    icon = if (state.batteryPct < 30) Icons.Filled.BatteryAlert else Icons.Filled.BatteryStd,
                    label = "${state.batteryPct}%",
                    tint = batteryTint,
                    bg = batteryBg,
                    borderColor = batteryBorder,
                    contentDesc = "Battery ${state.batteryPct} percent",
                    testTag = "pill_battery",
                    onClick = { onOpenSheet(StatusSheetKind.POWER_PROFILE) },
                )
            }

            // Compact Settings trigger (48dp touch target)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .clickable(onClick = onOpenSettings)
                    .testTag("global_settings_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "Open field settings",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }

            RfSilentHoldToggle(
                isRfSilent = state.isRfSilent,
                onToggleConfirmed = onToggleRfSilent,
            )
        }

        // Subtle luminous bottom divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            if (state.isRfSilent) colors.error.copy(alpha = 0.65f) else colors.outlineSubtle,
                            Color.Transparent,
                        ),
                    ),
                ),
        )
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun StatusPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    bg: Color,
    borderColor: Color,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val type = AegisTheme.typography

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics { contentDescription = contentDesc }
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(AegisShapes.Capsule)
                .background(bg)
                .border(AegisShapes.BorderWidth, borderColor, AegisShapes.Capsule)
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = tint,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun RfSilentHoldToggle(
    isRfSilent: Boolean,
    onToggleConfirmed: () -> Unit,
    holdDurationMs: Long = 800L,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }

    val shape = if (isRfSilent) AegisShapes.MorphedActive else AegisShapes.Pill
    val borderColor = if (isRfSilent) colors.error else colors.outlineHighlight
    val bgColor = if (isRfSilent) colors.error else colors.surfaceContainerHigh
    val fgColor = if (isRfSilent) colors.onError else colors.textPrimary

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 86.dp, minHeight = 48.dp)
            .clip(shape)
            .background(bgColor)
            .border(AegisShapes.BorderWidth, borderColor, shape)
            .semantics {
                contentDescription = if (isRfSilent) {
                    "RF Silent enabled. Hold 0.8 seconds to re-enable radio."
                } else {
                    "RF Silent off. Hold 0.8 seconds to silence all radio transmissions."
                }
            }
            .pointerInput(isRfSilent) {
                awaitEachGesture {
                    awaitFirstDown()
                    isHolding = true
                    holdProgress = 0f
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val holdJob = scope.launch {
                        val steps = 16
                        val stepDelay = holdDurationMs / steps
                        for (step in 1..steps) {
                            delay(stepDelay)
                            holdProgress = step / steps.toFloat()
                            if (step == steps / 2) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        holdProgress = 0f
                        isHolding = false
                        onToggleConfirmed()
                    }
                    waitForUpOrCancellation()
                    holdJob.cancel()
                    holdProgress = 0f
                    isHolding = false
                }
            }
            .testTag("rf_silent_hold_toggle"),
        contentAlignment = Alignment.Center,
    ) {
        if (isHolding && holdProgress > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(colors.primaryTint),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(holdProgress)
                        .background(colors.primary.copy(alpha = 0.45f)),
                )
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = if (isRfSilent) Icons.Filled.BluetoothDisabled else Icons.Filled.WifiTethering,
                contentDescription = null,
                tint = if (isRfSilent) fgColor else colors.secondary,
                modifier = Modifier.size(15.dp),
            )
            val strings = AegisTheme.strings
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text(
                    text = if (isRfSilent) strings.rfOffLabel else strings.rfOnLabel,
                    style = type.log.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 13.sp),
                    color = fgColor,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = if (isHolding) strings.holdLabel else "0.8s",
                    style = type.log.copy(fontSize = 9.5.sp, lineHeight = 11.sp),
                    color = fgColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatusDetailBottomSheet(
    kind: StatusSheetKind,
    state: AegisShellState,
    navState: NavUiState = NavUiState(telemetry = state.telemetry),
    meshState: MeshUiState = MeshUiState(),
    onDismiss: () -> Unit,
    onSelectPowerProfile: (PowerProfile) -> Unit,
    onToggleNightRed: () -> Unit,
    onOpenProvisioning: () -> Unit,
    onNavigateTo: (AegisDestination) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onToggleAiEnabled: (Boolean) -> Unit = {},
    onSelectAiBackend: (InferenceBackend?) -> Unit = {},
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val strings = AegisTheme.strings

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.textPrimary,
        shape = AegisShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AegisGradients.bottomSheetContainer(colors))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (kind) {
                StatusSheetKind.GNSS -> {
                    val tel = state.telemetry
                    val locked = tel.mode == TelemetryMode.GNSS
                    SheetHeaderRow(
                        kicker = strings.gnssSheetKicker,
                        title = strings.gnssSheetTitle,
                        badgeText = tel.mode.name,
                        badgeColor = if (locked) colors.secondary else colors.warning,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DiagnosticMetricBox(
                            label = "SATELLITES",
                            value = "${tel.satsUsed} / ${tel.satsInView}",
                            accent = if (locked) colors.secondary else colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        DiagnosticMetricBox(
                            label = "ACCURACY",
                            value = tel.accuracyMeters?.let { "±${AegisUnitFormat.distance(it.toDouble(), state.useImperialUnits)}" } ?: "--",
                            accent = colors.primary,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    val coordDisplay = if (tel.latitude != null && tel.longitude != null) {
                        GeoMath.formatCoordinate(tel.latitude, tel.longitude, navState.coordinateFormat)
                    } else {
                        "Acquiring satellite lock (move to open sky)"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerHigh)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "POSITION (${navState.coordinateFormat.shortLabel})",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = colors.textSecondary,
                        )
                        Text(
                            text = coordDisplay,
                            style = type.telemetryMedium,
                            color = colors.textPrimary,
                        )
                        val altStr = tel.altitudeMeters?.let { AegisUnitFormat.altitude(it, state.useImperialUnits) } ?: "--"
                        val baroStr = tel.pressureHpa?.let { AegisUnitFormat.pressure(it, state.useImperialUnits) } ?: "No sensor"
                        val ageStr = tel.fixAgeSeconds?.let { "${it}s ago" } ?: "waiting"
                        Text(
                            text = "Alt $altStr • Baro $baroStr • Fix $ageStr",
                            style = type.log,
                            color = colors.textSecondary,
                        )
                    }

                    SheetPrimaryButton(
                        icon = Icons.Filled.Explore,
                        label = strings.openNavMapButton,
                        testTag = "sheet_open_nav",
                        onClick = {
                            onDismiss()
                            onNavigateTo(AegisDestination.NAV)
                        },
                    )
                }

                StatusSheetKind.AI_ENGINE -> {
                    val llm = state.llmState
                    val ready = state.isAiUserEnabled && llm is LlmEngineState.Ready
                    SheetHeaderRow(
                        kicker = strings.aiSheetKicker,
                        title = strings.aiSheetTitle,
                        badgeText = if (!state.isAiUserEnabled) {
                            strings.badgeOff
                        } else {
                            when (llm) {
                                is LlmEngineState.Ready -> llm.backend.name
                                is LlmEngineState.Loading -> strings.aiLoadPill
                                is LlmEngineState.Generating -> strings.aiGenPill
                                is LlmEngineState.Failed -> strings.aiOffPill
                                else -> strings.aiIdlePill
                            }
                        },
                        badgeColor = if (ready) colors.secondary else colors.primary,
                    )

                    // User AI Master Toggle (preserves offline tools when disabled)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(AegisShapes.BentoTile)
                            .background(AegisGradients.rowSurface(colors))
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .clickable(role = Role.Switch) { onToggleAiEnabled(!state.isAiUserEnabled) }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("ai_sheet_enable_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = strings.aiAssistantTitle,
                                style = type.body.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary,
                            )
                            Text(
                                text = if (state.isAiUserEnabled) {
                                    "Enabled • Unloads automatically on low battery or severe heat"
                                } else {
                                    "Disabled • 0 MB AI RAM used; maps, SOS, mesh & FTS5 manuals active"
                                },
                                style = type.log,
                                color = colors.textSecondary,
                            )
                        }
                        Switch(
                            checked = state.isAiUserEnabled,
                            onCheckedChange = { onToggleAiEnabled(it) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DiagnosticMetricBox(
                            label = "DEVICE TIER",
                            value = state.deviceTier.name.replace("TIER_", "T-"),
                            accent = colors.primary,
                            modifier = Modifier.weight(1f),
                        )
                        DiagnosticMetricBox(
                            label = "FREE / TOTAL RAM",
                            value = if (state.availableRamMb > 0) {
                                if (state.totalRamMb > 0) "${state.availableRamMb}/${state.totalRamMb}M" else "${state.availableRamMb} MB"
                            } else {
                                "--"
                            },
                            accent = colors.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        DiagnosticMetricBox(
                            label = "THERMAL",
                            value = state.thermalLabel,
                            accent = if (state.thermalStatus >= 2) colors.warning else colors.secondary,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Delegate Backend Override (Auto / GPU / CPU fallback)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val backendOptions: List<Pair<String, InferenceBackend?>> = listOf(
                            "Auto (GPU→CPU)" to null,
                            "Force GPU" to InferenceBackend.GPU,
                            "Force CPU" to InferenceBackend.CPU,
                        )
                        backendOptions.forEach { (label, backendVal) ->
                            val selected = state.preferredBackendOverride == backendVal
                            val tagSuffix = backendVal?.name?.lowercase() ?: "auto"
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(AegisShapes.Pill)
                                    .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
                                    .border(
                                        AegisShapes.BorderWidth,
                                        if (selected) colors.primary else colors.outlineSubtle,
                                        AegisShapes.Pill,
                                    )
                                    .clickable { onSelectAiBackend(backendVal) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag("ai_backend_chip_$tagSuffix"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = type.log.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) colors.primary else colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerHigh)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("RUNTIME & COMPATIBILITY STATUS", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.textSecondary)
                        Text(
                            text = if (!state.isAiUserEnabled) {
                                "On-device AI is disabled by user preference. All emergency SOS, offline maps, compass, DTN mesh, and survival manual FTS5 search features work without AI."
                            } else {
                                when (llm) {
                                    is LlmEngineState.Ready -> "Model loaded (${llm.backend.name} delegate${if (llm.fellBackToCpu) " • fell back to CPU" else ""}). Strictly offline — zero network calls."
                                    is LlmEngineState.Loading -> "Initializing local LiteRT-LM weights (${llm.backend.name})…"
                                    is LlmEngineState.Generating -> "Streaming local response with Glass-Box hardware tools…"
                                    is LlmEngineState.Failed -> llm.message
                                    LlmEngineState.Unloaded -> state.modelCompatibilitySummary
                                        ?: "Unloaded to conserve RAM/battery. Open Provisioning to verify or download weights."
                                    LlmEngineState.Closing -> "Releasing delegate memory…"
                                }
                            },
                            style = type.body,
                            color = colors.textPrimary,
                        )
                    }

                    SheetPrimaryButton(
                        icon = Icons.Filled.Memory,
                        label = strings.openProvisioningButton,
                        testTag = "sheet_open_provisioning",
                        onClick = {
                            onDismiss()
                            onOpenProvisioning()
                        },
                    )
                }

                StatusSheetKind.MESH_PEERS -> {
                    SheetHeaderRow(
                        kicker = strings.meshSheetKicker,
                        title = strings.meshSheetTitle,
                        badgeText = if (state.isRfSilent) strings.rfOffLabel else "${meshState.peers.size}",
                        badgeColor = if (state.isRfSilent) colors.error else if (meshState.peers.isNotEmpty()) colors.secondary else colors.primary,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DiagnosticMetricBox(
                            label = "CALLSIGN",
                            value = meshState.localCallsign,
                            accent = colors.primary,
                            modifier = Modifier.weight(1f),
                        )
                        DiagnosticMetricBox(
                            label = "DTN QUEUE",
                            value = "${meshState.messages.size} msgs",
                            accent = colors.secondary,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(if (state.isRfSilent) colors.errorTint else colors.surfaceContainerHigh)
                            .border(
                                AegisShapes.BorderWidth,
                                if (state.isRfSilent) colors.error else colors.outlineSubtle,
                                AegisShapes.BentoTile,
                            )
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (state.isRfSilent) {
                                "RF-Silent hardware guard active — BLE advertising, Nearby Connections, and SOS broadcast are blocked."
                            } else {
                                "Transport: ${meshState.transportLabel} • ${meshState.nearbyBeaconState.statusMessage}"
                            },
                            style = type.body,
                            color = if (state.isRfSilent) colors.error else colors.textPrimary,
                        )
                        if (!state.isRfSilent && meshState.peers.isNotEmpty()) {
                            meshState.peers.take(3).forEach { peer ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.VerifiedUser,
                                            contentDescription = null,
                                            tint = if (peer.verified) colors.secondary else colors.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(peer.displayName, style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                                    }
                                    Text("${peer.lastRssi} dBm", style = type.log, color = colors.textSecondary)
                                }
                            }
                        }
                    }

                    SheetPrimaryButton(
                        icon = Icons.Filled.Hub,
                        label = strings.openMeshButton,
                        testTag = "sheet_open_mesh",
                        onClick = {
                            onDismiss()
                            onNavigateTo(AegisDestination.MESH)
                        },
                    )
                }

                StatusSheetKind.POWER_PROFILE -> {
                    SheetHeaderRow(
                        kicker = strings.powerSheetKicker,
                        title = strings.powerSheetTitle,
                        badgeText = "${state.batteryPct}%",
                        badgeColor = when {
                            state.batteryPct < 15 -> colors.error
                            state.batteryPct < 30 -> colors.warning
                            else -> colors.secondary
                        },
                    )

                    LinearProgressIndicator(
                        progress = { (state.batteryPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(AegisShapes.Capsule),
                        color = when {
                            state.batteryPct < 15 -> colors.error
                            state.batteryPct < 30 -> colors.warning
                            else -> colors.secondary
                        },
                        trackColor = colors.surfaceContainerHigh,
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerHigh)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(12.dp)
                            .testTag("power_sheet_reliability_summary"),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "ACTIVE SAMPLING & BLE RATE POLICIES",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = colors.primary,
                        )
                        Text(
                            text = "GNSS: ${state.gpsSamplingSummary}",
                            style = type.log,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "BLE Mesh: ${state.bleDutyCycleSummary}",
                            style = type.log,
                            color = colors.textSecondary,
                        )
                        if (state.isSystemBatterySaver) {
                            Text(
                                text = "Android Battery Saver ON • Auto-conserving background sensors",
                                style = type.log.copy(fontWeight = FontWeight.Bold),
                                color = colors.warning,
                            )
                        }
                        if (!state.deviceCompatibilitySummary.isNullOrBlank()) {
                            Text(
                                text = "Hardware Tier: ${state.deviceCompatibilitySummary}",
                                style = type.log,
                                color = colors.secondary,
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PowerProfile.entries.forEach { profile ->
                            val selected = state.powerProfile == profile
                            val shape = if (selected) AegisShapes.MorphedActive else AegisShapes.Pill
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(shape)
                                    .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
                                    .border(
                                        AegisShapes.BorderWidth,
                                        if (selected) colors.primary else colors.outlineSubtle,
                                        shape,
                                    )
                                    .clickable { onSelectPowerProfile(profile) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("power_profile_${profile.name.lowercase()}"),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        profile.label,
                                        style = type.body.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) colors.primary else colors.textPrimary,
                                    )
                                    Text(
                                        profile.gnssIntervalLabel,
                                        style = type.log.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) colors.primary else colors.textSecondary,
                                    )
                                }
                                Text(
                                    profile.description,
                                    style = type.label,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerHigh)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .clickable(role = Role.Switch) { onToggleNightRed() }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("toggle_night_red"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NightsStay,
                                contentDescription = null,
                                tint = colors.primary,
                            )
                            Column {
                                Text(strings.nightRedTitle, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
                                Text(strings.nightRedSubtitle, style = type.label, color = colors.textSecondary)
                            }
                        }
                        Switch(
                            checked = state.nightRedMode,
                            onCheckedChange = { onToggleNightRed() },
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(AegisShapes.Pill)
                            .background(AegisGradients.rowSurface(colors))
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                            .clickable {
                                onDismiss()
                                onOpenSettings()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("sheet_open_all_settings"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.openFullSettingsButton, style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeaderRow(
    kicker: String,
    title: String,
    badgeText: String,
    badgeColor: Color,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Text(kicker, style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = colors.primary)
            Text(title, style = type.heading, color = colors.textPrimary)
        }
        Row(
            modifier = Modifier
                .clip(AegisShapes.Capsule)
                .background(badgeColor.copy(alpha = 0.16f))
                .border(AegisShapes.BorderWidth, badgeColor.copy(alpha = 0.5f), AegisShapes.Capsule)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(badgeColor))
            Text(badgeText, style = type.log.copy(fontWeight = FontWeight.Bold), color = badgeColor)
        }
    }
}

@Composable
private fun DiagnosticMetricBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Column(
        modifier = modifier
            .clip(AegisShapes.BentoTile)
            .background(colors.surfaceContainerHigh)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.textSecondary)
        Text(value, style = type.telemetryMedium.copy(fontWeight = FontWeight.Bold), color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SheetPrimaryButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(AegisShapes.Pill)
            .background(colors.primary)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.onPrimary)
    }
}

@Preview(name = "StatusStrip - Tactical Normal", showBackground = true)
@Composable
private fun PreviewStatusStripNormal() {
    AegisTheme(nightRedMode = false) {
        GlobalStatusStrip(
            state = AegisShellState(
                llmState = LlmEngineState.Ready("model", InferenceBackend.GPU),
                telemetry = TelemetrySnapshot(mode = TelemetryMode.GNSS, satsUsed = 9),
                meshPeerCount = 3,
                batteryPct = 78,
            ),
            onOpenSheet = {},
            onToggleRfSilent = {},
        )
    }
}

@Preview(name = "StatusStrip - RF-Silent + Low Battery", showBackground = true)
@Composable
private fun PreviewStatusStripRfSilentLowBattery() {
    AegisTheme(nightRedMode = false) {
        GlobalStatusStrip(
            state = AegisShellState(
                isRfSilent = true,
                llmState = LlmEngineState.Failed(LlmFailureReason.MODEL_MISSING, "Missing"),
                batteryPct = 12,
                powerProfile = PowerProfile.SURVIVAL,
            ),
            onOpenSheet = {},
            onToggleRfSilent = {},
        )
    }
}

@Preview(name = "StatusStrip - Night-Red", showBackground = true)
@Composable
private fun PreviewStatusStripNightRed() {
    AegisTheme(nightRedMode = true) {
        GlobalStatusStrip(
            state = AegisShellState(
                nightRedMode = true,
                llmState = LlmEngineState.Loading("model", InferenceBackend.CPU),
                telemetry = TelemetrySnapshot(mode = TelemetryMode.GNSS, satsUsed = 7),
                batteryPct = 24,
            ),
            onOpenSheet = {},
            onToggleRfSilent = {},
        )
    }
}
