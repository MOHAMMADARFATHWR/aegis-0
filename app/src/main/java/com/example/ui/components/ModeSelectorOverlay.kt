package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.AppOperatingMode
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme

/**
 * First-launch and re-openable Mode Selector inspired by Organic Maps (clean everyday offline
 * navigation & safety) and OsmAnd (profile-driven field/expedition HUD).
 *
 * Switching modes never deletes user settings, offline maps, waypoints, mesh keys, or AI weights.
 */
@Composable
fun ModeSelectorOverlay(
    initialMode: AppOperatingMode,
    onConfirmMode: (AppOperatingMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase.copy(alpha = 0.98f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("mode_selector_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        AegisBackdrop()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .clip(AegisShapes.CardHero)
                .background(
                    Brush.verticalGradient(
                        listOf(colors.surfaceContainerHigh, colors.surfaceContainerLow),
                    ),
                )
                .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.primaryTint)
                            .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "AEGIS-0  •  CHOOSE OPERATING PROFILE",
                            style = type.log.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp),
                            color = colors.primary,
                        )
                        Text(
                            text = "How will you use AEGIS-0 today?",
                            style = type.heading,
                            color = colors.textPrimary,
                        )
                    }
                }

                Text(
                    text = "Switch between Everyday Mode and Field Mode anytime from the top status bar or Settings without losing maps, waypoints, contacts, or AI models.",
                    style = type.label,
                    color = colors.textSecondary,
                )

                ModeOptionCard(
                    mode = AppOperatingMode.EVERYDAY,
                    icon = Icons.Filled.Explore,
                    accent = colors.secondary,
                    selected = selectedMode == AppOperatingMode.EVERYDAY,
                    tagline = "NAVIGATION • TRIP SAFETY • SOS • OFFLINE ASSISTANT",
                    bullets = listOf(
                        "Clean offline maps, walking routes, and nearby water/hospital search",
                        "Quick SOS emergency alerts, check-in timers, and first-aid guides",
                        "On-device Gemma assistant for travel, safety, and translation",
                    ),
                    testTag = "mode_card_everyday",
                    onClick = { selectedMode = AppOperatingMode.EVERYDAY },
                )

                ModeOptionCard(
                    mode = AppOperatingMode.FIELD,
                    icon = Icons.Filled.Terminal,
                    accent = colors.primary,
                    selected = selectedMode == AppOperatingMode.FIELD,
                    tagline = "TACTICAL HUD • COMPASS • DTN MESH • RF OSINT • MORSE",
                    bullets = listOf(
                        "Full GNSS/barometric telemetry bento, WMM true-north compass & GPX tracks",
                        "Ed25519 BLE/Nearby multi-hop mesh radar, SAS verification & range ping",
                        "Passive RF spectrum awareness, ITU optical Morse, and Duress Vault",
                    ),
                    testTag = "mode_card_field",
                    onClick = { selectedMode = AppOperatingMode.FIELD },
                )
            }

            Button(
                onClick = { onConfirmMode(selectedMode) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                ),
                shape = AegisShapes.Pill,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("mode_confirm_button"),
            ) {
                Text(
                    text = "Continue in ${selectedMode.title}",
                    style = type.body.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun ModeOptionCard(
    mode: AppOperatingMode,
    icon: ImageVector,
    accent: Color,
    selected: Boolean,
    tagline: String,
    bullets: List<String>,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val shape = if (selected) AegisShapes.MorphedActive else AegisShapes.CardHero

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) accent.copy(alpha = 0.14f) else colors.surfaceContainerHigh,
            )
            .border(
                width = if (selected) 1.5.dp else AegisShapes.BorderWidth,
                color = if (selected) accent else colors.outlineSubtle,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(16.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column {
                    Text(
                        text = mode.title,
                        style = type.body.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                    )
                    Text(
                        text = tagline,
                        style = type.log.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = accent,
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        bullets.forEach { bullet ->
            Text(
                text = "• $bullet",
                style = type.label,
                color = colors.textSecondary,
            )
        }
    }
}
