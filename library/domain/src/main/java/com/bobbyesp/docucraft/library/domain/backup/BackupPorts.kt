/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.library.domain.storage.MeasuredFile
import com.bobbyesp.docucraft.library.domain.storage.StoredDocument
import com.bobbyesp.scanner.ContentRef
import java.io.InputStream

/**
 * The files backups are kept in. It knows archives and entries, and nothing of what is in them,
 * which is [BackupFormat]'s and the use cases' business.
 */
interface BackupArchive {

    /**
     * Writes an archive at [destination], replacing what was there. Returning means that it was
     * written to its end. When it throws, what is left at [destination] is not an archive.
     *
     * @throws java.io.IOException if it could not be written.
     */
    suspend fun write(destination: ContentRef, content: suspend BackupWriter.() -> Unit)

    /**
     * Hands every entry of the archive at [source] to [onEntry], in the order they are in, until it
     * answers `false`. An entry can only be read while it is being handled.
     *
     * @throws java.io.IOException if it cannot be reached, is cut or is damaged.
     */
    suspend fun read(source: ContentRef, onEntry: suspend (BackupEntry) -> Boolean)

    /** Removes the archive at [archive], or what a failed [write] left of it. */
    suspend fun delete(archive: ContentRef)
}

/** Adds entries to an archive, one after another. */
interface BackupWriter {
    suspend fun text(name: String, content: String)

    /**
     * Adds the file at [filePath] of the documents' storage.
     *
     * @return What was written, or `null`, with nothing added, when the file is not there.
     */
    suspend fun file(name: String, filePath: String): MeasuredFile?
}

/**
 * @property content What the entry holds. It ends with the entry, and is not the reader's to close.
 */
interface BackupEntry {
    val name: String
    val content: InputStream
}

/**
 * The catalogue as a backup sees it, whole and with the dates and identities that the rest of the
 * app never writes. Apart from the repositories because each of their writes is something the user
 * did just now, and these are not.
 */
interface BackupCatalogue {

    /**
     * Every folder and tag, and every document the app keeps, the bin's included, as they were at
     * one moment. Documents of other apps are left out. Each document's file is its path in
     * storage, whether or not there is a file there.
     */
    suspend fun snapshot(): LibrarySnapshot

    /** Notes what reading the file of a document found. It does not count as a change to it. */
    suspend fun recordFile(documentUuid: String, file: MeasuredFile)

    /** `null` when none of the document's pages was recognized. */
    suspend fun recognizedText(documentUuid: String): RecognizedText?

    /**
     * Creates or changes [folders] and [tags], in order, and then changes the details of
     * [documents]. All of it or none of it. A document that is gone is left out.
     */
    suspend fun organize(
        folders: List<FolderSnapshot>,
        tags: List<TagSnapshot>,
        documents: List<DocumentSnapshot>,
    )

    /** Whether there is a document with this uuid, whoever keeps it. */
    suspend fun holds(documentUuid: String): Boolean

    /**
     * Adds a document whose file is [stored], with its dates as [document] has them and its pages
     * still to be read. A folder or a tag that is gone is left out.
     *
     * @throws Exception if the catalogue has a document with that uuid. It is left as it is.
     */
    suspend fun add(document: DocumentSnapshot, stored: StoredDocument)

    /** Gives the document with this uuid the file [stored] in place of the one it lost. */
    suspend fun repair(documentUuid: String, stored: StoredDocument)

    /**
     * Writes down text that was recognized before, so that those pages need no recognition. Pages
     * the document does not have, or that were read meanwhile, are left out.
     */
    suspend fun addRecognizedText(documentUuid: String, text: RecognizedText)
}

/** How far a backup or a restoration has got. */
data class BackupProgress(val step: Step, val done: Int = 0, val total: Int = 0) {
    enum class Step {
        PREPARING,
        WRITING,
        VERIFYING,
        RESTORING,
    }
}
