/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.domain.usecase.NotifyUserUseCase
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.BackupProgress
import com.bobbyesp.docucraft.library.domain.backup.CompareBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.CreateBackupOutcome
import com.bobbyesp.docucraft.library.domain.backup.CreateBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.LibraryComparison
import com.bobbyesp.docucraft.library.domain.backup.OpenBackupOutcome
import com.bobbyesp.docucraft.library.domain.backup.OpenBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.OpenedBackup
import com.bobbyesp.docucraft.library.domain.backup.RestoreBackupUseCase
import com.bobbyesp.docucraft.library.domain.backup.RestoreDecisions
import com.bobbyesp.docucraft.library.domain.backup.RestoreOutcome
import com.bobbyesp.docucraft.library.domain.backup.RestoreReport
import com.bobbyesp.scanner.ContentRef
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why the file the user chose cannot be restored. */
enum class OpenProblem {
    NOT_A_BACKUP,
    NEEDS_NEWER_APP,
    DAMAGED,
}

/** Why a restoration that was asked for did not start. */
sealed interface RestoreProblem {
    data class NotEnoughSpace(val neededBytes: Long, val usableBytes: Long) : RestoreProblem

    data object Failed : RestoreProblem
}

/** Where the restoration of a backup is. */
sealed interface RestoreStage {
    data class Choosing(val problem: OpenProblem? = null) : RestoreStage

    data object Opening : RestoreStage

    data class Deciding(
        val backup: OpenedBackup,
        val comparison: LibraryComparison,
        val decisions: RestoreDecisions,
        val problem: RestoreProblem? = null,
    ) : RestoreStage

    data class Restoring(val progress: BackupProgress) : RestoreStage

    data class Finished(val report: RestoreReport) : RestoreStage
}

/**
 * The backup being made and the one being restored, for as long as the process lives. Neither is
 * any screen's, because both take a while and leaving the screen must not stop them, and the
 * screens a restoration is decided in share the backup that is open.
 *
 * @param scope What the work belongs to, which outlives every screen.
 */
class BackupSession(
    private val scope: CoroutineScope,
    private val createBackup: CreateBackupUseCase,
    private val openBackup: OpenBackupUseCase,
    private val compareBackup: CompareBackupUseCase,
    private val restoreBackup: RestoreBackupUseCase,
    private val notifyUser: NotifyUserUseCase,
    private val analytics: AnalyticsHelper,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _creation = MutableStateFlow<BackupProgress?>(null)

    /** How far the backup being made has got, `null` when none is. */
    val creation: StateFlow<BackupProgress?> = _creation.asStateFlow()

    private val _restoration = MutableStateFlow<RestoreStage>(RestoreStage.Choosing())
    val restoration: StateFlow<RestoreStage> = _restoration.asStateFlow()

    private var creationJob: Job? = null
    private var restorationJob: Job? = null

    /** Makes a backup at [destination]. Asking while one is being made does nothing. */
    fun create(destination: ContentRef) {
        if (creationJob?.isCompleted == false) return
        _creation.value = BackupProgress(BackupProgress.Step.PREPARING)
        creationJob =
            scope
                .launch(dispatcher) { report(createBackup(destination) { _creation.value = it }) }
                // Also when it is cancelled before it starts, which a `finally` would not see.
                .also { job -> job.invokeOnCompletion { _creation.value = null } }
    }

    fun cancelCreation() {
        creationJob?.cancel()
    }

    /** Finds out what is in the backup at [source] and how it differs from the library. */
    fun open(source: ContentRef) {
        if (_restoration.value is RestoreStage.Restoring) return
        restorationJob?.cancel()
        _restoration.value = RestoreStage.Opening
        restorationJob = scope.launch(dispatcher) { _restoration.value = stageOf(source) }
    }

    fun decide(change: (RestoreDecisions) -> RestoreDecisions) {
        _restoration.update { stage ->
            if (stage is RestoreStage.Deciding) stage.copy(decisions = change(stage.decisions))
            else stage
        }
    }

    /** Restores the backup that is open as it was decided. */
    fun restore() {
        val deciding = _restoration.value as? RestoreStage.Deciding ?: return
        _restoration.value = RestoreStage.Restoring(BackupProgress(BackupProgress.Step.PREPARING))
        val job =
            scope.launch(dispatcher) {
                val outcome =
                    restoreBackup(deciding.backup, deciding.decisions) {
                        _restoration.value = RestoreStage.Restoring(it)
                    }
                log(outcome, conflicts = deciding.comparison.conflicts.size)
                val isWatched = _restoration.subscriptionCount.value > 0
                _restoration.value = stageAfter(outcome, deciding)
                if (!isWatched) announce(outcome)
            }
        restorationJob = job
        // It is still being restored only when it was cancelled, and then there is nothing left to
        // follow.
        job.invokeOnCompletion {
            _restoration.update { stage ->
                if (stage is RestoreStage.Restoring) RestoreStage.Choosing() else stage
            }
        }
    }

    /** What was restored before it stays. */
    fun cancelRestoration() {
        restorationJob?.cancel()
    }

    /** Lets go of the backup that is open, unless it is being restored. */
    fun close() {
        if (_restoration.value is RestoreStage.Restoring) return
        restorationJob?.cancel()
        _restoration.value = RestoreStage.Choosing()
    }

    private suspend fun stageOf(source: ContentRef): RestoreStage {
        val backup =
            when (val outcome = openBackup(source)) {
                is OpenBackupOutcome.Opened -> outcome.backup
                OpenBackupOutcome.NotABackup ->
                    return RestoreStage.Choosing(OpenProblem.NOT_A_BACKUP)
                OpenBackupOutcome.NeedsNewerApp ->
                    return RestoreStage.Choosing(OpenProblem.NEEDS_NEWER_APP)
                OpenBackupOutcome.Damaged -> return RestoreStage.Choosing(OpenProblem.DAMAGED)
            }
        return try {
            val comparison = compareBackup(backup)
            RestoreStage.Deciding(
                backup = backup,
                comparison = comparison,
                // A library with nothing in it is a new phone, which is to be as the old one was.
                decisions =
                    RestoreDecisions(
                        includeSettings =
                            backup.settings != null && comparison.current.documents.isEmpty()
                    ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            RestoreStage.Choosing(OpenProblem.DAMAGED)
        }
    }

    private fun stageAfter(outcome: RestoreOutcome, deciding: RestoreStage.Deciding) =
        when (outcome) {
            is RestoreOutcome.Finished -> RestoreStage.Finished(outcome.report)
            is RestoreOutcome.NotEnoughSpace ->
                deciding.copy(
                    problem =
                        RestoreProblem.NotEnoughSpace(outcome.neededBytes, outcome.usableBytes)
                )
            is RestoreOutcome.Failed -> deciding.copy(problem = RestoreProblem.Failed)
        }

    private fun report(outcome: CreateBackupOutcome) {
        when (outcome) {
            is CreateBackupOutcome.Created -> {
                log(
                    AnalyticsEvent.Types.BACKUP_FINISHED,
                    AnalyticsEvent.ParamKeys.STATUS to "created",
                    AnalyticsEvent.ParamKeys.DOCUMENT_COUNT to "${outcome.manifest.documentCount}",
                )
                if (outcome.withoutFile == 0) {
                    notifyUser(R.string.backup_created, type = NotificationType.Success)
                } else {
                    notifyUser(
                        R.string.backup_created_without_files,
                        outcome.withoutFile,
                        type = NotificationType.Warning,
                    )
                }
            }
            is CreateBackupOutcome.Failed -> {
                log(
                    AnalyticsEvent.Types.BACKUP_FINISHED,
                    AnalyticsEvent.ParamKeys.STATUS to "failed",
                )
                notifyUser(R.string.backup_failed, type = NotificationType.Error)
            }
        }
    }

    private fun announce(outcome: RestoreOutcome) {
        if (outcome is RestoreOutcome.Finished && outcome.report.notRestored.isEmpty()) {
            notifyUser(R.string.restore_done, type = NotificationType.Success)
        } else {
            notifyUser(R.string.restore_incomplete, type = NotificationType.Warning)
        }
    }

    private fun log(outcome: RestoreOutcome, conflicts: Int) {
        when (outcome) {
            is RestoreOutcome.Finished ->
                log(
                    AnalyticsEvent.Types.RESTORE_FINISHED,
                    AnalyticsEvent.ParamKeys.STATUS to "restored",
                    AnalyticsEvent.ParamKeys.DOCUMENT_COUNT to "${outcome.report.added}",
                    AnalyticsEvent.ParamKeys.CONFLICT_COUNT to "$conflicts",
                )
            is RestoreOutcome.NotEnoughSpace ->
                log(
                    AnalyticsEvent.Types.RESTORE_FINISHED,
                    AnalyticsEvent.ParamKeys.STATUS to "not_enough_space",
                )
            is RestoreOutcome.Failed ->
                log(
                    AnalyticsEvent.Types.RESTORE_FINISHED,
                    AnalyticsEvent.ParamKeys.STATUS to "failed",
                )
        }
    }

    private fun log(type: String, vararg parameters: Pair<String, String>) =
        analytics.logEvent(
            AnalyticsEvent(
                type,
                parameters.map { (key, value) -> AnalyticsEvent.Param(key, value) },
            )
        )
}
