/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The rules of the catalogue that the tables cannot state, as triggers because Room cannot declare
 * a `CHECK`. The repositories check the same rules first and answer the user, so these are the net
 * under them.
 *
 * One list, [ALL], serves a new database ([CreateOnNewDatabase]) and the migration that introduces
 * the triggers, so a new database and a migrated one cannot differ.
 *
 * SQLite 3.9 on API 24 has no `WITH` inside a trigger, so a folder moved into one of its own
 * descendants is caught by the folders repository, not here.
 */
object DatabaseTriggers {

    /**
     * What a row of `documents` must look like for its custody.
     *
     * `COALESCE` is needed because a comparison with `NULL` is `NULL`, not false, and `WHEN NOT
     * (NULL)` does not fire, so a managed document with no origin would pass.
     *
     * A managed document may have no page count yet, since an old scan can be catalogued without
     * one and gets it when its file is first read, but it may not have zero pages.
     */
    private const val CUSTODY_IS_CONSISTENT =
        """COALESCE(
            (NEW.custody = 'MANAGED' AND NEW.file_path IS NOT NULL AND NEW.uri IS NULL
                AND NEW.origin IN ('SCAN', 'IMPORT')
                AND (NEW.page_count IS NULL OR NEW.page_count >= 1))
            OR
            (NEW.custody = 'LINKED' AND NEW.uri IS NOT NULL AND NEW.file_path IS NULL
                AND NEW.origin IS NULL AND NEW.folder_id IS NULL
                AND NEW.trashed_at IS NULL AND NEW.is_favorite = 0
                AND NEW.ocr_enabled = 0),
            0)"""

    private const val CUSTODY_MESSAGE = "documents: columns do not match custody"

    /**
     * A folder is not its own parent, and two folders in the root do not share a name. The unique
     * index on (`parent_id`, `normalized_name`) covers every other folder but not the root, where
     * `parent_id` is `NULL` and SQLite counts every `NULL` as different.
     *
     * `IS NOT` leaves the row itself out because `NEW.id` is not a usable number while a row is
     * inserted without an explicit id, so `<>` against it would match nothing.
     */
    private const val FOLDER_RULES =
        """SELECT RAISE(ABORT, 'folders: a folder cannot be its own parent')
            WHERE NEW.parent_id = NEW.id;
        SELECT RAISE(ABORT, 'folders: name already used in the root')
            WHERE NEW.parent_id IS NULL AND EXISTS (
                SELECT 1 FROM folders
                WHERE parent_id IS NULL
                    AND normalized_name = NEW.normalized_name
                    AND id IS NOT NEW.id);"""

    val ALL: List<String> =
        listOf(
            """CREATE TRIGGER documents_custody_insert BEFORE INSERT ON documents
        WHEN NOT $CUSTODY_IS_CONSISTENT
        BEGIN
            SELECT RAISE(ABORT, '$CUSTODY_MESSAGE');
        END""",
            """CREATE TRIGGER documents_custody_update BEFORE UPDATE ON documents
        WHEN NOT $CUSTODY_IS_CONSISTENT
        BEGIN
            SELECT RAISE(ABORT, '$CUSTODY_MESSAGE');
        END""",
            // Another app's document is not organized, since it only appears in Recents.
            """CREATE TRIGGER document_tags_managed_only BEFORE INSERT ON document_tags
        WHEN (SELECT custody FROM documents WHERE id = NEW.document_id) = 'LINKED'
        BEGIN
            SELECT RAISE(ABORT, 'document_tags: only managed documents can be tagged');
        END""",
            """CREATE TRIGGER folders_rules_insert BEFORE INSERT ON folders
        BEGIN
            $FOLDER_RULES
        END""",
            """CREATE TRIGGER folders_rules_update
        BEFORE UPDATE OF parent_id, normalized_name ON folders
        BEGIN
            $FOLDER_RULES
        END""",
        )

    /** Creates the triggers in a database that is being created, as opposed to migrated. */
    object CreateOnNewDatabase : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            ALL.forEach(db::execSQL)
        }
    }
}
