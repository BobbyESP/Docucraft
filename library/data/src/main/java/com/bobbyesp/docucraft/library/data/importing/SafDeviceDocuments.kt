/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.importing

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocument
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocuments
import com.bobbyesp.scanner.ContentRef
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * The device's PDFs through the Storage Access Framework.
 *
 * A folder is read with one query, which answers the names, types and sizes of everything in it.
 * `DocumentFile` asks again for each of those, file by file, and takes minutes where this takes
 * seconds.
 */
class SafDeviceDocuments(context: Context) : DeviceDocuments {

    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override suspend fun describe(location: ContentRef): DeviceDocument =
        withContext(Dispatchers.IO) {
            val uri = location.value.toUri()
            val described = runCatching {
                resolver.query(uri, OPENABLE_COLUMNS, null, null, null)?.use { row ->
                    if (!row.moveToFirst()) return@use null
                    DeviceDocument(
                        location = location,
                        name = row.getString(0) ?: return@use null,
                        sizeBytes = if (row.isNull(1)) null else row.getLong(1),
                    )
                }
            }
                .getOrNull()
            described ?: DeviceDocument(location, name = uri.lastPathSegment ?: location.value)
        }

    override fun findIn(folder: String): Flow<List<DeviceDocument>> = flow {
        val tree = folder.toUri()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        // A provider can list a folder inside itself.
        val seen = hashSetOf(rootId)
        val pending = ArrayDeque(listOf(Directory(rootId, path = nameOf(tree, rootId))))

        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val directory = pending.removeFirst()
            val children =
                childrenOf(tree, directory)
                    ?: if (directory.id == rootId) throw IOException("No such folder") else continue
            children.directories.filterTo(pending) { seen.add(it.id) }
            if (children.documents.isNotEmpty()) emit(children.documents)
        }
    }
        .flowOn(Dispatchers.IO)

    private class Directory(val id: String, val path: String)

    private class Children(val directories: List<Directory>, val documents: List<DeviceDocument>)

    /** `null` when the folder cannot be read. */
    private fun childrenOf(tree: Uri, directory: Directory): Children? = runCatching {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory.id)
        resolver.query(children, CHILD_COLUMNS, null, null, null)?.use { row ->
            val directories = mutableListOf<Directory>()
            val documents = mutableListOf<DeviceDocument>()
            while (row.moveToNext()) {
                val id = row.getString(0) ?: continue
                val name = row.getString(1) ?: continue
                // The system's trash, caches and thumbnails are hidden this way.
                if (name.startsWith('.')) continue
                val type = row.getString(2)
                when {
                    type == Document.MIME_TYPE_DIR ->
                        directories += Directory(id, "${directory.path}$SEPARATOR$name")
                    isPdf(name, type) ->
                        documents +=
                            DeviceDocument(
                                location =
                                    ContentRef(
                                        DocumentsContract.buildDocumentUriUsingTree(tree, id)
                                            .toString()
                                    ),
                                name = name,
                                sizeBytes = if (row.isNull(3)) null else row.getLong(3),
                                folder = directory.path,
                            )
                }
            }
            Children(directories, documents.sortedBy { it.name.lowercase() })
        }
    }
        .getOrNull()

    private fun nameOf(tree: Uri, documentId: String): String = runCatching {
        val document = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
        resolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }
        .getOrNull()
        .orEmpty()

    // Some providers give a type of their own to every file, so the name counts too.
    private fun isPdf(name: String, type: String?): Boolean =
        type == PDF || name.endsWith(".pdf", ignoreCase = true)

    private companion object {
        const val PDF = "application/pdf"
        const val SEPARATOR = " \u203A "

        val OPENABLE_COLUMNS = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val CHILD_COLUMNS =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE,
            )
    }
}
