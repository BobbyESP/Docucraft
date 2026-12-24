/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.repository

import com.bobbyesp.docucraft.library.data.db.dao.DocumentDao
import com.bobbyesp.docucraft.library.data.mapper.toEntity
import com.bobbyesp.docucraft.library.data.mapper.toManaged
import com.bobbyesp.docucraft.library.data.mapper.toModel
import com.bobbyesp.docucraft.library.data.storage.DocumentLocations
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.NewImport
import com.bobbyesp.docucraft.library.domain.model.NewScan
import com.bobbyesp.docucraft.library.domain.repository.DocumentsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** @param now The clock, in epoch milliseconds. A parameter so that a test can hold it still. */
class DocumentsRepositoryImpl(
    private val documentDao: DocumentDao,
    private val locations: DocumentLocations,
    private val now: () -> Long = System::currentTimeMillis,
) : DocumentsRepository {

    override fun observeDocuments(): Flow<List<Document.Managed>> =
        documentDao
            .observeLibrary()
            .map { entities -> entities.map { it.toManaged(locations) } }
            .flowOn(Dispatchers.Default)

    override fun observeDocument(uuid: String): Flow<Document?> =
        documentDao
            .observeByUuid(uuid)
            .map { entity -> entity?.takeIf { it.trashedAt == null }?.toModel(locations) }
            .flowOn(Dispatchers.Default)

    override suspend fun getDocument(uuid: String): Document {
        require(uuid.isNotEmpty()) { "Document UUID must not be empty" }
        val entity =
            documentDao.getByUuid(uuid)
                ?: throw NoSuchElementException("No document found with ID: $uuid")
        return entity.toModel(locations)
    }

    override suspend fun findInLibrary(contentHash: String): Document.Managed? =
        documentDao.findInLibraryByHash(contentHash)?.toManaged(locations)

    override suspend fun addScan(scan: NewScan) {
        documentDao.insertManagedIn(scan.folderUuid, scan.toEntity(createdAt = now()))
    }

    override suspend fun addImport(document: NewImport) {
        documentDao.insertManagedIn(document.folderUuid, document.toEntity(createdAt = now()))
    }

    override suspend fun modifyFields(uuid: String, title: String?, description: String?) {
        require(uuid.isNotEmpty()) { "Document UUID must not be empty" }

        val updated = documentDao.updateFields(uuid, title, description, updatedAt = now())

        if (updated <= 0) throw NoSuchElementException("No document found with UUID: $uuid")
    }

    override suspend fun setFavorite(uuid: String, favorite: Boolean) {
        documentDao.setFavorite(listOf(uuid), favorite, updatedAt = now())
    }

    override suspend fun setFavorite(uuids: List<String>, favorite: Boolean) {
        documentDao.setFavoriteAll(uuids, favorite, updatedAt = now())
    }

    override fun observeBin(): Flow<List<Document.Managed>> =
        documentDao
            .observeBin()
            .map { entities -> entities.map { it.toManaged(locations) } }
            .flowOn(Dispatchers.Default)

    override suspend fun moveToBin(uuid: String): Boolean =
        documentDao.moveToBin(listOf(uuid), at = now()) > 0

    override suspend fun moveToBin(uuids: List<String>): Int =
        documentDao.moveAllToBin(uuids, at = now())

    override suspend fun restoreFromBin(uuid: String): Boolean =
        documentDao.restoreFromBin(uuid, at = now()) > 0

    override suspend fun binnedUntil(epochMillis: Long): List<Document.Managed> =
        documentDao.binnedUntil(epochMillis).map { it.toManaged(locations) }

    override suspend fun deleteFromBin(uuid: String): Boolean = documentDao.deleteFromBin(uuid) > 0

    override suspend fun keptFiles(): Map<String, String> =
        documentDao.keptFiles().associate { it.uuid to it.filePath }

    override suspend fun deleteDocument(uuid: String) {
        val deleted = documentDao.deleteByUuid(uuid)

        if (deleted <= 0) throw NoSuchElementException("No document found with UUID: $uuid")
    }
}
