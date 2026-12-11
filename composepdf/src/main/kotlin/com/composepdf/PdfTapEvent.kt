/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset

/**
 * A tap or long-press on the viewer, resolved against the document layout.
 *
 * @property position the touch in viewer coordinates, in pixels
 * @property pageIndex the page under the touch, or `null` when it landed on the background around
 *   the pages
 * @property pagePosition the touch on the page, normalized to `[0, 1] × [0, 1]` from the top left,
 *   or `null` when [pageIndex] is `null`. It does not change with zoom, so it maps a tap to the
 *   page's content.
 */
@Immutable
data class PdfTapEvent(
    val position: Offset,
    val pageIndex: Int?,
    val pagePosition: Offset?,
)
