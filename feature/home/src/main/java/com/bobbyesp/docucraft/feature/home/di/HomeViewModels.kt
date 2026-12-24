/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.di

import com.bobbyesp.docucraft.feature.home.presentation.viewmodel.HomeViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

// Written as `viewModel { }` lambdas, not `viewModelOf`, so a ViewModel's dispatcher keeps its
// Kotlin default instead of needing a binding.
val homeViewModels = module {
    viewModel {
        HomeViewModel(
            savedStateHandle = get(),
            documentScanner = get(),
            scanRequests = get(),
            selection = get(),
            observeDocumentsUseCase = get(),
            observeRecentDocumentsUseCase = get(),
            observeLibraryUseCase = get(),
            observeHomeSectionsUseCase = get(),
            tags = get(),
            observeNotFoundDocuments = get(),
            processDocumentsUseCase = get(),
            saveScanDraftUseCase = get(),
            settings = get(),
            stringProvider = get(),
            analyticsHelper = get(),
            errorReporter = get(),
        )
    }
}
