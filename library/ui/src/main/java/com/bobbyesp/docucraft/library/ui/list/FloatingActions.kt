/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.ui.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftBlurDefaults

/**
 * Shows and hides what floats over a list as Material does a FAB, scaled from their corner and
 * faded.
 *
 * It avoids `animateFloatingActionButton`, which renews its recording of the content only when its
 * own size changes. What changes inside, such as a button shrinking in a row or a scan button
 * showing that it scans, would stay drawn as it was.
 */
@Composable
fun Modifier.showFloatingActions(visible: Boolean): Modifier {
    val motionScheme = MaterialTheme.motionScheme
    val scale =
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = motionScheme.fastSpatialSpec(),
            label = "FloatingActionsScale",
        )
    val alpha =
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = motionScheme.fastEffectsSpec(),
            label = "FloatingActionsAlpha",
        )
    val bottomEnd =
        TransformOrigin(
            pivotFractionX = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f,
            pivotFractionY = 1f,
        )

    return this
        // Takes no room once hidden, so the scaffold skips it and nothing is left to tap.
        .layout { measurable, constraints ->
            if (alpha.value == 0f) {
                layout(0, 0) {}
            } else {
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
        }
        .graphicsLayer {
            this.alpha = alpha.value
            val shown = lerp(HiddenActionsScale, 1f, scale.value)
            scaleX = shown
            scaleY = shown
            transformOrigin = bottomEnd
            // A buffer of its own would cut the buttons' shadows to its bounds, and they never
            // overlap, so none shows through another.
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
}

private const val HiddenActionsScale = 0.2f

/** No elevation in any state where a halo lifts the button, and Material's where none can. */
val HaloFabElevation: FloatingActionButtonElevation
    @Composable
    get() =
        if (DocucraftBlurDefaults.isHaloSupported) {
            FloatingActionButtonDefaults.elevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
                focusedElevation = 0.dp,
                hoveredElevation = 0.dp,
            )
        } else {
            FloatingActionButtonDefaults.elevation()
        }
