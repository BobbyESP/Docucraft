/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import androidx.room.withTransaction
import com.bobbyesp.docucraft.library.data.db.DocumentsDatabase
import com.bobbyesp.docucraft.library.data.db.PageLayoutCodec
import com.bobbyesp.docucraft.library.data.db.dao.KeptDocumentRow
import com.bobbyesp.docucraft.library.data.db.entity.DocumentCustody
import com.bobbyesp.docucraft.library.data.db.entity.DocumentEntity
import com.bobbyesp.docucraft.library.data.db.entity.DocumentTagEntity
import com.bobbyesp.docucraft.library.data.db.entity.FolderEntity
import com.bobbyesp.docucraft.library.data.db.entity.PageLayoutEntity
import com.bobbyesp.docucraft.library.data.db.entity.TagEntity
import com.bobbyesp.docucraft.library.domain.SortOption
import com.bobbyesp.docucraft.library.domain.backup.BackupCatalogue
import com.bobbyesp.docucraft.library.domain.backup.DocumentSnapshot
import com.bobbyesp.docucraft.library.domain.backup.FolderSnapshot
import com.bobbyesp.docucraft.library.domain.backup.LibrarySnapshot
import com.bobbyesp.docucraft.library.domain.backup.RecognizedPage
import com.bobbyesp.docucraft.library.domain.backup.RecognizedText
import com.bobbyesp.docucraft.library.domain.backup.TagSnapshot
import com.bobbyesp.docucraft.library.domain.model.DocumentAvailability
import com.bobbyesp.docucraft.library.domain.model.DocumentOrigin
import com.bobbyesp.docucraft.library.domain.model.PageTextStatus
import com.bobbyesp.docucraft.library.domain.model.normalizedNameOf
import com.bobbyesp.docucraft.library.domain.storage.MeasuredFile
import com.bobbyesp.docucraft.library.domain.storage.StoredDocument
import com.bobbyesp.documentcontent.ContentOrigin
import kotlin.io.encoding.Base64

/** @param now The clock, in epoch milliseconds. A parameter so that a test can hold it still. */
class RoomBackupCatalogue(
    private val database: DocumentsDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : BackupCatalogue {

    private val backupDao = database.backupDao()
    private val documentDao = database.documentDao()
    private val folderDao = database.folderDao()
    private val tagDao = database.tagDao()
    private val pageDao = database.pageDao()

    override suspend fun snapshot(): LibrarySnapshot = database.withTransaction {
        val folders = backupDao.folders()
        val folderUuids = folders.associate { it.id to it.uuid }
        val tags = backupDao.tags()
        val tagUuids = tags.associate { it.id to it.uuid }
        val tagsOf = backupDao.tagLinks().groupBy({ it.documentId }, { it.tagId })
        LibrarySnapshot(
            folders = folders.map { it.toSnapshot(folderUuids[it.parentId]) },
            tags =
                tags.map { TagSnapshot(it.uuid, it.name, it.color, it.homePosition, it.createdAt) },
            documents =
                backupDao.keptDocuments().map { row ->
                    row.toSnapshot(
                        folderUuid = folderUuids[row.document.folderId],
                        tagUuids = tagsOf[row.document.id].orEmpty().mapNotNull(tagUuids::get),
                    )
                },
        )
    }

    override suspend fun recordFile(documentUuid: String, file: MeasuredFile) =
        backupDao.recordFile(documentUuid, file.contentHash, file.sizeBytes)

    override suspend fun recognizedText(documentUuid: String): RecognizedText? =
        backupDao
            .recognizedPagesOf(documentUuid)
            .map { row ->
                RecognizedPage(
                    index = row.pageIndex,
                    text = row.text,
                    confidence = row.confidence,
                    engine = row.engine,
                    language = row.language,
                    extractorVersion = row.extractorVersion ?: 0,
                    layoutFormat = row.formatVersion,
                    layout = row.layout?.let(Base64::encode),
                )
            }
            .takeIf { it.isNotEmpty() }
            ?.let(::RecognizedText)

    override suspend fun organize(
        folders: List<FolderSnapshot>,
        tags: List<TagSnapshot>,
        documents: List<DocumentSnapshot>,
    ) = database.withTransaction {
        folders.forEach { write(it) }
        tags.forEach { write(it) }
        documents.forEach { write(it) }
    }

    override suspend fun holds(documentUuid: String): Boolean =
        documentDao.getByUuid(documentUuid) != null

    override suspend fun add(document: DocumentSnapshot, stored: StoredDocument) {
        database.withTransaction {
            val folderId = document.folderUuid?.let { folderDao.byUuid(it)?.id }
            // Gives the document an activity and a pending page for each of its pages.
            val id = documentDao.insertManaged(document.toEntity(stored, folderId))
            backupDao.setActivity(
                documentId = id,
                lastOpenedAt = document.lastOpenedAt,
                lastActivityAt = document.lastActivityAt,
                readingPage = document.readingPage,
                readingOffset = document.readingOffset,
            )
            tag(id, document.tagUuids)
        }
    }

    override suspend fun repair(documentUuid: String, stored: StoredDocument) {
        database.withTransaction {
            val changed =
                backupDao.setFile(
                    documentUuid = documentUuid,
                    filePath = stored.filePath,
                    contentHash = stored.contentHash,
                    sizeBytes = stored.sizeBytes,
                )
            check(changed > 0) { "The document is gone" }
            database
                .activityDao()
                .recordAvailability(documentUuid, DocumentAvailability.AVAILABLE, now())
        }
    }

    override suspend fun addRecognizedText(documentUuid: String, text: RecognizedText) {
        database.withTransaction {
            val unread =
                pageDao
                    .pagesOf(documentUuid)
                    .filter { it.textStatus == PageTextStatus.PENDING }
                    .mapTo(HashSet()) { it.pageIndex }
            for (page in text.pages) {
                if (page.index !in unread) continue
                val words = page.text
                if (words == null) {
                    pageDao.storeWithoutText(
                        documentUuid = documentUuid,
                        pageIndex = page.index,
                        status = PageTextStatus.NO_TEXT,
                        extractorVersion = page.extractorVersion,
                        at = now(),
                    )
                } else {
                    pageDao.storeText(
                        documentUuid = documentUuid,
                        pageIndex = page.index,
                        text = words,
                        origin = ContentOrigin.RECOGNIZED,
                        confidence = page.confidence,
                        engine = page.engine,
                        language = page.language,
                        layout = page.layoutEntity(),
                        extractorVersion = page.extractorVersion,
                        at = now(),
                    )
                }
            }
        }
    }

    /** `null` for a layout this version cannot read. The page is then recognized when needed. */
    private fun RecognizedPage.layoutEntity(): PageLayoutEntity? {
        val format = layoutFormat ?: return null
        val data = layout?.let { runCatching { Base64.decode(it) }.getOrNull() } ?: return null
        if (PageLayoutCodec.decode(format, data) == null) return null
        // The page's own id is filled in where the page is found.
        return PageLayoutEntity(pageId = 0, formatVersion = format, data = data)
    }

    private suspend fun write(folder: FolderSnapshot) {
        val present = folderDao.byUuid(folder.uuid)
        val entity =
            FolderEntity(
                id = present?.id ?: 0,
                uuid = folder.uuid,
                name = folder.name,
                normalizedName = normalizedNameOf(folder.name),
                parentId = folder.parentUuid?.let { folderDao.byUuid(it)?.id },
                color = folder.color,
                icon = folder.icon,
                pinnedAt = folder.pinnedAt,
                sortCriteria = named<SortOption.Criteria>(folder.sortCriteria),
                sortOrder = named<SortOption.Order>(folder.sortOrder),
                createdAt = folder.createdAt,
                updatedAt = folder.updatedAt,
            )
        if (present == null) folderDao.insert(entity) else folderDao.update(entity)
    }

    private suspend fun write(tag: TagSnapshot) {
        val present = tagDao.byUuid(tag.uuid)
        val entity =
            TagEntity(
                id = present?.id ?: 0,
                uuid = tag.uuid,
                name = tag.name,
                normalizedName = normalizedNameOf(tag.name),
                color = tag.color,
                homePosition = tag.homePosition,
                createdAt = tag.createdAt,
            )
        if (present == null) tagDao.insert(entity) else tagDao.update(entity)
    }

    private suspend fun write(document: DocumentSnapshot) {
        val present = documentDao.getByUuid(document.uuid) ?: return
        if (present.ocrEnabled != document.ocrEnabled) {
            // Its pages change with it, and this puts them where that leaves them.
            pageDao.setTextRecognition(document.uuid, document.ocrEnabled, at = document.updatedAt)
        }
        backupDao.setDetails(
            documentId = present.id,
            title = document.title,
            description = document.description,
            folderId = document.folderUuid?.let { folderDao.byUuid(it)?.id },
            isFavorite = document.isFavorite,
            updatedAt = document.updatedAt,
        )
        backupDao.removeTags(present.id)
        tag(present.id, document.tagUuids)
    }

    private suspend fun tag(documentId: Long, tagUuids: List<String>) {
        for (uuid in tagUuids) {
            val tagId = tagDao.byUuid(uuid)?.id ?: continue
            tagDao.insert(DocumentTagEntity(documentId, tagId, taggedAt = now()))
        }
    }

    private fun FolderEntity.toSnapshot(parentUuid: String?) =
        FolderSnapshot(
            uuid = uuid,
            name = name,
            parentUuid = parentUuid,
            color = color,
            icon = icon,
            pinnedAt = pinnedAt,
            sortCriteria = sortCriteria?.name,
            sortOrder = sortOrder?.name,
            createdAt = createdAt,
            updatedAt = updatedAt,
        )

    private fun KeptDocumentRow.toSnapshot(folderUuid: String?, tagUuids: List<String>) =
        DocumentSnapshot(
            uuid = document.uuid,
            file = document.filePath,
            contentHash = document.contentHash,
            sizeBytes = document.sizeBytes,
            pageCount = document.pageCount,
            origin = (document.origin ?: DocumentOrigin.IMPORT).name,
            originalName = document.originalName,
            title = document.title,
            suggestedTitle = document.suggestedTitle,
            description = document.description,
            pdfAuthor = document.pdfAuthor,
            pdfSubject = document.pdfSubject,
            pdfKeywords = document.pdfKeywords,
            pdfCreatedAt = document.pdfCreatedAt,
            documentDate = document.documentDate,
            folderUuid = folderUuid,
            tagUuids = tagUuids,
            isFavorite = document.isFavorite,
            ocrEnabled = document.ocrEnabled,
            capturedAt = document.capturedAt,
            createdAt = document.createdAt,
            updatedAt = document.updatedAt,
            contentUpdatedAt = document.contentUpdatedAt,
            trashedAt = document.trashedAt,
            lastOpenedAt = lastOpenedAt,
            lastActivityAt = lastActivityAt,
            readingPage = readingPage,
            readingOffset = readingOffset,
        )

    private fun DocumentSnapshot.toEntity(stored: StoredDocument, folderId: Long?) =
        DocumentEntity(
            uuid = uuid,
            custody = DocumentCustody.MANAGED,
            origin = named<DocumentOrigin>(origin) ?: DocumentOrigin.IMPORT,
            originalName = originalName,
            title = title,
            suggestedTitle = suggestedTitle,
            description = description,
            mimeType = DocumentEntity.MIME_TYPE_PDF,
            sizeBytes = stored.sizeBytes,
            // The table refuses a document with no pages, and a count can also be unknown.
            pageCount = stored.pageCount ?: pageCount?.takeIf { it > 0 },
            contentHash = stored.contentHash,
            isEncrypted = false,
            pdfAuthor = pdfAuthor,
            pdfSubject = pdfSubject,
            pdfKeywords = pdfKeywords,
            pdfCreatedAt = pdfCreatedAt,
            documentDate = documentDate,
            folderId = folderId,
            isFavorite = isFavorite,
            ocrEnabled = ocrEnabled,
            filePath = stored.filePath,
            uri = null,
            hasPersistedPermission = null,
            sourceUri = null,
            sourceModifiedAt = null,
            capturedAt = capturedAt,
            createdAt = createdAt,
            updatedAt = updatedAt,
            contentUpdatedAt = contentUpdatedAt,
            trashedAt = trashedAt,
        )

    /** `null` for a name this version does not know. */
    private inline fun <reified T : Enum<T>> named(name: String?): T? =
        enumValues<T>().firstOrNull { it.name == name }
}
