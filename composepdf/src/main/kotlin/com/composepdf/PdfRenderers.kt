/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File

/**
 * Opens and uses the platform's [PdfRenderer] in a way Android 7 survives.
 *
 * Every `PdfRenderer` of the app is opened here and never with its constructor, because on Android
 * 7 (API 24 and 25) a document that fails to open, or two documents drawn at once, crash the
 * process in native code. Android 8 fixed both, so nothing here acts from there on.
 *
 * See docs/pdf-engine.md#android-7.
 */
object PdfRenderers {

    /**
     * Opens [descriptor] as a PDF, for a renderer that is kept. The renderer owns the descriptor
     * from then on, and when this throws the descriptor is the caller's to close.
     *
     * Below Android 8 a kept renderer has to make its calls one at a time with every other
     * renderer's, which only the engine does, so anything else opens, uses and closes inside [use].
     *
     * @throws SecurityException if the document is protected with a password.
     * @throws java.io.IOException if it is not a PDF, or is damaged.
     */
    fun open(context: Context, descriptor: ParcelFileDescriptor): PdfRenderer {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return PdfRenderer(descriptor)

        // The failed open is counted out twice (the second time by the finalizer), so a guard
        // document opened first stands for the count that is taken away. The count is the
        // platform's and shared, so it needs the lock as much as the library does.
        return exclusively {
            val guard = Guard.open(context)
            val renderer =
                try {
                    PdfRenderer(descriptor)
                } catch (failure: Throwable) {
                    guard?.keepForever()
                    throw failure
                }
            guard?.close()
            renderer
        }
    }

    /**
     * Opens [descriptor] as a PDF, hands the renderer to [block] and closes it, with nothing else
     * drawing in between where that matters. Fails as [open] fails.
     *
     * [block] should hold only what needs the renderer, because below Android 8 no other page is
     * drawn anywhere in the app until it returns.
     */
    inline fun <T> use(
        context: Context,
        descriptor: ParcelFileDescriptor,
        block: (PdfRenderer) -> T,
    ): T = exclusively { open(context, descriptor).use(block) }

    /**
     * Runs [block] with no other call into the PDF library under way. Below Android 8 only, since
     * the platform locks call by call from there on.
     */
    @PublishedApi
    internal inline fun <T> exclusively(block: () -> T): T =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) block() else synchronized(lock, block)

    @PublishedApi internal val lock = Any()

    /** The one-page document of the app's own, open, and the descriptor it was opened with. */
    private class Guard(
        private val renderer: PdfRenderer,
        private val descriptor: ParcelFileDescriptor,
    ) {

        fun close() = renderer.close()

        /**
         * Leaves the document counted for as long as the process lives. It is held so that it is
         * never finalized, which would close it and give back the count it is there to hold. Its
         * file is released, since nothing reads it again and one descriptor for each document that
         * failed to open would exhaust the process's.
         */
        fun keepForever() {
            kept += renderer
            val _ = runCatching { descriptor.close() }
        }

        companion object {

            /**
             * Returns `null` when the document cannot be written or opened, so the open goes ahead
             * without it, which is no worse than opening the renderer directly.
             */
            fun open(context: Context): Guard? {
                val file = File(context.cacheDir, FILE)
                return try {
                    // Written again whenever it differs from the expected bytes, because the cache
                    // can be emptied at any time and a guard that failed to open would be one more
                    // failed renderer.
                    val document = MinimalPdf.bytes
                    if (!file.exists() || file.length() != document.size.toLong()) {
                        file.writeBytes(document)
                    }
                    val descriptor =
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    Guard(PdfRenderer(descriptor), descriptor)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not open the guard document", e)
                    null
                }
            }

            private val kept = ArrayList<PdfRenderer>()

            private const val FILE = "composepdf-renderer-guard.pdf"
        }
    }

    private const val TAG = "PdfRenderers"
}

/** The smallest document the platform opens, with one empty page. */
internal object MinimalPdf {

    val bytes: ByteArray by lazy {
        val objects =
            listOf(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 72 72] >>",
            )

        val document = StringBuilder("%PDF-1.4\n")
        // The cross-reference table says at which byte each object starts, so the offsets are
        // taken as the document is written. Everything is ASCII, so a character is a byte.
        val offsets = objects.mapIndexed { index, body ->
            document.length.also { document.append("${index + 1} 0 obj\n$body\nendobj\n") }
        }

        val tableAt = document.length
        document.append("xref\n0 ${objects.size + 1}\n")
        document.append("0000000000 65535 f \n")
        for (offset in offsets) {
            // Pads by hand because a format call would write the digits of the device's language.
            document.append(offset.toString().padStart(10, '0')).append(" 00000 n \n")
        }
        document.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
        document.append("startxref\n$tableAt\n%%EOF\n")

        document.toString().toByteArray(Charsets.US_ASCII)
    }
}
