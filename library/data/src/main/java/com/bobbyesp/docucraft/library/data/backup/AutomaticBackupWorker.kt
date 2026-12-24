/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bobbyesp.docucraft.library.domain.backup.RunAutomaticBackupUseCase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * One turn of the automatic backup under WorkManager. It succeeds however the backup went, because
 * the failure is noted for the user and the next turn tries again.
 *
 * WorkManager stores this class's name with the scheduled work, so the class keeps its name and
 * package.
 */
class AutomaticBackupWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters), KoinComponent {

    private val runAutomaticBackup: RunAutomaticBackupUseCase by inject()

    override suspend fun doWork(): Result {
        runAutomaticBackup()
        return Result.success()
    }
}
