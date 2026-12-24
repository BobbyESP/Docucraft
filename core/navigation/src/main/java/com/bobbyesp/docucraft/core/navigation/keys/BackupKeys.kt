/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.keys

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Making backups of the library, by hand and by themselves. One of the pages of settings. */
@Serializable data object BackupSettings : NavKey

/**
 * Choosing a backup, seeing what it would change and restoring it. The backup that is open lives as
 * long as the process and not here, so after a process death it is chosen again.
 */
@Serializable data object RestoreBackup : NavKey

/** The documents that differ between the library and the backup that is open. */
@Serializable data object RestoreConflicts : NavKey

/** Both versions of one document, to choose which stays. */
@Serializable data class RestoreConflict(val documentUuid: String) : NavKey
