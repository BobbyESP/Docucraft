/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.composepdf.internal.service.pdf

import android.content.Context
import android.os.ParcelFileDescriptor
import com.composepdf.PdfSource
import com.composepdf.RemotePdfState
import com.composepdf.internal.service.remote.RemotePdfLoader
import com.composepdf.internal.util.longLivedContext
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves a [PdfSource] into a [ParcelFileDescriptor] that a renderer can open, copying streams,
 * assets and byte arrays to temporary files.
 *
 * Closing it deletes those temporary files, so it is closed once the document is unneeded.
 */
class PdfSourceResolver(context: Context) : Closeable {

    private val appContext = context.longLivedContext()
    private var createdTempFile: File? = null

    /**
     * Resolves [source] to a [ParcelFileDescriptor], doing its I/O on [Dispatchers.IO].
     *
     * @throws java.io.IOException if the source cannot be resolved
     */
    suspend fun resolve(source: PdfSource): ParcelFileDescriptor =
        withContext(Dispatchers.IO) {
            when (source) {
                is PdfSource.File -> {
                    ParcelFileDescriptor.open(source.file, ParcelFileDescriptor.MODE_READ_ONLY)
                }

                is PdfSource.Asset -> {
                    val file = createTempFile()
                    appContext.assets.open(source.assetName).use { input ->
                        FileOutputStream(file).use { output -> input.copyTo(output) }
                    }
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }

                is PdfSource.Bytes -> {
                    val file = createTempFile()
                    FileOutputStream(file).use { output -> output.write(source.bytes) }
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }

                is PdfSource.Stream -> {
                    val file = createTempFile()
                    source.streamProvider().use { input ->
                        FileOutputStream(file).use { output -> input.copyTo(output) }
                    }
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }

                is PdfSource.Uri -> {
                    appContext.contentResolver.openFileDescriptor(source.uri, "r")
                        ?: throw FileNotFoundException("Cannot open URI: ${source.uri}")
                }

                is PdfSource.Remote -> {
                    // RemotePdfLoader resolves remote sources before they reach this point.
                    throw IllegalStateException(
                        "Remote sources must be resolved through RemotePdfLoader first. " +
                            "Use resolveRemote() for PdfSource.Remote."
                    )
                }
            }
        }

    /**
     * Resolves a [PdfSource.Remote] to a descriptor of its cached file, downloading it first when
     * the cache has no valid copy.
     *
     * @param onStateChange receives the progress and errors of the download
     */
    suspend fun resolveRemote(
        source: PdfSource.Remote,
        onStateChange: (RemotePdfState) -> Unit = {},
    ): ParcelFileDescriptor =
        withContext(Dispatchers.IO) {
            val loader = RemotePdfLoader(appContext)
            var targetFile: File? = null

            loader.load(source).collect { state ->
                onStateChange(state)

                if (state is RemotePdfState.Cached) {
                    targetFile = state.file
                    // The cache owns this file, so it is not recorded in createdTempFile, which
                    // close() deletes.
                }
            }

            val cachedFile =
                targetFile
                    ?: throw IllegalStateException(
                        "Remote PDF loading did not produce a cached file"
                    )

            ParcelFileDescriptor.open(cachedFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }

    private fun createTempFile(): File {
        return File.createTempFile("pdf_", ".pdf", appContext.cacheDir).also {
            createdTempFile = it
        }
    }

    /** Deletes the temporary file created while resolving, and never a file of the remote cache. */
    override fun close() {
        createdTempFile?.delete()
        createdTempFile = null
    }
}
