/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.docscanner.data.maintenance

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bobbyesp.docucraft.library.domain.usecase.PurgeExpiredBinUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ReconcileStorageUseCase
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * One run of the library's upkeep, the bin's purge and the reconciliation, under WorkManager.
 *
 * Each part runs whether or not the other failed, and the run succeeds either way because the work
 * comes again the next day and neither part depends on what the last run got done.
 *
 * WorkManager stores this class's name with the scheduled work and runs nothing it cannot find by
 * it, and the work is kept on its schedule (`KEEP`), so the class keeps its name and package.
 */
class LibraryMaintenanceWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters), KoinComponent {

    private val purgeExpiredBin: PurgeExpiredBinUseCase by inject()
    private val reconcileStorage: ReconcileStorageUseCase by inject()

    override suspend fun doWork(): Result {
        val _ = runCatching { purgeExpiredBin() }
        val _ = runCatching { reconcileStorage() }
        return Result.success()
    }
}
