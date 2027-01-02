/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.library.domain.indexing.DocumentIndexQueue
import com.bobbyesp.docucraft.library.domain.storage.DocumentStorage
import com.bobbyesp.docucraft.library.domain.storage.StoredDocument
import com.bobbyesp.docucraft.library.domain.usecase.RestoreDocumentUseCase
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * What a restoration did.
 *
 * @property notRestored What each document that could not be brought back is called, because its
 *   file in the backup is missing or damaged. What it did not reach is here too.
 */
data class RestoreReport(
    val added: Int = 0,
    val updated: Int = 0,
    val recovered: Int = 0,
    val repaired: Int = 0,
    val notRestored: List<String> = emptyList(),
)

sealed interface RestoreOutcome {
    data class Finished(val report: RestoreReport) : RestoreOutcome

    /** Nothing was changed, because the documents to add do not fit. */
    data class NotEnoughSpace(val neededBytes: Long, val usableBytes: Long) : RestoreOutcome

    /** The library could not be read or organized, and no document was added. */
    data class Failed(val cause: Exception) : RestoreOutcome
}

/**
 * Brings a backup into the library, as the user decided.
 *
 * Each document is its file first and the catalogue after, as when a scan is saved, so what was
 * restored is whole if it is interrupted. Restoring the same backup again then goes on from there,
 * because what is already here is found to be the same. A document that cannot be restored does not
 * stop the rest.
 *
 * @param now The clock, in epoch milliseconds.
 */
class RestoreBackupUseCase(
    private val compare: CompareBackupUseCase,
    private val catalogue: BackupCatalogue,
    private val archive: BackupArchive,
    private val storage: DocumentStorage,
    private val restoreFromBin: RestoreDocumentUseCase,
    private val indexQueue: DocumentIndexQueue,
    private val settings: SettingsRepository,
    private val lock: BackupLock,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(
        backup: OpenedBackup,
        decisions: RestoreDecisions,
        onProgress: (BackupProgress) -> Unit = {},
    ): RestoreOutcome = lock.withLock {
        try {
            restore(backup, decisions, onProgress)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            RestoreOutcome.Failed(failure)
        }
    }

    private suspend fun restore(
        backup: OpenedBackup,
        decisions: RestoreDecisions,
        onProgress: (BackupProgress) -> Unit,
    ): RestoreOutcome {
        onProgress(BackupProgress(BackupProgress.Step.PREPARING))
        // Compares again because the library can have changed since the user was shown how the two
        // differ.
        val plan = RestorePlan.of(compare(backup), decisions, now())

        val usable = storage.usableBytes()
        val needed = plan.bytesToAdd
        if (needed > usable - SPARE_BYTES) return RestoreOutcome.NotEnoughSpace(needed, usable)

        catalogue.organize(plan.folders, plan.tags, plan.updates)
        val recovered = plan.recover.count { restoreFromBin(it) }
        plan.updates.filter { it.ocrEnabled }.forEach { queue(it.uuid) }

        val files = restoreFiles(backup, plan, onProgress)

        if (decisions.includeSettings && backup.settings != null) {
            settings.replaceAll(backup.settings.appliedTo(settings.settings.first()))
        }

        return RestoreOutcome.Finished(
            RestoreReport(
                added = files.added,
                updated = plan.updates.size,
                recovered = recovered,
                repaired = files.repaired,
                notRestored = files.notRestored,
            )
        )
    }

    private class Files(val added: Int, val repaired: Int, val notRestored: List<String>)

    private suspend fun restoreFiles(
        backup: OpenedBackup,
        plan: RestorePlan,
        onProgress: (BackupProgress) -> Unit,
    ): Files {
        val additions = plan.additions.associateByTo(HashMap()) { it.document.file }
        val repairs = plan.repairs.associateByTo(HashMap()) { it.entry }
        val total = plan.additions.size + plan.repairs.size
        // The documents whose recognized text is still to come, by their uuid in the backup.
        val awaitingText = HashMap<String, String>()
        val restored = mutableListOf<String>()
        val repaired = mutableListOf<String>()

        try {
            if (total > 0) {
                archive.read(backup.source) { entry ->
                    onProgress(
                        BackupProgress(
                            BackupProgress.Step.RESTORING,
                            restored.size + repaired.size,
                            total,
                        )
                    )
                    val addition = additions[entry.name]
                    val repair = repairs[entry.name]
                    val textOf = BackupFormat.documentOfTextEntry(entry.name)
                    when {
                        addition != null ->
                            attempt { add(addition, entry) }
                                ?.let {
                                    additions -= entry.name
                                    restored += it
                                    if (addition.document.ocrEnabled) {
                                        awaitingText[addition.sourceUuid] = it
                                    }
                                }

                        repair != null ->
                            attempt { repair(repair, entry) }
                                ?.let {
                                    repairs -= entry.name
                                    repaired += it
                                }

                        textOf != null ->
                            awaitingText.remove(textOf)?.let { documentUuid ->
                                // Without it the pages are recognized again.
                                attempt {
                                    val text = BackupFormat.decodeText(entry.readText())
                                    catalogue.addRecognizedText(documentUuid, text)
                                }
                            }
                    }
                    additions.isNotEmpty() || repairs.isNotEmpty() || awaitingText.isNotEmpty()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The archive ends here, and what was not reached is reported.
        }

        // Queued once the archive is read, because reading a document's text would otherwise race
        // with the text the backup has for it.
        (restored + repaired).forEach { queue(it) }

        val names = backup.library.documents.associate { it.file to it.name }
        return Files(
            added = restored.size,
            repaired = repaired.size,
            notRestored =
                plan.additions.filter { it.document.file in additions }.map { it.document.name } +
                    repairs.keys.map { names[it].orEmpty() },
        )
    }

    /** @return The uuid of the document. */
    private suspend fun add(addition: DocumentAddition, entry: BackupEntry): String {
        val document = addition.document
        // Its file is named after the uuid, so storing it would replace the one that is here.
        check(!catalogue.holds(document.uuid)) { "There is a document with that uuid" }
        val stored = store(entry, document.uuid, document.contentHash, document.sizeBytes)
        try {
            // Cancelled once the document is in, it would lose the file it has just been given.
            withContext(NonCancellable) { catalogue.add(document, stored) }
        } catch (failure: Exception) {
            storage.delete(stored.filePath)
            throw failure
        }
        return document.uuid
    }

    /** @return The uuid of the document. */
    private suspend fun repair(repair: DocumentRepair, entry: BackupEntry): String {
        val stored = store(entry, repair.documentUuid, repair.contentHash, repair.sizeBytes)
        catalogue.repair(repair.documentUuid, stored)
        return repair.documentUuid
    }

    /** Stores what the entry holds, and only if it is the document the backup describes. */
    private suspend fun store(
        entry: BackupEntry,
        documentUuid: String,
        contentHash: String?,
        sizeBytes: Long?,
    ): StoredDocument {
        if (contentHash == null || sizeBytes == null) throw IOException("Nothing to check it with")
        val content = LimitedInputStream(entry.content, sizeBytes)
        val stored = storage.storeDocument(content, documentUuid)
        if (stored.contentHash != contentHash) {
            storage.delete(stored.filePath)
            throw IOException("The document is not the one that was backed up")
        }
        return stored
    }

    // If it cannot be queued here, it is when the app starts.
    private fun queue(documentUuid: String) {
        val _ = runCatching { indexQueue.enqueue(documentUuid) }
    }

    private suspend fun <T : Any> attempt(action: suspend () -> T): T? =
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

    private companion object {
        /** Kept free, so that restoring does not leave the device without room to work. */
        const val SPARE_BYTES = 50L * 1024 * 1024
    }
}
