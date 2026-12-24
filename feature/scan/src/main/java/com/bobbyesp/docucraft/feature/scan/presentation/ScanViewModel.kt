/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.scan.presentation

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
import com.bobbyesp.docucraft.feature.scan.R
import com.bobbyesp.docucraft.feature.scan.domain.ScanRequestBus
import com.bobbyesp.docucraft.library.domain.usecase.SaveScanDraftUseCase
import com.bobbyesp.scanner.DocumentScanner
import com.bobbyesp.scanner.ScanDraft
import com.bobbyesp.scanner.ScanError
import com.bobbyesp.scanner.ScanOutcome
import kotlinx.coroutines.flow.first

sealed interface ScanIntent {
    /** @property folderUuid the folder the scan is for, or `null` for none */
    data class Start(val folderUuid: String? = null) : ScanIntent

    data object ReviewOpened : ScanIntent
}

/**
 * @property toReview the uuid of a scan just saved and still to be reviewed, or `null`. It is state
 *   rather than an effect because the scan is saved while the scanner covers the app, when no one
 *   can take an effect, and it must survive process death.
 */
data class ScanUiState(val isScanning: Boolean = false, val toReview: String? = null)

/**
 * Runs a scan from the moment it is asked for until it is saved.
 *
 * It belongs to the shell and not to a screen, because the scanner outlives the process, and
 * whichever screen is restored in front of the user, someone must be there to take its result.
 */
class ScanViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val documentScanner: DocumentScanner,
    private val scanRequests: ScanRequestBus,
    private val saveScanDraftUseCase: SaveScanDraftUseCase,
    private val settings: SettingsRepository,
    private val stringProvider: StringProvider,
    private val analyticsHelper: AnalyticsHelper,
    private val errorReporter: ErrorReporter,
) :
    BaseViewModel<ScanIntent, ScanUiState, Nothing>(
        initialState = ScanUiState(toReview = savedStateHandle[KEY_SCAN_TO_REVIEW])
    ) {

    init {
        observeExternalScanRequests()
        resumePendingScan()
    }

    override fun onHandleIntent(intent: ScanIntent) {
        when (intent) {
            is ScanIntent.Start -> startScan(intent.folderUuid)

            ScanIntent.ReviewOpened -> {
                savedStateHandle[KEY_SCAN_TO_REVIEW] = null
                setState { copy(toReview = null) }
            }
        }
    }

    /** Starts the scan that an entry point outside the UI, such as the widget, asked for. */
    private fun observeExternalScanRequests() = launch {
        scanRequests.isPending.collect { pending ->
            if (pending && scanRequests.take()) startScan(folderUuid = null)
        }
    }

    /** Runs a scan in [viewModelScope], so it survives the Activity being recreated. */
    private fun startScan(folderUuid: String?) {
        if (currentState.isScanning) return

        beginScan(folderUuid)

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

    // The folder is remembered with the flag, because the scanner may outlive the process.
    private fun beginScan(folderUuid: String?) {
        savedStateHandle[KEY_SCAN_IN_FLIGHT] = true
        savedStateHandle[KEY_SCAN_FOLDER] = folderUuid
        setState { copy(isScanning = true) }
    }

    private fun endScan() {
        savedStateHandle[KEY_SCAN_IN_FLIGHT] = false
        setState { copy(isScanning = false) }
    }

    // The use case reports failure through its Result, so the outcome must be read.
    private suspend fun onScanCompleted(draft: ScanDraft) {
        if (draft.pdf == null) return onScanFailed(ScanError.NoOutputProduced)

        saveScanDraftUseCase(draft, folderUuid = savedStateHandle[KEY_SCAN_FOLDER])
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
                    setState { copy(toReview = uuid) }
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
        const val KEY_SCAN_FOLDER = "scan_folder"
        const val KEY_SCAN_TO_REVIEW = "scan_to_review"
    }
}
