/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.bobbyesp.docucraft.library.data.db.MaxValuesPerStatement
import com.bobbyesp.docucraft.library.data.db.entity.DocumentActivityEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentEntity
import com.bobbyesp.docucraft.library.data.db.entity.PageEntity
import com.bobbyesp.docucraft.library.data.db.entity.pendingPages
import com.bobbyesp.docucraft.library.domain.model.DocumentAvailability
import kotlinx.coroutines.flow.Flow

/** A linked document by what identifies it above the data layer and by where it is. */
data class LinkedDocumentRef(
    @ColumnInfo(name = "uuid") val uuid: String,
    @ColumnInfo(name = "uri") val uri: String,
)

/**
 * @property uuid The document now referring to that location, new or not.
 * @property forgotten The linked documents removed to stay within the limit.
 */
data class LinkedRegistration(val uuid: String, val forgotten: List<LinkedDocumentRef>)

/** A document the app keeps, by its uuid, and where its file is. */
data class KeptFileRow(
    @ColumnInfo(name = "uuid") val uuid: String,
    @ColumnInfo(name = "file_path") val filePath: String,
)

@Dao
abstract class DocumentDao {

    /** The library, newest first, emitted again whenever a document changes. */
    @Query("SELECT * FROM library_documents ORDER BY created_at DESC")
    abstract fun observeLibrary(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE uuid = :uuid")
    abstract suspend fun getByUuid(uuid: String): DocumentEntity?

    /** Where the file of a document the app keeps is, relative to the files directory. */
    @Query("SELECT file_path FROM documents WHERE uuid = :uuid")
    abstract suspend fun filePathOf(uuid: String): String?

    /** Emits again whenever the row changes, and emits null once it is gone. */
    @Query("SELECT * FROM documents WHERE uuid = :uuid")
    abstract fun observeByUuid(uuid: String): Flow<DocumentEntity?>

    /**
     * Adds a document the app keeps with its activity and one pending page per page of its file, in
     * one transaction so that a document is never found without them.
     *
     * A conflict aborts instead of replacing, because replacing would delete the document that
     * already has that uuid or file.
     *
     * @return The row id of the new document.
     */
    @Transaction
    open suspend fun insertManaged(document: DocumentEntity): Long {
        val id = insert(document)
        insert(
            DocumentActivityEntity(
                documentId = id,
                lastOpenedAt = null,
                lastActivityAt = document.createdAt,
                readingPage = null,
                readingOffset = null,
                availability = DocumentAvailability.AVAILABLE,
                availabilityCheckedAt = document.createdAt,
            )
        )
        insert(pendingPages(documentId = id, count = document.pageCount ?: 0))
        return id
    }

    /** Adds a document as [insertManaged] does, in a folder, or in none if that folder is gone. */
    @Transaction
    open suspend fun insertManagedIn(folderUuid: String?, document: DocumentEntity): Long =
        insertManaged(document.copy(folderId = folderUuid?.let { idOfFolder(it) }))

    @Query("SELECT id FROM folders WHERE uuid = :uuid")
    protected abstract suspend fun idOfFolder(uuid: String): Long?

    /** The oldest document of the library with this content, the bin left out. */
    @Query(
        "SELECT * FROM library_documents WHERE content_hash = :contentHash " +
            "ORDER BY created_at, id LIMIT 1"
    )
    abstract suspend fun findInLibraryByHash(contentHash: String): DocumentEntity?

    /**
     * Refers to the location of [candidate], through the document that already does or by adding
     * it, then forgets the linked documents used longest ago until [keep] are left. One
     * transaction, so the limit is never seen exceeded and nothing is forgotten for a document not
     * added after all. A linked document gets an activity and no pages, because its text is not
     * read.
     */
    @Transaction
    open suspend fun registerLinked(candidate: DocumentEntity, keep: Int): LinkedRegistration {
        val uri = checkNotNull(candidate.uri) { "A linked document needs a location" }
        val known = linkedAt(uri)

        val uuid =
            if (known != null) {
                // Lent again, perhaps on other terms. Written only when it changed, because every
                // list of the library hears a write here.
                if (known.hasPersistedPermission != candidate.hasPersistedPermission) {
                    setPersistedPermission(
                        known.uuid,
                        candidate.hasPersistedPermission == true,
                        candidate.updatedAt,
                    )
                }
                known.uuid
            } else {
                val id = insert(candidate)
                insert(
                    DocumentActivityEntity(
                        documentId = id,
                        lastOpenedAt = null,
                        lastActivityAt = candidate.createdAt,
                        readingPage = null,
                        readingOffset = null,
                        availability = DocumentAvailability.UNKNOWN,
                        availabilityCheckedAt = null,
                    )
                )
                candidate.uuid
            }

        // Never forgets the one just registered, even when it is the oldest, since that would
        // undo the registration.
        val forgotten = linkedBeyond(keep).filter { it.uuid != uuid }
        forgotten.forEach { deleteLinked(it.uuid) }

        return LinkedRegistration(uuid, forgotten)
    }

    /**
     * Removes a linked document, with its activity.
     *
     * @return Where it was, or `null` when there is no linked document with this [uuid].
     */
    @Transaction
    open suspend fun forgetLinked(uuid: String): String? {
        val uri = uriOfLinked(uuid) ?: return null
        deleteLinked(uuid)
        return uri
    }

    /**
     * Makes a linked document one the app keeps and gives it the pages a kept document has. The row
     * is changed, not replaced, so its activity and reading position stay the same document's.
     *
     * @return Whether there was a linked document with this [uuid] to change.
     */
    @Transaction
    open suspend fun keepLinkedInLibrary(
        uuid: String,
        filePath: String,
        sizeBytes: Long,
        contentHash: String,
        pageCount: Int?,
        ocrEnabled: Boolean,
        at: Long,
    ): Boolean {
        val id = idOfLinked(uuid) ?: return false
        makeManaged(uuid, filePath, sizeBytes, contentHash, pageCount, ocrEnabled, at)
        insert(pendingPages(documentId = id, count = pageCount ?: 0))
        return true
    }

    @Query("SELECT id FROM documents WHERE uuid = :uuid AND custody = 'LINKED'")
    protected abstract suspend fun idOfLinked(uuid: String): Long?

    /**
     * Changes the custody in one statement because the custody trigger refuses a row with both a
     * file and a location, or with neither. `source_uri = uri` reads the location the row had
     * before the statement.
     */
    @Query(
        """UPDATE documents
        SET custody = 'MANAGED', origin = 'IMPORT', file_path = :filePath,
            source_uri = uri, uri = NULL, has_persisted_permission = NULL,
            size_bytes = :sizeBytes, content_hash = :contentHash, page_count = :pageCount,
            is_encrypted = 0, ocr_enabled = :ocrEnabled, updated_at = :at, content_updated_at = :at
        WHERE uuid = :uuid AND custody = 'LINKED'"""
    )
    protected abstract suspend fun makeManaged(
        uuid: String,
        filePath: String,
        sizeBytes: Long,
        contentHash: String,
        pageCount: Int?,
        ocrEnabled: Boolean,
        at: Long,
    ): Int

    @Query("SELECT * FROM documents WHERE uri = :uri AND custody = 'LINKED'")
    protected abstract suspend fun linkedAt(uri: String): DocumentEntity?

    @Query("SELECT uri FROM documents WHERE uuid = :uuid AND custody = 'LINKED'")
    protected abstract suspend fun uriOfLinked(uuid: String): String?

    @Query(
        "UPDATE documents SET has_persisted_permission = :held, updated_at = :at " +
            "WHERE uuid = :uuid AND custody = 'LINKED'"
    )
    protected abstract suspend fun setPersistedPermission(uuid: String, held: Boolean, at: Long)

    /** The linked documents past the first [keep], counted from the one used last. */
    @Query(
        """SELECT d.uuid, d.uri
        FROM documents d JOIN document_activity a ON a.document_id = d.id
        WHERE d.custody = 'LINKED'
        ORDER BY a.last_activity_at DESC, d.id DESC
        LIMIT -1 OFFSET :keep"""
    )
    protected abstract suspend fun linkedBeyond(keep: Int): List<LinkedDocumentRef>

    /**
     * Only ever deletes a linked document, because the custody is part of the statement and no
     * mistake above it can reach a document the app keeps.
     */
    @Query("DELETE FROM documents WHERE uuid = :uuid AND custody = 'LINKED'")
    protected abstract suspend fun deleteLinked(uuid: String): Int

    /**
     * @param contentChanged Whether the file differs from the one described before, which dates its
     *   content again.
     */
    @Query(
        """UPDATE documents
        SET size_bytes = :sizeBytes, content_hash = :contentHash, page_count = :pageCount,
            is_encrypted = :isEncrypted, updated_at = :at,
            content_updated_at = CASE WHEN :contentChanged THEN :at ELSE content_updated_at END
        WHERE uuid = :uuid AND custody = 'LINKED'"""
    )
    abstract suspend fun describeLinked(
        uuid: String,
        sizeBytes: Long?,
        contentHash: String?,
        pageCount: Int?,
        isEncrypted: Boolean,
        contentChanged: Boolean,
        at: Long,
    ): Int

    @Insert protected abstract suspend fun insert(document: DocumentEntity): Long

    @Insert protected abstract suspend fun insert(activity: DocumentActivityEntity)

    @Insert protected abstract suspend fun insert(pages: List<PageEntity>)

    /**
     * Replaces the two fields the user writes.
     *
     * @return How many documents were changed, none when there is no document with this [uuid].
     */
    @Query(
        "UPDATE documents SET title = :title, description = :description, updated_at = :updatedAt " +
            "WHERE uuid = :uuid"
    )
    abstract suspend fun updateFields(
        uuid: String,
        title: String?,
        description: String?,
        updatedAt: Long,
    ): Int

    /**
     * Only a document the app keeps can be a favorite, since another app's is not organized.
     *
     * @return How many documents were changed.
     */
    @Query(
        "UPDATE documents SET is_favorite = :favorite, updated_at = :updatedAt " +
            "WHERE uuid IN (:uuids) AND custody = 'MANAGED'"
    )
    abstract suspend fun setFavorite(uuids: List<String>, favorite: Boolean, updatedAt: Long): Int

    /** However many they are, in one transaction. */
    @Transaction
    open suspend fun setFavoriteAll(uuids: List<String>, favorite: Boolean, updatedAt: Long) {
        for (some in uuids.chunked(MaxValuesPerStatement)) setFavorite(some, favorite, updatedAt)
    }

    /** The documents the app keeps that were deleted, the last one deleted first. */
    @Query(
        "SELECT * FROM documents WHERE custody = 'MANAGED' AND trashed_at IS NOT NULL " +
            "ORDER BY trashed_at DESC, id DESC"
    )
    abstract fun observeBin(): Flow<List<DocumentEntity>>

    /** What went to the bin at [cutoff] or before. */
    @Query(
        "SELECT * FROM documents WHERE custody = 'MANAGED' AND trashed_at IS NOT NULL " +
            "AND trashed_at <= :cutoff"
    )
    abstract suspend fun binnedUntil(cutoff: Long): List<DocumentEntity>

    /**
     * Sends documents of the library to the bin. Only that is written, so their folder, their tags,
     * their text and their file stay as they are.
     *
     * @return How many documents were changed, without those already there or not kept.
     */
    @Query(
        "UPDATE documents SET trashed_at = :at, updated_at = :at " +
            "WHERE uuid IN (:uuids) AND custody = 'MANAGED' AND trashed_at IS NULL"
    )
    abstract suspend fun moveToBin(uuids: List<String>, at: Long): Int

    /** However many they are, in one transaction. */
    @Transaction
    open suspend fun moveAllToBin(uuids: List<String>, at: Long): Int {
        var moved = 0
        for (some in uuids.chunked(MaxValuesPerStatement)) moved += moveToBin(some, at)
        return moved
    }

    /** @return How many documents were changed, none for one that is not in the bin. */
    @Query(
        "UPDATE documents SET trashed_at = NULL, updated_at = :at " +
            "WHERE uuid = :uuid AND trashed_at IS NOT NULL"
    )
    abstract suspend fun restoreFromBin(uuid: String, at: Long): Int

    /**
     * Deletes a document for good, and only one in the bin, so no caller can reach the library with
     * it.
     */
    @Query("DELETE FROM documents WHERE uuid = :uuid AND trashed_at IS NOT NULL")
    abstract suspend fun deleteFromBin(uuid: String): Int

    /** Every document the app keeps and where its file is, the bin's included. */
    @Query("SELECT uuid, file_path FROM documents WHERE custody = 'MANAGED'")
    abstract suspend fun keptFiles(): List<KeptFileRow>

    /** Its activity, pages and tags go with it, and the full-text indexes forget it. */
    @Query("DELETE FROM documents WHERE uuid = :uuid")
    abstract suspend fun deleteByUuid(uuid: String): Int
}
