/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.library.ui.selection

import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.selection.DocumentSelection
import com.bobbyesp.docucraft.library.domain.selection.SelectionAction
import com.bobbyesp.docucraft.library.domain.selection.SelectionPlace
import com.bobbyesp.docucraft.library.domain.selection.logSelectionUsed
import com.bobbyesp.docucraft.library.domain.sharing.DocumentSharer
import com.bobbyesp.docucraft.library.domain.usecase.ObserveDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.SetDocumentFavoriteUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

sealed interface SelectionIntent {
    data class Toggle(val documentUuid: String) : SelectionIntent

    data class SelectAll(val documentUuids: List<String>) : SelectionIntent

    data object Clear : SelectionIntent

    /** Marks them all as favorites, or takes the mark away if they all have it. */
    data object ToggleFavorite : SelectionIntent

    data object Share : SelectionIntent
}

/** @property selected The documents selected in this list. While there are none, it is as usual. */
data class SelectionUiState(
    val selected: Set<String> = emptySet(),
    val areAllFavorites: Boolean = false,
)

/**
 * What is selected in one list, and what is done to it without leaving the list. Moving, tagging
 * and deleting are destinations of their own, over the same [selection].
 */
class SelectionViewModel(
    private val place: SelectionPlace,
    private val selection: DocumentSelection,
    private val observeDocuments: ObserveDocumentsUseCase,
    private val setFavorite: SetDocumentFavoriteUseCase,
    private val sharer: DocumentSharer,
    private val stringProvider: StringProvider,
    private val analytics: AnalyticsHelper,
) :
    BaseViewModel<SelectionIntent, SelectionUiState, Nothing>(
        SelectionUiState(selection.uuidsIn(place))
    ) {

    init {
        launch {
            selection.current.collect { setState { copy(selected = selection.uuidsIn(place)) } }
        }
        launch { followFavorites() }
    }

    // Apart from what is selected, which must not wait for the catalogue to be read.
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followFavorites() {
        selection.current
            .map { selection.uuidsIn(place) }
            .collectLatest { uuids ->
                if (uuids.isEmpty()) return@collectLatest
                observeDocuments().collect { documents ->
                    val areAllFavorites =
                        documents
                            .filter { it.uuid in uuids }
                            .let { chosen ->
                                chosen.isNotEmpty() && chosen.all { it.isFavorite }
                            }
                    setState { copy(areAllFavorites = areAllFavorites) }
                }
            }
    }

    override fun onHandleIntent(intent: SelectionIntent) {
        when (intent) {
            is SelectionIntent.Toggle -> selection.toggle(place, intent.documentUuid)
            is SelectionIntent.SelectAll -> selection.select(place, intent.documentUuids)
            SelectionIntent.Clear -> selection.clear(place)
            SelectionIntent.ToggleFavorite -> toggleFavorite()
            SelectionIntent.Share -> share()
        }
    }

    // It stays selected, and the button and the stars in the list say what has changed.
    private fun toggleFavorite() = launch {
        val chosen = chosenDocuments()
        val favorite = !chosen.all { it.isFavorite }
        setFavorite(chosen.map { it.uuid }, favorite)
        analytics.logSelectionUsed(
            if (favorite) SelectionAction.FAVORITED else SelectionAction.UNFAVORITED,
            chosen.size,
        )
    }

    private fun share() = launch {
        val chosen = chosenDocuments()
        runCatching {
            if (chosen.size == 1) sharer.share(chosen.single().location)
            else sharer.shareAll(chosen.map { it.location })
        }
            .onSuccess { analytics.logSelectionUsed(SelectionAction.SHARED, chosen.size) }
            .onFailure {
                sendUiEvent(
                    UiEvent.ShowMessage(
                        stringProvider.get(DesignsystemR.string.issue_sharing_doc),
                        NotificationType.Error,
                    )
                )
            }
    }

    private suspend fun chosenDocuments(): List<Document.Managed> {
        val uuids = selection.uuidsIn(place)
        return observeDocuments().first().filter { it.uuid in uuids }
    }

    override fun onCleared() = selection.clear(place)
}

private fun DocumentSelection.uuidsIn(place: SelectionPlace): Set<String> =
    current.value?.takeIf { it.place == place }?.uuids.orEmpty()
