/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.documentactions.di

import com.bobbyesp.docucraft.feature.documentactions.presentation.DocumentActionsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val documentActionsViewModels = module {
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
