/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.mapper

import com.bobbyesp.docucraft.library.data.db.entity.DocumentCustody
import com.bobbyesp.docucraft.library.data.db.entity.DocumentEntity
import com.bobbyesp.docucraft.library.data.storage.DocumentLocations
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.DocumentOrigin
import com.bobbyesp.docucraft.library.domain.model.NewImport
import com.bobbyesp.docucraft.library.domain.model.NewScan
import com.bobbyesp.docucraft.library.domain.repository.NewLinkedDocument
import com.bobbyesp.scanner.ContentRef

/**
 * Maps a row to the domain's type for its custody, so a managed document cannot be asked for a URI
 * it does not have. The row id stays behind because nothing above this layer uses it.
 *
 * The catalogue keeps a managed document's path relative to the files directory, so its location is
 * worked out here through [locations].
 */
internal fun DocumentEntity.toModel(locations: DocumentLocations): Document =
    when (custody) {
        DocumentCustody.MANAGED -> toManaged(locations)
        DocumentCustody.LINKED -> toLinked()
    }

/** For a row known to be of a document the app keeps, such as any row of the library. */
internal fun DocumentEntity.toManaged(locations: DocumentLocations): Document.Managed {
    val filePath = checkNotNull(filePath) { "Managed document $uuid has no file" }
    return Document.Managed(
        uuid = uuid,
        originalName = originalName,
        title = title,
        suggestedTitle = suggestedTitle,
        description = description,
        location = locations.locationOf(filePath),
        sizeBytes = sizeBytes,
        pageCount = pageCount,
        createdAtEpochMillis = createdAt,
        filePath = filePath,
        origin = checkNotNull(origin) { "Managed document $uuid has no origin" },
        capturedAtEpochMillis = capturedAt,
        contentUpdatedAtEpochMillis = contentUpdatedAt,
        isFavorite = isFavorite,
        ocrEnabled = ocrEnabled,
        trashedAtEpochMillis = trashedAt,
    )
}

private fun DocumentEntity.toLinked(): Document.Linked =
    Document.Linked(
        uuid = uuid,
        originalName = originalName,
        title = title,
        suggestedTitle = suggestedTitle,
        description = description,
        location = ContentRef(checkNotNull(uri) { "Linked document $uuid has no URI" }),
        sizeBytes = sizeBytes,
        pageCount = pageCount,
        createdAtEpochMillis = createdAt,
        hasPersistedPermission = hasPersistedPermission == true,
    )

/**
 * A document of another app the catalogue is about to refer to. Nothing is known of it yet but
 * where it is and what it is called there.
 */
internal fun NewLinkedDocument.toEntity(uuid: String, createdAt: Long): DocumentEntity =
    DocumentEntity(
        uuid = uuid,
        custody = DocumentCustody.LINKED,
        origin = null,
        originalName = originalName,
        title = null,
        suggestedTitle = null,
        description = null,
        mimeType = DocumentEntity.MIME_TYPE_PDF,
        sizeBytes = null,
        pageCount = null,
        contentHash = null,
        isEncrypted = false,
        pdfAuthor = null,
        pdfSubject = null,
        pdfKeywords = null,
        pdfCreatedAt = null,
        documentDate = null,
        folderId = null,
        isFavorite = false,
        ocrEnabled = false,
        filePath = null,
        uri = location.value,
        hasPersistedPermission = hasPersistedPermission,
        sourceUri = null,
        sourceModifiedAt = null,
        capturedAt = null,
        createdAt = createdAt,
        updatedAt = createdAt,
        contentUpdatedAt = createdAt,
        trashedAt = null,
    )

/**
 * A scan the app is about to keep, with no user-supplied fields yet.
 *
 * @param createdAt When it enters the catalogue, which is not when it was captured.
 */
internal fun NewScan.toEntity(createdAt: Long): DocumentEntity =
    DocumentEntity(
        uuid = uuid,
        custody = DocumentCustody.MANAGED,
        origin = DocumentOrigin.SCAN,
        originalName = originalName,
        title = null,
        suggestedTitle = null,
        description = null,
        mimeType = DocumentEntity.MIME_TYPE_PDF,
        sizeBytes = sizeBytes,
        pageCount = pageCount,
        contentHash = contentHash,
        isEncrypted = false,
        pdfAuthor = null,
        pdfSubject = null,
        pdfKeywords = null,
        pdfCreatedAt = null,
        documentDate = null,
        folderId = null,
        isFavorite = false,
        ocrEnabled = recognizeText,
        filePath = filePath,
        uri = null,
        hasPersistedPermission = null,
        sourceUri = null,
        sourceModifiedAt = null,
        capturedAt = capturedAtEpochMillis,
        createdAt = createdAt,
        updatedAt = createdAt,
        contentUpdatedAt = createdAt,
        trashedAt = null,
    )

/** The row of an imported PDF, without its folder, which only the database knows the id of. */
internal fun NewImport.toEntity(createdAt: Long): DocumentEntity =
    DocumentEntity(
        uuid = uuid,
        custody = DocumentCustody.MANAGED,
        origin = DocumentOrigin.IMPORT,
        originalName = originalName,
        title = null,
        suggestedTitle = null,
        description = null,
        mimeType = DocumentEntity.MIME_TYPE_PDF,
        sizeBytes = sizeBytes,
        pageCount = pageCount,
        contentHash = contentHash,
        isEncrypted = false,
        pdfAuthor = null,
        pdfSubject = null,
        pdfKeywords = null,
        pdfCreatedAt = null,
        documentDate = null,
        folderId = null,
        isFavorite = false,
        ocrEnabled = recognizeText,
        filePath = filePath,
        uri = null,
        hasPersistedPermission = null,
        sourceUri = null,
        sourceModifiedAt = null,
        capturedAt = null,
        createdAt = createdAt,
        updatedAt = createdAt,
        contentUpdatedAt = createdAt,
        trashedAt = null,
    )
