/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.testing

import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.NewImport
import com.bobbyesp.docucraft.library.domain.model.NewScan
import com.bobbyesp.docucraft.library.domain.repository.DocumentsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * A catalogue held in memory, for tests of what sits above it. It keeps what it was asked to do,
 * and can be told to fail.
 */
class FakeDocumentsRepository(
    documents: List<Document.Managed> = emptyList(),
    linked: List<Document.Linked> = emptyList(),
) : DocumentsRepository {

    val documents = MutableStateFlow(documents)

    /** The documents of other apps, in the catalogue but in none of the library's lists. */
    val linked = MutableStateFlow(linked)

    /** Every scan the catalogue was asked to add, in order. */
    val added = mutableListOf<NewScan>()

    /** The uuids it was asked to delete, in order. */
    val deleted = mutableListOf<String>()

    var addFailure: Exception? = null

    /** Runs once a scan is written down, before its caller goes on. */
    var onAdded: suspend () -> Unit = {}

    override fun observeDocuments(): Flow<List<Document.Managed>> = documents.map { all ->
        all.filter { it.trashedAtEpochMillis == null }
    }

    override suspend fun getDocument(uuid: String): Document =
        documents.value.firstOrNull { it.uuid == uuid }
            ?: linked.value.firstOrNull { it.uuid == uuid }
            ?: throw NoSuchElementException("No document found with ID: $uuid")

    override fun observeDocument(uuid: String): Flow<Document?> = documents.map { all ->
        all.firstOrNull { it.uuid == uuid && it.trashedAtEpochMillis == null }
    }

    /** The hash each document of the library was stored with. */
    val hashes = mutableMapOf<String, String>()

    override suspend fun findInLibrary(contentHash: String): Document.Managed? =
        documents.value.firstOrNull { hashes[it.uuid] == contentHash }

    override suspend fun addScan(scan: NewScan) {
        addFailure?.let { throw it }
        added += scan
        onAdded()
    }

    /** Every import the catalogue was asked to add, in order. Each is then in the library. */
    val imported = mutableListOf<NewImport>()

    /** Runs once an import is written down, before its caller goes on. */
    var onImported: suspend () -> Unit = {}

    override suspend fun addImport(document: NewImport) {
        addFailure?.let { throw it }
        imported += document
        hashes[document.uuid] = document.contentHash
        documents.update { it + testDocument(uuid = document.uuid) }
        onImported()
    }

    override suspend fun modifyFields(uuid: String, title: String?, description: String?) {
        documents.update { all ->
            all.map {
                if (it.uuid == uuid) it.copy(title = title, description = description) else it
            }
        }
    }

    override suspend fun setFavorite(uuid: String, favorite: Boolean) {
        documents.update { all ->
            all.map { if (it.uuid == uuid) it.copy(isFavorite = favorite) else it }
        }
    }

    override suspend fun setFavorite(uuids: List<String>, favorite: Boolean) = uuids.forEach {
        setFavorite(it, favorite)
    }

    override suspend fun moveToBin(uuids: List<String>): Int = uuids.count { moveToBin(it) }

    /** When each document of the bin went there, by uuid. The clock is [now]. */
    var now = 1_000L

    override fun observeBin(): Flow<List<Document.Managed>> = documents.map { all ->
        all.filter { it.trashedAtEpochMillis != null }
            .sortedByDescending { it.trashedAtEpochMillis }
    }

    override suspend fun moveToBin(uuid: String): Boolean =
        changeBin(uuid, from = false) {
            it.copy(trashedAtEpochMillis = now)
        }

    override suspend fun restoreFromBin(uuid: String): Boolean =
        changeBin(uuid, from = true) {
            it.copy(trashedAtEpochMillis = null)
        }

    override suspend fun binnedUntil(epochMillis: Long): List<Document.Managed> =
        documents.value.filter { (it.trashedAtEpochMillis ?: Long.MAX_VALUE) <= epochMillis }

    override suspend fun deleteFromBin(uuid: String): Boolean {
        val binned = documents.value.any { it.uuid == uuid && it.trashedAtEpochMillis != null }
        if (binned) deleteDocument(uuid)
        return binned
    }

    override suspend fun keptFiles(): Map<String, String> =
        documents.value.associate { it.uuid to it.filePath }

    private fun changeBin(
        uuid: String,
        from: Boolean,
        change: (Document.Managed) -> Document.Managed,
    ): Boolean {
        val found =
            documents.value.any { it.uuid == uuid && (it.trashedAtEpochMillis != null) == from }
        if (found) documents.update { all -> all.map { if (it.uuid == uuid) change(it) else it } }
        return found
    }

    override suspend fun deleteDocument(uuid: String) {
        deleted += uuid
        documents.update { all -> all.filterNot { it.uuid == uuid } }
    }
}
