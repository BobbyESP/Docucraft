/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.scan.presentation

import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.Folder
import com.bobbyesp.docucraft.library.domain.model.Tag
import com.bobbyesp.docucraft.library.domain.repository.FoldersRepository
import com.bobbyesp.docucraft.library.domain.repository.TagsRepository
import com.bobbyesp.docucraft.library.domain.suggestions.DocumentSuggestions
import com.bobbyesp.docucraft.library.domain.suggestions.SuggestDocumentDetailsUseCase
import com.bobbyesp.docucraft.library.domain.suggestions.SuggestionOutcome
import com.bobbyesp.docucraft.library.domain.usecase.ObserveDocumentUseCase
import com.bobbyesp.docucraft.library.domain.usecase.SetDocumentTextRecognitionUseCase
import com.bobbyesp.docucraft.library.domain.usecase.TagDocumentByNameUseCase
import com.bobbyesp.docucraft.library.domain.usecase.UpdateDocumentFieldsUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine

sealed interface ScanReviewIntent {
    data class Save(val title: String, val description: String) : ScanReviewIntent

    data class SetTextRecognition(val enabled: Boolean) : ScanReviewIntent

    data class AddSuggestedTag(val name: String) : ScanReviewIntent

    data object MoveToSuggestedFolder : ScanReviewIntent
}

sealed interface ScanReviewEffect {
    data object Close : ScanReviewEffect
}

/** What the review says about suggestions, which is nothing on builds that make none. */
sealed interface SuggestionsUiState {
    data object Hidden : SuggestionsUiState

    data object Working : SuggestionsUiState

    /** The scan has no text because text recognition is off, so none will come. */
    data object TextRecognitionOff : SuggestionsUiState

    data object Nothing : SuggestionsUiState

    data object Failed : SuggestionsUiState

    /** @property folder the suggested folder, when there is one and it still exists */
    data class Ready(val suggestions: DocumentSuggestions, val folder: Folder?) : SuggestionsUiState
}

/**
 * @property document the scan under review, or `null` until it is read and once it is gone
 * @property folder the folder it is in, or `null` in the root
 */
data class ScanReviewUiState(
    val document: Document.Managed? = null,
    val folder: Folder? = null,
    val tags: List<Tag> = emptyList(),
    val suggestions: SuggestionsUiState = SuggestionsUiState.Hidden,
)

/**
 * The review of a scan just saved.
 *
 * The scan is already a document of the library, so a process that dies here or a user who walks
 * away leaves it as it came. Changes made here go to that document through the use cases its
 * actions use. See docs/scanning.md.
 */
class ScanReviewViewModel(
    private val documentUuid: String,
    observeDocument: ObserveDocumentUseCase,
    private val folders: FoldersRepository,
    private val tags: TagsRepository,
    private val updateDocumentFields: UpdateDocumentFieldsUseCase,
    private val setTextRecognition: SetDocumentTextRecognitionUseCase,
    private val tagByName: TagDocumentByNameUseCase,
    private val suggestDetails: SuggestDocumentDetailsUseCase,
) :
    BaseViewModel<ScanReviewIntent, ScanReviewUiState, ScanReviewEffect>(
        initialState = ScanReviewUiState()
    ) {

    private var wasLoaded = false
    private var suggesting: Job? = null

    init {
        launch {
            combine(
                    observeDocument(documentUuid),
                    folders.observeFolderOf(documentUuid),
                    tags.observeTagsOf(documentUuid),
                ) { document, folder, tags ->
                    Triple(document as? Document.Managed, folder, tags)
                }
                .collect { (document, folder, tags) ->
                    setState { copy(document = document, folder = folder, tags = tags) }
                    if (document != null) wasLoaded = true
                    // Deleted elsewhere while being reviewed.
                    else if (wasLoaded) sendEffect(ScanReviewEffect.Close)
                }
        }
        suggest()
    }

    override fun onHandleIntent(intent: ScanReviewIntent) {
        when (intent) {
            is ScanReviewIntent.Save -> save(intent.title, intent.description)
            is ScanReviewIntent.SetTextRecognition -> setRecognition(intent.enabled)
            is ScanReviewIntent.AddSuggestedTag -> launch { tagByName(documentUuid, intent.name) }
            ScanReviewIntent.MoveToSuggestedFolder -> moveToSuggestedFolder()
        }
    }

    private fun save(title: String, description: String) = launch {
        updateDocumentFields(
            documentUuid,
            title.trim().ifBlank { null },
            description.trim().ifBlank { null },
        )
        sendEffect(ScanReviewEffect.Close)
    }

    // Suggestions are made from the text, so turning recognition on asks for them again.
    private fun setRecognition(enabled: Boolean) = launch {
        if (setTextRecognition(documentUuid, enabled)) suggest()
    }

    private fun moveToSuggestedFolder() = launch {
        val folder = (currentState.suggestions as? SuggestionsUiState.Ready)?.folder
        if (folder != null) folders.moveDocuments(listOf(documentUuid), folder.uuid)
    }

    // One at a time, because a new request replaces the one waiting for the text.
    private fun suggest() {
        if (!suggestDetails.isAvailable) return

        suggesting?.cancel()
        setState { copy(suggestions = SuggestionsUiState.Working) }
        suggesting = launch {
            val shown =
                when (val outcome = suggestDetails(documentUuid)) {
                    SuggestionOutcome.NotAvailable -> SuggestionsUiState.Hidden
                    SuggestionOutcome.TextRecognitionOff -> SuggestionsUiState.TextRecognitionOff
                    SuggestionOutcome.NoText -> SuggestionsUiState.Nothing
                    SuggestionOutcome.Failed -> SuggestionsUiState.Failed
                    is SuggestionOutcome.Suggested ->
                        if (outcome.suggestions.isEmpty) {
                            SuggestionsUiState.Nothing
                        } else {
                            SuggestionsUiState.Ready(
                                suggestions = outcome.suggestions,
                                folder =
                                    outcome.suggestions.folderUuid?.let { folders.getFolder(it) },
                            )
                        }
                }
            setState { copy(suggestions = shown) }
        }
    }
}
