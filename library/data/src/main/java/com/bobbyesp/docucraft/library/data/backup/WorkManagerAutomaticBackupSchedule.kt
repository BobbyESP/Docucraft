/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.data.backup

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import com.bobbyesp.docucraft.library.data.work.WorkManagerGateway
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackupSchedule
import com.bobbyesp.docucraft.library.domain.backup.RunAutomaticBackupUseCase
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A turn a day with WorkManager. Where it cannot start, the turn is each start of the app, and the
 * use case decides in both whether a backup is due.
 */
class WorkManagerAutomaticBackupSchedule(
    private val workManager: WorkManagerGateway,
    private val runAutomaticBackup: () -> RunAutomaticBackupUseCase,
    private val fallbackScope: CoroutineScope,
) : AutomaticBackupSchedule {

    private var inApp: Job? = null

    override fun schedule(now: Boolean) {
        val scheduled =
            runCatching {
                workManager
                    .get()
                    ?.enqueueUniquePeriodicWork(
                        WORK_NAME,
                        // Work enqueued again starts with a turn, and the schedule it had is
                        // kept otherwise, as asking on every start would keep putting it off.
                        if (now) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
                        else ExistingPeriodicWorkPolicy.KEEP,
                        PeriodicWorkRequestBuilder<AutomaticBackupWorker>(1, TimeUnit.DAYS)
                            .setConstraints(
                                Constraints.Builder().setRequiresBatteryNotLow(true).build()
                            )
                            .build(),
                    )
            }
                .getOrNull() != null
        if (!scheduled) runInApp()
    }

    override fun cancel() {
        val _ = runCatching { workManager.get()?.cancelUniqueWork(WORK_NAME) }
        inApp?.cancel()
    }

    private fun runInApp() {
        inApp?.cancel()
        inApp =
            fallbackScope.launch(Dispatchers.Default) {
                val _ = runCatching { runAutomaticBackup()() }
            }
    }

    internal companion object {
        const val WORK_NAME = "automatic-backup"
    }
}
