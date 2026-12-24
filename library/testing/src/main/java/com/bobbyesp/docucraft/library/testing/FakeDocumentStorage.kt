/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.testing

import com.bobbyesp.docucraft.library.domain.exception.ScanSaveException
import com.bobbyesp.docucraft.library.domain.storage.DocumentStorage
import com.bobbyesp.docucraft.library.domain.storage.MeasuredFile
import com.bobbyesp.docucraft.library.domain.storage.StoredDocument
import com.bobbyesp.docucraft.library.domain.storage.StoredFile
import com.bobbyesp.scanner.ContentRef
import java.io.InputStream
import java.security.MessageDigest

/**
 * Storage that keeps a ledger instead of files.
 *
 * Shared by everything that exercises the storage port, so the cases a device makes hard to reach,
 * such as an empty file, a file that is not a document or a copy that fails, are fields.
 */
class FakeDocumentStorage : DocumentStorage {

    var sizeBytes = 1_024L

    /** What counting the pages of the stored file gives; `null` for a file that cannot be read. */
    var pageCount: Int? = 3
    var storeFailure: Exception? = null

    /** Runs once a file is copied from its location, before its caller goes on. */
    var onStored: () -> Unit = {}

    /** The locations that cannot be read, whatever the rest do. */
    val outOfReach = mutableSetOf<ContentRef>()
    var deleteFailure: Exception? = null

    /** The paths of the files in storage. */
    val files = mutableListOf<String>()

    val deleted = mutableListOf<String>()

    override suspend fun storeDocument(source: ContentRef, documentUuid: String): StoredDocument {
        storeFailure?.let { throw it }
        if (source in outOfReach) throw ScanSaveException.OutputFileNotCopied()
        // As the port promises, an empty document is not left in storage.
        if (sizeBytes == 0L) throw ScanSaveException.OutputFileEmpty()

        val filePath = "documents/$documentUuid.pdf"
        files += filePath
        onStored()
        return StoredDocument(
            filePath = filePath,
            sizeBytes = sizeBytes,
            contentHash = "hash-of-$documentUuid",
            pageCount = pageCount,
        )
    }

    /** What is in the files that were stored from a stream or put here, by path. */
    val contents = mutableMapOf<String, ByteArray>()

    var usableBytes = Long.MAX_VALUE

    /** Puts a file with [content] at [filePath]. */
    fun put(filePath: String, content: ByteArray) {
        files += filePath
        contents[filePath] = content
    }

    override suspend fun storeDocument(content: InputStream, documentUuid: String): StoredDocument {
        storeFailure?.let { throw it }
        val bytes = content.readBytes()
        if (bytes.isEmpty()) throw ScanSaveException.OutputFileEmpty()

        val filePath = "documents/$documentUuid.pdf"
        put(filePath, bytes)
        return StoredDocument(filePath, bytes.size.toLong(), hashOf(bytes), pageCount)
    }

    override suspend fun measure(filePath: String): MeasuredFile? =
        contents[filePath]?.let { MeasuredFile(it.size.toLong(), hashOf(it)) }

    override suspend fun usableBytes(): Long = usableBytes

    override suspend fun pageCount(filePath: String): Int? = pageCount.takeIf { filePath in files }

    /** When each file was last written, for those that are not as new as the rest. */
    val lastModified = mutableMapOf<String, Long>()

    override suspend fun exists(filePath: String): Boolean = filePath in files

    override suspend fun storedFiles(): List<StoredFile> = files.map {
        StoredFile(it, lastModified[it] ?: 0L)
    }

    override suspend fun delete(filePath: String) {
        deleteFailure?.let { throw it }
        files -= filePath
        contents -= filePath
        deleted += filePath
    }

    companion object {
        /** SHA-256 in hexadecimal, as the real storage gives it. */
        fun hashOf(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }
    }
}
