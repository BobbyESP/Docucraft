/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation.contract

import com.bobbyesp.docucraft.library.domain.FilterOptions
import com.bobbyesp.docucraft.library.domain.SortOption

/**
 * What the catalogue can be asked to do. Navigation is not here because a queued intent could
 * replay against a screen the user has left, and searching belongs to the search screen.
 */
sealed interface HomeIntent {
    data object Load : HomeIntent

    data object LaunchScanner : HomeIntent

    data object ScanReviewOpened : HomeIntent

    data class ApplySort(val sort: SortOption) : HomeIntent

    data class ApplyFilter(val filter: FilterOptions) : HomeIntent

    data object ToggleFavoritesFilter : HomeIntent

    data class ToggleTagFilter(val tagUuid: String) : HomeIntent

    /** Leaves this tag as the only filter, where [ToggleTagFilter] adds or removes one. */
    data class ShowOnlyTag(val tagUuid: String) : HomeIntent

    data object ClearFilters : HomeIntent
}
