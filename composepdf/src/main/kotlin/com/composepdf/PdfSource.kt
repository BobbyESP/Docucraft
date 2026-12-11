/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import java.io.InputStream

/**
 * Where a PDF is loaded from.
 *
 * ```kotlin
 * val source = PdfSource.File(File("/path/to/document.pdf"))
 * val picked = PdfSource.Uri(contentUri)
 * ```
 */
sealed interface PdfSource {

    /** A [File] on the filesystem. */
    data class File(val file: java.io.File) : PdfSource

    /**
     * An asset of the application.
     *
     * @property assetName the path inside the assets folder, such as `documents/sample.pdf`
     */
    data class Asset(val assetName: String) : PdfSource

    /** A byte array, written to a temporary file because the renderer needs a file descriptor. */
    data class Bytes(val bytes: ByteArray) : PdfSource {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as Bytes
            return bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    /**
     * An [java.io.InputStream], written to a temporary file because the renderer needs a file
     * descriptor.
     *
     * @property streamProvider opens a new stream on every call, so a load can be retried
     */
    data class Stream(val streamProvider: () -> InputStream) : PdfSource

    /** A content [Uri], such as one from a file picker or another app's provider. */
    data class Uri(val uri: android.net.Uri) : PdfSource

    /**
     * A PDF downloaded into the disk cache before it is rendered.
     *
     * ```kotlin
     * val source = PdfSource.Remote(
     *     url = "https://api.example.com/documents/123.pdf",
     *     headers = mapOf("Authorization" to "Bearer token123"),
     *     cacheKey = "doc_123",
     * )
     * ```
     *
     * @property url an HTTPS URL
     * @property cacheKey names the cached file, and defaults to a hash of the URL when `null`
     */
    data class Remote(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
        val cacheKey: String? = null,
        val downloadCachePolicy: DownloadCachePolicy = DownloadCachePolicy.Companion.Default,
    ) : PdfSource
}
