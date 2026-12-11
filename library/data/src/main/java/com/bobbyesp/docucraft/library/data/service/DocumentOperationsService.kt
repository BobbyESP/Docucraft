/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.service

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.IntRange
import java.io.File

/**
 * Reads and renders the pages of a document.
 *
 * It speaks `Bitmap` and `File`, so it belongs on the data side rather than in the domain.
 */
interface DocumentOperationsService {
    /**
     * How many pages [document] has, or `null` when it cannot be opened as a PDF because it is
     * damaged, protected with a password, or not a PDF.
     */
    fun pageCount(document: File): Int?

    /**
     * Renders one page of a document into [outputFile], overwriting whatever is there.
     *
     * [format] and [quality] have no defaults because a default encoding lets the caller name the
     * file for one format while the image is written in another.
     *
     * @param documentUri A locally readable `file:` or `content:` document.
     * @param pageIndex Zero-based. Out of range is a failure, not a crash.
     * @param quality Ignored by lossless formats.
     * @return Whether an image was written. Failures are logged rather than thrown because a
     *   missing preview is not worth failing a scan over, and the caller needs to tell or it would
     *   record a path to a file that is not there.
     */
    fun saveDocumentPageAsImage(
        documentUri: Uri,
        outputFile: File,
        pageIndex: Int,
        format: Bitmap.CompressFormat,
        @IntRange(from = 0, to = 100) quality: Int,
    ): Boolean
}
