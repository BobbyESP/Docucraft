/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.library.domain.storage.DocumentStorage

/**
 * Reads the library as it is, checked against its files: every document has the hash of its
 * content, and one whose file is missing has no file.
 *
 * A document catalogued by an old version of the app has no hash until something reads it. Without
 * it a document cannot be told from its copy, so it is read here and noted.
 */
class ReadLibraryUseCase(
    private val catalogue: BackupCatalogue,
    private val storage: DocumentStorage,
) {
    suspend operator fun invoke(): LibrarySnapshot {
        val library = catalogue.snapshot()
        return library.copy(
            documents =
                library.documents.map { document ->
                    val path = document.file
                    when {
                        path == null || !storage.exists(path) -> document.copy(file = null)
                        document.contentHash != null && document.sizeBytes != null -> document
                        else -> {
                            val file =
                                storage.measure(path) ?: return@map document.copy(file = null)
                            catalogue.recordFile(document.uuid, file)
                            document.copy(
                                contentHash = file.contentHash,
                                sizeBytes = file.sizeBytes,
                            )
                        }
                    }
                }
        )
    }
}
