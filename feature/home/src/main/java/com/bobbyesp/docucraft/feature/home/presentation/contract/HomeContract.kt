/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation.contract

import com.bobbyesp.docucraft.library.domain.FilterOptions
import com.bobbyesp.docucraft.library.domain.SortOption
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.Folder
import com.bobbyesp.docucraft.library.domain.model.RecentDocument
import com.bobbyesp.docucraft.library.domain.model.Tag
import com.bobbyesp.docucraft.library.domain.usecase.TagSection

sealed interface HomeStatus {
    data object Idle : HomeStatus

    data object Loading : HomeStatus

    data class Error(val message: String) : HomeStatus
}

/**
 * @property recentDocuments the app's own and other apps' documents used last. Empty when there are
 *   too few documents for the carousel to add anything the list does not show.
 * @property notFoundUuids the documents whose file is missing, which are shown saying so
 * @property scanToReview the uuid of a scan just saved and still to be reviewed, or `null`. It is
 *   state rather than an effect because the scan is saved while the scanner covers the app, when no
 *   one can take an effect, and it must survive process death.
 */
data class HomeUiState(
    val status: HomeStatus = HomeStatus.Loading,
    val visibleDocuments: List<Document.Managed> = emptyList(),
    val recentDocuments: List<RecentDocument> = emptyList(),
    val pinnedFolders: List<Folder> = emptyList(),
    val tagSections: List<TagSection> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val notFoundUuids: Set<String> = emptySet(),
    val hasDocuments: Boolean = false,
    val filterOptions: FilterOptions = FilterOptions.default,
    val isScanning: Boolean = false,
    val scanToReview: String? = null,
) {
    val errorMessage: String? = (status as? HomeStatus.Error)?.message

    val hasActiveFilters: Boolean = filterOptions.run {
        minPageCount != null ||
            minFileSize != null ||
            dateRange != null ||
            sortBy != SortOption.DateDesc
    }

    val isEmptyResult: Boolean = visibleDocuments.isEmpty() && hasDocuments
}
