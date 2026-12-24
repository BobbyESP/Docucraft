/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import com.bobbyesp.docucraft.library.data.db.entity.DocumentEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentTagEntity
import com.bobbyesp.docucraft.library.data.db.entity.FolderEntity
import com.bobbyesp.docucraft.library.data.db.entity.TagEntity

/** A document the app keeps, with everything the user did with it. */
class KeptDocumentRow(
    @Embedded val document: DocumentEntity,
    @ColumnInfo(name = "last_opened_at") val lastOpenedAt: Long?,
    @ColumnInfo(name = "last_activity_at") val lastActivityAt: Long,
    @ColumnInfo(name = "reading_page") val readingPage: Int?,
    @ColumnInfo(name = "reading_offset") val readingOffset: Float?,
)

/** What recognition left on a page. A page it found nothing on has no [text]. */
class RecognizedPageRow(
    @ColumnInfo(name = "page_index") val pageIndex: Int,
    @ColumnInfo(name = "text") val text: String?,
    @ColumnInfo(name = "confidence") val confidence: Float?,
    @ColumnInfo(name = "engine") val engine: String?,
    @ColumnInfo(name = "language") val language: String?,
    @ColumnInfo(name = "extractor_version") val extractorVersion: Int?,
    @ColumnInfo(name = "format_version") val formatVersion: Int?,
    @ColumnInfo(name = "data") val layout: ByteArray?,
)

/**
 * Reads the catalogue whole, and writes what a backup says of a document as it says it, dates
 * included. The other DAOs date what they write, because the user did it just then.
 */
@Dao
interface BackupDao {

    @Query("SELECT * FROM folders") suspend fun folders(): List<FolderEntity>

    @Query("SELECT * FROM tags") suspend fun tags(): List<TagEntity>

    @Query("SELECT * FROM document_tags") suspend fun tagLinks(): List<DocumentTagEntity>

    /** A document with no activity is listed all the same, or a backup would leave it out. */
    @Query(
        """SELECT d.*, a.last_opened_at, COALESCE(a.last_activity_at, d.created_at)
            AS last_activity_at, a.reading_page, a.reading_offset
        FROM documents d LEFT JOIN document_activity a ON a.document_id = d.id
        WHERE d.custody = 'MANAGED'"""
    )
    suspend fun keptDocuments(): List<KeptDocumentRow>

    @Query(
        """SELECT p.page_index, t.text, p.confidence, p.engine, p.language, p.extractor_version,
            l.format_version, l.data
        FROM pages p
          JOIN documents d ON d.id = p.document_id
          LEFT JOIN page_texts t ON t.page_id = p.id
          LEFT JOIN page_layouts l ON l.page_id = p.id
        WHERE d.uuid = :documentUuid
          AND (p.text_origin = 'RECOGNIZED' OR p.text_status = 'NO_TEXT')
        ORDER BY p.page_index"""
    )
    suspend fun recognizedPagesOf(documentUuid: String): List<RecognizedPageRow>

    @Query(
        "UPDATE documents SET content_hash = :contentHash, size_bytes = :sizeBytes " +
            "WHERE uuid = :documentUuid AND custody = 'MANAGED'"
    )
    suspend fun recordFile(documentUuid: String, contentHash: String, sizeBytes: Long)

    /** @return How many documents were changed, none when it is gone. */
    @Query(
        """UPDATE documents
        SET title = :title, description = :description, folder_id = :folderId,
            is_favorite = :isFavorite, updated_at = :updatedAt
        WHERE id = :documentId AND custody = 'MANAGED'"""
    )
    suspend fun setDetails(
        documentId: Long,
        title: String?,
        description: String?,
        folderId: Long?,
        isFavorite: Boolean,
        updatedAt: Long,
    ): Int

    @Query("DELETE FROM document_tags WHERE document_id = :documentId")
    suspend fun removeTags(documentId: Long)

    @Query(
        """UPDATE document_activity
        SET last_opened_at = :lastOpenedAt, last_activity_at = :lastActivityAt,
            reading_page = :readingPage, reading_offset = :readingOffset
        WHERE document_id = :documentId"""
    )
    suspend fun setActivity(
        documentId: Long,
        lastOpenedAt: Long?,
        lastActivityAt: Long,
        readingPage: Int?,
        readingOffset: Float?,
    )

    /** The path is a new one because the document may be from before files were named by uuid. */
    @Query(
        """UPDATE documents
        SET file_path = :filePath, content_hash = :contentHash, size_bytes = :sizeBytes
        WHERE uuid = :documentUuid AND custody = 'MANAGED'"""
    )
    suspend fun setFile(
        documentUuid: String,
        filePath: String,
        contentHash: String,
        sizeBytes: Long,
    ): Int
}
