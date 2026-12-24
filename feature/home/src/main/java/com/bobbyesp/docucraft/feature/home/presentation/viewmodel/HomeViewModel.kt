/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation.viewmodel

import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.home.presentation.contract.HomeIntent
import com.bobbyesp.docucraft.feature.home.presentation.contract.HomeStatus
import com.bobbyesp.docucraft.feature.home.presentation.contract.HomeUiState
import com.bobbyesp.docucraft.library.domain.FilterOptions
import com.bobbyesp.docucraft.library.domain.model.Document
import com.bobbyesp.docucraft.library.domain.model.RecentDocument
import com.bobbyesp.docucraft.library.domain.repository.TagsRepository
import com.bobbyesp.docucraft.library.domain.selection.DocumentSelection
import com.bobbyesp.docucraft.library.domain.selection.SelectionPlace
import com.bobbyesp.docucraft.library.domain.usecase.ObserveDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveHomeSectionsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveLibraryUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveNotFoundDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ObserveRecentDocumentsUseCase
import com.bobbyesp.docucraft.library.domain.usecase.ProcessDocumentsUseCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext

class HomeViewModel(
    private val selection: DocumentSelection,
    private val observeDocumentsUseCase: ObserveDocumentsUseCase,
    private val observeRecentDocumentsUseCase: ObserveRecentDocumentsUseCase,
    private val observeLibraryUseCase: ObserveLibraryUseCase,
    private val observeHomeSectionsUseCase: ObserveHomeSectionsUseCase,
    private val tags: TagsRepository,
    private val observeNotFoundDocuments: ObserveNotFoundDocumentsUseCase,
    private val processDocumentsUseCase: ProcessDocumentsUseCase,
    private val stringProvider: StringProvider,
    private val analyticsHelper: AnalyticsHelper,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BaseViewModel<HomeIntent, HomeUiState, Nothing>(initialState = HomeUiState()) {

    init {
        observeDocuments()
        observeOrganization()
    }

    override fun onHandleIntent(intent: HomeIntent) {
        when (intent) {
            HomeIntent.Load -> observeDocuments()

            is HomeIntent.ApplySort -> {
                analyticsHelper.logEvent(
                    AnalyticsEvent(
                        type = AnalyticsEvent.Types.FILTER_APPLIED,
                        extras =
                            listOf(
                                AnalyticsEvent.Param(
                                    AnalyticsEvent.ParamKeys.SORT_BY,
                                    "${intent.sort.criteria.name}_${intent.sort.order.name}",
                                )
                            ),
                    )
                )
                setState { copy(filterOptions = filterOptions.copy(sortBy = intent.sort)) }
            }

            is HomeIntent.ApplyFilter -> {
                analyticsHelper.logEvent(
                    AnalyticsEvent(
                        type = AnalyticsEvent.Types.FILTER_APPLIED,
                        extras =
                            listOf(
                                AnalyticsEvent.Param(
                                    AnalyticsEvent.ParamKeys.FILTER_TYPE,
                                    "complex_filter",
                                )
                            ),
                    )
                )
                setState { copy(filterOptions = intent.filter) }
            }

            HomeIntent.ToggleFavoritesFilter ->
                setState {
                    copy(
                        filterOptions =
                            filterOptions.copy(favoritesOnly = !filterOptions.favoritesOnly)
                    )
                }

            is HomeIntent.ToggleTagFilter ->
                setState {
                    val selected = filterOptions.tagUuids
                    copy(
                        filterOptions =
                            filterOptions.copy(
                                tagUuids =
                                    if (intent.tagUuid in selected) selected - intent.tagUuid
                                    else selected + intent.tagUuid
                            )
                    )
                }

            is HomeIntent.ShowOnlyTag ->
                setState {
                    copy(
                        filterOptions =
                            filterOptions.copy(
                                favoritesOnly = false,
                                tagUuids = setOf(intent.tagUuid),
                            )
                    )
                }

            // The order is not a filter, so clearing the filters keeps the list sorted as it was.
            HomeIntent.ClearFilters ->
                setState {
                    copy(filterOptions = FilterOptions.default.copy(sortBy = filterOptions.sortBy))
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeDocuments() = launch {
        // The source of the list is asked again only when the tags change, not when the order does.
        val narrowed =
            state
                .map { it.filterOptions.tagUuids }
                .distinctUntilChanged()
                .flatMapLatest { tagUuids -> observeLibraryUseCase(tagUuids) }

        combine(
                observeDocumentsUseCase(),
                narrowed,
                observeRecentDocumentsUseCase(limit = RECENTS_SHOWN),
                state.map { it.filterOptions }.distinctUntilChanged(),
            ) { library, shown, recents, filters ->
                LibrarySnapshot(library, shown, recents, filters)
            }
            .mapLatest { (library, shown, recents, filters) ->
                val processed =
                    withContext(defaultDispatcher) {
                        processDocumentsUseCase(shown, filters, filters.sortBy)
                    }

                Triple(processed, shelfOf(recents, library = library), library.isNotEmpty())
            }
            .onStart { setState { copy(status = HomeStatus.Loading) } }
            .catch { error ->
                val message = stringProvider.getError(error)

                setState { copy(status = HomeStatus.Error(message)) }

                sendUiEvent(UiEvent.ShowMessage(message, NotificationType.Error))
            }
            .collect { (sorted, recent, hasDocuments) ->
                selection.retain(SelectionPlace.Library, sorted.map { it.uuid })
                setState {
                    copy(
                        visibleDocuments = sorted,
                        recentDocuments = recent,
                        hasDocuments = hasDocuments,
                        status = HomeStatus.Idle,
                    )
                }
            }
    }

    private data class LibrarySnapshot(
        val library: List<Document.Managed>,
        val shown: List<Document.Managed>,
        val recents: List<RecentDocument>,
        val filters: FilterOptions,
    )

    // Kept apart from the documents so a renamed tag or pinned folder does not re-sort them.
    private fun observeOrganization() {
        launch {
            observeHomeSectionsUseCase().collect { sections ->
                setState {
                    copy(
                        pinnedFolders = sections.pinnedFolders,
                        tagSections = sections.tagSections,
                    )
                }
            }
        }
        launch {
            observeNotFoundDocuments().collect { notFound ->
                setState { copy(notFoundUuids = notFound) }
            }
        }
        launch {
            tags.observeTags().collect { all ->
                setState {
                    // Drops filters on tags that no longer exist.
                    val known = all.mapTo(HashSet()) { it.uuid }
                    copy(
                        tags = all,
                        filterOptions =
                            filterOptions.copy(
                                tagUuids =
                                    filterOptions.tagUuids.filterTo(HashSet()) { it in known }
                            ),
                    )
                }
            }
        }
    }

    /**
     * Hides the Recents shelf when the list already shows every document at a glance.
     *
     * A shelf holding a document of another app stays, because the list never shows those.
     */
    private fun shelfOf(
        recents: List<RecentDocument>,
        library: List<Document.Managed>,
    ): List<RecentDocument> {
        val repeatsTheList =
            library.size <= RECENTS_MINIMUM && recents.all { it.document is Document.Managed }
        return if (repeatsTheList) emptyList() else recents
    }

    private companion object {
        const val RECENTS_MINIMUM = 3
        const val RECENTS_SHOWN = 8
    }
}
