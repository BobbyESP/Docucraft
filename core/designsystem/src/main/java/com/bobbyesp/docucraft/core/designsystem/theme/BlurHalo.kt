/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.designsystem.theme

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.offset
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.material3.Material3

/**
 * Lifts this element off the content beneath it with blur instead of a shadow.
 *
 * Does nothing below Android 13, so check [DocucraftBlurDefaults.isHaloSupported] and keep the
 * shadow there. [state] must not record this element, and [strength] is animated instead of the
 * halo joining the element's own enter and exit animation, which would cut it to the element's
 * bounds. See docs/blur.md.
 *
 * @param strength From 0 (none) to 1, scaling the blur radius and the opacity together so the blur
 *   builds up instead of fading in whole. At 0 the halo still keeps its place in the layout.
 * @param reserveSpace For a popup, whose window ends at its content, so the halo takes room around
 *   the element and whoever places the popup must make up for it.
 */
@Composable
fun Modifier.blurHalo(
    state: HazeState,
    shape: Shape,
    spread: Dp = DocucraftBlurDefaults.HaloSpread,
    strength: Float = 1f,
    reserveSpace: Boolean = false,
): Modifier {
    if (!DocucraftBlurDefaults.isHaloSupported) return this

    val density = LocalDensity.current
    val spreadPx = with(density) { spread.roundToPx() }
    val dropPx = with(density) { DocucraftBlurDefaults.haloDrop(spread).roundToPx() }
    // The halo's room on every side, its spread plus the drop it reaches further by below.
    val marginPx = spreadPx + dropPx
    val geometry = remember { HaloGeometry() }
    val progressive = remember(geometry) { HazeProgressive.forShader { geometry.shader(it) } }
    val style =
        DocucraftBlurDefaults.haloStyle(
            surface = MaterialTheme.colorScheme.surface,
            progressive = progressive,
            strength = strength.coerceIn(0f, 1f),
        )

    return this
        // Outer layout, the halo's area, which is the element grown by the margin on every side. It
        // is reported to the parent as the element alone unless the room is reserved.
        .layout { measurable, constraints ->
            val grow = 2 * marginPx
            // Reserved room is already in the constraints, so the element gets what is left.
            val placeable =
                measurable.measure(
                    if (reserveSpace) constraints else constraints.offset(grow, grow)
                )
            val element =
                Size(
                    (placeable.width - grow).toFloat(),
                    (placeable.height - grow).toFloat(),
                )
            geometry.update(
                nodeWidth = placeable.width.toFloat(),
                margin = marginPx.toFloat(),
                spread = spreadPx.toFloat(),
                drop = dropPx.toFloat(),
                outline = shape.createOutline(element, layoutDirection, this),
            )
            if (reserveSpace) {
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            } else {
                layout(placeable.width - grow, placeable.height - grow) {
                    placeable.place(-marginPx, -marginPx)
                }
            }
        }
        // The halo's own intensity reaches zero at its edge, so it never needs the extra room Haze
        // would otherwise blur beyond it.
        .hazeBlur(input = HazeInput.Sources(state), style = style, expandLayerBounds = false)
        // Inner layout, the element back at its own size in the middle of the halo's area.
        .layout { measurable, constraints ->
            val grow = 2 * marginPx
            val placeable = measurable.measure(constraints.offset(-grow, -grow))
            layout(placeable.width + grow, placeable.height + grow) {
                placeable.place(marginPx, marginPx)
            }
        }
}

/**
 * Where the halo is, read by the shader when Haze builds the effect. Written from layout and read
 * in draw, never in composition, so a moving element does not recompose anything.
 */
private class HaloGeometry {
    private var nodeWidth = 1f
    private var margin = 0f
    private var spread = 0f
    private var drop = 0f

    /** The element's corners, clockwise from the top-left, in the halo's pixels. */
    private val radii = FloatArray(4)

    private var shader: RuntimeShader? = null

    fun update(nodeWidth: Float, margin: Float, spread: Float, drop: Float, outline: Outline) {
        this.nodeWidth = nodeWidth.coerceAtLeast(1f)
        this.margin = margin
        this.spread = spread
        this.drop = drop
        when (outline) {
            is Outline.Rounded -> {
                val rect = outline.roundRect
                radii[0] = rect.topLeftCornerRadius.x
                radii[1] = rect.topRightCornerRadius.x
                radii[2] = rect.bottomRightCornerRadius.x
                radii[3] = rect.bottomLeftCornerRadius.x
            }
            // A rectangle, or a path the distance cannot follow, takes its bounds, square.
            else -> radii.fill(0f)
        }
    }

    /**
     * Haze asks at the size it blurs at, which is smaller than the layout when it samples down, so
     * every length is scaled to it.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun shader(size: Size): RuntimeShader {
        // Only reached where isHaloSupported, which is Android 13 and up.
        @Suppress("NewApi") val shader = shader ?: haloShader().also { shader = it }
        val scale = size.width / nodeWidth
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("margin", margin * scale)
        shader.setFloatUniform("spread", (spread * scale).coerceAtLeast(1f))
        shader.setFloatUniform("drop", drop * scale)
        shader.setFloatUniform(
            "radii",
            radii[0] * scale,
            radii[1] * scale,
            radii[2] * scale,
            radii[3] * scale,
        )
        return shader
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun haloShader(): RuntimeShader = RuntimeShader(HaloShaderSource)

/**
 * The halo's intensity at each point, from the signed distance to the element's rounded rectangle,
 * which sits `margin` in from every edge. It is 1 inside the element and decays exponentially to 0
 * `spread` away, measured from the element moved down by `drop`. The radius is under a pixel at the
 * edge, so the decay needs no flat end. See docs/blur.md.
 */
private const val HaloShaderSource =
    """
uniform float2 size;
uniform float margin;
uniform float spread;
uniform float drop;
uniform float4 radii;

half4 main(float2 position) {
    float2 center = size * 0.5;
    float2 halfExtent = max(center - margin, float2(0.0));
    float2 fromCenter = position - center - float2(0.0, drop);

    float radius = fromCenter.x < 0.0
        ? (fromCenter.y < 0.0 ? radii.x : radii.w)
        : (fromCenter.y < 0.0 ? radii.y : radii.z);
    radius = min(radius, min(halfExtent.x, halfExtent.y));

    float2 q = abs(fromCenter) - halfExtent + radius;
    float distance = min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - radius;

    // e^(-3t), rescaled so that it is exactly 1 at the element and 0 at the halo's edge.
    float t = clamp(distance / spread, 0.0, 1.0);
    float intensity = (exp(-3.0 * t) - 0.049787) / (1.0 - 0.049787);
    return half4(0.0, 0.0, 0.0, clamp(intensity, 0.0, 1.0));
}
"""

/**
 * The halo's look: blur, grain and a faint veil of the surface, all fading with the intensity, and
 * all scaled by [strength] while the halo comes into focus.
 */
@Composable
internal fun DocucraftBlurDefaults.haloStyle(
    surface: Color,
    progressive: HazeProgressive,
    strength: Float,
): HazeBlurStyle =
    HazeBlurStyle.Material3(surface) {
        blurRadius(HaloRadius * strength)
        noiseFactor(HaloNoiseFactor)
        colorEffects(listOf(HazeColorEffect.tint(surface.copy(alpha = HaloVeilOpacity))))
        progressive(progressive)
        alpha(strength)
    }
