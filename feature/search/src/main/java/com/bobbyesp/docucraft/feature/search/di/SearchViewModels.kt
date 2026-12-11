/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.search.di

import com.bobbyesp.docucraft.feature.search.presentation.DocumentSearchViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

// Written as `viewModel { }` lambdas, not `viewModelOf`, so a ViewModel's dispatcher keeps its
// Kotlin default instead of needing a binding.
val searchViewModels = module {
    viewModel {
        DocumentSearchViewModel(
            savedStateHandle = get(),
            observeDocumentsUseCase = get(),
            searchDocumentsUseCase = get(),
            observeNotFoundDocuments = get(),
            stringProvider = get(),
            analyticsHelper = get(),
        )
    }
}
