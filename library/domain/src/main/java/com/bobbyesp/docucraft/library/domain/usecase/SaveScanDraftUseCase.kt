/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.usecase

import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.core.domain.util.DateTime
import com.bobbyesp.docucraft.library.domain.exception.ScanSaveException
import com.bobbyesp.docucraft.library.domain.indexing.DocumentIndexQueue
import com.bobbyesp.docucraft.library.domain.model.NewScan
import com.bobbyesp.docucraft.library.domain.repository.DocumentsRepository
import com.bobbyesp.docucraft.library.domain.storage.DocumentStorage
import com.bobbyesp.scanner.ScanDraft
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Turns a finished scan into a document the app owns and knows about.
 *
 * Only the order of operations lives here, and the order is the rule, with the file first and the
 * catalogue after. A document enters the catalogue only once its file is whole, so the user is
 * never shown a document that cannot be opened. If cataloguing then fails, the file is removed,
 * because a file nothing points at is invisible but still uses the user's storage.
 *
 * Where the file goes is [DocumentStorage]'s problem, and nothing in this class names a framework,
 * a file system or a database.
 *
 * Once saved, the document is queued to have its text read. Saving does not wait for that, and does
 * not fail if it cannot be queued, because it is queued again when the app starts.
 *
 * @param newUuid What gives the document its identity, so that a test can know it.
 */
class SaveScanDraftUseCase(
    private val storage: DocumentStorage,
    private val repository: DocumentsRepository,
    private val indexQueue: DocumentIndexQueue,
    private val settings: SettingsRepository,
    private val newUuid: () -> String = { UUID.randomUUID().toString() },
) {
    /**
     * @param folderUuid The folder it goes in. If it is gone by now, the scan is saved without one.
     * @return The uuid of the saved document.
     */
    suspend operator fun invoke(
        draft: ScanDraft,
        folderUuid: String? = null,
    ): Result<String> = runCatching {
        val pdf = draft.pdf ?: throw ScanSaveException.NothingToSave()
        val uuid = newUuid()

        val stored = storage.storeDocument(source = pdf.content, documentUuid = uuid)

        try {
            val scan =
                NewScan(
                    uuid = uuid,
                    originalName = defaultName(draft.capturedAtEpochMillis),
                    filePath = stored.filePath,
                    sizeBytes = stored.sizeBytes,
                    contentHash = stored.contentHash,
                    // The scanner's own count. A scanner that does not say reports none, and then
                    // the pages are those counted in the file itself.
                    pageCount =
                        pdf.pageCount.takeIf { it > 0 }
                            ?: stored.pageCount
                            ?: throw ScanSaveException.UnreadableDocument(),
                    capturedAtEpochMillis = draft.capturedAtEpochMillis,
                    // What the user last chose for the documents they save.
                    recognizeText = settings.settings.first().recognizeTextInNewDocuments,
                    folderUuid = folderUuid,
                )
            // Cancelled once the document is in, it would lose the file it has just been given.
            withContext(NonCancellable) { repository.addScan(scan) }
        } catch (e: Exception) {
            withContext(NonCancellable) { runCatching { storage.delete(stored.filePath) } }
            throw e
        }
        val _ = runCatching { indexQueue.enqueue(uuid) }

        uuid
    }

    /** What a scan is called until the user gives it a title. */
    private fun defaultName(capturedAtEpochMillis: Long): String {
        val stamp =
            DateTime.formatDateTime(
                timestampMillis = capturedAtEpochMillis,
                pattern = "yyyyMMdd_HHmmss",
            )
        return "Scan_$stamp"
    }
}
