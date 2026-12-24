/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.storage

import com.bobbyesp.scanner.ContentRef
import java.io.InputStream

/**
 * A document that lives in storage the app controls, and what could be learnt of its file.
 *
 * @property filePath Where it is, relative to the app's files directory. This is what the catalogue
 *   keeps, and it does not depend on how the file is later handed to the viewer or to another app.
 * @property contentHash SHA-256 of its bytes, in hexadecimal.
 * @property pageCount Its pages, or `null` when the file cannot be read as a document.
 */
data class StoredDocument(
    val filePath: String,
    val sizeBytes: Long,
    val contentHash: String,
    val pageCount: Int?,
)

/**
 * A file found in storage.
 *
 * @property filePath Where it is, relative to the app's files directory.
 * @property lastModifiedEpochMillis When it was last written.
 */
data class StoredFile(val filePath: String, val lastModifiedEpochMillis: Long)

/**
 * Where the documents the app keeps are stored.
 *
 * Scanners hand back locations in their own short-lived storage, so a document has to be copied
 * somewhere durable first. Which directory that is and how the file is named are storage concerns
 * that stay out of the rules about what saving a scan means.
 */
interface DocumentStorage {

    /**
     * Copies the document at [source] into storage as the file of the document [documentUuid].
     *
     * The file is named after the document's uuid, not after anything the user can change or two
     * documents can share, so renaming a document never touches it and one document's file is never
     * written over another's.
     *
     * The file is there whole or not at all. Returning means it is complete, not empty and has its
     * final name, and throwing means nothing was left behind.
     *
     * @throws com.bobbyesp.docucraft.library.domain.exception.ScanSaveException if the document
     *   could not be read or written, or came out empty.
     */
    suspend fun storeDocument(source: ContentRef, documentUuid: String): StoredDocument

    /**
     * Stores what is left to read of [content] as the file of the document [documentUuid], under
     * the same terms. The stream is not closed, because it may be a part of a larger one.
     */
    suspend fun storeDocument(content: InputStream, documentUuid: String): StoredDocument

    /** Reads the file at [filePath] to its end. `null` when it is not there or cannot be read. */
    suspend fun measure(filePath: String): MeasuredFile?

    /** How many bytes can still be stored. */
    suspend fun usableBytes(): Long

    /**
     * Counts the pages of the file at [filePath], as [StoredDocument.filePath] gives it.
     *
     * @return `null` when the file is not there, or cannot be read as a document.
     */
    suspend fun pageCount(filePath: String): Int?

    /** Whether there is a file at [filePath], as [StoredDocument.filePath] gives it. */
    suspend fun exists(filePath: String): Boolean

    /**
     * Every file in the places documents are kept, whatever it is: a document, one left half
     * written, or one nothing refers to.
     */
    suspend fun storedFiles(): List<StoredFile>

    /**
     * Removes the file at [filePath], as [StoredDocument.filePath] gives it. Does nothing if it is
     * already gone, since the caller's intent that it not be there is satisfied either way.
     */
    suspend fun delete(filePath: String)
}
