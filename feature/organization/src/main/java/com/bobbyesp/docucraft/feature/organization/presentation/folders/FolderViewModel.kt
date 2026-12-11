/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation.folders

import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.organization.R
import com.bobbyesp.docucraft.library.domain.model.Folder
import com.bobbyesp.docucraft.library.domain.model.FolderIcon
import com.bobbyesp.docucraft.library.domain.model.LabelColor
import com.bobbyesp.docucraft.library.domain.repository.FolderChange
import com.bobbyesp.docucraft.library.domain.repository.FoldersRepository
import com.bobbyesp.docucraft.library.domain.usecase.SaveFolderUseCase
import com.bobbyesp.docucraft.library.ui.organization.NameError

sealed interface FolderIntent {
    data class Save(val name: String, val color: LabelColor?, val icon: FolderIcon) : FolderIntent

    /** Clears the name error, because the name was typed in again. */
    data object NameEdited : FolderIntent

    data class SetPinned(val pinned: Boolean) : FolderIntent

    /**
     * Deletes the folder, and its contents move to the folder it was in. With [withContents] the
     * folders inside are deleted too, and their documents go to the bin.
     */
    data class ConfirmDelete(val withContents: Boolean) : FolderIntent
}

sealed interface FolderEffect {
    data object Close : FolderEffect

    /** The folder is gone, so every overlay standing on it closes. */
    data object CloseAll : FolderEffect
}

/** @property folder the folder acted on, or `null` while it is created or still being read */
data class FolderUiState(
    val folder: Folder? = null,
    val isNew: Boolean,
    val isLoading: Boolean = !isNew,
    val nameError: NameError? = null,
)

/**
 * What can be done to one folder, scoped to the navigation entry doing it.
 *
 * @param folderUuid the folder, or `null` to create one in [parentUuid]
 */
class FolderViewModel(
    private val folderUuid: String?,
    private val parentUuid: String?,
    private val folders: FoldersRepository,
    private val saveFolder: SaveFolderUseCase,
    private val stringProvider: StringProvider,
) :
    BaseViewModel<FolderIntent, FolderUiState, FolderEffect>(
        initialState = FolderUiState(isNew = folderUuid == null)
    ) {

    private var wasLoaded = false

    init {
        if (folderUuid != null) {
            launch {
                folders.observeFolder(folderUuid).collect { found ->
                    setState { copy(folder = found, isLoading = false) }
                    if (found != null) wasLoaded = true
                    else if (wasLoaded) sendEffect(FolderEffect.CloseAll)
                }
            }
        }
    }

    override fun onHandleIntent(intent: FolderIntent) {
        when (intent) {
            is FolderIntent.Save -> save(intent)
            FolderIntent.NameEdited -> setState { copy(nameError = null) }
            is FolderIntent.SetPinned -> setPinned(intent.pinned)
            is FolderIntent.ConfirmDelete -> delete(intent.withContents)
        }
    }

    private fun save(intent: FolderIntent.Save) = launch {
        when (saveFolder(folderUuid, parentUuid, intent.name, intent.color, intent.icon)) {
            FolderChange.Done -> sendEffect(FolderEffect.Close)
            FolderChange.NameEmpty -> setState { copy(nameError = NameError.Empty) }
            FolderChange.NameTaken -> setState { copy(nameError = NameError.Taken) }
            // The destination or the folder is gone, so there is nothing to correct.
            FolderChange.NotFound,
            FolderChange.WouldContainItself -> {
                say(R.string.folder_not_found, NotificationType.Error)
                sendEffect(FolderEffect.Close)
            }
        }
    }

    private fun setPinned(pinned: Boolean) = launch {
        val folder = currentState.folder ?: return@launch
        folders.setPinned(folder.uuid, pinned)
        say(
            if (pinned) R.string.folder_pinned else R.string.folder_unpinned,
            NotificationType.Success,
        )
    }

    // Closing is left to the observer in init, which sees the folder disappear.
    private fun delete(withContents: Boolean) = launch {
        val folder = currentState.folder ?: return@launch
        if (withContents) {
            folders.deleteWithContents(folder.uuid)
            say(R.string.folder_deleted_with_contents, NotificationType.Success)
        } else {
            folders.delete(folder.uuid)
            say(R.string.folder_deleted, NotificationType.Success)
        }
    }

    private fun say(message: Int, type: NotificationType) {
        sendUiEvent(UiEvent.ShowMessage(stringProvider.get(message), type))
    }
}
