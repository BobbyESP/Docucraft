/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.importing.presentation

import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.library.domain.repository.FoldersRepository
import com.bobbyesp.scanner.ContentRef

sealed interface ImportIntent {
    data class ImportFiles(val files: List<ContentRef>) : ImportIntent

    data class SearchFolder(val folder: String) : ImportIntent

    data object StopSearching : ImportIntent

    data class Toggle(val document: ContentRef) : ImportIntent

    data class SelectAll(val isSelected: Boolean) : ImportIntent

    data object ImportSelected : ImportIntent

    data object Cancel : ImportIntent

    /** Goes back to choosing where to import from. */
    data object StartOver : ImportIntent
}

/** @property folderName The folder the documents go in, or `null` for none. */
data class ImportUiState(
    val stage: ImportStage = ImportStage.Choosing(),
    val folderName: String? = null,
)

/**
 * Serves the screen an import is chosen and followed in, which stands on [session].
 *
 * @param folderUuid The folder the documents go in, or `null` for none.
 */
class ImportViewModel(
    private val folderUuid: String?,
    private val session: ImportSession,
    folders: FoldersRepository,
) : BaseViewModel<ImportIntent, ImportUiState, Nothing>(ImportUiState(session.stage.value)) {

    init {
        launch { session.stage.collect { stage -> setState { copy(stage = stage) } } }
        if (folderUuid != null) {
            launch {
                folders.observeFolder(folderUuid).collect { folder ->
                    setState { copy(folderName = folder?.name) }
                }
            }
        }
    }

    override fun onHandleIntent(intent: ImportIntent) {
        when (intent) {
            is ImportIntent.ImportFiles -> session.importFiles(intent.files, folderUuid)
            is ImportIntent.SearchFolder -> session.search(intent.folder)
            ImportIntent.StopSearching -> session.stopSearching()
            is ImportIntent.Toggle -> session.toggle(intent.document)
            is ImportIntent.SelectAll -> session.selectAll(intent.isSelected)
            ImportIntent.ImportSelected -> session.importSelected(folderUuid)
            ImportIntent.Cancel -> session.cancel()
            ImportIntent.StartOver -> session.close()
        }
    }

    override fun onCleared() = session.close()
}
