/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.designsystem.theme

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftBlurDefaults.DarkContainerOpacity
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftBlurDefaults.HaloDropFraction
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftBlurDefaults.LightContainerOpacity
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftBlurDefaults.NoiseFactor
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurDefaults
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.material3.Material3

/**
 * Where Docucraft blurs, and how much. Material has no blur tokens, so these stand in for elevation
 * where a surface floats over content that moves beneath it, because frosting tells the two apart
 * better than a shadow and keeps the content's colors in view. The surface keeps its Material color
 * role, translucent.
 *
 * The three kinds are frosted surfaces ([surfaceStyle] and [frosted]), halos ([blurHalo]) and
 * content out of focus (`Modifier.blur` with a `BlurRadiusSpec`). Below Android 12 nothing blurs, a
 * frosted surface falls back to a nearly opaque container color and content stays sharp. See
 * docs/blur.md.
 */
object DocucraftBlurDefaults {

    /**
     * The radius behind a frosted surface, enough that text beneath cannot be read without turning
     * its colors muddy.
     */
    val SurfaceRadius: Dp = 24.dp

    /**
     * The screen behind a sheet or a dialog, out of focus but still recognizable so that it is
     * clear what the overlay was opened from.
     */
    val BehindOverlayRadius: Dp = 12.dp

    /** A thumbnail under its title, at the bottom edge, where the text sits. */
    val BehindTitleRadius: Dp = 16.dp

    /**
     * How far a [blurHalo] reaches past its element. Wider than the shadow it replaces, because a
     * shadow shows over any background and a blur only over detail, so it needs room to be seen.
     */
    val HaloSpread: Dp = 32.dp

    /**
     * A menu's halo, wider than [HaloSpread] because a menu opens over more of the content and its
     * halo is all that separates the two.
     */
    val MenuHaloSpread: Dp = 36.dp

    /**
     * The halo's blur at the element's edge, easing to none at the end of its spread. Enough to
     * soften what is beside the element without smearing it, since past this the halo reads as an
     * effect rather than as depth.
     */
    val HaloRadius: Dp = 12.dp

    // How much further below its element the halo reaches than above it, as a fraction of its
    // spread, because Material's key light casts shadows downwards.
    private const val HaloDropFraction = 0.25f

    /** How far down a halo of [spread] is moved; see [HaloDropFraction]. */
    fun haloDrop(spread: Dp): Dp = spread * HaloDropFraction

    /** The room a halo of [spread] needs on every side of its element. */
    fun haloMargin(spread: Dp = HaloSpread): Dp = spread + haloDrop(spread)

    /**
     * A faint veil of the surface color over the halo's blur, fading with it, so a flat area, where
     * blur alone changes nothing, still shows a rim around the element. Kept low because a stronger
     * rim reads as a band with an edge of its own.
     */
    internal const val HaloVeilOpacity = 0.18f

    /** The halo's grain, for the same reason as [NoiseFactor], over a narrower blur. */
    internal const val HaloNoiseFactor = 0.04f

    /**
     * Whether [blurHalo] draws, which needs a radius that varies with distance, as Haze does from
     * Android 13. Where it does not, an element keeps the shadow the halo replaces.
     */
    val isHaloSupported: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            HazeBlurDefaults.isBlurEnabledByDefault()

    // How much of the container color covers the blur, enough for the content on it to keep its
    // contrast whatever scrolls beneath. A dark container needs more because light content shows
    // through it more.
    private const val LightContainerOpacity = 0.76f
    private const val DarkContainerOpacity = 0.82f

    // A little grain keeps a wide blur of flat colors from banding. It is below Haze's default
    // because Material surfaces are flat and more reads as texture.
    private const val NoiseFactor = 0.06f

    /**
     * A frosted [containerColor], which is what is behind the surface, blurred, under the container
     * color at a light or dark opacity. Pass the role the surface would have used as a solid color,
     * so that the frosted one sits at the same place in the color scheme.
     */
    @Composable
    @ReadOnlyComposable
    fun surfaceStyle(containerColor: Color): HazeBlurStyle =
        HazeBlurStyle.Material3(containerColor) {
            blurRadius(SurfaceRadius)
            noiseFactor(NoiseFactor)
            colorEffects(
                listOf(
                    HazeColorEffect.tint(
                        containerColor.copy(
                            alpha =
                                if (containerColor.luminance() >= 0.5f) LightContainerOpacity
                                else DarkContainerOpacity
                        )
                    )
                )
            )
        }
}

/**
 * Frosts this surface with [style], blurring what [state] records beneath it.
 *
 * The surface's own container must be transparent and its shadow gone. [HazeInput.Sources] reaches
 * across windows, so a menu popup still frosts the list it opened over, and the blur is clipped to
 * [shape] because it is drawn to the layout's rectangle.
 */
fun Modifier.frosted(
    state: HazeState,
    style: HazeBlurStyle,
    shape: Shape = RectangleShape,
): Modifier = clip(shape).hazeBlur(input = HazeInput.Sources(state), style = style)
