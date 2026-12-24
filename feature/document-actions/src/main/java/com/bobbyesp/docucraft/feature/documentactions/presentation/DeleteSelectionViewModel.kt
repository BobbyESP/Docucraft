/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.documentactions.presentation

import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.documentactions.R
import com.bobbyesp.docucraft.library.domain.selection.DocumentSelection
import com.bobbyesp.docucraft.library.domain.selection.SelectionAction
import com.bobbyesp.docucraft.library.domain.selection.logSelectionUsed
import com.bobbyesp.docucraft.library.domain.usecase.MoveDocumentToBinUseCase

data object ConfirmDeleteSelection

data object SelectionDeleted

/** @property documentCount How many documents were selected when it opened. */
data class DeleteSelectionUiState(val documentCount: Int = 0)

/** Sends the selected documents to the bin. */
class DeleteSelectionViewModel(
    private val selection: DocumentSelection,
    private val moveToBin: MoveDocumentToBinUseCase,
    private val stringProvider: StringProvider,
    private val analytics: AnalyticsHelper,
) :
    BaseViewModel<ConfirmDeleteSelection, DeleteSelectionUiState, SelectionDeleted>(
        DeleteSelectionUiState(selection.current.value?.uuids.orEmpty().size)
    ) {

    override fun onHandleIntent(intent: ConfirmDeleteSelection) {
        launch {
            val count = moveToBin(selection.current.value?.uuids.orEmpty().toList())
            selection.clear()
            if (count == 0) return@launch sendEffect(SelectionDeleted)

            analytics.logSelectionUsed(SelectionAction.DELETED, count)
            sendUiEvent(
                UiEvent.ShowMessage(
                    stringProvider.get(R.string.doc_moved_to_bin),
                    NotificationType.Success,
                )
            )
            sendEffect(SelectionDeleted)
        }
    }
}
