/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.motion

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftBlurDefaults
import com.bobbyesp.docucraft.core.navigation.DocucraftNavDisplay

/**
 * One destination slides out as the next slides in, locked together like a sliding door at full
 * width, with the same timing and no fade.
 *
 * The full width is not decoration. On a pop `NavDisplay` leaves the outgoing destination on top,
 * and a faded-out one is invisible but still full size and hit-testable, so it would swallow the
 * taps meant for the screen underneath. One that travels the whole way cannot.
 *
 * Screens contribute nothing here; a destination that needs to move differently says so in its own
 * `entry` metadata, which `NavDisplay` prefers over this. Those motions, [SharedElementMotion] and
 * [RisingMotion], are defined in this file too.
 */
@Immutable
class NavigationMotion internal constructor() {

    /** The new destination arrives from the right, the current one leaves to the left. */
    fun forward(): ContentTransform = slide(arrivingFromTheRight = true)

    /** Going back runs the same door the other way. */
    fun backward(): ContentTransform = slide(arrivingFromTheRight = false)

    /**
     * The same motion as [backward], because it is the same journey. Mirroring it on the swipe edge
     * would make a right-edge swipe play [forward], so it ignores the edge, as the platform's own
     * default does.
     */
    fun predictiveBack(): ContentTransform = backward()

    private fun slide(arrivingFromTheRight: Boolean): ContentTransform {
        val arrivesFrom = if (arrivingFromTheRight) 1 else -1
        val leavesTowards = -arrivesFrom

        return slideInHorizontally(TRAVEL) { width -> arrivesFrom * width }
            .togetherWith(slideOutHorizontally(TRAVEL) { width -> leavesTowards * width })
    }

    private companion object {

        // A duration rather than the theme's spring, because `MotionScheme.expressive()` bounces
        // and its tail outlasts the movement while `NavDisplay` holds both destinations composed.
        // The easing is Material's emphasized, as elsewhere in the app.
        val TRAVEL: FiniteAnimationSpec<IntOffset> =
            tween(durationMillis = 250, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
    }
}

@Composable fun rememberNavigationMotion(): NavigationMotion = remember { NavigationMotion() }

/**
 * Moving between two destinations through an element they share, such as a search bar growing into
 * a search screen, so the element carries the motion and the destinations around it only
 * cross-fade.
 *
 * The door slide above would fight the element, dragging the whole screen sideways while the bar
 * morphs upward. Both ends use this so that the element's bounds and the fade share one clock,
 * because a shared element is drawn in flight only while the destinations animate, and one that
 * outlived them would snap to its end.
 */
object SharedElementMotion {

    /** Entry metadata for the destination reached through the shared element. */
    fun metadata(): Map<String, Any> =
        NavDisplay.transitionSpec { crossFade() } +
            NavDisplay.popTransitionSpec { crossFade() } +
            NavDisplay.predictivePopTransitionSpec { crossFade() }

    /** For the element's bounds on both destinations. */
    val bounds: BoundsTransform = BoundsTransform { _, _ -> tween(DURATION, easing = Emphasized) }

    private fun crossFade(): ContentTransform =
        fadeIn(tween(DURATION, easing = Emphasized)) togetherWith
            fadeOut(tween(DURATION, easing = Emphasized))

    private const val DURATION = 350
    private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/**
 * A destination that rises from the bottom edge over what is on screen and sinks back when left. It
 * suits something that interrupts what the user was doing rather than following from it, such as a
 * review shown as a scanner closes. A step forward slides in from the side, so rising from the
 * bottom marks a destination as coming from elsewhere.
 *
 * What is underneath does not move. It is held where it is while the destination travels over it,
 * and is there, unmoved, when the destination leaves.
 */
object RisingMotion {

    /** Entry metadata for the destination that rises. */
    fun metadata(): Map<String, Any> =
        NavDisplay.transitionSpec { rise() } +
            NavDisplay.popTransitionSpec { sink() } +
            NavDisplay.predictivePopTransitionSpec { sink() }

    private fun rise(): ContentTransform =
        slideInVertically(tween(DURATION, easing = Emphasized)) { height -> height } togetherWith
            hold()

    // A fade that goes nowhere keeps what is underneath on screen while the destination travels,
    // because with no exit at all it would be gone on the first frame and the destination would
    // rise over nothing.
    private fun hold(): ExitTransition = fadeOut(tween(DURATION), targetAlpha = 1f)

    // Leaves the whole way, as the door slide does, because one that only faded would stay on top,
    // invisible, and take the taps meant for what is under it.
    private fun sink(): ContentTransform =
        EnterTransition.None togetherWith
            slideOutVertically(tween(DURATION, easing = Emphasized)) { height -> height }

    private const val DURATION = 350
    private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/**
 * The scope shared elements animate in, one per [DocucraftNavDisplay]. Null outside one, as in a
 * preview, where [sharedBoundsAcrossDestinations] simply does nothing.
 */
val LocalNavSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * Whether this destination has finished arriving, for work that would fight the transition if it
 * ran during it, such as raising the keyboard while a shared element is still in flight. Always
 * true outside a [DocucraftNavDisplay], where nothing arrives.
 */
@Composable
fun isDestinationSettled(): Boolean {
    if (LocalNavSharedTransitionScope.current == null) return true

    return !LocalNavAnimatedContentScope.current.transition.isRunning
}

/**
 * Marks this as the same element as the one under [key] on another destination, so moving between
 * them morphs one into the other with [SharedElementMotion].
 *
 * Uses bounds rather than a shared element because the two ends look different, such as a button on
 * one side and a text field on the other, so each keeps its own content and only the container
 * travels, clipped to [shape] throughout.
 */
@Composable
fun Modifier.sharedBoundsAcrossDestinations(key: Any, shape: Shape): Modifier {
    val sharedTransitionScope = LocalNavSharedTransitionScope.current ?: return this
    val animatedVisibilityScope = LocalNavAnimatedContentScope.current

    return with(sharedTransitionScope) {
        this@sharedBoundsAcrossDestinations.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = SharedElementMotion.bounds,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}

/**
 * Takes what is behind a sheet or a dialog out of focus while it is open, together with its scrim.
 *
 * The overlay is a window of its own that nothing drawn here reaches, so it stays a solid surface
 * while only this window's content blurs. Below Android 12 nothing blurs and the scrim alone sets
 * the overlay apart. See docs/motion.md.
 */
@Composable
fun Modifier.outOfFocusBehindOverlay(overlayShowing: Boolean): Modifier {
    // Uses the scheme's effects spec, which never overshoots, because a radius that bounced would
    // sharpen the screen again for a moment.
    val blurRadius =
        animateDpAsState(
            targetValue = if (overlayShowing) DocucraftBlurDefaults.BehindOverlayRadius else 0.dp,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "OutOfFocusBehindOverlay",
        )

    // Blurs only while there is a radius, because the blur puts everything under it in a layer of
    // its own. The radius is read in the blur's own block, so it animates without recomposing.
    val blurring by remember { derivedStateOf { blurRadius.value > 0.dp } }
    return if (blurring) blur { blurRadiusSpec = BlurRadiusSpec.uniform(blurRadius.value) }
    else this
}
