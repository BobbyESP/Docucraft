/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf.internal.service.remote

import android.content.Context
import com.composepdf.DownloadResult
import com.composepdf.ErrorType
import com.composepdf.HttpClientProvider
import com.composepdf.PdfSource
import com.composepdf.RemotePdfState
import com.composepdf.internal.util.longLivedContext
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Loads a remote PDF through the disk cache, downloading it only when the cache has no valid copy.
 *
 * [load] emits [RemotePdfState] updates as a flow, so the UI can observe the download and its
 * errors.
 *
 * @property httpClient the client that downloads
 * @property cacheManager the cache that decides whether a download is needed
 */
class RemotePdfLoader(
    context: Context,
    private val httpClient: HttpClientProvider = DefaultHttpClientProvider(),
    private val cacheManager: DiskCacheManager = DiskCacheManager(context.longLivedContext()),
) {
    /**
     * Loads a remote PDF as a flow of state updates, ending in [RemotePdfState.Cached] or
     * [RemotePdfState.Error]. A valid cached copy is returned at once without downloading.
     */
    fun load(source: PdfSource.Remote): Flow<RemotePdfState> = flow {
        emit(RemotePdfState.Downloading(progress = null))

        val cacheKey = source.cacheKey ?: source.url

        val cachedFile = cacheManager.get(cacheKey, source.downloadCachePolicy)
        if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 0) {
            if (isPdfFile(cachedFile)) {
                emit(RemotePdfState.Cached(cachedFile))
                return@flow
            } else {
                // A cached file that is not a PDF is removed so that it is downloaded again.
                cacheManager.remove(cacheKey)
            }
        }

        val outputFile = cacheManager.getCacheFile(cacheKey)

        val result =
            httpClient.download(
                url = source.url,
                headers = source.headers,
                outputFile = outputFile,
                onProgress = { bytesRead, totalBytes ->
                    val progress =
                        if (totalBytes != null && totalBytes > 0) {
                            (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                    // A flow cannot emit from this callback, so progress is not reported yet.
                },
            )

        when (result) {
            is DownloadResult.Success -> {
                if (isPdfFile(result.file)) {
                    cacheManager.put(cacheKey, result.file, source.downloadCachePolicy)
                    emit(RemotePdfState.Cached(result.file))
                } else {
                    result.file.delete()
                    emit(
                        RemotePdfState.Error(
                            type = ErrorType.CORRUPTED,
                            message = "Downloaded file is not a valid PDF",
                        )
                    )
                }
            }

            is DownloadResult.Failure -> {
                emit(
                    RemotePdfState.Error(
                        type = result.error.type,
                        message = result.error.message,
                        cause = result.error.cause,
                    )
                )
            }
        }
    }

    /**
     * Loads a remote PDF and returns its cached file, with no progress updates.
     *
     * @throws RemotePdfException if the download fails
     */
    suspend fun loadBlocking(source: PdfSource.Remote): File {
        var resultFile: File? = null
        var error: RemotePdfState.Error? = null

        load(source).collect { state ->
            when (state) {
                is RemotePdfState.Cached -> resultFile = state.file
                is RemotePdfState.Error -> error = state
                else -> {
                    /* Ignore progress states */
                }
            }
        }

        return resultFile
            ?: throw RemotePdfException(
                error?.type ?: ErrorType.NETWORK,
                error?.message ?: "Unknown error",
            )
    }

    suspend fun clearCache() {
        cacheManager.clear()
    }

    /** Whether the file starts with the PDF magic bytes. */
    private fun isPdfFile(file: File): Boolean {
        return try {
            file.inputStream().use { input ->
                val header = ByteArray(5)
                val bytesRead = input.read(header)
                bytesRead >= 5 && header.decodeToString() == "%PDF-"
            }
        } catch (e: Exception) {
            false
        }
    }
}

/** A remote PDF load that failed, with the [type] of failure. */
class RemotePdfException(
    val type: ErrorType,
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause)
