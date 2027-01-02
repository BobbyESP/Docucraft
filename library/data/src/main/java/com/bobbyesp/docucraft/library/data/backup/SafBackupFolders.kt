/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import com.bobbyesp.docucraft.library.domain.backup.BackupFolders
import com.bobbyesp.docucraft.library.domain.backup.BackupFormat
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Folders given through the system's picker, reached with the Storage Access Framework. */
class SafBackupFolders(context: Context) : BackupFolders {

    private val resolver: ContentResolver = context.contentResolver

    override fun keepAccess(folder: String) =
        resolver.takePersistableUriPermission(folder.toUri(), ACCESS)

    override fun releaseAccess(folder: String) {
        // It is already gone when the user took it back in the system's settings.
        val _ = runCatching { resolver.releasePersistableUriPermission(folder.toUri(), ACCESS) }
    }

    override suspend fun isUsable(folder: String): Boolean {
        val uri = folder.toUri()
        val isKept = resolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
        return isKept && query(uri.asDocument(), Document.COLUMN_DOCUMENT_ID) != null
    }

    override suspend fun nameOf(folder: String): String? =
        query(folder.toUri().asDocument(), Document.COLUMN_DISPLAY_NAME)

    override suspend fun createFile(folder: String, name: String): String =
        withContext(Dispatchers.IO) {
            DocumentsContract.createDocument(
                    resolver,
                    folder.toUri().asDocument(),
                    BackupFormat.MIME_TYPE,
                    name,
                )
                ?.toString() ?: throw FileNotFoundException("The folder made no file")
        }

    override suspend fun rename(file: String, name: String): String =
        withContext(Dispatchers.IO) {
            // Not every provider can rename. The backup is whole all the same.
            runCatching { DocumentsContract.renameDocument(resolver, file.toUri(), name) }
                .getOrNull()
                ?.toString() ?: file
        }

    override suspend fun exists(file: String): Boolean =
        query(file.toUri(), Document.COLUMN_DOCUMENT_ID) != null

    private fun Uri.asDocument(): Uri =
        DocumentsContract.buildDocumentUriUsingTree(
            this,
            DocumentsContract.getTreeDocumentId(this),
        )

    /** `null` when the document is gone, or cannot be reached. */
    private suspend fun query(document: Uri, column: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                resolver.query(document, arrayOf(column), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }
                .getOrNull()
        }

    private companion object {
        const val ACCESS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
