/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.importing

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicInteger

/** A file or folder of [TestDocumentsProvider], whose id is its path. */
class Entry(val id: String, val type: String, val size: Long? = null) {
    val name = id.substringAfterLast('/')
}

/** A storage app with the files a test gives it. The content of a file is its own id. */
class TestDocumentsProvider : DocumentsProvider() {

    override fun onCreate() = true

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection)

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        queries.incrementAndGet()
        val entry =
            children.values.flatten().firstOrNull { it.id == documentId }
                ?: Entry(documentId, Document.MIME_TYPE_DIR)
        return cursor(projection, listOf(entry))
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        queries.incrementAndGet()
        if (parentDocumentId in unreadable) throw FileNotFoundException(parentDocumentId)
        return cursor(projection, children[parentDocumentId].orEmpty())
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val file = File.createTempFile("document", null, context!!.cacheDir)
        file.writeText(documentId)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String) =
        documentId.startsWith(parentDocumentId)

    private fun cursor(projection: Array<out String>?, entries: List<Entry>): Cursor {
        val columns = projection ?: arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE)
        val cursor = MatrixCursor(columns)
        for (entry in entries) {
            val row = cursor.newRow()
            for (column in columns) {
                row.add(
                    when (column) {
                        Document.COLUMN_DOCUMENT_ID -> entry.id
                        Document.COLUMN_DISPLAY_NAME -> entry.name
                        Document.COLUMN_MIME_TYPE -> entry.type
                        Document.COLUMN_SIZE -> entry.size
                        else -> null
                    }
                )
            }
        }
        return cursor
    }

    companion object {
        const val AUTHORITY = "com.bobbyesp.docucraft.library.data.test.documents"

        val children = mutableMapOf<String, List<Entry>>()

        /** The folders that cannot be listed. */
        val unreadable = mutableSetOf<String>()

        val queries = AtomicInteger()
    }
}
