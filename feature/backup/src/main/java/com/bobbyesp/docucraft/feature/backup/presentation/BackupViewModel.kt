/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackup
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackupStore
import com.bobbyesp.docucraft.library.domain.backup.BackupFolders
import com.bobbyesp.docucraft.library.domain.backup.BackupFrequency
import com.bobbyesp.docucraft.library.domain.backup.BackupProgress
import com.bobbyesp.docucraft.library.domain.backup.SetAutomaticBackupUseCase
import com.bobbyesp.scanner.ContentRef
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

sealed interface BackupIntent {
    data class Create(val destination: ContentRef) : BackupIntent

    data object CancelCreation : BackupIntent

    /** Turns the automatic backup on, or moves it, to a folder the user has just chosen. */
    data class ChooseFolder(val folder: String) : BackupIntent

    data class SetAutomatic(val isEnabled: Boolean) : BackupIntent

    data class SetFrequency(val frequency: BackupFrequency) : BackupIntent

    data class SetKeep(val keep: Int) : BackupIntent
}

sealed interface BackupEffect {
    /** The automatic backup was turned on and has no folder it can use. */
    data object AskForFolder : BackupEffect
}

/**
 * @property automatic `null` until it is read.
 * @property folderName What the folder of the automatic backup is called, `null` when it has none
 *   or it cannot be reached.
 * @property creation How far the backup being made has got, `null` when none is.
 */
data class BackupUiState(
    val automatic: AutomaticBackup? = null,
    val folderName: String? = null,
    val creation: BackupProgress? = null,
)

class BackupViewModel(
    private val session: BackupSession,
    private val store: AutomaticBackupStore,
    private val folders: BackupFolders,
    private val setAutomaticBackup: SetAutomaticBackupUseCase,
    private val analytics: AnalyticsHelper,
) : BaseViewModel<BackupIntent, BackupUiState, BackupEffect>(BackupUiState()) {

    init {
        launch { session.creation.collect { setState { copy(creation = it) } } }
        launch { store.automaticBackup.collect { setState { copy(automatic = it) } } }
        launch {
            store.automaticBackup
                .map { it.folder }
                .distinctUntilChanged()
                .map { folder -> folder?.let { folders.nameOf(it) } }
                .collect { setState { copy(folderName = it) } }
        }
    }

    override fun onHandleIntent(intent: BackupIntent) {
        when (intent) {
            is BackupIntent.Create -> session.create(intent.destination)
            BackupIntent.CancelCreation -> session.cancelCreation()
            is BackupIntent.ChooseFolder -> launch { turnOn(intent.folder) }
            is BackupIntent.SetAutomatic -> launch { setAutomatic(intent.isEnabled) }
            is BackupIntent.SetFrequency ->
                launch {
                    setAutomaticBackup.setFrequency(intent.frequency)
                    log(intent.frequency.name.lowercase())
                }
            is BackupIntent.SetKeep -> launch { setAutomaticBackup.setKeep(intent.keep) }
        }
    }

    private suspend fun setAutomatic(isEnabled: Boolean) {
        if (!isEnabled) {
            setAutomaticBackup.turnOff()
            log("off")
            return
        }
        val folder = currentState.automatic?.folder
        if (folder != null && folders.isUsable(folder)) turnOn(folder)
        else sendEffect(BackupEffect.AskForFolder)
    }

    private suspend fun turnOn(folder: String) {
        setAutomaticBackup.turnOn(folder)
        log((currentState.automatic ?: AutomaticBackup()).frequency.name.lowercase())
    }

    private fun log(value: String) =
        analytics.logEvent(
            AnalyticsEvent(
                type = AnalyticsEvent.Types.AUTOMATIC_BACKUP_CHANGED,
                extras =
                    listOf(AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.SETTING_VALUE, value)),
            )
        )
}
