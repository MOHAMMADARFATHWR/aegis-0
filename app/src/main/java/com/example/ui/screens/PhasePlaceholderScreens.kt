package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.state.AegisShellState
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme

@Composable
fun PhaseDestinationShellScreen(
    title: String,
    phaseLabel: String,
    summary: String,
    state: AegisShellState,
    onBackToCommand: () -> Unit,
    onOpenProvisioning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackToCommand)
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = title, style = type.heading, color = colors.primary)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.BentoTile)
                .background(colors.surfaceContainerLow)
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = phaseLabel, style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.secondary)
            Text(text = summary, style = type.body, color = colors.textPrimary)
            if (state.isRfSilent) {
                Text(
                    text = "RF-Silent is ON: active radios and Wi-Fi probes remain blocked.",
                    style = type.label,
                    color = colors.error,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(AegisShapes.Pill)
                .background(colors.primary)
                .clickable(onClick = onOpenProvisioning)
                .padding(14.dp)
                .testTag("placeholder_open_provisioning"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Manage Offline Asset Provisioning",
                style = type.label.copy(fontWeight = FontWeight.Bold),
                color = colors.onPrimary,
            )
        }
    }
}
