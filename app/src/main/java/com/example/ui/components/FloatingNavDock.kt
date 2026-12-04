package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateDpAsState
import com.example.ui.state.AegisDestination
import com.example.ui.theme.AegisMotion
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme

@Composable
fun FloatingNavDock(
    currentDestination: AegisDestination,
    visible: Boolean,
    isSosArmed: Boolean,
    onNavigate: (AegisDestination) -> Unit,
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
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 72.dp)
                    .clip(AegisShapes.FloatingDock)
                    .background(
                        Brush.verticalGradient(
                            listOf(colors.surfaceContainerHigh.copy(alpha = 0.98f), colors.surfaceBase.copy(alpha = 0.97f)),
                        ),
                    )
                    .border(
                        AegisShapes.BorderWidth,
                        Brush.horizontalGradient(
                            listOf(colors.primary.copy(alpha = 0.26f), colors.outlineSubtle, colors.secondary.copy(alpha = 0.16f)),
                        ),
                        AegisShapes.FloatingDock,
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("floating_nav_dock"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AegisDestination.entries.forEach { dest ->
                    val selected = dest == currentDestination
                    val pillRadius by animateDpAsState(
                        targetValue = if (selected) 20.dp else 12.dp,
                        animationSpec = AegisMotion.expressiveSpring(reducedMotion),
                        label = "dock_radius_${dest.name}",
                    )
                    val shape = RoundedCornerShape(pillRadius)
                    val icon = destinationIcon(dest, selected)
                    val fg = if (selected) colors.primary else colors.textSecondary
                    val bg = if (selected) colors.primaryTint else colors.surfaceContainerHigh.copy(alpha = 0f)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 56.dp)
                            .clip(shape)
                            .background(bg)
                            .then(
                                if (selected) {
                                    Modifier.border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.5f), shape)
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
                        if (selected) {
                            Box(
                                Modifier
                                    .padding(bottom = 3.dp)
                                    .size(4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(colors.primary),
                            )
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = dest.label,
                            tint = fg,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = dest.label,
                            style = type.log.copy(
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
