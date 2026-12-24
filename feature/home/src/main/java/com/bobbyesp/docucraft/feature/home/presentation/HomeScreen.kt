/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.docucraft.core.domain.notifications.InAppNotification
import com.bobbyesp.docucraft.core.domain.repository.logScreenView
import com.bobbyesp.docucraft.core.ui.common.LocalAnalyticsHelper
import com.bobbyesp.docucraft.core.ui.common.LocalNotificationsService
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.feature.home.presentation.contract.HomeIntent
import com.bobbyesp.docucraft.feature.home.presentation.viewmodel.HomeViewModel
import com.bobbyesp.docucraft.library.ui.selection.DocumentSelectionUi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel

@Suppress("EffectKeys")
@Composable
fun HomeScreen(
    onOpenDocument: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDocumentActions: (String) -> Unit,
    onReviewScan: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRestoreBackup: () -> Unit = {},
    onImport: () -> Unit = {},
    organization: HomeOrganizationActions = HomeOrganizationActions(),
    selection: DocumentSelectionUi = DocumentSelectionUi(),
    viewModel: HomeViewModel = koinViewModel(),
    selectedDocumentId: String? = null,
    actionsInTopBar: Boolean = false,
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val analyticsHelper = LocalAnalyticsHelper.current

    HandleHomeMessages(uiEventFlow = viewModel.defaultEvents)

    // A scan saved while the scanner covered the app is reviewed as soon as Home is back.
    // ScanReviewOpened clears it, so the review opens once.
    val scanToReview = uiState.scanToReview
    LaunchedEffect(scanToReview) {
        if (scanToReview != null) {
            onReviewScan(scanToReview)
            viewModel.onSendIntent(HomeIntent.ScanReviewOpened)
        }
    }

    HomeContent(
        modifier = modifier,
        uiState = uiState,
        onAction = viewModel::onSendIntent,
        onOpenDocument = onOpenDocument,
        onOpenSettings = {
            onOpenSettings()
            analyticsHelper.logScreenView("Settings")
        },
        onOpenSearch = onOpenSearch,
        onOpenDocumentActions = onOpenDocumentActions,
        onRestoreBackup = onRestoreBackup,
        onImport = onImport,
        organization = organization,
        selection = selection,
        selectedDocumentId = selectedDocumentId,
        actionsInTopBar = actionsInTopBar,
    )
}

// Messages are buffered until read, so a scan that finished off screen still reports how it went.
@Composable
private fun HandleHomeMessages(uiEventFlow: Flow<UiEvent>) {
    val notificationsService = LocalNotificationsService.current

    LaunchedEffect(uiEventFlow) {
        uiEventFlow.collectLatest { event ->
            when (event) {
                is UiEvent.ShowMessage ->
                    notificationsService.show(
                        InAppNotification(message = event.message, type = event.type)
                    )
            }
        }
    }
}
