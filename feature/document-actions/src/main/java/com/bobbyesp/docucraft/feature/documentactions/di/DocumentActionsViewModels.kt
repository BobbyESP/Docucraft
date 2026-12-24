/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.documentactions.di

import com.bobbyesp.docucraft.feature.documentactions.presentation.DeleteSelectionViewModel
import com.bobbyesp.docucraft.feature.documentactions.presentation.DocumentActionsViewModel
import com.bobbyesp.docucraft.library.domain.selection.SelectionPlace
import com.bobbyesp.docucraft.library.ui.selection.SelectionViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val documentActionsViewModels = module {
    // What is done to several documents of a list, for every feature that has one.
    viewModel { (place: SelectionPlace) ->
        SelectionViewModel(
            place = place,
            selection = get(),
            observeDocuments = get(),
            setFavorite = get(),
            sharer = get(),
            stringProvider = get(),
            analytics = get(),
        )
    }
    viewModel {
        DeleteSelectionViewModel(
            selection = get(),
            moveToBin = get(),
            stringProvider = get(),
            analytics = get(),
        )
    }

    // The uuid comes from the navigation key, so the ViewModel is built with parametersOf.
    viewModel { (documentUuid: String) ->
        DocumentActionsViewModel(
            documentUuid = documentUuid,
            observeDocument = get(),
            moveDocumentToBin = get(),
            updateDocumentFieldsUseCase = get(),
            documentSharer = get(),
            documentExporter = get(),
            forgetLinkedDocument = get(),
            setTextRecognition = get(),
            setFavorite = get(),
            stringProvider = get(),
            analyticsHelper = get(),
        )
    }
}
