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
    val CardHero = RoundedCornerShape(24.dp)
    val BentoTile = RoundedCornerShape(20.dp)
    val Pill = RoundedCornerShape(14.dp)
    val Capsule = RoundedCornerShape(50)
    val FloatingDock = RoundedCornerShape(28.dp)
    val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val MorphedActive = RoundedCornerShape(18.dp)
    val BorderWidth: Dp = 1.dp

    /** Minimum touch target sizes for gloved / high-stress operation */
    val MinTouchTarget: Dp = 48.dp
    val GloveTouchTarget: Dp = 56.dp
    val PrimaryTouchTarget: Dp = 72.dp
    val TargetSpacing: Dp = 10.dp

    val MaterialShapes = Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = Pill,
        medium = BentoTile,
        large = CardHero,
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

    fun <T> spatialSpring(reducedMotion: Boolean): FiniteAnimationSpec<T> {
        return if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.82f,
                stiffness = Spring.StiffnessMedium,
            )
        }
    }

    fun <T> snappySpring(reducedMotion: Boolean): FiniteAnimationSpec<T> {
        return if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            )
        }
    }
}
