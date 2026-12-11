/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Visual appearance of the viewer. [PdfViewerDefaults.style] builds one that follows the current
 * Material theme.
 *
 * @property containerColor the background around the pages, where [Color.Unspecified] leaves the
 *   host's background visible
 * @property pageColor the paper under each page, seen through transparent PDFs and while a page
 *   renders, and inverted in [nightMode]
 * @property pageShadowColor [Color.Transparent] disables the shadow
 * @property nightMode inverts page colors, and leaves [containerColor] and the indicators alone
 * @property scrollIndicator the auto-hiding scrollbar, or `null` for none
 * @property showPageLoadingIndicator an indicator centred on pages that have not rendered yet
 */
@Immutable
data class PdfViewerStyle(
    val containerColor: Color = Color.Unspecified,
    val pageColor: Color = Color.White,
    val pageCornerRadius: Dp = 0.dp,
    val pageShadowColor: Color = Color(0x33000000),
    val nightMode: Boolean = false,
    val scrollIndicator: PdfScrollIndicatorStyle? = PdfScrollIndicatorStyle(),
    val showPageLoadingIndicator: Boolean = true,
)

/**
 * Appearance of the auto-hiding scroll indicator.
 *
 * @property padding distance from the viewport edge
 * @property minLength shortest the thumb gets, so it stays visible in huge documents
 */
@Immutable
data class PdfScrollIndicatorStyle(
    val color: Color = Color(0x80808080),
    val thickness: Dp = 4.dp,
    val padding: Dp = 4.dp,
    val minLength: Dp = 48.dp,
)
