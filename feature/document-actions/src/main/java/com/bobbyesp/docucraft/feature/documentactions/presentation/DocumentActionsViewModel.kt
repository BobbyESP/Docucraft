/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.documentactions.presentation

import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.documentactions.R
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.sharing.DocumentExporter
import com.bobbyesp.docucraft.library.domain.sharing.DocumentSharer
import com.bobbyesp.docucraft.library.domain.sharing.ExportOutcome
import com.bobbyesp.docucraft.library.domain.usecase.ForgetLinkedDocumentUseCase
import com.bobbyesp.docucraft.library.domain.usecase.MoveDocumentToBinUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveDocumentUseCase
import com.bobbyesp.docucraft.library.domain.usecase.SetDocumentFavoriteUseCase
import com.bobbyesp.docucraft.library.domain.usecase.SetDocumentTextRecognitionUseCase
import com.bobbyesp.docucraft.library.domain.usecase.UpdateDocumentFieldsUseCase

/**
 * Everything that can be done to one document, scoped to the navigation entry acting on it.
 *
 * The document is followed rather than read once because, on a wide window, the catalogue stays on
 * screen beside the overlay and can change underneath it.
 */
class DocumentActionsViewModel(
    private val documentUuid: String,
    observeDocument: ObserveDocumentUseCase,
    private val moveDocumentToBin: MoveDocumentToBinUseCase,
    private val updateDocumentFieldsUseCase: UpdateDocumentFieldsUseCase,
    private val documentSharer: DocumentSharer,
    private val documentExporter: DocumentExporter,
    private val forgetLinkedDocument: ForgetLinkedDocumentUseCase,
    private val setTextRecognition: SetDocumentTextRecognitionUseCase,
    private val setFavorite: SetDocumentFavoriteUseCase,
    private val stringProvider: StringProvider,
    private val analyticsHelper: AnalyticsHelper,
) :
    BaseViewModel<DocumentActionsIntent, DocumentActionsUiState, DocumentActionsEffect>(
        initialState = DocumentActionsUiState()
    ) {

    /** Tells a document not read yet from one that is gone, which call for opposite reactions. */
    private var wasLoaded = false

    init {
        launch {
            observeDocument(documentUuid).collect { found ->
                // A document of another app can only be taken out of Recents.
                setState {
                    copy(
                        document = found as? Document.Managed,
                        linked = found as? Document.Linked,
                    )
                }

                if (found != null) wasLoaded = true
                else if (wasLoaded) sendEffect(DocumentActionsEffect.CloseAll)
            }
        }
    }

    override fun onHandleIntent(intent: DocumentActionsIntent) {
        when (intent) {
            DocumentActionsIntent.Share -> share()
            DocumentActionsIntent.Export -> export()
            DocumentActionsIntent.ConfirmDelete -> delete()
            is DocumentActionsIntent.ConfirmEdit -> edit(intent.title, intent.description)
            DocumentActionsIntent.RemoveFromRecents -> removeFromRecents()
            is DocumentActionsIntent.SetTextRecognition -> setTextRecognition(intent.enabled)
            // No message because the action's name and icon change with it in plain sight.
            is DocumentActionsIntent.SetFavorite ->
                launch {
                    setFavorite(documentUuid, intent.favorite)
                }
        }
    }

    private fun share() {
        val document = currentState.document ?: return

        runCatching {
            documentSharer.share(document.location)
            analyticsHelper.logEvent(AnalyticsEvent(type = AnalyticsEvent.Types.DOCUMENT_SHARED))
        }
            .onFailure {
                sendUiEvent(
                    UiEvent.ShowMessage(
                        stringProvider.get(DesignsystemR.string.issue_sharing_doc),
                        NotificationType.Error,
                    )
                )
            }
    }

    private fun export() = launch {
        val document = currentState.document ?: return@launch

        val outcome =
            documentExporter.export(
                document = document.location,
                suggestedName = document.name,
            )

        when (outcome) {
            is ExportOutcome.Saved -> {
                analyticsHelper.logEvent(
                    AnalyticsEvent(type = AnalyticsEvent.Types.DOCUMENT_EXPORTED)
                )
                sendUiEvent(
                    UiEvent.ShowMessage(
                        stringProvider.get(
                            R.string.doc_saved_successfully_to,
                            outcome.location.value,
                        ),
                        NotificationType.Success,
                    )
                )
            }

            // Choosing not to save anywhere is an answer, so it shows nothing.
            ExportOutcome.Cancelled -> Unit

            is ExportOutcome.Failed ->
                sendUiEvent(
                    UiEvent.ShowMessage(
                        stringProvider.getError(outcome.cause),
                        NotificationType.Error,
                    )
                )
        }
    }

    /**
     * Sends the document to the bin.
     *
     * Closing is left to the observer in init, since a document in the bin is observed as gone.
     * That is also how the overlays close when the document is deleted from another window.
     */
    private fun delete() = launch {
        val document = currentState.document ?: return@launch

        if (!moveDocumentToBin(document.uuid)) return@launch

        analyticsHelper.logEvent(AnalyticsEvent(type = AnalyticsEvent.Types.DOCUMENT_DELETED))

        sendUiEvent(
            UiEvent.ShowMessage(
                stringProvider.get(R.string.doc_moved_to_bin),
                NotificationType.Success,
            )
        )
    }

    /** The sheet stays open because the recognition runs in the background. */
    private fun setTextRecognition(enabled: Boolean) = launch {
        currentState.document ?: return@launch
        if (!setTextRecognition(documentUuid, enabled)) return@launch
        sendUiEvent(
            UiEvent.ShowMessage(
                stringProvider.get(
                    if (enabled) R.string.text_recognition_turned_on
                    else R.string.text_recognition_turned_off
                ),
                NotificationType.Success,
            )
        )
    }

    // Closing is left to the observer in init, as it is for delete.
    private fun removeFromRecents() = launch {
        currentState.linked ?: return@launch

        forgetLinkedDocument(documentUuid)

        sendUiEvent(
            UiEvent.ShowMessage(
                stringProvider.get(R.string.removed_from_recents),
                NotificationType.Success,
            )
        )
    }

    private fun edit(title: String, description: String) = launch {
        updateDocumentFieldsUseCase(
            documentUuid,
            title.trim().ifBlank { null },
            description.trim().ifBlank { null },
        )

        sendUiEvent(
            UiEvent.ShowMessage(
                stringProvider.get(R.string.doc_updated_successfully),
                NotificationType.Success,
            )
        )

        sendEffect(DocumentActionsEffect.Close)
    }
}
