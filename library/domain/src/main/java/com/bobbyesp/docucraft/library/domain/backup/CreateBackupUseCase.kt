/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.scanner.ContentRef
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Lets one backup or restoration run at a time, whoever asked for it. */
class BackupLock {
    private val mutex = Mutex()

    suspend fun <T> withLock(action: suspend () -> T): T = mutex.withLock { action() }
}

/** How making a backup ended. */
sealed interface CreateBackupOutcome {
    /**
     * It is at its destination, and was read back whole.
     *
     * @property withoutFile How many documents are in it without their file, because it is missing.
     */
    data class Created(val manifest: BackupManifest, val withoutFile: Int) : CreateBackupOutcome

    /** What was written of it was removed. */
    data class Failed(val cause: Exception) : CreateBackupOutcome
}

/**
 * Makes a backup of the whole library and the user's preferences.
 *
 * It is not done until the archive has been read back and every document in it is the one in the
 * library, because a backup nobody can restore is worse than none. An archive that does not pass is
 * removed.
 *
 * @param appVersion The name of the version of the app that writes it.
 * @param now The clock, in epoch milliseconds.
 */
class CreateBackupUseCase(
    private val readLibrary: ReadLibraryUseCase,
    private val catalogue: BackupCatalogue,
    private val archive: BackupArchive,
    private val settings: SettingsRepository,
    private val lock: BackupLock,
    private val appVersion: String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** @param destination Where to write it: a file that can be replaced. */
    suspend operator fun invoke(
        destination: ContentRef,
        onProgress: (BackupProgress) -> Unit = {},
    ): CreateBackupOutcome = lock.withLock {
        // What was at the destination before is not this backup's to remove until it is written
        // over.
        var isWritten = false
        try {
            create(destination, onProgress, onWrite = { isWritten = true })
        } catch (failure: Exception) {
            if (isWritten) {
                withContext(NonCancellable) { runCatching { archive.delete(destination) } }
            }
            if (failure is CancellationException) throw failure
            CreateBackupOutcome.Failed(failure)
        }
    }

    private suspend fun create(
        destination: ContentRef,
        onProgress: (BackupProgress) -> Unit,
        onWrite: () -> Unit,
    ): CreateBackupOutcome {
        repeat(ATTEMPTS) {
            onProgress(BackupProgress(BackupProgress.Step.PREPARING))
            val library = readLibrary()
            val contents = contentsOf(library)
            onWrite()
            if (write(destination, library, contents, onProgress)) {
                verify(destination, contents, onProgress)
                return CreateBackupOutcome.Created(
                    manifest = contents.manifest,
                    withoutFile = contents.library.documents.count { it.file == null },
                )
            }
        }
        throw IOException("The documents' files changed while they were being copied")
    }

    private class Contents(
        val manifest: BackupManifest,
        val library: LibrarySnapshot,
        val settings: SettingsSnapshot,
    )

    private suspend fun contentsOf(library: LibrarySnapshot): Contents {
        val names = BackupFileNames.of(library)
        val inBackup =
            library.copy(
                documents =
                    library.documents.map { document ->
                        document.copy(file = document.file?.let { names.getValue(document.uuid) })
                    }
            )
        val manifest =
            BackupManifest(
                format = BackupFormat.NAME,
                version = BackupFormat.VERSION,
                minimumReaderVersion = BackupFormat.MINIMUM_READER_VERSION,
                appVersion = appVersion,
                createdAt = now(),
                documentCount = library.documents.size,
                folderCount = library.folders.size,
                tagCount = library.tags.size,
                totalBytes = library.documents.sumOf { it.sizeBytes ?: 0L },
            )
        return Contents(manifest, inBackup, SettingsSnapshot.of(settings.settings.first()))
    }

    /**
     * @return `false` when a file turned out not to be the one the catalogue describes, which it is
     *   told of, so that the next attempt describes it as it is.
     */
    private suspend fun write(
        destination: ContentRef,
        library: LibrarySnapshot,
        contents: Contents,
        onProgress: (BackupProgress) -> Unit,
    ): Boolean {
        var isAsDescribed = true
        archive.write(destination) {
            // First, so that what a backup holds is known without reading all of it.
            text(BackupFormat.MANIFEST, BackupFormat.encode(contents.manifest))
            text(BackupFormat.CATALOGUE, BackupFormat.encode(contents.library))
            text(BackupFormat.SETTINGS, BackupFormat.encode(contents.settings))

            library.documents.forEachIndexed { index, document ->
                onProgress(
                    BackupProgress(BackupProgress.Step.WRITING, index, library.documents.size)
                )
                val path = document.file ?: return@forEachIndexed
                val written = file(checkNotNull(contents.library.documents[index].file), path)
                if (written == null) {
                    isAsDescribed = false
                } else if (written.contentHash != document.contentHash) {
                    catalogue.recordFile(document.uuid, written)
                    isAsDescribed = false
                }
                catalogue.recognizedText(document.uuid)?.let {
                    text(BackupFormat.textEntry(document.uuid), BackupFormat.encode(it))
                }
            }
        }
        return isAsDescribed
    }

    private suspend fun verify(
        destination: ContentRef,
        contents: Contents,
        onProgress: (BackupProgress) -> Unit,
    ) {
        val expected =
            contents.library.documents
                .filter { it.file != null }
                .associateTo(HashMap()) { it.file to it.contentHash }
        val total = expected.size
        var library: LibrarySnapshot? = null
        archive.read(destination) { entry ->
            if (entry.name == BackupFormat.CATALOGUE) {
                library = BackupFormat.decodeLibrary(entry.readText())
            } else if (entry.name in expected) {
                onProgress(
                    BackupProgress(BackupProgress.Step.VERIFYING, total - expected.size, total)
                )
                if (entry.content.sha256() == expected[entry.name]) expected -= entry.name
            }
            true
        }
        if (library != contents.library || expected.isNotEmpty()) {
            throw IOException("The backup is not what was written")
        }
    }

    private companion object {
        /** A file that changes under the backup is rare, and one that always does is a fault. */
        const val ATTEMPTS = 3
    }
}
