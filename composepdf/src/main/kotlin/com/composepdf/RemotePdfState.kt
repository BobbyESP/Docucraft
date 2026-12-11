/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import java.io.File

/**
 * Where a remote PDF is between the request and being ready to render.
 *
 * ```kotlin
 * when (val state = remoteState) {
 *     is RemotePdfState.Idle -> Unit
 *     is RemotePdfState.Downloading -> state.progress?.let { LinearProgressIndicator(it) }
 *     is RemotePdfState.Cached -> renderPdf(state.file)
 *     is RemotePdfState.Error -> Text("Error: ${state.message}")
 * }
 * ```
 */
sealed class RemotePdfState {

    /** No download has started. */
    data object Idle : RemotePdfState()

    /**
     * A download is under way.
     *
     * @property progress a fraction from 0 to 1, or `null` when the total size is unknown
     */
    data class Downloading(
        val progress: Float? = null,
        val bytesDownloaded: Long = 0,
        val totalBytes: Long? = null,
    ) : RemotePdfState()

    /** The PDF is downloaded and cached as [file]. */
    data class Cached(val file: File) : RemotePdfState()

    /** The download or the caching failed. */
    data class Error(val type: ErrorType, val message: String, val cause: Throwable? = null) :
        RemotePdfState()
}

/** The kinds of failure of a remote PDF load. */
enum class ErrorType {
    /** No connection, a timeout or another connectivity failure. */
    NETWORK,

    /** An HTTP 401 response. */
    AUTH_401,

    /** An HTTP 403 response. */
    AUTH_403,

    /** An HTTP 404 response. */
    NOT_FOUND,

    /** Any other HTTP error response. */
    HTTP_ERROR,

    /** A disk failure while writing or reading, or no space left. */
    IO,

    /** The downloaded file is not a valid PDF. */
    CORRUPTED,

    /** The download was cancelled by the user or the lifecycle. */
    CANCELLED,

    /** The URL is invalid or uses plain HTTP. */
    INVALID_URL,
}
