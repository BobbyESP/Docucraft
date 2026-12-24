/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.scan.di

import com.bobbyesp.docucraft.feature.scan.domain.ScanRequestBus
import com.bobbyesp.docucraft.feature.scan.presentation.ScanReviewViewModel
import com.bobbyesp.docucraft.feature.scan.presentation.ScanViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val scanViewModels = module {
    // Asked for by whoever is outside the UI and answered by the shell, so it is one for the app.
    single { ScanRequestBus() }

    viewModel {
        ScanViewModel(
            savedStateHandle = get(),
            documentScanner = get(),
            scanRequests = get(),
            saveScanDraftUseCase = get(),
            settings = get(),
            stringProvider = get(),
            analyticsHelper = get(),
            errorReporter = get(),
        )
    }
    viewModel { (documentUuid: String) ->
        ScanReviewViewModel(
            documentUuid = documentUuid,
            observeDocument = get(),
            folders = get(),
            tags = get(),
            updateDocumentFields = get(),
            setTextRecognition = get(),
            tagByName = get(),
            suggestDetails = get(),
        )
    }
}
