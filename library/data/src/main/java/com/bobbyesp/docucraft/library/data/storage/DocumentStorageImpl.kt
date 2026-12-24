/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.storage

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import com.bobbyesp.docucraft.library.data.service.DocumentOperationsService
import com.bobbyesp.docucraft.library.domain.exception.ScanSaveException
import com.bobbyesp.docucraft.library.domain.storage.DocumentStorage
import com.bobbyesp.docucraft.library.domain.storage.MeasuredFile
import com.bobbyesp.docucraft.library.domain.storage.StoredDocument
import com.bobbyesp.docucraft.library.domain.storage.StoredFile
import com.bobbyesp.scanner.ContentRef
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Keeps documents in the app's private files directory, each named after its document's uuid:
 * `documents/<uuid>.pdf`.
 *
 * Documents saved before files were named this way are in `scans/pdf/`, under the name their scan
 * had. They stay there because the catalogue says where each document is.
 */
class DocumentStorageImpl(
    private val context: Context,
    private val documentOperations: DocumentOperationsService,
) : DocumentStorage {

    override suspend fun storeDocument(source: ContentRef, documentUuid: String): StoredDocument =
        store(documentUuid) { file ->
            val uri = source.value.toUri()
            val input =
                context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open input stream for URI: $uri")
            input.use { copy(from = it, to = file) }
        }

    override suspend fun storeDocument(content: InputStream, documentUuid: String): StoredDocument =
        store(documentUuid) { file -> copy(from = content, to = file) }

    private suspend fun store(
        documentUuid: String,
        write: suspend (File) -> MeasuredFile,
    ): StoredDocument =
        withContext(Dispatchers.IO) {
            val directory = File(context.filesDir, DIRECTORY)
            val file = File(directory, "$documentUuid.$EXTENSION")
            // Writes under another name first so that a file with its final name is a whole
            // document, even if the process dies half way through a copy.
            val unfinished = File(directory, "${file.name}.tmp")

            try {
                directory.mkdirs()
                val copied = write(unfinished)
                if (copied.sizeBytes == 0L) throw ScanSaveException.OutputFileEmpty()

                val pageCount = documentOperations.pageCount(unfinished)

                if (!unfinished.renameTo(file)) throw ScanSaveException.OutputFileNotCopied()

                StoredDocument(
                    filePath = "$DIRECTORY/${file.name}",
                    sizeBytes = copied.sizeBytes,
                    contentHash = copied.contentHash,
                    pageCount = pageCount,
                )
            } catch (cancelled: CancellationException) {
                unfinished.delete()
                throw cancelled
            } catch (e: Exception) {
                unfinished.delete()
                throw e as? ScanSaveException
                    ?: ScanSaveException.OutputFileNotCopied().initCause(e)
            }
        }

    override suspend fun pageCount(filePath: String): Int? =
        withContext(Dispatchers.IO) {
            val file = File(context.filesDir, filePath)
            if (file.isFile) documentOperations.pageCount(file) else null
        }

    override suspend fun measure(filePath: String): MeasuredFile? =
        withContext(Dispatchers.IO) {
            val file = File(context.filesDir, filePath)
            if (!file.isFile) return@withContext null
            try {
                file.inputStream().use { read(it) }
            } catch (_: IOException) {
                null
            }
        }

    override suspend fun usableBytes(): Long =
        withContext(Dispatchers.IO) { context.filesDir.usableSpace }

    override suspend fun exists(filePath: String): Boolean =
        withContext(Dispatchers.IO) { File(context.filesDir, filePath).isFile }

    override suspend fun storedFiles(): List<StoredFile> =
        withContext(Dispatchers.IO) {
            DIRECTORIES.flatMap { directory ->
                File(context.filesDir, directory)
                    .listFiles { file -> file.isFile }
                    .orEmpty()
                    .map { StoredFile("$directory/${it.name}", it.lastModified()) }
            }
        }

    override suspend fun delete(filePath: String) {
        withContext(Dispatchers.IO) {
            val file = File(context.filesDir, filePath)
            // The path comes from the catalogue, but nothing outside the files directory is this
            // storage's to remove.
            if (file.canonicalPath.startsWith(context.filesDir.canonicalPath + File.separator)) {
                file.delete()
            } else {
                Log.w(TAG, "Not deleting a file outside the app's storage: $filePath")
            }
        }
    }

    private suspend fun copy(from: InputStream, to: File): MeasuredFile =
        to.outputStream().use { output ->
            read(from) { buffer, length -> output.write(buffer, 0, length) }
        }

    // Hashes while copying so the bytes are read once, and stops between two reads when cancelled,
    // because a document can be hundreds of megabytes.
    private suspend fun read(
        input: InputStream,
        onBytes: (buffer: ByteArray, length: Int) -> Unit = { _, _ -> },
    ): MeasuredFile {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            currentCoroutineContext().ensureActive()
            val length = input.read(buffer)
            if (length == -1) break
            onBytes(buffer, length)
            digest.update(buffer, 0, length)
            size += length
        }
        return MeasuredFile(size, digest.digest().joinToString("") { "%02x".format(it) })
    }

    internal companion object {
        private const val TAG = "DocumentStorage"
        private const val EXTENSION = "pdf"
        private const val BUFFER_SIZE = 64 * 1024

        /**
         * The folder documents are saved in. `filepathsprovider.xml` serves it under the same name,
         * which tells a file here from an older one in a provider URI.
         */
        const val DIRECTORY = "documents"

        // Holds documents saved before files were named by uuid, and nothing is written to it.
        private const val LEGACY_DIRECTORY = "scans/pdf"

        private val DIRECTORIES = listOf(DIRECTORY, LEGACY_DIRECTORY)
    }
}
