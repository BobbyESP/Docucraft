/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation.folders

import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.library.domain.FilterOptions
import com.bobbyesp.docucraft.library.domain.SortOption
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.Folder
import com.bobbyesp.docucraft.library.domain.repository.FoldersRepository
import com.bobbyesp.docucraft.library.domain.selection.DocumentSelection
import com.bobbyesp.docucraft.library.domain.selection.SelectionPlace
import com.bobbyesp.docucraft.library.domain.usecase.FolderDepth
import com.bobbyesp.docucraft.library.domain.usecase.ObserveNotFoundDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ProcessDocumentsUseCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

sealed interface FolderContentsIntent {
    // A folder remembers its order, and the root does for the session.
    data class ApplySort(val sort: SortOption) : FolderContentsIntent

    data object TogglePinned : FolderContentsIntent
}

sealed interface FolderContentsEffect {
    data object Close : FolderContentsEffect
}

/**
 * @property folder the folder shown, or `null` at the root and while it is still read
 * @property path from the root down to [folder], itself included
 * @property notFoundUuids the documents whose file is missing, which are shown saying so
 * @property canCreateFolder false when this folder is as deep as folders may go
 */
data class FolderContentsUiState(
    val isRoot: Boolean,
    val folder: Folder? = null,
    val path: List<Folder> = emptyList(),
    val subfolders: List<Folder> = emptyList(),
    val documents: List<Document.Managed> = emptyList(),
    val sort: SortOption = SortOption.DateDesc,
    val isLoading: Boolean = true,
    val canCreateFolder: Boolean = false,
    val notFoundUuids: Set<String> = emptySet(),
) {
    val isEmpty: Boolean
        get() = !isLoading && subfolders.isEmpty() && documents.isEmpty()
}

/**
 * What one folder, or the root, holds: its folders and the documents directly in it.
 *
 * It follows the folder rather than reading it once because sheets over this screen, and on a wide
 * window the pane beside it, move, rename and delete its contents.
 */
class FolderContentsViewModel(
    private val folderUuid: String?,
    private val folders: FoldersRepository,
    private val processDocuments: ProcessDocumentsUseCase,
    private val observeNotFoundDocuments: ObserveNotFoundDocumentsUseCase,
    private val selection: DocumentSelection,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) :
    BaseViewModel<FolderContentsIntent, FolderContentsUiState, FolderContentsEffect>(
        initialState = FolderContentsUiState(isRoot = folderUuid == null)
    ) {

    // The root has no folder to remember its order in.
    private val rootSort = MutableStateFlow(SortOption.DateDesc)

    /** Tells a folder not read yet from one that is gone. */
    private var wasLoaded = false

    init {
        launch {
            val folder = if (folderUuid == null) flowOf(null) else folders.observeFolder(folderUuid)
            combine(
                    folder,
                    folders.observeFolders(folderUuid),
                    folders.observeDocuments(folderUuid),
                    rootSort,
                    observeNotFoundDocuments(),
                ) { current, subfolders, documents, rootSort, notFound ->
                    if (folderUuid != null && current == null) return@combine null

                    val sort = current?.sort ?: rootSort
                    val path = folderUuid?.let { folders.pathTo(it) }.orEmpty()
                    FolderContentsUiState(
                        isRoot = folderUuid == null,
                        folder = current,
                        path = path,
                        subfolders = subfolders,
                        documents =
                            withContext(defaultDispatcher) {
                                processDocuments(documents, FilterOptions.default, sort)
                            },
                        sort = sort,
                        isLoading = false,
                        canCreateFolder = FolderDepth.allowsFolderIn(path),
                        notFoundUuids = notFound,
                    )
                }
                .collect { state ->
                    if (state != null) {
                        wasLoaded = true
                        selection.retain(
                            SelectionPlace.Folder(folderUuid),
                            state.documents.map { it.uuid },
                        )
                        setState { state }
                    } else if (wasLoaded) {
                        sendEffect(FolderContentsEffect.Close)
                    }
                }
        }
    }

    override fun onHandleIntent(intent: FolderContentsIntent) {
        when (intent) {
            is FolderContentsIntent.ApplySort ->
                if (folderUuid == null) rootSort.value = intent.sort
                else launch { folders.setSort(folderUuid, intent.sort) }

            FolderContentsIntent.TogglePinned -> {
                val folder = currentState.folder ?: return
                launch { folders.setPinned(folder.uuid, !folder.isPinned) }
            }
        }
    }
}
