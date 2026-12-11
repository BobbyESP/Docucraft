/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf.internal.logic

import android.util.Size
import androidx.compose.ui.geometry.Offset
import com.composepdf.FitMode
import com.composepdf.ScrollDirection
import kotlin.math.min

/**
 * An immutable, pure snapshot of the document layout at zoom `1f`.
 *
 * It converts between document and screen coordinates and answers spatial queries such as
 * visibility, hit testing and pan clamping. A new snapshot is built whenever the viewport, the
 * pages, the spacing or the [FitMode] change.
 *
 * @property pageSizes the original size of each PDF page
 * @property pageOffsets the Y (vertical) or X (horizontal) offset of each page in document space
 * @property pageHeights the height of each page after [FitMode]
 * @property pageWidths the width of each page after [FitMode]
 * @property totalDocumentSize the extent of the scrollable area along the scroll axis, with spacing
 * @property corridorBreadth the extent across the scroll axis of the widest (or tallest) page
 */
internal class PageLayoutSnapshot(
    val pageSizes: List<Size>,
    val pageOffsets: FloatArray,
    val pageHeights: FloatArray,
    val pageWidths: FloatArray,
    val totalDocumentSize: Float,
    val corridorBreadth: Float,
    val viewport: ViewportMetrics,
    val pageSpacingPx: Float,
    val scrollDirection: ScrollDirection,
) {
    val isEmpty: Boolean
        get() = pageSizes.isEmpty() || !viewport.isReady

    fun pageHeightPx(index: Int): Float = pageHeights.getOrNull(index) ?: viewport.height

    fun pageWidthPx(index: Int): Float = pageWidths.getOrNull(index) ?: viewport.width

    fun pageTopDocY(index: Int): Float =
        if (scrollDirection == ScrollDirection.VERTICAL) {
            pageOffsets.getOrNull(index) ?: 0f
        } else 0f

    fun pageLeftDocX(index: Int): Float =
        if (scrollDirection == ScrollDirection.HORIZONTAL) {
            pageOffsets.getOrNull(index) ?: 0f
        } else 0f

    fun visiblePageIndices(panX: Float, panY: Float, zoom: Float): IntRange {
        if (isEmpty || zoom <= 0f) return IntRange.EMPTY

        val margin = pageSpacingPx * 0.5f

        return if (scrollDirection == ScrollDirection.VERTICAL) {
            val docTop = (-panY / zoom) - margin
            val docBottom = ((viewport.height - panY) / zoom) + margin
            val first = firstIntersectingPage(docTop)
            val last = lastIntersectingPage(docBottom)
            if (first == -1 || last == -1 || first > last) IntRange.EMPTY else first..last
        } else {
            val docLeft = (-panX / zoom) - margin
            val docRight = ((viewport.width - panX) / zoom) + margin
            val first = firstIntersectingPage(docLeft)
            val last = lastIntersectingPage(docRight)
            if (first == -1 || last == -1 || first > last) IntRange.EMPTY else first..last
        }
    }

    /** Index of the page under the given screen point, or `-1` when the point is not on a page. */
    fun pageAtScreenPoint(
        screenX: Float,
        screenY: Float,
        panX: Float,
        panY: Float,
        zoom: Float,
    ): Int {
        if (isEmpty || zoom <= 0f) return -1

        val docX = (screenX - panX) / zoom
        val docY = (screenY - panY) / zoom

        val pageIndex =
            if (scrollDirection == ScrollDirection.VERTICAL) {
                pageIndexAtDocumentOffset(docY)
            } else {
                pageIndexAtDocumentOffset(docX)
            }

        if (pageIndex == -1) return -1

        val pageTop = pageTopDocY(pageIndex)
        val pageLeft = pageLeftDocX(pageIndex)
        val pageWidth = pageWidthPx(pageIndex)
        val pageHeight = pageHeightPx(pageIndex)

        val over =
            if (scrollDirection == ScrollDirection.VERTICAL) {
                val actualPageLeft = panX + (corridorBreadth - pageWidth) * zoom / 2f
                docY >= pageTop &&
                    docY <= pageTop + pageHeight &&
                    screenX >= actualPageLeft &&
                    screenX <= actualPageLeft + pageWidth * zoom
            } else {
                val actualPageTop = panY + (corridorBreadth - pageHeight) * zoom / 2f
                docX >= pageLeft &&
                    docX <= pageLeft + pageWidth &&
                    screenY >= actualPageTop &&
                    screenY <= actualPageTop + pageHeight * zoom
            }
        return if (over) pageIndex else -1
    }

    /** Screen X of the page's left edge, given the current transform. */
    fun pageScreenLeft(index: Int, panX: Float, zoom: Float): Float =
        if (scrollDirection == ScrollDirection.VERTICAL) {
            panX + (corridorBreadth - pageWidthPx(index)) * zoom / 2f
        } else {
            pageLeftDocX(index) * zoom + panX
        }

    /** Screen Y of the page's top edge, given the current transform. */
    fun pageScreenTop(index: Int, panY: Float, zoom: Float): Float =
        if (scrollDirection == ScrollDirection.VERTICAL) {
            pageTopDocY(index) * zoom + panY
        } else {
            panY + (corridorBreadth - pageHeightPx(index)) * zoom / 2f
        }

    /** Screen X of the centre of the padded content area. */
    private fun contentCenterX(): Float = viewport.padding.left + viewport.contentWidth / 2f

    /** Screen Y of the centre of the padded content area. */
    private fun contentCenterY(): Float = viewport.padding.top + viewport.contentHeight / 2f

    fun clampPan(panX: Float, panY: Float, zoom: Float): PanPosition {
        if (!viewport.isReady) return PanPosition(panX, panY)

        val scaledWidth: Float
        val scaledHeight: Float

        if (scrollDirection == ScrollDirection.VERTICAL) {
            scaledWidth = corridorBreadth * zoom
            scaledHeight = totalDocumentSize * zoom
        } else {
            scaledWidth = totalDocumentSize * zoom
            scaledHeight = corridorBreadth * zoom
        }

        // Content settles inside the padded area, so the first and last pages stop at the padding
        // and not at the viewport's edge, and a document smaller than the area is centred in it.
        // Pages still draw across the whole viewport while scrolling.
        val padding = viewport.padding
        val clampedX =
            if (scaledWidth <= viewport.contentWidth) {
                padding.left + (viewport.contentWidth - scaledWidth) / 2f
            } else {
                panX.coerceIn(padding.left + viewport.contentWidth - scaledWidth, padding.left)
            }

        val clampedY =
            if (scaledHeight <= viewport.contentHeight) {
                padding.top + (viewport.contentHeight - scaledHeight) / 2f
            } else {
                panY.coerceIn(padding.top + viewport.contentHeight - scaledHeight, padding.top)
            }

        return PanPosition(clampedX, clampedY)
    }

    fun centeredPanForPage(pageIndex: Int, zoom: Float): PanPosition {
        val safeIndex = pageIndex.coerceIn(0, (pageSizes.size - 1).coerceAtLeast(0))
        val pageWidth = pageWidthPx(safeIndex)
        val pageHeight = pageHeightPx(safeIndex)
        val pageTop = pageTopDocY(safeIndex)
        val pageLeft = pageLeftDocX(safeIndex)

        return if (scrollDirection == ScrollDirection.VERTICAL) {
            val centeredPanY = contentCenterY() - (pageTop + pageHeight / 2f) * zoom
            val centeredPanX = contentCenterX() - (corridorBreadth * zoom / 2f)
            PanPosition(centeredPanX, centeredPanY)
        } else {
            val centeredPanX = contentCenterX() - (pageLeft + pageWidth / 2f) * zoom
            val centeredPanY = contentCenterY() - (corridorBreadth * zoom / 2f)
            PanPosition(centeredPanX, centeredPanY)
        }
    }

    /**
     * The pan that brings [position] on page [pageIndex], normalized to the page, to the start of
     * the content area along the scroll axis, where readers put a link's target. The other axis
     * keeps the current pan unless the point would be off screen, and then centres it. Without a
     * position, the page's start goes there. It is not clamped, so the caller's clamp decides how
     * close the end of the document lets it get.
     */
    fun panForPagePoint(
        pageIndex: Int,
        position: Offset?,
        panX: Float,
        panY: Float,
        zoom: Float,
    ): PanPosition {
        val page = pageIndex.coerceIn(0, (pageSizes.size - 1).coerceAtLeast(0))
        val docX = pageLeftDocX(page) + (position?.x ?: 0f) * pageWidthPx(page)
        val docY = pageTopDocY(page) + (position?.y ?: 0f) * pageHeightPx(page)
        val padding = viewport.padding

        fun keepOrCentre(pan: Float, doc: Float, start: Float, length: Float, centre: Float) =
            if (position == null || (pan + doc * zoom) in start..(start + length)) pan
            else centre - doc * zoom

        return if (scrollDirection == ScrollDirection.VERTICAL) {
            PanPosition(
                x =
                    keepOrCentre(
                        panX,
                        docX,
                        padding.left,
                        viewport.contentWidth,
                        contentCenterX(),
                    ),
                y = padding.top - docY * zoom,
            )
        } else {
            PanPosition(
                x = padding.left - docX * zoom,
                y =
                    keepOrCentre(
                        panY,
                        docY,
                        padding.top,
                        viewport.contentHeight,
                        contentCenterY(),
                    ),
            )
        }
    }

    /**
     * Where the centre of the content area falls in the document, as a page and how far into it
     * along the scroll axis.
     *
     * Pan values only mean something for the viewport and layout that produced them, while this
     * survives a rotation or a new fit mode. It anchors at the centre because that is where
     * [currentPageAtViewportCenter] reads the current page, and anchoring elsewhere would change
     * the current page across a rotation. [panForAnchor] is the inverse.
     */
    fun anchorAtContentCenter(panX: Float, panY: Float, zoom: Float): PageAnchor? {
        if (isEmpty || zoom <= 0f) return null

        val vertical = scrollDirection == ScrollDirection.VERTICAL
        val offset = (if (vertical) contentCenterY() - panY else contentCenterX() - panX) / zoom
        val page = pageIndexAtDocumentOffset(offset).coerceIn(0, pageOffsets.lastIndex)
        val length = if (vertical) pageHeightPx(page) else pageWidthPx(page)
        val fraction =
            if (length > 0f) ((offset - pageOffsets[page]) / length).coerceIn(0f, 1f) else 0f
        return PageAnchor(page, fraction)
    }

    /**
     * The pan that puts [anchor] at the centre of the content area, with the document corridor
     * centred across the other axis. It is not clamped, so at the end of the document the caller's
     * clamp decides how close it can get.
     */
    fun panForAnchor(anchor: PageAnchor, zoom: Float): PanPosition {
        val page = anchor.pageIndex.coerceIn(0, (pageSizes.size - 1).coerceAtLeast(0))

        return if (scrollDirection == ScrollDirection.VERTICAL) {
            PanPosition(
                x = contentCenterX() - (corridorBreadth * zoom / 2f),
                y =
                    contentCenterY() -
                        (pageTopDocY(page) + anchor.fraction * pageHeightPx(page)) * zoom,
            )
        } else {
            PanPosition(
                x =
                    contentCenterX() -
                        (pageLeftDocX(page) + anchor.fraction * pageWidthPx(page)) * zoom,
                y = contentCenterY() - (corridorBreadth * zoom / 2f),
            )
        }
    }

    fun fitDocumentZoom(fitMode: FitMode, minZoom: Float, maxZoom: Float): Float {
        if (isEmpty) return minZoom

        val docWidth =
            if (scrollDirection == ScrollDirection.VERTICAL) corridorBreadth else totalDocumentSize
        val docHeight =
            if (scrollDirection == ScrollDirection.VERTICAL) totalDocumentSize else corridorBreadth

        if (docWidth <= 0f || docHeight <= 0f) return minZoom

        val zoom =
            when (fitMode) {
                FitMode.WIDTH,
                FitMode.PROPORTIONAL -> viewport.contentWidth / docWidth

                FitMode.HEIGHT -> viewport.contentHeight / docHeight
                FitMode.BOTH ->
                    min(viewport.contentWidth / docWidth, viewport.contentHeight / docHeight)
            }
        return zoom.coerceIn(minZoom, maxZoom)
    }

    fun fitPageZoom(pageIndex: Int, fitMode: FitMode, minZoom: Float, maxZoom: Float): Float {
        if (isEmpty) return minZoom

        val safeIndex = pageIndex.coerceIn(0, pageSizes.lastIndex)
        val baseWidth = pageWidthPx(safeIndex).takeIf { it > 0f } ?: return minZoom
        val baseHeight = pageHeightPx(safeIndex).takeIf { it > 0f } ?: return minZoom

        val zoom =
            when (fitMode) {
                FitMode.WIDTH,
                FitMode.PROPORTIONAL -> viewport.contentWidth / baseWidth

                FitMode.HEIGHT -> viewport.contentHeight / baseHeight
                FitMode.BOTH ->
                    min(viewport.contentWidth / baseWidth, viewport.contentHeight / baseHeight)
            }
        return zoom.coerceIn(minZoom, maxZoom)
    }

    fun currentPageAtViewportCenter(panX: Float, panY: Float, zoom: Float): Int? {
        if (isEmpty || zoom <= 0f) return null

        val centerOffset =
            if (scrollDirection == ScrollDirection.VERTICAL) {
                (contentCenterY() - panY) / zoom
            } else {
                (contentCenterX() - panX) / zoom
            }

        val pageIndex = pageIndexAtDocumentOffset(centerOffset)
        return pageIndex.takeIf { it >= 0 }?.coerceIn(0, pageOffsets.lastIndex)
    }

    private fun firstIntersectingPage(offset: Float): Int {
        var low = 0
        var high = pageOffsets.lastIndex
        var first = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (
                pageOffsets[mid] +
                    (if (scrollDirection == ScrollDirection.VERTICAL) pageHeights[mid]
                    else pageWidths[mid]) >= offset
            ) {
                first = mid
                high = mid - 1
            } else {
                low = mid + 1
            }
        }
        return first
    }

    private fun lastIntersectingPage(offset: Float): Int {
        var low = 0
        var high = pageOffsets.lastIndex
        var last = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (pageOffsets[mid] <= offset) {
                last = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return last
    }

    private fun pageIndexAtDocumentOffset(offset: Float): Int {
        var low = 0
        var high = pageOffsets.lastIndex
        var pageIndex = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (pageOffsets[mid] <= offset) {
                pageIndex = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return pageIndex
    }

    companion object {
        fun empty(viewport: ViewportMetrics = ViewportMetrics()): PageLayoutSnapshot =
            PageLayoutSnapshot(
                pageSizes = emptyList(),
                pageOffsets = FloatArray(0),
                pageHeights = FloatArray(0),
                pageWidths = FloatArray(0),
                totalDocumentSize = 0f,
                corridorBreadth = viewport.width,
                viewport = viewport,
                pageSpacingPx = 0f,
                scrollDirection = ScrollDirection.VERTICAL,
            )

        /** Fits pages to the padded content area, not to the whole viewport. */
        fun build(
            pageSizes: List<Size>,
            viewport: ViewportMetrics,
            fitMode: FitMode,
            pageSpacingPx: Float,
            scrollDirection: ScrollDirection,
        ): PageLayoutSnapshot {
            if (pageSizes.isEmpty() || !viewport.isReady)
                return empty(viewport).copy(scrollDirection = scrollDirection)

            val count = pageSizes.size
            val pageOffsets = FloatArray(count)
            val pageHeights = FloatArray(count)
            val pageWidths = FloatArray(count)

            val maxPdfWidth = pageSizes.maxOfOrNull { it.width }?.toFloat() ?: 1f
            val maxPdfHeight = pageSizes.maxOfOrNull { it.height }?.toFloat() ?: 1f

            var currentOffset = 0f
            var maxBreadth = 0f

            for (index in 0 until count) {
                val pageSize = pageSizes[index]
                val pdfWidth = pageSize.width.toFloat()
                val pdfHeight = pageSize.height.toFloat()
                val aspectRatio = pdfWidth / pdfHeight

                val (baseWidth, baseHeight) =
                    when (fitMode) {
                        FitMode.WIDTH ->
                            viewport.contentWidth to (viewport.contentWidth / aspectRatio)

                        FitMode.HEIGHT ->
                            (viewport.contentHeight * aspectRatio) to viewport.contentHeight

                        FitMode.BOTH -> {
                            val scale =
                                min(
                                    viewport.contentWidth / pdfWidth,
                                    viewport.contentHeight / pdfHeight,
                                )
                            (pdfWidth * scale) to (pdfHeight * scale)
                        }

                        FitMode.PROPORTIONAL -> {
                            if (scrollDirection == ScrollDirection.VERTICAL) {
                                val scale = viewport.contentWidth / maxPdfWidth
                                (pdfWidth * scale) to (pdfHeight * scale)
                            } else {
                                val scale = viewport.contentHeight / maxPdfHeight
                                (pdfWidth * scale) to (pdfHeight * scale)
                            }
                        }
                    }

                pageWidths[index] = baseWidth
                pageHeights[index] = baseHeight
                pageOffsets[index] = currentOffset

                if (scrollDirection == ScrollDirection.VERTICAL) {
                    currentOffset += baseHeight + pageSpacingPx
                    maxBreadth = maxOf(maxBreadth, baseWidth)
                } else {
                    currentOffset += baseWidth + pageSpacingPx
                    maxBreadth = maxOf(maxBreadth, baseHeight)
                }
            }

            return PageLayoutSnapshot(
                pageSizes = pageSizes,
                pageOffsets = pageOffsets,
                pageHeights = pageHeights,
                pageWidths = pageWidths,
                totalDocumentSize = (currentOffset - pageSpacingPx).coerceAtLeast(0f),
                corridorBreadth = maxBreadth,
                viewport = viewport,
                pageSpacingPx = pageSpacingPx,
                scrollDirection = scrollDirection,
            )
        }
    }

    fun copy(
        pageSizes: List<Size> = this.pageSizes,
        pageOffsets: FloatArray = this.pageOffsets,
        pageHeights: FloatArray = this.pageHeights,
        pageWidths: FloatArray = this.pageWidths,
        totalDocumentSize: Float = this.totalDocumentSize,
        corridorBreadth: Float = this.corridorBreadth,
        viewport: ViewportMetrics = this.viewport,
        pageSpacingPx: Float = this.pageSpacingPx,
        scrollDirection: ScrollDirection = this.scrollDirection,
    ) =
        PageLayoutSnapshot(
            pageSizes,
            pageOffsets,
            pageHeights,
            pageWidths,
            totalDocumentSize,
            corridorBreadth,
            viewport,
            pageSpacingPx,
            scrollDirection,
        )
}

/**
 * Viewport metrics used by layout and tile planning.
 *
 * @property padding space kept clear at the edges for the host's bars
 *   (`PdfLayoutSpec.contentPadding`), where pages fit and settle but still draw underneath while
 *   scrolling
 */
internal data class ViewportMetrics(
    val width: Float = 0f,
    val height: Float = 0f,
    val padding: ContentPaddingPx = ContentPaddingPx.Zero,
) {
    /** The part of the viewport pages are fitted to. */
    val contentWidth: Float
        get() = (width - padding.left - padding.right).coerceAtLeast(0f)

    val contentHeight: Float
        get() = (height - padding.top - padding.bottom).coerceAtLeast(0f)

    val isReady: Boolean
        get() = contentWidth > 0f && contentHeight > 0f
}

/** `PdfLayoutSpec.contentPadding`, resolved to pixels for the current density and direction. */
internal data class ContentPaddingPx(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    companion object {
        val Zero = ContentPaddingPx()
    }
}

internal data class PanPosition(val x: Float, val y: Float)

/**
 * A reading position that does not depend on the viewport, as a page and a point along it. The
 * fraction runs along the scroll axis from 0 at the leading edge to 1 at the trailing edge.
 */
internal data class PageAnchor(val pageIndex: Int, val fraction: Float)
