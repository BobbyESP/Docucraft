/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf.internal.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import com.composepdf.PdfRenderers

/**
 * Low-level rasterization of pages and tiles into pooled [Bitmap]s. Pixel production only; all
 * visual effects (night mode, scaling) happen at draw time in the UI.
 */
internal class PageRenderer(private val pool: BitmapPool) {

    fun renderBasePage(page: PdfRenderer.Page, targetWidth: Int, targetHeight: Int): Bitmap {
        val bitmap = pool.get(targetWidth, targetHeight)
        bitmap.eraseColor(Color.WHITE)
        val scale = targetWidth.toFloat() / page.width.toFloat()
        val matrix = Matrix().apply { postScale(scale, scale) }
        draw(page, bitmap, matrix)
        return bitmap
    }

    /** Renders a tile. [rect] is in pixels of the page rasterized `baseWidth * levelScale` wide. */
    fun renderTile(
        page: PdfRenderer.Page,
        rect: TileRect,
        levelScale: Float,
        baseWidth: Float,
    ): Bitmap {
        val bitmap = pool.get(rect.width, rect.height)
        bitmap.eraseColor(Color.WHITE)
        val scale = (baseWidth / page.width.toFloat()) * levelScale
        val matrix =
            Matrix().apply {
                postScale(scale, scale)
                postTranslate(-rect.left.toFloat(), -rect.top.toFloat())
            }
        draw(page, bitmap, matrix)
        return bitmap
    }

    // One at a time below Android 8, where the platform does not see to it itself.
    private fun draw(page: PdfRenderer.Page, bitmap: Bitmap, matrix: Matrix) =
        PdfRenderers.exclusively {
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
}
