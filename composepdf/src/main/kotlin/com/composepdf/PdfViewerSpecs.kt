/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Direction in which pages are laid out and scrolled. */
enum class ScrollDirection {
    /** Pages are stacked vertically. */
    VERTICAL,

    /** Pages are laid out side by side. */
    HORIZONTAL,
}

/** How pages are fitted within the viewport at zoom `1f`. */
enum class FitMode {
    /** Scales each page to fill the viewport width. */
    WIDTH,

    /** Scales each page to fit the viewport height, so its width may extend beyond the viewport. */
    HEIGHT,

    /** Scales each page to fit entirely within the viewport, which may leave bands around it. */
    BOTH,

    /** Keeps each page's size relative to the largest page, so mixed-size documents keep theirs. */
    PROPORTIONAL,
}

/**
 * How pages are arranged: direction, fit, spacing and snapping.
 *
 * @property pageSnapping releasing a scroll near fit zoom settles on a page boundary, like a pager.
 *   It applies only while a whole page fits the viewport along the scroll axis.
 * @property contentPadding space kept clear at the edges for bars drawn over the viewer, as in a
 *   `LazyColumn`. Pages fit to the area inside it, and the first and last pages stop at the padding
 *   at the ends of the document but pass underneath while scrolling. It should stay constant while
 *   the bars show and hide, because changing it lays the document out again.
 */
@Immutable
data class PdfLayoutSpec(
    val scrollDirection: ScrollDirection = ScrollDirection.VERTICAL,
    val fitMode: FitMode = FitMode.WIDTH,
    val pageSpacing: Dp = PdfViewerDefaults.PageSpacing,
    val pageSnapping: Boolean = false,
    val contentPadding: PaddingValues = PaddingValues(0.dp),
)

/**
 * Zoom limits and double-tap behaviour.
 *
 * @property minZoom lowest committed zoom. Pinching below it is allowed while [overZoom] is on, and
 *   springs back on release.
 * @property doubleTapZoom zoom a double tap animates to near fit zoom, and a second double tap
 *   returns to fit
 * @property overZoom allows pinching past [minZoom] and [maxZoom] with resistance, springing back
 *   to the limit when the fingers lift
 */
@Immutable
data class PdfZoomSpec(
    val minZoom: Float = PdfViewerDefaults.MinZoom,
    val maxZoom: Float = PdfViewerDefaults.MaxZoom,
    val doubleTapZoom: Float = PdfViewerDefaults.DoubleTapZoom,
    val overZoom: Boolean = true,
)

/**
 * Which gestures the viewer responds to. All are on by default, and panning is always available.
 *
 * @property isZoomEnabled pinch zoom, and the panning of the centroid while pinching
 * @property isDoubleTapZoomEnabled a double tap toggles between fit and [PdfZoomSpec.doubleTapZoom]
 * @property isQuickScaleEnabled double tap and hold, then drag vertically to zoom continuously with
 *   one hand
 */
@Immutable
data class PdfGestureSpec(
    val isZoomEnabled: Boolean = true,
    val isDoubleTapZoomEnabled: Boolean = true,
    val isQuickScaleEnabled: Boolean = true,
    val isFlingEnabled: Boolean = true,
)

/**
 * Rendering quality and prefetch.
 *
 * @property quality oversampling of the base page bitmaps. At zoom `1f` a page is rasterized at
 *   `pageWidth × quality` pixels, capped internally.
 * @property prefetchDistance pages rendered ahead of the visible range in each direction, which
 *   trades memory for fewer blank pages during a fast scroll
 */
@Immutable
data class PdfRenderSpec(
    val quality: Float = PdfViewerDefaults.RenderQuality,
    val prefetchDistance: Int = PdfViewerDefaults.PrefetchDistance,
)
