/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.domain.StringProvider
import com.bobbyesp.docucraft.core.domain.analytics.AnalyticsEvent
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.preferences.SettingsRepository
import com.bobbyesp.docucraft.core.domain.repository.AnalyticsHelper
import com.bobbyesp.docucraft.core.domain.repository.ErrorReporter
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.core.ui.viewmodel.BaseViewModel
import com.bobbyesp.docucraft.feature.home.R
import com.bobbyesp.docucraft.feature.home.domain.ScanRequestBus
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
import com.bobbyesp.docucraft.library.domain.usecase.SaveScanDraftUseCase
import com.bobbyesp.scanner.DocumentScanner
import com.bobbyesp.scanner.ScanDraft
import com.bobbyesp.scanner.ScanError
import com.bobbyesp.scanner.ScanOutcome
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext

class HomeViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val documentScanner: DocumentScanner,
    private val scanRequests: ScanRequestBus,
    private val selection: DocumentSelection,
    private val observeDocumentsUseCase: ObserveDocumentsUseCase,
    private val observeRecentDocumentsUseCase: ObserveRecentDocumentsUseCase,
    private val observeLibraryUseCase: ObserveLibraryUseCase,
    private val observeHomeSectionsUseCase: ObserveHomeSectionsUseCase,
    private val tags: TagsRepository,
    private val observeNotFoundDocuments: ObserveNotFoundDocumentsUseCase,
    private val processDocumentsUseCase: ProcessDocumentsUseCase,
    private val saveScanDraftUseCase: SaveScanDraftUseCase,
    private val settings: SettingsRepository,
    private val stringProvider: StringProvider,
    private val analyticsHelper: AnalyticsHelper,
    private val errorReporter: ErrorReporter,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) :
    BaseViewModel<HomeIntent, HomeUiState, Nothing>(
        initialState = HomeUiState(scanToReview = savedStateHandle[KEY_SCAN_TO_REVIEW])
    ) {

    init {
        observeDocuments()
        observeOrganization()
        observeExternalScanRequests()
        resumePendingScan()
    }

    override fun onHandleIntent(intent: HomeIntent) {
        when (intent) {
            HomeIntent.Load -> observeDocuments()

            HomeIntent.LaunchScanner -> startScan()

            HomeIntent.ScanReviewOpened -> {
                savedStateHandle[KEY_SCAN_TO_REVIEW] = null
                setState { copy(scanToReview = null) }
            }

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

    /** Starts the scan that an entry point outside the UI, such as the widget, asked for. */
    private fun observeExternalScanRequests() = launch {
        scanRequests.isPending.collect { pending ->
            if (pending && scanRequests.take()) startScan()
        }
    }

    /** Runs a scan in [viewModelScope], so it survives the Activity being recreated. */
    private fun startScan() {
        if (currentState.isScanning) return

        beginScan()

        launch(onError = { endScan() }) {
            analyticsHelper.logEvent(AnalyticsEvent(AnalyticsEvent.Types.SCAN_STARTED))

            val outcome = documentScanner.scan()
            endScan()
            handle(outcome)
        }
    }

    /**
     * Rejoins a scan that was running when the process was killed.
     *
     * The scanner outlives the process, so the user may have finished a document the app lost. The
     * flag rides in [savedStateHandle], and [DocumentScanner.resumePendingScan] returns null when
     * nothing was owed.
     */
    private fun resumePendingScan() {
        if (savedStateHandle.get<Boolean>(KEY_SCAN_IN_FLIGHT) != true) return

        setState { copy(isScanning = true) }

        launch(onError = { endScan() }) {
            val outcome = documentScanner.resumePendingScan()
            endScan()
            outcome?.let { handle(it) }
        }
    }

    private suspend fun handle(outcome: ScanOutcome) {
        when (outcome) {
            is ScanOutcome.Completed -> onScanCompleted(outcome.draft)
            ScanOutcome.Cancelled -> onScanCancelled()
            is ScanOutcome.Failed -> onScanFailed(outcome.error)
        }
    }

    private fun beginScan() {
        savedStateHandle[KEY_SCAN_IN_FLIGHT] = true
        setState { copy(isScanning = true) }
    }

    private fun endScan() {
        savedStateHandle[KEY_SCAN_IN_FLIGHT] = false
        setState { copy(isScanning = false) }
    }

    // The use case reports failure through its Result, so the outcome must be read.
    private suspend fun onScanCompleted(draft: ScanDraft) {
        if (draft.pdf == null) return onScanFailed(ScanError.NoOutputProduced)

        saveScanDraftUseCase(draft)
            .onSuccess { uuid ->
                analyticsHelper.logEvent(
                    AnalyticsEvent(
                        type = AnalyticsEvent.Types.SCAN_COMPLETED,
                        extras =
                            listOf(
                                AnalyticsEvent.Param(
                                    AnalyticsEvent.ParamKeys.PAGE_COUNT,
                                    draft.pdf?.pageCount.toString(),
                                )
                            ),
                    )
                )

                // The review tells the user the scan is saved, and without it a message does.
                // The uuid is saved in the handle because the scanner outlives the process.
                if (settings.settings.first().reviewNewScans) {
                    savedStateHandle[KEY_SCAN_TO_REVIEW] = uuid
                    setState { copy(scanToReview = uuid) }
                } else {
                    sendUiEvent(
                        UiEvent.ShowMessage(
                            stringProvider.get(R.string.doc_saved_successfully),
                            NotificationType.Success,
                        )
                    )
                }
            }
            .onFailure { error ->
                sendUiEvent(
                    UiEvent.ShowMessage(stringProvider.getError(error), NotificationType.Error)
                )
            }
    }

    // Cancelling is an ordinary outcome, so it is recorded and not shown.
    private fun onScanCancelled() {
        analyticsHelper.logEvent(AnalyticsEvent(type = AnalyticsEvent.Types.SCAN_CANCELLED))
    }

    private fun onScanFailed(error: ScanError) {
        val code = (error as? ScanError.Engine)?.code
        analyticsHelper.logEvent(
            AnalyticsEvent(
                type = AnalyticsEvent.Types.SCAN_FAILED,
                extras =
                    listOfNotNull(
                        AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.STATUS, error.describe()),
                        code?.let {
                            AnalyticsEvent.Param(AnalyticsEvent.ParamKeys.ERROR_CODE, it.toString())
                        },
                    ),
            )
        )
        if (error is ScanError.Engine) errorReporter.recordNonFatal(error.cause)

        val message =
            when (error) {
                is ScanError.Engine -> stringProvider.getError(error.cause)
                else -> stringProvider.get(DesignsystemR.string.unknown_error)
            }

        sendUiEvent(UiEvent.ShowMessage(message, NotificationType.Error))
    }

    private fun ScanError.describe(): String =
        when (this) {
            ScanError.EngineUnavailable -> "engine_unavailable"
            ScanError.PermissionDenied -> "permission_denied"
            ScanError.NoOutputProduced -> "no_output_produced"
            is ScanError.Engine -> "engine_error"
        }

    private companion object {
        const val KEY_SCAN_IN_FLIGHT = "scan_in_flight"
        const val KEY_SCAN_TO_REVIEW = "scan_to_review"
        const val RECENTS_MINIMUM = 3
        const val RECENTS_SHOWN = 8
    }
}
