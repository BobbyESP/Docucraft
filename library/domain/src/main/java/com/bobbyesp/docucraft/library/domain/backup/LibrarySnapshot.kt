/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import kotlinx.serialization.Serializable

/**
 * Everything the user has in the library except the documents' files, as it was at one moment.
 *
 * It is what a backup's `catalogue.json` holds and what the library is compared with when one is
 * restored. It has its own classes rather than the catalogue's entities, so that a change to a
 * table does not make the backups people already have unreadable. A field added later needs a
 * default value, and one that is here is never renamed. See docs/backup.md.
 */
@Serializable
data class LibrarySnapshot(
    val folders: List<FolderSnapshot> = emptyList(),
    val tags: List<TagSnapshot> = emptyList(),
    val documents: List<DocumentSnapshot> = emptyList(),
) {
    val isEmpty: Boolean
        get() = folders.isEmpty() && tags.isEmpty() && documents.isEmpty()
}

/**
 * @property sortCriteria The name of a `SortOption.Criteria`, as text so that a new one is read.
 */
@Serializable
data class FolderSnapshot(
    val uuid: String,
    val name: String,
    val parentUuid: String? = null,
    val color: String? = null,
    val icon: String? = null,
    val pinnedAt: Long? = null,
    val sortCriteria: String? = null,
    val sortOrder: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class TagSnapshot(
    val uuid: String,
    val name: String,
    val color: String? = null,
    val homePosition: Int? = null,
    val createdAt: Long,
)

/**
 * A document the app keeps.
 *
 * @property file Where its file is, which in a backup is the name of its entry and in the library
 *   its path in storage. `null` when the file is missing.
 * @property contentHash SHA-256 of the file in hexadecimal, or `null` when it was never read.
 * @property origin The name of a `DocumentOrigin`.
 * @property readingPage Zero-based page the reader left the document on.
 */
@Serializable
data class DocumentSnapshot(
    val uuid: String,
    val file: String? = null,
    val contentHash: String? = null,
    val sizeBytes: Long? = null,
    val pageCount: Int? = null,
    val origin: String,
    val originalName: String,
    val title: String? = null,
    val suggestedTitle: String? = null,
    val description: String? = null,
    val pdfAuthor: String? = null,
    val pdfSubject: String? = null,
    val pdfKeywords: String? = null,
    val pdfCreatedAt: Long? = null,
    val documentDate: Long? = null,
    val folderUuid: String? = null,
    val tagUuids: List<String> = emptyList(),
    val isFavorite: Boolean = false,
    val ocrEnabled: Boolean = false,
    val capturedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val contentUpdatedAt: Long,
    val trashedAt: Long? = null,
    val lastOpenedAt: Long? = null,
    val lastActivityAt: Long,
    val readingPage: Int? = null,
    val readingOffset: Float? = null,
) {
    /** What the document is called on screen. */
    val name: String
        get() = title ?: suggestedTitle ?: originalName
}

/** What text recognition read in one document, which would cost another recognition to get back. */
@Serializable data class RecognizedText(val pages: List<RecognizedPage>)

/**
 * @property text `null` for a page recognition found no words on.
 * @property layout Where each word is, as the catalogue stores it, in Base64.
 * @property layoutFormat The version of the format of [layout].
 */
@Serializable
data class RecognizedPage(
    val index: Int,
    val text: String? = null,
    val confidence: Float? = null,
    val engine: String? = null,
    val language: String? = null,
    val extractorVersion: Int,
    val layoutFormat: Int? = null,
    val layout: String? = null,
)
