/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.docucraft.core.domain.repository.logScreenView
import com.bobbyesp.docucraft.core.ui.common.LocalAnalyticsHelper
import com.bobbyesp.docucraft.feature.home.presentation.viewmodel.HomeViewModel
import com.bobbyesp.docucraft.library.ui.organization.ShowMessages
import com.bobbyesp.docucraft.library.ui.scan.ScanLauncher
import com.bobbyesp.docucraft.library.ui.selection.DocumentSelectionUi
import org.koin.androidx.compose.koinViewModel

@Suppress("EffectKeys")
@Composable
fun HomeScreen(
    onOpenDocument: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDocumentActions: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRestoreBackup: () -> Unit = {},
    onImport: () -> Unit = {},
    organization: HomeOrganizationActions = HomeOrganizationActions(),
    selection: DocumentSelectionUi = DocumentSelectionUi(),
    scanLauncher: ScanLauncher = ScanLauncher(),
    viewModel: HomeViewModel = koinViewModel(),
    selectedDocumentId: String? = null,
    actionsInTopBar: Boolean = false,
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val analyticsHelper = LocalAnalyticsHelper.current

    ShowMessages(viewModel.defaultEvents)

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
        scanLauncher = scanLauncher,
        selectedDocumentId = selectedDocumentId,
        actionsInTopBar = actionsInTopBar,
    )
}
