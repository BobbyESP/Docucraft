/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.bin.presentation

import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.bin.R
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.repository.DocumentsRepository
import com.bobbyesp.docucraft.library.domain.usecase.BinRetention
import com.bobbyesp.docucraft.library.domain.usecase.DeleteFromBinUseCase
import com.bobbyesp.docucraft.library.domain.usecase.EmptyBinUseCase
import com.bobbyesp.docucraft.library.domain.usecase.RestoreDocumentUseCase

sealed interface BinIntent {
    data object Restore : BinIntent

    data object ConfirmDeleteForever : BinIntent

    data object ConfirmEmpty : BinIntent
}

sealed interface BinEffect {
    data object Close : BinEffect

    /** The document left the bin, so every overlay standing on it closes. */
    data object CloseAll : BinEffect
}

data class BinnedDocument(val document: Document.Managed, val daysLeft: Int)

/**
 * @property documents What is in the bin, the last one deleted first.
 * @property document The one an overlay is acting on, when it is acting on one.
 */
data class BinUiState(
    val documents: List<BinnedDocument> = emptyList(),
    val document: BinnedDocument? = null,
    val isLoading: Boolean = true,
) {
    val isEmpty: Boolean
        get() = !isLoading && documents.isEmpty()
}

/**
 * Serves the bin's list and, when an overlay acts on one document, that document.
 *
 * @param documentUuid the document acted on, or `null` for the bin as a whole
 * @param now the clock in epoch milliseconds that the days left are counted from
 */
class BinViewModel(
    private val documentUuid: String?,
    private val documents: DocumentsRepository,
    private val restoreDocument: RestoreDocumentUseCase,
    private val deleteFromBin: DeleteFromBinUseCase,
    private val emptyBin: EmptyBinUseCase,
    private val stringProvider: StringProvider,
    private val now: () -> Long = System::currentTimeMillis,
) : BaseViewModel<BinIntent, BinUiState, BinEffect>(initialState = BinUiState()) {

    /** Tells a document not read yet apart from one that has left the bin. */
    private var wasLoaded = false

    init {
        launch {
            documents.observeBin().collect { binned ->
                val at = now()
                val listed = binned.map { document ->
                    BinnedDocument(
                        document = document,
                        daysLeft = BinRetention.daysLeft(document.trashedAtEpochMillis ?: at, at),
                    )
                }
                val acted = listed.firstOrNull { it.document.uuid == documentUuid }
                setState { copy(documents = listed, document = acted, isLoading = false) }

                if (documentUuid != null) {
                    if (acted != null) wasLoaded = true
                    else if (wasLoaded) sendEffect(BinEffect.CloseAll)
                }
            }
        }
    }

    override fun onHandleIntent(intent: BinIntent) {
        when (intent) {
            BinIntent.Restore -> restore()
            BinIntent.ConfirmDeleteForever -> deleteForever()
            BinIntent.ConfirmEmpty -> empty()
        }
    }

    // Closing is left to the observer in init, which sees the document leave the bin.
    private fun restore() = launch {
        val binned = currentState.document ?: return@launch
        if (restoreDocument(binned.document.uuid)) say(R.string.bin_restored)
    }

    private fun deleteForever() = launch {
        val binned = currentState.document ?: return@launch
        if (deleteFromBin(binned.document)) say(R.string.bin_deleted_forever)
    }

    private fun empty() = launch {
        emptyBin()
        say(R.string.bin_emptied)
        sendEffect(BinEffect.Close)
    }

    private fun say(message: Int) {
        sendUiEvent(UiEvent.ShowMessage(stringProvider.get(message), NotificationType.Success))
    }
}
