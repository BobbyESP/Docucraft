/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.bobbyesp.docucraft.library.data.db.dao.ActivityDao
import com.bobbyesp.docucraft.library.data.db.dao.BackupDao
import com.bobbyesp.docucraft.library.data.db.dao.DocumentDao
import com.bobbyesp.docucraft.library.data.db.dao.FolderDao
import com.bobbyesp.docucraft.library.data.db.dao.PageDao
import com.bobbyesp.docucraft.library.data.db.dao.SearchDao
import com.bobbyesp.docucraft.library.data.db.dao.TagDao
import com.bobbyesp.docucraft.library.data.db.entity.DocumentActivityEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentFtsEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentTagEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentTextStatusView
import com.bobbyesp.docucraft.library.data.db.entity.FolderEntity
import com.bobbyesp.docucraft.library.data.db.entity.LibraryDocumentView
import com.bobbyesp.docucraft.library.data.db.entity.PageEntity
import com.bobbyesp.docucraft.library.data.db.entity.PageLayoutEntity
import com.bobbyesp.docucraft.library.data.db.entity.PageTextEntity
import com.bobbyesp.docucraft.library.data.db.entity.PageTextFtsEntity
import com.bobbyesp.docucraft.library.data.db.entity.TagEntity

const val CURRENT_VERSION = 5

/**
 * The catalogue of which documents there are, how they are organized, what they say and what the
 * user has done with them. The PDFs are files, and the database never holds their bytes.
 */
@Database(
    entities =
        [
            DocumentEntity::class,
            DocumentActivityEntity::class,
            FolderEntity::class,
            TagEntity::class,
            DocumentTagEntity::class,
            PageEntity::class,
            PageTextEntity::class,
            PageLayoutEntity::class,
            DocumentFtsEntity::class,
            PageTextFtsEntity::class,
        ],
    views = [LibraryDocumentView::class, DocumentTextStatusView::class],
    version = CURRENT_VERSION,
    exportSchema = true,
    autoMigrations =
        [AutoMigration(from = 1, to = 2, spec = DocumentsDatabaseMigrations.Migration1To2::class)],
)
abstract class DocumentsDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao

    abstract fun activityDao(): ActivityDao

    abstract fun searchDao(): SearchDao

    abstract fun folderDao(): FolderDao

    abstract fun tagDao(): TagDao

    abstract fun pageDao(): PageDao

    abstract fun backupDao(): BackupDao

    companion object {
        /**
         * The name is fixed because under any other name the app would open an empty database
         * beside the one holding the documents.
         */
        const val FILE_NAME = "scanned_pdfs.db"

        /**
         * The catalogue as the app opens it: every migration, and the triggers a new database is
         * given. Tests build theirs from here too, so they run what the app runs.
         *
         * There is no destructive fallback, so a version nothing migrates from stops the app
         * instead of emptying the catalogue.
         */
        fun builder(context: Context, name: String = FILE_NAME): Builder<DocumentsDatabase> =
            Room.databaseBuilder(context, DocumentsDatabase::class.java, name)
                .addMigrations(*DocumentsDatabaseMigrations.ALL)
                .addCallback(DatabaseTriggers.CreateOnNewDatabase)
    }
}
