/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.home.presentation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.DocumentActions
import com.bobbyesp.docucraft.core.navigation.keys.DocumentSearch
import com.bobbyesp.docucraft.core.navigation.keys.FolderActions
import com.bobbyesp.docucraft.core.navigation.keys.FolderContents
import com.bobbyesp.docucraft.core.navigation.keys.FolderEditor
import com.bobbyesp.docucraft.core.navigation.keys.ImportDocuments
import com.bobbyesp.docucraft.core.navigation.keys.ManageTags
import com.bobbyesp.docucraft.core.navigation.keys.PdfViewer
import com.bobbyesp.docucraft.core.navigation.keys.RestoreBackup
import com.bobbyesp.docucraft.core.navigation.keys.ReviewScan
import com.bobbyesp.docucraft.core.navigation.keys.Settings
import com.bobbyesp.docucraft.core.navigation.pane.LocalPaneContext
import com.bobbyesp.docucraft.feature.home.navigation.Home
import com.bobbyesp.docucraft.library.domain.selection.SelectionPlace
import com.bobbyesp.docucraft.library.ui.pane.NoDocumentOpenPane
import com.bobbyesp.docucraft.library.ui.selection.rememberDocumentSelection
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Home is the list pane of the list-detail layout, beside the open document when there is room. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.homeSection(
    navigator: Navigator,
    selectedDocumentId: String?,
) {
    entry<Home>(
        metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { NoDocumentOpenPane() })
    ) {
        HomeScreen(
            selection =
                rememberDocumentSelection(
                    viewModel = koinViewModel { parametersOf(SelectionPlace.Library) },
                    navigator = navigator,
                ),
            onOpenDocument = { uuid ->
                // Swaps the detail pane instead of stacking on it, or each tap would become a back
                // step that surfaces when the window narrows to one pane. Decided from the stack
                // at the tap, not from the last composition's selection.
                navigator.goBackWhile { it !is Home }
                navigator.goTo(PdfViewer(uuid))
            },
            onOpenSettings = { navigator.goTo(Settings) },
            onOpenSearch = { navigator.goTo(DocumentSearch) },
            onOpenDocumentActions = { uuid -> navigator.goTo(DocumentActions(uuid)) },
            onRestoreBackup = { navigator.goTo(RestoreBackup) },
            onImport = { navigator.goTo(ImportDocuments()) },
            onReviewScan = { uuid -> navigator.goTo(ReviewScan(uuid)) },
            organization =
                HomeOrganizationActions(
                    onOpenFolder = { uuid -> navigator.goTo(FolderContents(uuid)) },
                    onOpenFolderActions = { uuid -> navigator.goTo(FolderActions(uuid)) },
                    onCreateFolder = { navigator.goTo(FolderEditor()) },
                    onManageTags = { navigator.goTo(ManageTags) },
                ),
            selectedDocumentId = selectedDocumentId,
            // Beside a document Home is a short pane that a floating search bar and scan button
            // would cover, so the app bar carries both.
            actionsInTopBar = !LocalPaneContext.current.isSolePane,
        )
    }
}
