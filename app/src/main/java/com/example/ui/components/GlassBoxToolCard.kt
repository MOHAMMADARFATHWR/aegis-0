package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.SettingsCell
import androidx.compose.material3.Icon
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.state.GlassBoxToolCall
import com.example.ui.state.PendingTransmitConfirmation
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GlassBoxToolCard(
    call: GlassBoxToolCall,
    onFixAction: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var expanded by remember { mutableStateOf(false) }

    val borderColor = when {
        !call.isComplete -> colors.primary.copy(alpha = 0.6f)
        !call.ok -> colors.error
        else -> colors.outlineSubtle
    }
    val statusTint = when {
        !call.isComplete -> colors.primary
        !call.ok -> colors.error
        else -> colors.secondary
    }
    val statusIcon = when {
        !call.isComplete -> Icons.Filled.Build
        !call.ok -> Icons.Filled.ErrorOutline
        else -> Icons.Filled.CheckCircle
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AegisShapes.Pill)
            .background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, borderColor, AegisShapes.Pill)
            .testTag("glass_box_tool_${call.toolName}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = statusIcon,
                contentDescription = if (call.ok) "Tool succeeded" else "Tool failed",
                tint = statusTint,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                val latencyPart = call.latencyMs?.let { " • ${it}ms" }.orEmpty()
                Text(
                    text = "${call.toolName}$latencyPart",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = statusTint,
                )
                Text(
                    text = call.summary,
                    style = type.label,
                    color = colors.textPrimary,
                )
            }
            if (!call.ok && call.fixAction != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(AegisShapes.Pill)
                        .background(colors.errorTint)
                        .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                        .clickable { onFixAction(call.errorCode.orEmpty(), call.fixAction) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("tool_fix_button_${call.toolName}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Fix",
                        style = type.label.copy(fontWeight = FontWeight.Bold),
                        color = colors.error,
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse tool details" else "Expand tool details",
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceBase)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("ARGS", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.textSecondary)
                Text(call.argsJson, style = type.log, color = colors.textPrimary)
                if (call.resultJson.isNotBlank()) {
                    Text("RESULT", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.textSecondary)
                    Text(call.resultJson, style = type.log, color = if (call.ok) colors.secondary else colors.error)
                }
                if (call.fixAction != null) {
                    Text("SUGGESTED FIX: ${call.fixAction}", style = type.log, color = colors.warning)
                }
            }
        }
    }
}

@Composable
fun TransmitConfirmationCard(
    pending: PendingTransmitConfirmation,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var holdProgress by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(colors.errorTint)
            .border(AegisShapes.BorderWidth, colors.error, AegisShapes.BentoTile)
            .padding(16.dp)
            .testTag("transmit_confirmation_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.SettingsCell,
                contentDescription = "Radio transmit confirmation",
                tint = colors.error,
            )
            Text(
                text = "CONFIRM RADIO TRANSMIT (${pending.channel.uppercase()} • ${pending.priority.uppercase()})",
                style = type.label.copy(fontWeight = FontWeight.Bold),
                color = colors.error,
            )
        }
        Text(
            text = "\"${pending.text}\"",
            style = type.body,
            color = colors.textPrimary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .clickable { pending.onDecision(false) }
                    .testTag("transmit_cancel_button"),
                contentAlignment = Alignment.Center,
            ) {
                Text("Cancel", style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
            }

            Box(
                modifier = Modifier
                    .weight(1.4f)
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.error)
                    .pointerInput(pending) {
                        awaitEachGesture {
                            awaitFirstDown()
                            holdProgress = 0f
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val job = scope.launch {
                                val steps = 24
                                val stepMs = 50L // 1.2 s hold
                                for (i in 1..steps) {
                                    delay(stepMs)
                                    holdProgress = i / steps.toFloat()
                                    if (i == 8 || i == 16) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                holdProgress = 0f
                                pending.onDecision(true)
                            }
                            waitForUpOrCancellation()
                            job.cancel()
                            holdProgress = 0f
                        }
                    }
                    .testTag("transmit_hold_confirm_button"),
                contentAlignment = Alignment.Center,
            ) {
                if (holdProgress > 0f) {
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
                Text(
                    "Hold 1.2s to TX",
                    style = type.body.copy(fontWeight = FontWeight.Bold),
                    color = colors.onError,
                )
            }
        }
    }
}

@Preview(name = "GlassBox - Success", showBackground = true)
@Composable
private fun PreviewGlassBoxSuccess() {
    AegisTheme {
        GlassBoxToolCard(
            call = GlassBoxToolCall(
                id = "1",
                toolName = "query_offline_map",
                argsJson = """{"category":"water","radius_m":5000,"limit":5}""",
                resultJson = """{"ok":true,"latency_ms":38,"data":{"results":[{"name":"Spring","distance_m":640}]}}""",
                summary = "3 results • nearest 640 m SW",
                latencyMs = 38,
                isComplete = true,
                ok = true,
            ),
            onFixAction = { _, _ -> },
        )
    }
}

@Preview(name = "GlassBox - Error with Fix", showBackground = true)
@Composable
private fun PreviewGlassBoxError() {
    AegisTheme {
        GlassBoxToolCard(
            call = GlassBoxToolCall(
                id = "2",
                toolName = "get_device_telemetry",
                argsJson = "{}",
                resultJson = """{"ok":false,"error":{"code":"permission_denied"}}""",
                summary = "Error: permission_denied",
                latencyMs = 4,
                isComplete = true,
                ok = false,
                errorCode = "permission_denied",
                fixAction = "Grant Fine Location permission in App Settings.",
            ),
            onFixAction = { _, _ -> },
        )
    }
}

@Preview(name = "GlassBox - Loading Night Red", showBackground = true)
@Composable
private fun PreviewGlassBoxLoadingNightRed() {
    AegisTheme(nightRedMode = true) {
        GlassBoxToolCard(
            call = GlassBoxToolCall(
                id = "3",
                toolName = "get_compass_heading",
                argsJson = """{"reference":"true"}""",
                summary = "Reading rotation vector…",
                isComplete = false,
            ),
            onFixAction = { _, _ -> },
        )
    }
}
