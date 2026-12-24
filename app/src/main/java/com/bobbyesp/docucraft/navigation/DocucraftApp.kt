/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.navigation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import com.bobbyesp.docucraft.core.navigation.DocucraftNavDisplay
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.PdfViewer
import com.bobbyesp.docucraft.core.navigation.overlay.rememberOverlaySceneStrategy
import com.bobbyesp.docucraft.core.navigation.pane.sharingTheWindow
import com.bobbyesp.docucraft.core.navigation.rememberNavigator
import com.bobbyesp.docucraft.feature.backup.presentation.AutomaticBackupNotice
import com.bobbyesp.docucraft.feature.backup.presentation.backupSection
import com.bobbyesp.docucraft.feature.bin.presentation.binSection
import com.bobbyesp.docucraft.feature.documentactions.presentation.documentActionsSection
import com.bobbyesp.docucraft.feature.documentactions.presentation.selectionActionsSection
import com.bobbyesp.docucraft.feature.home.navigation.Home
import com.bobbyesp.docucraft.feature.home.presentation.homeSection
import com.bobbyesp.docucraft.feature.importing.presentation.importSection
import com.bobbyesp.docucraft.feature.organization.presentation.folders.foldersSection
import com.bobbyesp.docucraft.feature.organization.presentation.tags.tagsSection
import com.bobbyesp.docucraft.feature.pdfviewer.presentation.pdfViewerSection
import com.bobbyesp.docucraft.feature.scan.presentation.rememberScanLauncher
import com.bobbyesp.docucraft.feature.scan.presentation.scanReviewSection
import com.bobbyesp.docucraft.feature.search.presentation.documentSearchSection
import com.bobbyesp.docucraft.feature.settings.presentation.settingsSection
import com.bobbyesp.docucraft.library.ui.scan.ScanLauncher
import com.bobbyesp.docucraft.requests.LibraryEntryRequestNavigation
import com.bobbyesp.docucraft.requests.ScanRequestNavigation

/**
 * The app shell is one back stack, rendered by one `NavDisplay`, whose entries the feature sections
 * contribute. Back pops the stack, so an open document closes and the app is left only from Home.
 * See docs/navigation.md for the layouts.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun DocucraftApp(modifier: Modifier = Modifier) {
    val backStack = rememberNavBackStack(Home)
    val navigator = rememberNavigator(backStack)
    val overlayStrategy = rememberOverlaySceneStrategy<NavKey>()
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>()

    val sceneStrategies =
        remember(overlayStrategy, listDetailStrategy) {
            listOf(overlayStrategy, listDetailStrategy.sharingTheWindow())
        }

    val openDocumentId by remember { derivedStateOf { backStack.openDocumentId() } }

    val scanLauncher = rememberScanLauncher(navigator)
    ScanRequestNavigation(navigator)
    LibraryEntryRequestNavigation(navigator)
    AutomaticBackupNotice()

    DocucraftNavDisplay(
        backStack = backStack,
        navigator = navigator,
        sceneStrategies = sceneStrategies,
        modifier = modifier,
        entryProvider =
            entryProvider {
                docucraftSections(
                    navigator,
                    openDocumentId = openDocumentId,
                    scanLauncher = scanLauncher,
                )
            },
    )
}

/**
 * Every destination of the app's stack, from the features that own them. The store's screenshots
 * draw the app from this same list.
 *
 * @param openDocumentId The document showing in the detail pane, which the lists mark as selected.
 */
fun EntryProviderScope<NavKey>.docucraftSections(
    navigator: Navigator,
    openDocumentId: String?,
    scanLauncher: ScanLauncher = ScanLauncher(),
) {
    homeSection(navigator, scanLauncher, selectedDocumentId = openDocumentId)
    documentSearchSection(navigator, selectedDocumentId = openDocumentId)
    documentActionsSection(navigator)
    selectionActionsSection(navigator)
    foldersSection(navigator, scanLauncher, selectedDocumentId = openDocumentId)
    tagsSection(navigator)
    binSection(navigator)
    scanReviewSection(navigator)

    pdfViewerSection(navigator)

    settingsSection(navigator)
    backupSection(navigator)
    importSection(navigator)
}

/**
 * Returns the document in the detail pane, which the list marks as selected.
 *
 * This is the topmost viewer anywhere in the stack, because an overlay such as the actions sheet
 * floats over the viewer and leaves it on screen, so the list keeps the highlight of that document.
 */
internal fun List<NavKey>.openDocumentId(): String? =
    filterIsInstance<PdfViewer>().lastOrNull()?.documentUuid
