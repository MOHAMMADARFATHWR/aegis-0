package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.AegisDestination
import com.example.ui.state.AppOperatingMode
import com.example.ui.theme.AegisMotion
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme

/** Standard bottom clearance reserved by screens when FloatingNavDock is visible. */
val FloatingDockReservedHeight = 96.dp

@Composable
fun FloatingNavDock(
    currentDestination: AegisDestination,
    visible: Boolean,
    isSosArmed: Boolean,
    onNavigate: (AegisDestination) -> Unit,
    operatingMode: AppOperatingMode = AppOperatingMode.FIELD,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val reducedMotion = AegisTheme.reducedMotion
    val effectiveVisible = visible || isSosArmed

    AnimatedVisibility(
        visible = effectiveVisible,
        enter = if (reducedMotion) fadeIn() else slideInVertically { it } + fadeIn(),
        exit = if (reducedMotion) fadeOut() else slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = 16.dp,
                        shape = AegisShapes.FloatingDock,
                        ambientColor = Color.Black,
                        spotColor = colors.primary.copy(alpha = 0.25f),
                    )
                    .defaultMinSize(minHeight = 68.dp)
                    .clip(AegisShapes.FloatingDock)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.surfaceElevated.copy(alpha = 0.96f),
                                colors.surfaceContainerLow.copy(alpha = 0.98f),
                            ),
                        ),
                    )
                    .border(
                        AegisShapes.BorderWidth,
                        Brush.horizontalGradient(
                            listOf(
                                colors.primary.copy(alpha = 0.34f),
                                colors.outlineHighlight,
                                colors.secondary.copy(alpha = 0.22f),
                            ),
                        ),
                        AegisShapes.FloatingDock,
                    )
                    .padding(horizontal = 6.dp, vertical = 5.dp)
                    .testTag("floating_nav_dock"),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AegisDestination.entries.forEach { dest ->
                    val selected = dest == currentDestination
                    val isSosTab = dest == AegisDestination.MESH && isSosArmed
                    val pillRadius by animateDpAsState(
                        targetValue = if (selected) 22.dp else 14.dp,
                        animationSpec = AegisMotion.expressiveSpring(reducedMotion),
                        label = "dock_radius_${dest.name}",
                    )
                    val activeAccent = if (isSosTab) colors.error else colors.primary
                    val fg by animateColorAsState(
                        targetValue = when {
                            isSosTab -> colors.error
                            selected -> colors.primary
                            else -> colors.textSecondary
                        },
                        animationSpec = AegisMotion.snappySpring(reducedMotion),
                        label = "dock_fg_${dest.name}",
                    )
                    val bg by animateColorAsState(
                        targetValue = when {
                            selected && isSosTab -> colors.errorTint
                            selected -> colors.primaryTint
                            else -> Color.Transparent
                        },
                        animationSpec = AegisMotion.snappySpring(reducedMotion),
                        label = "dock_bg_${dest.name}",
                    )
                    val shape = RoundedCornerShape(pillRadius.coerceAtLeast(0.dp))
                    val icon = destinationIcon(dest, selected)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(shape)
                            .background(bg)
                            .then(
                                if (selected) {
                                    Modifier.border(
                                        AegisShapes.BorderWidth,
                                        activeAccent.copy(alpha = 0.48f),
                                        shape,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onNavigate(dest) }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                            .testTag("nav_tab_${dest.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(bottom = 3.dp)
                                .width(if (selected) 18.dp else 0.dp)
                                .height(2.5.dp)
                                .clip(AegisShapes.Capsule)
                                .background(if (selected) activeAccent else Color.Transparent),
                        )
                        val tabLabel = dest.labelForModeAndLanguage(operatingMode, AegisTheme.language)
                        Icon(
                            imageVector = icon,
                            contentDescription = tabLabel,
                            tint = fg,
                            modifier = Modifier.size(21.dp),
                        )
                        Text(
                            text = tabLabel,
                            style = type.log.copy(
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Adaptive side Navigation Rail for tablet / foldable medium-and-expanded layouts.
 */
@Composable
fun TacticalNavRail(
    currentDestination: AegisDestination,
    isSosArmed: Boolean,
    onNavigate: (AegisDestination) -> Unit,
    operatingMode: AppOperatingMode = AppOperatingMode.FIELD,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(84.dp)
            .background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle)
            .navigationBarsPadding()
            .padding(vertical = 16.dp, horizontal = 8.dp)
            .testTag("tactical_nav_rail"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AegisDestination.entries.forEach { dest ->
            val selected = dest == currentDestination
            val isSosTab = dest == AegisDestination.MESH && isSosArmed
            val accent = if (isSosTab) colors.error else colors.primary
            val shape = if (selected) AegisShapes.MorphedActive else AegisShapes.Pill
            val tabLabel = dest.labelForModeAndLanguage(operatingMode, AegisTheme.language)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 60.dp)
                    .clip(shape)
                    .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .then(
                        if (selected) Modifier.border(AegisShapes.BorderWidth, accent.copy(alpha = 0.5f), shape)
                        else Modifier,
                    )
                    .clickable { onNavigate(dest) }
                    .padding(vertical = 8.dp)
                    .testTag("nav_tab_${dest.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = destinationIcon(dest, selected),
                    contentDescription = tabLabel,
                    tint = if (selected || isSosTab) accent else colors.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = tabLabel,
                    style = type.log.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                    color = if (selected || isSosTab) accent else colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun destinationIcon(dest: AegisDestination, selected: Boolean): ImageVector {
    return when (dest) {
        AegisDestination.COMMAND -> if (selected) Icons.Filled.Terminal else Icons.Outlined.Terminal
        AegisDestination.NAV -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
        AegisDestination.MESH -> if (selected) Icons.Filled.Hub else Icons.Outlined.Hub
        AegisDestination.INTEL -> if (selected) Icons.Filled.CellTower else Icons.Outlined.CellTower
    }
}

@Preview(name = "FloatingDock - Tactical", showBackground = true)
@Composable
private fun PreviewFloatingDockTactical() {
    AegisTheme {
        FloatingNavDock(
            currentDestination = AegisDestination.COMMAND,
            visible = true,
            isSosArmed = false,
            onNavigate = {},
        )
    }
}

@Preview(name = "FloatingDock - Night-Red", showBackground = true)
@Composable
private fun PreviewFloatingDockNightRed() {
    AegisTheme(nightRedMode = true) {
        FloatingNavDock(
            currentDestination = AegisDestination.MESH,
            visible = true,
            isSosArmed = true,
            onNavigate = {},
        )
    }
}
