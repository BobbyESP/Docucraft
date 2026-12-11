/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation.folders

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.organization.R
import com.bobbyesp.docucraft.library.domain.model.Folder
import com.bobbyesp.docucraft.library.domain.repository.FolderChange
import com.bobbyesp.docucraft.library.domain.repository.FoldersRepository
import com.bobbyesp.docucraft.library.domain.usecase.FolderDepth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

sealed interface MoveToFolderIntent {
    data class Browse(val folderUuid: String?) : MoveToFolderIntent

    data object MoveHere : MoveToFolderIntent
}

sealed interface MoveToFolderEffect {
    data object Close : MoveToFolderEffect
}

/**
 * @property path from the root down to the folder being looked at, empty at the root
 * @property subfolders the folders to go into from here, never the folder being moved
 * @property canMoveHere whether confirming would change something and is allowed
 */
data class MoveToFolderUiState(
    val path: List<Folder> = emptyList(),
    val subfolders: List<Folder> = emptyList(),
    val isLoading: Boolean = true,
    val canMoveHere: Boolean = false,
    val canCreateFolder: Boolean = false,
) {
    val location: Folder?
        get() = path.lastOrNull()
}

/**
 * Chooses where a document or a folder goes. Where the user is looking is the sheet's own state and
 * is discarded with it.
 *
 * @param documentUuid the document to move, or `null` when [movedFolderUuid] moves
 */
class MoveToFolderViewModel(
    private val documentUuid: String?,
    private val movedFolderUuid: String?,
    private val savedStateHandle: SavedStateHandle,
    private val folders: FoldersRepository,
    private val stringProvider: StringProvider,
) :
    BaseViewModel<MoveToFolderIntent, MoveToFolderUiState, MoveToFolderEffect>(
        initialState = MoveToFolderUiState()
    ) {

    /** Where the moved item is now, so moving it there would change nothing. */
    private var origin: String? = null

    init {
        launch { browseFromWhereItIs() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun browseFromWhereItIs() {
        origin =
            when {
                documentUuid != null -> folders.observeFolderOf(documentUuid).first()?.uuid
                movedFolderUuid != null -> folders.getFolder(movedFolderUuid)?.parentUuid
                else -> null
            }
        // Starts where the item is so that the folders beside it are one tap away, and after
        // process death resumes where the user had got to.
        if (!savedStateHandle.contains(KEY_BROWSING)) savedStateHandle[KEY_BROWSING] = origin

        savedStateHandle
            .getStateFlow<String?>(KEY_BROWSING, origin)
            .flatMapLatest { browsing ->
                folders.observeFolders(browsing).map { subfolders -> browsing to subfolders }
            }
            .collect { (browsing, subfolders) ->
                val path = browsing?.let { folders.pathTo(it) }.orEmpty()
                // The folder being looked at was deleted meanwhile, so go back to the root.
                if (browsing != null && path.isEmpty()) {
                    savedStateHandle[KEY_BROWSING] = null
                    return@collect
                }
                setState {
                    copy(
                        path = path,
                        subfolders = subfolders.filterNot { it.uuid == movedFolderUuid },
                        isLoading = false,
                        canMoveHere = browsing != origin && allows(path),
                        canCreateFolder = FolderDepth.allowsFolderIn(path),
                    )
                }
            }
    }

    private fun allows(path: List<Folder>): Boolean =
        movedFolderUuid == null || FolderDepth.allowsFolderIn(path)

    override fun onHandleIntent(intent: MoveToFolderIntent) {
        when (intent) {
            is MoveToFolderIntent.Browse -> savedStateHandle[KEY_BROWSING] = intent.folderUuid
            MoveToFolderIntent.MoveHere -> move()
        }
    }

    private fun move() = launch {
        val destination = currentState.location
        val change =
            when {
                documentUuid != null ->
                    folders.moveDocuments(listOf(documentUuid), destination?.uuid)

                movedFolderUuid != null -> folders.move(movedFolderUuid, destination?.uuid)
                else -> return@launch
            }

        when (change) {
            FolderChange.Done -> {
                val message =
                    if (destination == null) stringProvider.get(R.string.moved_to_library)
                    else stringProvider.get(R.string.moved_to_folder, destination.name)
                sendUiEvent(UiEvent.ShowMessage(message, NotificationType.Success))
                sendEffect(MoveToFolderEffect.Close)
            }
            // The sheet stays open because another folder can still be chosen.
            FolderChange.NameTaken -> say(R.string.folder_name_taken_there)
            FolderChange.WouldContainItself -> say(R.string.folder_cannot_contain_itself)
            FolderChange.NotFound,
            FolderChange.NameEmpty -> say(R.string.folder_not_found)
        }
    }

    private fun say(message: Int) {
        sendUiEvent(UiEvent.ShowMessage(stringProvider.get(message), NotificationType.Error))
    }

    private companion object {
        const val KEY_BROWSING = "browsing_folder"
    }
}
