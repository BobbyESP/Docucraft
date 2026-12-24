/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.bobbyesp.docucraft.library.data.db.entity.DocumentEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentTagEntity
import com.bobbyesp.docucraft.library.data.db.entity.TagEntity
import kotlinx.coroutines.flow.Flow

/** That a document carries a tag. */
data class TagAssignment(
    @ColumnInfo(name = "document_uuid") val documentUuid: String,
    @ColumnInfo(name = "tag_uuid") val tagUuid: String,
)

@Dao
interface TagDao {

    @Query("SELECT * FROM tags ORDER BY normalized_name") fun observeAll(): Flow<List<TagEntity>>

    @Query(
        "SELECT t.* FROM tags t JOIN document_tags dt ON dt.tag_id = t.id " +
            "JOIN documents d ON d.id = dt.document_id " +
            "WHERE d.uuid = :documentUuid ORDER BY t.normalized_name"
    )
    fun observeOf(documentUuid: String): Flow<List<TagEntity>>

    /**
     * Every tag of every document, without asking for some, which may be too many for a statement.
     */
    @Query(
        "SELECT d.uuid AS document_uuid, t.uuid AS tag_uuid FROM document_tags dt " +
            "JOIN documents d ON d.id = dt.document_id JOIN tags t ON t.id = dt.tag_id"
    )
    fun observeAssignments(): Flow<List<TagAssignment>>

    /**
     * The library's documents that carry every one of the tags. A document matches once for each of
     * them it has, so it has them all when the count is [tagCount].
     */
    @Query(
        "SELECT d.* FROM library_documents d " +
            "JOIN document_tags dt ON dt.document_id = d.id " +
            "JOIN tags t ON t.id = dt.tag_id " +
            "WHERE t.uuid IN (:tagUuids) GROUP BY d.id HAVING COUNT(*) = :tagCount " +
            "ORDER BY d.created_at DESC"
    )
    fun observeDocumentsWithAll(tagUuids: List<String>, tagCount: Int): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM tags WHERE uuid = :uuid") suspend fun byUuid(uuid: String): TagEntity?

    @Query("SELECT * FROM tags WHERE normalized_name = :normalizedName")
    suspend fun byNormalizedName(normalizedName: String): TagEntity?

    @Insert suspend fun insert(tag: TagEntity): Long

    @Update suspend fun update(tag: TagEntity)

    /** Removes the tag from every document that carried it, through the cascade. */
    @Query("DELETE FROM tags WHERE uuid = :uuid") suspend fun delete(uuid: String)

    /** The row id of a document the app keeps, or `null` because no other document is tagged. */
    @Query("SELECT id FROM documents WHERE uuid = :uuid AND custody = 'MANAGED'")
    suspend fun managedDocumentId(uuid: String): Long?

    /**
     * Tagging a document with a tag it already has changes nothing.
     *
     * @return The row id of the new link, or -1 when it was already there.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(link: DocumentTagEntity): Long

    @Query(
        "DELETE FROM document_tags " +
            "WHERE document_id = (SELECT id FROM documents WHERE uuid = :documentUuid) " +
            "AND tag_id = (SELECT id FROM tags WHERE uuid = :tagUuid)"
    )
    suspend fun untag(documentUuid: String, tagUuid: String): Int

    /** Dates a change to a document's tags, which are not in its own row. */
    @Query("UPDATE documents SET updated_at = :at WHERE uuid = :documentUuid")
    suspend fun markChanged(documentUuid: String, at: Long)

    /** Dates the documents that [tagAll] is about to change, those without the tag. */
    @Query(
        "UPDATE documents SET updated_at = :at WHERE uuid IN (:documentUuids) " +
            "AND custody = 'MANAGED' " +
            "AND id NOT IN (SELECT document_id FROM document_tags WHERE tag_id = :tagId)"
    )
    suspend fun markWithoutTag(documentUuids: List<String>, tagId: Long, at: Long)

    @Query(
        "INSERT OR IGNORE INTO document_tags (document_id, tag_id, tagged_at) " +
            "SELECT id, :tagId, :at FROM documents " +
            "WHERE uuid IN (:documentUuids) AND custody = 'MANAGED'"
    )
    suspend fun tagAll(documentUuids: List<String>, tagId: Long, at: Long)

    /** Dates the documents that [untagAll] is about to change, those with the tag. */
    @Query(
        "UPDATE documents SET updated_at = :at WHERE uuid IN (:documentUuids) " +
            "AND id IN (SELECT document_id FROM document_tags WHERE tag_id = :tagId)"
    )
    suspend fun markWithTag(documentUuids: List<String>, tagId: Long, at: Long)

    @Query(
        "DELETE FROM document_tags WHERE tag_id = :tagId " +
            "AND document_id IN (SELECT id FROM documents WHERE uuid IN (:documentUuids))"
    )
    suspend fun untagAll(documentUuids: List<String>, tagId: Long)

    @Query("UPDATE tags SET home_position = NULL WHERE home_position IS NOT NULL")
    suspend fun clearHomeSections()

    @Query("UPDATE tags SET home_position = :position WHERE uuid = :uuid")
    suspend fun setHomePosition(uuid: String, position: Int)
}
