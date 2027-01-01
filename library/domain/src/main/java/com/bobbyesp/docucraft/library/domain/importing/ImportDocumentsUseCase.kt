/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.importing

import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.library.domain.indexing.DocumentIndexQueue
import com.bobbyesp.docucraft.library.domain.model.NewImport
import com.bobbyesp.docucraft.library.domain.repository.DocumentsRepository
import com.bobbyesp.docucraft.library.domain.storage.DocumentStorage
import com.bobbyesp.docucraft.library.domain.storage.StoredDocument
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * What an import has done.
 *
 * @property alreadyThere How many the library had, by their content.
 * @property unreadable What each file that could not be copied or opened is called. It is damaged,
 *   protected with a password or out of reach.
 * @property withoutSpace What each file that does not fit is called.
 */
data class ImportReport(
    val imported: Int = 0,
    val alreadyThere: Int = 0,
    val unreadable: List<String> = emptyList(),
    val withoutSpace: List<String> = emptyList(),
) {
    /** How many files it has dealt with. */
    val handled: Int
        get() = imported + alreadyThere + unreadable.size + withoutSpace.size

    val isWhole: Boolean
        get() = unreadable.isEmpty() && withoutSpace.isEmpty()
}

/**
 * Copies PDFs of the device into the library and leaves the originals as they are.
 *
 * Each one is its file first and the catalogue after, as when a scan is saved, so stopping half way
 * leaves whole documents. One that cannot be imported does not stop the rest.
 *
 * @param newUuid What gives a document its identity, so that a test can know it.
 */
class ImportDocumentsUseCase(
    private val storage: DocumentStorage,
    private val documents: DocumentsRepository,
    private val indexQueue: DocumentIndexQueue,
    private val settings: SettingsRepository,
    private val newUuid: () -> String = { UUID.randomUUID().toString() },
) {
    /**
     * @param folderUuid The folder they go in, or `null` for none. If it is gone, they go in none.
     * @param onProgress What has been done so far, after each file.
     */
    suspend operator fun invoke(
        files: List<DeviceDocument>,
        folderUuid: String?,
        onProgress: (ImportReport) -> Unit = {},
    ): ImportReport {
        // What the user last chose for the documents they save.
        val recognizeText = settings.settings.first().recognizeTextInNewDocuments
        var report = ImportReport()
        for (file in files) {
            currentCoroutineContext().ensureActive()
            report =
                when (import(file, folderUuid, recognizeText)) {
                    Result.IMPORTED -> report.copy(imported = report.imported + 1)
                    Result.ALREADY_THERE -> report.copy(alreadyThere = report.alreadyThere + 1)
                    Result.UNREADABLE -> report.copy(unreadable = report.unreadable + file.name)
                    Result.WITHOUT_SPACE ->
                        report.copy(withoutSpace = report.withoutSpace + file.name)
                }
            onProgress(report)
        }
        return report
    }

    private enum class Result {
        IMPORTED,
        ALREADY_THERE,
        UNREADABLE,
        WITHOUT_SPACE,
    }

    private suspend fun import(
        file: DeviceDocument,
        folderUuid: String?,
        recognizeText: Boolean,
    ): Result {
        if (file.sizeBytes != null && file.sizeBytes > storage.usableBytes()) {
            return Result.WITHOUT_SPACE
        }
        val uuid = newUuid()
        val stored =
            try {
                storage.storeDocument(file.location, uuid)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return Result.UNREADABLE
            }

        val result =
            try {
                catalogue(file, uuid, stored, folderUuid, recognizeText)
            } catch (failure: Throwable) {
                withContext(NonCancellable) { storage.delete(stored.filePath) }
                if (failure !is Exception || failure is CancellationException) throw failure
                return Result.UNREADABLE
            }
        if (result == Result.IMPORTED) {
            // If it cannot be queued here, it is when the app starts.
            val _ = runCatching { indexQueue.enqueue(uuid) }
        } else {
            storage.delete(stored.filePath)
        }
        return result
    }

    private suspend fun catalogue(
        file: DeviceDocument,
        uuid: String,
        stored: StoredDocument,
        folderUuid: String?,
        recognizeText: Boolean,
    ): Result {
        // A file the platform cannot open has no pages to count.
        val pageCount = stored.pageCount?.takeIf { it > 0 } ?: return Result.UNREADABLE
        if (documents.findInLibrary(stored.contentHash) != null) return Result.ALREADY_THERE

        // Cancelled once the document is in, it would lose the file it has just been given.
        withContext(NonCancellable) {
            documents.addImport(
                NewImport(
                    uuid = uuid,
                    originalName = nameWithoutExtension(file.name),
                    filePath = stored.filePath,
                    sizeBytes = stored.sizeBytes,
                    contentHash = stored.contentHash,
                    pageCount = pageCount,
                    folderUuid = folderUuid,
                    recognizeText = recognizeText,
                )
            )
        }
        return Result.IMPORTED
    }

    private fun nameWithoutExtension(name: String): String {
        val bare = if (name.endsWith(".pdf", ignoreCase = true)) name.dropLast(4) else name
        return bare.trim().ifEmpty { name }
    }
}
