package com.example.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.agent.DeviceTier
import com.example.agent.InferenceBackend
import com.example.agent.LlmEngineState
import com.example.agent.LlmFailureReason
import com.example.ui.state.AegisShellState
import com.example.ui.state.PowerProfile
import com.example.ui.state.StatusSheetKind
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import com.example.ui.theme.AegisMotion
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GlobalStatusStrip(
    state: AegisShellState,
    onOpenSheet: (StatusSheetKind) -> Unit,
    onToggleRfSilent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val reducedMotion = AegisTheme.reducedMotion

    val stripBg by animateColorAsState(
        targetValue = if (state.isRfSilent) colors.errorTint else colors.surfaceContainerLow,
        animationSpec = AegisMotion.expressiveSpring(reducedMotion),
        label = "strip_bg",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(stripBg)
            .statusBarsPadding()
            .border(AegisShapes.BorderWidth, if (state.isRfSilent) colors.error else colors.outlineSubtle)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.isRfSilent) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rf_silent_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.BluetoothDisabled,
                    contentDescription = "RF Silent active",
                    tint = colors.error,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "NO TRANSMIT • RF-SILENT HARDWARE GUARD ACTIVE",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.error,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val gnssLocked = state.telemetry.mode == TelemetryMode.GNSS
                StatusPill(
                    icon = if (gnssLocked) Icons.Filled.GpsFixed else Icons.Filled.GpsNotFixed,
                    label = if (gnssLocked) "GNSS ${state.telemetry.satsUsed}" else "GNSS 0",
                    tint = if (gnssLocked) colors.secondary else colors.textSecondary,
                    bg = if (gnssLocked) colors.secondaryTint else colors.surfaceContainerHigh,
                    testTag = "pill_gnss",
                    onClick = { onOpenSheet(StatusSheetKind.GNSS) },
                )

                val (aiLabel, aiTint, aiBg) = when (val llm = state.llmState) {
                    is LlmEngineState.Ready -> Triple(
                        "AI ${llm.backend.name}",
                        colors.secondary,
                        colors.secondaryTint,
                    )
                    is LlmEngineState.Loading -> Triple("AI Load", colors.primary, colors.primaryTint)
                    is LlmEngineState.Generating -> Triple("AI Gen", colors.primary, colors.primaryTint)
                    is LlmEngineState.Failed -> Triple("AI Off", colors.error, colors.errorTint)
                    LlmEngineState.Unloaded, LlmEngineState.Closing ->
                        Triple("AI Idle", colors.textSecondary, colors.surfaceContainerHigh)
                }
                StatusPill(
                    icon = Icons.Filled.Memory,
                    label = aiLabel,
                    tint = aiTint,
                    bg = aiBg,
                    testTag = "pill_ai",
                    onClick = { onOpenSheet(StatusSheetKind.AI_ENGINE) },
                )

                StatusPill(
                    icon = Icons.Filled.Hub,
                    label = "Peers ${state.meshPeerCount}",
                    tint = if (state.meshPeerCount > 0 && !state.isRfSilent) colors.secondary else colors.textSecondary,
                    bg = colors.surfaceContainerHigh,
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
                StatusPill(
                    icon = if (state.batteryPct < 30) Icons.Filled.BatteryAlert else Icons.Filled.BatteryStd,
                    label = "${state.batteryPct}%",
                    tint = batteryTint,
                    bg = batteryBg,
                    testTag = "pill_battery",
                    onClick = { onOpenSheet(StatusSheetKind.POWER_PROFILE) },
                )
            }

            RfSilentHoldToggle(
                isRfSilent = state.isRfSilent,
                onToggleConfirmed = onToggleRfSilent,
            )
        }
    }
}

@Composable
private fun StatusPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    bg: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(AegisShapes.Pill)
            .background(bg)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = type.log.copy(fontWeight = FontWeight.Medium),
            color = tint,
        )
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

    val borderColor = if (isRfSilent) colors.error else colors.outlineSubtle
    val bgColor = if (isRfSilent) colors.error else colors.surfaceContainerHigh
    val fgColor = if (isRfSilent) colors.onError else colors.textPrimary

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 96.dp, minHeight = 56.dp)
            .clip(if (isRfSilent) AegisShapes.MorphedActive else AegisShapes.Pill)
            .background(bgColor)
            .border(AegisShapes.BorderWidth, borderColor, if (isRfSilent) AegisShapes.MorphedActive else AegisShapes.Pill)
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
                        .background(colors.primary.copy(alpha = 0.35f)),
                )
            }
        }
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (isRfSilent) Icons.Filled.BluetoothDisabled else Icons.Filled.WifiTethering,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp),
            )
            Column {
                Text(
                    text = if (isRfSilent) "RF-OFF" else "RF-ON",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = fgColor,
                )
                Text(
                    text = "Hold .8s",
                    style = type.log,
                    color = fgColor.copy(alpha = 0.85f),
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
    onDismiss: () -> Unit,
    onSelectPowerProfile: (PowerProfile) -> Unit,
    onToggleNightRed: () -> Unit,
    onOpenProvisioning: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (kind) {
                StatusSheetKind.GNSS -> {
                    Text("GNSS TELEMETRY", style = type.heading, color = colors.primary)
                    Text(
                        text = "Mode: ${state.telemetry.mode.name} • Sats used: ${state.telemetry.satsUsed}/${state.telemetry.satsInView}",
                        style = type.telemetryMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = if (state.telemetry.latitude != null && state.telemetry.longitude != null) {
                            "Lat ${state.telemetry.latitude}, Lon ${state.telemetry.longitude} (±${state.telemetry.accuracyMeters ?: "--"} m)"
                        } else {
                            "No GNSS fix acquired yet. Raw GPS_PROVIDER activates in Phase 3."
                        },
                        style = type.body,
                        color = colors.textSecondary,
                    )
                }

                StatusSheetKind.AI_ENGINE -> {
                    Text("ON-DEVICE GEMMA 4", style = type.heading, color = colors.primary)
                    Text(
                        text = "Device Tier: ${state.deviceTier.name} • Free RAM: ${state.availableRamMb} MB",
                        style = type.telemetryMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "State: ${state.llmState}",
                        style = type.body,
                        color = colors.textSecondary,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(AegisShapes.Pill)
                            .background(colors.primary)
                            .clickable {
                                onDismiss()
                                onOpenProvisioning()
                            }
                            .padding(14.dp)
                            .testTag("sheet_open_provisioning"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Open Provisioning Checklist",
                            style = type.label.copy(fontWeight = FontWeight.Bold),
                            color = colors.onPrimary,
                        )
                    }
                }

                StatusSheetKind.MESH_PEERS -> {
                    Text("ZERO-NET MESH", style = type.heading, color = colors.primary)
                    Text(
                        text = if (state.isRfSilent) {
                            "RF-SILENT IS ACTIVE: Advertising, scanning, and packet relays are halted."
                        } else {
                            "Discovered peers: ${state.meshPeerCount}. DTN ForegroundService activates in Phase 4."
                        },
                        style = type.body,
                        color = if (state.isRfSilent) colors.error else colors.textSecondary,
                    )
                }

                StatusSheetKind.POWER_PROFILE -> {
                    Text("POWER & DISPLAY", style = type.heading, color = colors.primary)
                    Text(
                        text = "Battery: ${state.batteryPct}% • Active: ${state.powerProfile.label}",
                        style = type.telemetryMedium,
                        color = colors.textPrimary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PowerProfile.entries.forEach { profile ->
                            val selected = state.powerProfile == profile
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(if (selected) AegisShapes.MorphedActive else AegisShapes.Pill)
                                    .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
                                    .border(
                                        AegisShapes.BorderWidth,
                                        if (selected) colors.primary else colors.outlineSubtle,
                                        if (selected) AegisShapes.MorphedActive else AegisShapes.Pill,
                                    )
                                    .clickable { onSelectPowerProfile(profile) }
                                    .padding(12.dp)
                                    .testTag("power_profile_${profile.name.lowercase()}"),
                            ) {
                                Text(
                                    profile.label,
                                    style = type.body.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) colors.primary else colors.textPrimary,
                                )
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
                            .clip(AegisShapes.Pill)
                            .background(colors.surfaceContainerHigh)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                            .clickable(role = Role.Switch) { onToggleNightRed() }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("toggle_night_red"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NightsStay,
                                contentDescription = null,
                                tint = colors.primary,
                            )
                            Column {
                                Text("Night-Vision Red-Shift", style = type.body, color = colors.textPrimary)
                                Text("Caps pixel luminance ≤ #EF9A9A", style = type.label, color = colors.textSecondary)
                            }
                        }
                        Switch(
                            checked = state.nightRedMode,
                            onCheckedChange = { onToggleNightRed() },
                        )
                    }
                }
            }
        }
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

@Preview(name = "StatusStrip - 200% Font Scale", showBackground = true, fontScale = 2.0f)
@Composable
private fun PreviewStatusStripLargeFont() {
    AegisTheme {
        GlobalStatusStrip(
            state = AegisShellState(batteryPct = 42),
            onOpenSheet = {},
            onToggleRfSilent = {},
        )
    }
}
