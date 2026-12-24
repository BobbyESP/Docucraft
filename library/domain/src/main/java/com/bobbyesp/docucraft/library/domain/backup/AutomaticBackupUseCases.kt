/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.scanner.ContentRef
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** What a turn of the automatic backup came to. */
sealed interface AutomaticBackupOutcome {
    /** It is off, or it is not time yet. */
    data object NotDue : AutomaticBackupOutcome

    /** The last backup already has everything there is. */
    data object Unchanged : AutomaticBackupOutcome

    data class Created(val manifest: BackupManifest) : AutomaticBackupOutcome

    data class Failed(val failure: AutomaticBackupFailure) : AutomaticBackupOutcome
}

/** The name a backup made at [epochMillis] is offered to be saved with, without its extension. */
fun backupFileName(epochMillis: Long): String =
    "Docucraft-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(Date(epochMillis))

/**
 * One turn of the automatic backup. It has a turn every day whatever the frequency, and decides
 * here whether to use it, so a backup that failed is tried again the next day.
 *
 * It writes under a name that says it is not finished and takes its own once it has been checked.
 * Older backups go after that, so a failure never costs one that was good.
 *
 * @param now The clock, in epoch milliseconds.
 */
class RunAutomaticBackupUseCase(
    private val store: AutomaticBackupStore,
    private val folders: BackupFolders,
    private val archive: BackupArchive,
    private val createBackup: CreateBackupUseCase,
    private val readLibrary: ReadLibraryUseCase,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(): AutomaticBackupOutcome {
        val automatic = store.automaticBackup.first()
        val folder = automatic.folder
        if (!automatic.isEnabled || folder == null || !automatic.isDue()) {
            return AutomaticBackupOutcome.NotDue
        }
        return try {
            run(automatic, folder)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { fail(folder, AutomaticBackupFailure.INTERRUPTED) }
            throw cancelled
        } catch (_: Exception) {
            fail(folder, AutomaticBackupFailure.OTHER)
        }
    }

    private suspend fun run(automatic: AutomaticBackup, folder: String): AutomaticBackupOutcome {
        if (!folders.isUsable(folder)) {
            return fail(folder, AutomaticBackupFailure.FOLDER_UNAVAILABLE)
        }
        automatic.unfinished?.let { discard(it) }

        val contents = contents()
        val latest = automatic.written.lastOrNull()
        if (contents == automatic.contents && latest != null && folders.exists(latest.uri)) {
            store.updateIn(folder) {
                it.copy(unfinished = null, lastCheckedAt = now(), failure = null)
            }
            return AutomaticBackupOutcome.Unchanged
        }

        val name = backupFileName(now())
        val file = folders.createFile(folder, "$name$UNFINISHED.${BackupFormat.EXTENSION}")
        store.updateIn(folder) { it.copy(unfinished = file) }

        val created =
            when (val outcome = createBackup(ContentRef(file))) {
                is CreateBackupOutcome.Created -> outcome
                is CreateBackupOutcome.Failed -> {
                    discard(file)
                    return fail(folder, AutomaticBackupFailure.OTHER)
                }
            }
        val finished = folders.rename(file, "$name.${BackupFormat.EXTENSION}")
        val after =
            store.updateIn(folder) {
                it.copy(
                    written = it.written + WrittenBackup(finished, created.manifest.createdAt),
                    unfinished = null,
                    contents = contents,
                    lastCheckedAt = now(),
                    failure = null,
                )
            }
        if (after.folder == folder) removeOldest(after, folder)
        return AutomaticBackupOutcome.Created(created.manifest)
    }

    private suspend fun removeOldest(automatic: AutomaticBackup, folder: String) {
        val gone =
            automatic.written.dropLast(automatic.keep.coerceAtLeast(1)).filter { discard(it.uri) }
        if (gone.isNotEmpty()) store.updateIn(folder) { it.copy(written = it.written - gone) }
    }

    /** @return Whether [file] is no longer there. */
    private suspend fun discard(file: String): Boolean =
        try {
            if (folders.exists(file)) archive.delete(ContentRef(file))
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }

    // Leaves the last check as it was, so that the next turn tries again.
    private suspend fun fail(
        folder: String,
        failure: AutomaticBackupFailure,
    ): AutomaticBackupOutcome {
        store.updateIn(folder) {
            it.copy(
                failure = failure,
                failedAt = now(),
                isFailureSeen = it.isFailureSeen && it.failure == failure,
            )
        }
        return AutomaticBackupOutcome.Failed(failure)
    }

    // The user can choose another folder while a backup is being made, and what it was about to
    // note then says nothing of the new one.
    private suspend fun AutomaticBackupStore.updateIn(
        folder: String,
        change: (AutomaticBackup) -> AutomaticBackup,
    ): AutomaticBackup = update { if (it.folder == folder) change(it) else it }

    // Turns are a day apart give or take a few hours, and one that comes a little early would
    // otherwise be lost. A check from the future is from a clock that was wrong.
    private fun AutomaticBackup.isDue(): Boolean {
        // The system starts a work it stopped again and again, and one that takes too long would
        // spend the battery without ever ending.
        if (failure == AutomaticBackupFailure.INTERRUPTED && failedAt != null) {
            if (now() - failedAt in 0..12.hours.inWholeMilliseconds) return false
        }
        val elapsed = now() - (lastCheckedAt ?: return true)
        return elapsed < 0 || elapsed >= (frequency.interval - 12.hours).inWholeMilliseconds
    }

    private suspend fun contents(): String {
        val library = BackupFormat.encode(readLibrary())
        val preferences = BackupFormat.encode(SettingsSnapshot.of(settings.settings.first()))
        return (library + preferences).byteInputStream().sha256()
    }

    private companion object {
        const val UNFINISHED = "-unfinished"
    }
}

/**
 * Changes what the user chose of the automatic backup, and gives it a turn right away when it has a
 * new place to write in, so that they see that it works.
 */
class SetAutomaticBackupUseCase(
    private val store: AutomaticBackupStore,
    private val folders: BackupFolders,
    private val schedule: AutomaticBackupSchedule,
) {
    /** Turns it on, writing in [folder], which the user has just given access to. */
    suspend fun turnOn(folder: String) {
        folders.keepAccess(folder)
        val previous = store.automaticBackup.first().folder
        store.update {
            // What it wrote in another folder stays there, and is the user's to delete.
            if (it.folder == folder) it.copy(isEnabled = true, failure = null, lastCheckedAt = null)
            else {
                AutomaticBackup(
                    isEnabled = true,
                    folder = folder,
                    frequency = it.frequency,
                    keep = it.keep,
                )
            }
        }
        if (previous != null && previous != folder) folders.releaseAccess(previous)
        schedule.schedule(now = true)
    }

    /** Keeps the folder and its backups, for when it is turned on again. */
    suspend fun turnOff() {
        store.update { it.copy(isEnabled = false, failure = null) }
        schedule.cancel()
    }

    suspend fun setFrequency(frequency: BackupFrequency) {
        store.update { it.copy(frequency = frequency) }
    }

    /** Older backups than those to [keep] go when the next one is made. */
    suspend fun setKeep(keep: Int) {
        store.update { it.copy(keep = keep) }
    }

    /** Makes sure it has its turns, as the app does whenever it starts. */
    suspend fun resume() {
        if (store.automaticBackup.first().isEnabled) schedule.schedule()
    }
}
