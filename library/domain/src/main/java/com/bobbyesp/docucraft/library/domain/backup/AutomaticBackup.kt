/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.domain.backup

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** How often the library is backed up by itself. */
enum class BackupFrequency(val interval: Duration) {
    DAILY(1.days),
    WEEKLY(7.days),
    MONTHLY(30.days),
}

/** Why the last automatic backup was not made. */
enum class AutomaticBackupFailure {
    /** The folder was deleted, or the app may no longer write in it. */
    FOLDER_UNAVAILABLE,

    /** The system stopped it before it ended, as it does to work that takes ten minutes. */
    INTERRUPTED,
    OTHER,
}

/**
 * The user's automatic backup, what they chose and how it goes.
 *
 * @property folder The URI of the folder it writes in, `null` until one is chosen.
 * @property written The backups it wrote in [folder] and still keeps, the latest last. They are the
 *   only ones it ever removes.
 * @property unfinished The file being written, which is left over if the app dies meanwhile.
 * @property contents What identifies the contents of the last backup, to tell when nothing changed.
 * @property lastCheckedAt When it last ended well, with a new backup or with nothing to back up.
 * @property isFailureSeen Whether the user was told of [failure].
 */
@Serializable
data class AutomaticBackup(
    val isEnabled: Boolean = false,
    val folder: String? = null,
    val frequency: BackupFrequency = BackupFrequency.WEEKLY,
    val keep: Int = DEFAULT_KEEP,
    val written: List<WrittenBackup> = emptyList(),
    val unfinished: String? = null,
    val contents: String? = null,
    val lastCheckedAt: Long? = null,
    val failure: AutomaticBackupFailure? = null,
    val failedAt: Long? = null,
    val isFailureSeen: Boolean = false,
) {
    val lastBackupAt: Long?
        get() = written.lastOrNull()?.createdAt

    companion object {
        const val DEFAULT_KEEP = 3
        val KeepChoices = listOf(1, 3, 5, 10)
    }
}

@Serializable data class WrittenBackup(val uri: String, val createdAt: Long)

/** Keeps the user's automatic backup on the device. It is not part of a backup. */
interface AutomaticBackupStore {
    val automaticBackup: Flow<AutomaticBackup>

    /** @return What it is after [change]. */
    suspend fun update(change: (AutomaticBackup) -> AutomaticBackup): AutomaticBackup
}

/** Folders of the device, or of another app, that the user let the app write in. */
interface BackupFolders {
    /** Keeps the access the user just gave to [folder] across restarts. */
    fun keepAccess(folder: String)

    fun releaseAccess(folder: String)

    /** Whether [folder] is still there and can be written in. */
    suspend fun isUsable(folder: String): Boolean

    /** What the user knows [folder] as, or `null` if it cannot be asked. */
    suspend fun nameOf(folder: String): String?

    /** @return The URI of a new and empty file in [folder]. */
    suspend fun createFile(folder: String, name: String): String

    /** @return The URI [file] has from now on. It keeps its name where it cannot be changed. */
    suspend fun rename(file: String, name: String): String

    suspend fun exists(file: String): Boolean
}

/** Gives the automatic backup its turn, whether the app is open or not. */
interface AutomaticBackupSchedule {
    /**
     * Makes sure it is scheduled.
     *
     * @param now Whether it also has a turn right away, as when the user has just turned it on.
     */
    fun schedule(now: Boolean = false)

    fun cancel()
}
