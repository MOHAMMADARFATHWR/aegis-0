package com.example.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object AegisShapes {
    val BentoTile = RoundedCornerShape(20.dp)
    val Pill = RoundedCornerShape(12.dp)
    val FloatingDock = RoundedCornerShape(28.dp)
    val MorphedActive = RoundedCornerShape(20.dp)
    val BorderWidth: Dp = 1.dp

    /** Minimum touch target sizes for gloved / high-stress operation */
    val MinTouchTarget: Dp = 56.dp
    val PrimaryTouchTarget: Dp = 72.dp
    val TargetSpacing: Dp = 12.dp

    val MaterialShapes = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = Pill,
        medium = BentoTile,
        large = FloatingDock,
        extraLarge = FloatingDock,
    )
}

object AegisMotion {
    fun <T> expressiveSpring(reducedMotion: Boolean): FiniteAnimationSpec<T> {
        return if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        }
    }
}
