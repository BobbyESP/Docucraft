/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * From a table of scans to the catalogue of documents.
 *
 * Every document of version 4 is carried over with its row id and its uuid, because navigation keys
 * and the viewer's memory of a session refer to documents by uuid. Nothing is deleted, whatever
 * state a row is in.
 *
 * Only the database is touched. The PDFs stay in `scans/pdf/`, and the catalogue records them by a
 * path relative to the files directory instead of a `FileProvider` URI. Old previews stay on disk,
 * and the catalogue does not record where they are.
 *
 * Room runs a migration inside a transaction, so a failure leaves version 4 as it was.
 */
internal object Migration4To5 : Migration(4, 5) {

    override fun migrate(db: SupportSQLiteDatabase) {
        SchemaVersion5.TABLES.forEach(db::execSQL)
        SchemaVersion5.INDICES.forEach(db::execSQL)

        copyDocuments(db)
        db.execSQL(CREATE_PAGES)

        // The index is built from the rows once they are all there, rather than row by row.
        SchemaVersion5.SEARCH_INDEXES.forEach(db::execSQL)
        SchemaVersion5.SEARCH_INDEX_SYNC.forEach(db::execSQL)
        db.execSQL("INSERT INTO `documents_fts`(`documents_fts`) VALUES ('rebuild')")

        SchemaVersion5.VIEWS.forEach(db::execSQL)

        // Last, so that they check the finished rows and not the copy while it is under way.
        DatabaseTriggers.ALL.forEach(db::execSQL)

        // Dropping the table drops its own triggers, which kept the old index in step.
        db.execSQL("DROP TABLE IF EXISTS `scanned_documents_fts`")
        db.execSQL("DROP TABLE `scanned_documents`")
    }

    // Copies row by row, not with one INSERT SELECT, because whether a row gets its path depends on
    // the rows already copied.
    private fun copyDocuments(db: SupportSQLiteDatabase) {
        val pathsTaken = HashSet<String>()

        db.query(
                "SELECT `id`, `uuid`, `filename`, `title`, `description`, `path`, " +
                    "`createdTimestamp`, `fileSize`, `pageCount` " +
                    "FROM `scanned_documents` ORDER BY `id` DESC"
            )
            .use { scans ->
                while (scans.moveToNext()) {
                    val id = scans.getLong(0)
                    val uuid = scans.getString(1)
                    val filename = scans.getString(2)
                    val createdAt = scans.getLong(6)
                    val pageCount = scans.getInt(8)

                    val path = LegacyDocumentPath.relativePathOf(scans.getString(5), filename)
                    // Rows come newest first. Version 4 overwrote a file of the same name, so two
                    // rows can share a file. The latest keeps the path and an earlier one keeps its
                    // row and uuid with a missing path, marked not found for the user to decide.
                    val hasItsFile = pathsTaken.add(path)

                    val document =
                        ContentValues().apply {
                            put("id", id)
                            put("uuid", uuid)
                            put("custody", "MANAGED")
                            put("origin", "SCAN")
                            put("original_name", filename)
                            put("title", scans.getStringOrNull(3))
                            put("description", scans.getStringOrNull(4))
                            put("mime_type", "application/pdf")
                            put("size_bytes", scans.getLong(7))
                            // 0 pages means the scanner did not report them, so the count stays
                            // unknown until the file is read.
                            if (pageCount > 0) put("page_count", pageCount)
                            put("is_encrypted", 0)
                            put("is_favorite", 0)
                            put("ocr_enabled", 0)
                            put(
                                "file_path",
                                if (hasItsFile) path else "$MISSING_DIRECTORY/$uuid.pdf",
                            )
                            put("captured_at", createdAt)
                            put("created_at", createdAt)
                            put("updated_at", createdAt)
                            put("content_updated_at", createdAt)
                        }
                    db.insert("documents", SQLiteDatabase.CONFLICT_ABORT, document)

                    val activity =
                        ContentValues().apply {
                            put("document_id", id)
                            // Never opened as far as the catalogue knows, so its activity is
                            // when it was scanned.
                            put("last_activity_at", createdAt)
                            put("availability", if (hasItsFile) "UNKNOWN" else "NOT_FOUND")
                        }
                    db.insert("document_activity", SQLiteDatabase.CONFLICT_ABORT, activity)
                }
            }
    }

    private fun Cursor.getStringOrNull(column: Int): String? =
        if (isNull(column)) null else getString(column)

    /** The folder, with nothing saved in it, that a row points to when another row has its file. */
    private const val MISSING_DIRECTORY = "missing"

    /**
     * One page for each page of each document, all still to be read. A document whose page count is
     * unknown gets none until its file is read.
     */
    private const val CREATE_PAGES =
        """
        WITH RECURSIVE seq(document_id, page_index, total) AS (
            SELECT id, 0, page_count FROM documents WHERE page_count > 0
            UNION ALL
            SELECT document_id, page_index + 1, total FROM seq WHERE page_index + 1 < total
        )
        INSERT INTO pages (document_id, page_index, text_status, attempts)
        SELECT document_id, page_index, 'PENDING', 0 FROM seq
        """
}
