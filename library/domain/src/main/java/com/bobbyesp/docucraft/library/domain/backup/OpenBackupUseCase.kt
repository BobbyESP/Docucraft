/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.scanner.ContentRef
import kotlin.coroutines.cancellation.CancellationException

/** A backup whose contents are known and whose documents have not been read yet. */
data class OpenedBackup(
    val source: ContentRef,
    val manifest: BackupManifest,
    val library: LibrarySnapshot,
    val settings: SettingsSnapshot?,
)

/** What came of opening a file as a backup. */
sealed interface OpenBackupOutcome {
    data class Opened(val backup: OpenedBackup) : OpenBackupOutcome

    /** The file cannot be read, or is something else. */
    data object NotABackup : OpenBackupOutcome

    /** It was made by a later version of the app, in a format this one would restore wrongly. */
    data object NeedsNewerApp : OpenBackupOutcome

    /** It is a backup, and what says what is in it is cut or altered. */
    data object Damaged : OpenBackupOutcome
}

/**
 * Finds out what is in a backup. Only the start of the archive is read, however large it is, unless
 * it was packed again by something else and its entries are in another order.
 */
class OpenBackupUseCase(private val archive: BackupArchive) {

    suspend operator fun invoke(source: ContentRef): OpenBackupOutcome {
        var manifest: BackupManifest? = null
        var library: LibrarySnapshot? = null
        var settings: SettingsSnapshot? = null
        val isReadable =
            try {
                archive.read(source) { entry ->
                    when (entry.name) {
                        BackupFormat.MANIFEST ->
                            manifest = BackupFormat.decodeManifest(entry.readText())

                        // Unreadable to this version, perhaps, so the manifest decides first.
                        BackupFormat.CATALOGUE ->
                            if (manifest?.isTooNew != true) {
                                library = BackupFormat.decodeLibrary(entry.readText())
                            }

                        BackupFormat.SETTINGS ->
                            settings =
                                runCatching { BackupFormat.decodeSettings(entry.readText()) }
                                    .getOrNull()
                    }
                    // The settings come right after the catalogue, so the first entry past them
                    // ends the search.
                    val isKnown = manifest != null && library != null
                    manifest?.isTooNew != true &&
                        !(isKnown && (settings != null || entry.name !in Descriptions))
                }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }

        val found = manifest?.takeIf { it.format == BackupFormat.NAME }
        val contents = library
        return when {
            found == null -> OpenBackupOutcome.NotABackup
            found.isTooNew -> OpenBackupOutcome.NeedsNewerApp
            contents == null -> OpenBackupOutcome.Damaged
            !isReadable && settings == null -> OpenBackupOutcome.Damaged
            else ->
                OpenBackupOutcome.Opened(
                    OpenedBackup(source, found, contents.withUsableIdentities(), settings)
                )
        }
    }

    private val BackupManifest.isTooNew: Boolean
        get() = minimumReaderVersion > BackupFormat.VERSION

    /**
     * Leaves out what has a uuid the app never gives. A document's file is named after its uuid, so
     * one with a path in it would be written somewhere else.
     */
    private fun LibrarySnapshot.withUsableIdentities(): LibrarySnapshot =
        copy(
            folders = folders.filter { Identity.matches(it.uuid) },
            tags = tags.filter { Identity.matches(it.uuid) },
            documents = documents.filter { Identity.matches(it.uuid) },
        )

    private companion object {
        val Descriptions = setOf(BackupFormat.MANIFEST, BackupFormat.CATALOGUE)
        val Identity = Regex("[A-Za-z0-9_-]{1,64}")
    }
}

/** Compares a backup with the library as it is at this moment. */
class CompareBackupUseCase(private val readLibrary: ReadLibraryUseCase) {
    suspend operator fun invoke(backup: OpenedBackup): LibraryComparison =
        LibraryComparison.between(mine = readLibrary(), backup = backup.library)
}
