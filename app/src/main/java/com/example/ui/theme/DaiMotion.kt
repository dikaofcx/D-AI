package com.example.ui.theme

import android.animation.TimeInterpolator
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Calibrated iOS-style spring physics constants shared across Compose and WindowManager Views.
 *
 * Mapping to Apple UIKit / SwiftUI spring response:
 *   stiffness ≈ (2π / response)²
 *   dampingRatio ≈ dampingFraction (ζ)
 */
object DaiMotion {
    // Gliding capsule dock & indicator (response ≈ 0.32s, silky gentle settle)
    const val DOCK_DAMPING = 0.78f
    const val DOCK_STIFFNESS = 380f

    // Floating panels, sheets & orb expand (response ≈ 0.33s, fluid lift)
    const val PANEL_ENTER_DAMPING = 0.80f
    const val PANEL_ENTER_STIFFNESS = 360f

    // Floating panels/dock exit (firm, crisp settle without distracting bounce)
    const val PANEL_EXIT_DAMPING = 0.90f
    const val PANEL_EXIT_STIFFNESS = 460f

    // Tactile Apple pill press-release & icon pop (response ≈ 0.27s, responsive rebound)
    const val PRESS_DAMPING = 0.64f
    const val PRESS_STIFFNESS = 520f

    // Color, progress & state morphs
    const val STATE_DAMPING = 0.86f
    const val STATE_STIFFNESS = 440f

    fun floatSpec(
        dampingRatio: Float = STATE_DAMPING,
        stiffness: Float = STATE_STIFFNESS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<Float> =
        if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    fun dpSpec(
        dampingRatio: Float = DOCK_DAMPING,
        stiffness: Float = DOCK_STIFFNESS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<Dp> =
        if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    fun intOffsetSpec(
        dampingRatio: Float = PANEL_ENTER_DAMPING,
        stiffness: Float = PANEL_ENTER_STIFFNESS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<IntOffset> =
        if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    fun intSizeSpec(
        dampingRatio: Float = PANEL_ENTER_DAMPING,
        stiffness: Float = PANEL_ENTER_STIFFNESS,
        reducedMotion: Boolean = false
    ): FiniteAnimationSpec<IntSize> =
        if (reducedMotion) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    fun colorSpec(reducedMotion: Boolean = false): FiniteAnimationSpec<Color> =
        if (reducedMotion) snap() else spring(dampingRatio = STATE_DAMPING, stiffness = STATE_STIFFNESS)

    fun springRevealEnter(
        reducedMotion: Boolean = false,
        initialScale: Float = 0.95f
    ): EnterTransition = if (reducedMotion) {
        fadeIn(snap())
    } else {
        expandVertically(
            animationSpec = intSizeSpec(PANEL_ENTER_DAMPING, PANEL_ENTER_STIFFNESS)
        ) + scaleIn(
            initialScale = initialScale,
            animationSpec = floatSpec(PANEL_ENTER_DAMPING, PANEL_ENTER_STIFFNESS)
        ) + fadeIn(
            animationSpec = floatSpec(PANEL_EXIT_DAMPING, STATE_STIFFNESS)
        )
    }

    fun springRevealExit(
        reducedMotion: Boolean = false,
        targetScale: Float = 0.95f
    ): ExitTransition = if (reducedMotion) {
        fadeOut(snap())
    } else {
        shrinkVertically(
            animationSpec = intSizeSpec(PANEL_EXIT_DAMPING, PANEL_EXIT_STIFFNESS)
        ) + scaleOut(
            targetScale = targetScale,
            animationSpec = floatSpec(PANEL_EXIT_DAMPING, PANEL_EXIT_STIFFNESS)
        ) + fadeOut(
            animationSpec = floatSpec(PANEL_EXIT_DAMPING, PANEL_EXIT_STIFFNESS)
        )
    }
}

/**
 * Analytical damped harmonic oscillator [TimeInterpolator] for Android Views & WindowManager overlays.
 * Matches Compose / SwiftUI spring physics with zero external dependencies.
 */
class IosSpringInterpolator(
    val dampingRatio: Float = DaiMotion.PANEL_ENTER_DAMPING,
    val stiffness: Float = DaiMotion.PANEL_ENTER_STIFFNESS,
    val durationSeconds: Float = 0.42f
) : TimeInterpolator {

    private val omega: Double = sqrt(stiffness.coerceAtLeast(1f).toDouble())
    private val zeta: Double = dampingRatio.coerceIn(0.15f, 1.5f).toDouble()
    private val durationSec: Double = durationSeconds.coerceAtLeast(0.05f).toDouble()
    private val endpointNormalization: Double = evaluateRaw(1.0).let { if (it > 0.2) it else 1.0 }

    override fun getInterpolation(input: Float): Float {
        if (input <= 0f) return 0f
        if (input >= 1f) return 1f
        return (evaluateRaw(input.toDouble()) / endpointNormalization).toFloat()
    }

    private fun evaluateRaw(fraction: Double): Double {
        val t = fraction * durationSec
        return when {
            zeta < 1.0 -> {
                val underDampFactor = sqrt(1.0 - zeta * zeta)
                val omegaD = omega * underDampFactor
                val envelope = exp(-zeta * omega * t)
                1.0 - envelope * (cos(omegaD * t) + (zeta / underDampFactor) * sin(omegaD * t))
            }
            zeta == 1.0 -> {
                1.0 - exp(-omega * t) * (1.0 + omega * t)
            }
            else -> {
                val root = sqrt(zeta * zeta - 1.0)
                val r1 = -omega * (zeta - root)
                val r2 = -omega * (zeta + root)
                val c2 = r1 / (r1 - r2)
                val c1 = 1.0 - c2
                1.0 - (c1 * exp(r1 * t) + c2 * exp(r2 * t))
            }
        }
    }
}
