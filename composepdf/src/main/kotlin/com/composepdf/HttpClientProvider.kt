/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf

import java.io.File

/**
 * Downloads a remote PDF with the host's own HTTP client (OkHttp, Ktor, `HttpURLConnection`).
 *
 * An implementation streams the response straight to disk without buffering it in memory, never
 * logs headers or tokens, and stops when its coroutine is cancelled.
 */
interface HttpClientProvider {

    /**
     * Downloads [url] into [outputFile].
     *
     * @param url an HTTPS URL
     * @param onProgress receives the bytes read so far and the total, or `null` when it is unknown
     */
    suspend fun download(
        url: String,
        headers: Map<String, String>,
        outputFile: File,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit,
    ): DownloadResult
}

/** The outcome of [HttpClientProvider.download]. */
sealed class DownloadResult {

    /** The download completed. [contentLength] is the size of [file] in bytes. */
    data class Success(val file: File, val contentLength: Long) : DownloadResult()

    /** The download failed. */
    data class Failure(val error: DownloadError) : DownloadResult()
}

/** Why a download failed. [httpCode] is set when the server answered with an error. */
data class DownloadError(
    val type: ErrorType,
    val message: String,
    val httpCode: Int? = null,
    val cause: Throwable? = null,
)
