/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.documentactions.presentation

import com.bobbyesp.docucraft.library.domain.model.Document

/** What can be asked of the document an overlay is acting on. */
sealed interface DocumentActionsIntent {
    data object Share : DocumentActionsIntent

    data object Export : DocumentActionsIntent

    data object ConfirmDelete : DocumentActionsIntent

    data class ConfirmEdit(val title: String, val description: String) : DocumentActionsIntent

    /** Turning it off also forgets the text already recognized. */
    data class SetTextRecognition(val enabled: Boolean) : DocumentActionsIntent

    data class SetFavorite(val favorite: Boolean) : DocumentActionsIntent

    /** For a document of another app. Stops referring to it and leaves its file untouched. */
    data object RemoveFromRecents : DocumentActionsIntent
}

/** Where the overlay goes once an action finishes. The shell decides what closing means. */
sealed interface DocumentActionsEffect {
    data object Close : DocumentActionsEffect

    /** The document is gone, so every overlay standing on it closes. */
    data object CloseAll : DocumentActionsEffect
}

data class DocumentActionsUiState(
    /** Null while the document is read and again once it is deleted, which closes the overlay. */
    val document: Document.Managed? = null,
    /** The document when it belongs to another app. At most one of this and [document] is set. */
    val linked: Document.Linked? = null,
)
