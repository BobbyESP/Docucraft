/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation.folders

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.Bin
import com.bobbyesp.docucraft.core.navigation.keys.DeleteFolder
import com.bobbyesp.docucraft.core.navigation.keys.DocumentActions
import com.bobbyesp.docucraft.core.navigation.keys.FolderActions
import com.bobbyesp.docucraft.core.navigation.keys.FolderContents
import com.bobbyesp.docucraft.core.navigation.keys.FolderEditor
import com.bobbyesp.docucraft.core.navigation.keys.ImportDocuments
import com.bobbyesp.docucraft.core.navigation.keys.MoveToFolder
import com.bobbyesp.docucraft.core.navigation.keys.PdfViewer
import com.bobbyesp.docucraft.core.navigation.overlay.LocalOverlayContext
import com.bobbyesp.docucraft.core.navigation.overlay.OverlayPreference
import com.bobbyesp.docucraft.core.navigation.overlay.OverlaySceneStrategy
import com.bobbyesp.docucraft.feature.organization.di.FolderRef
import com.bobbyesp.docucraft.feature.organization.presentation.OnTextEdited
import com.bobbyesp.docucraft.library.domain.model.FolderIcon
import com.bobbyesp.docucraft.library.domain.model.LabelColor
import com.bobbyesp.docucraft.library.domain.selection.SelectionPlace
import com.bobbyesp.docucraft.library.ui.organization.ShowMessages
import com.bobbyesp.docucraft.library.ui.pane.NoDocumentOpenPane
import com.bobbyesp.docucraft.library.ui.scan.ScanLauncher
import com.bobbyesp.docucraft.library.ui.selection.rememberDocumentSelection
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * A folder's contents, a list like Home that sits beside the open document on wide windows, and
 * everything done to a folder, which are overlays placed by [OverlaySceneStrategy].
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.foldersSection(
    navigator: Navigator,
    scanLauncher: ScanLauncher,
    selectedDocumentId: String?,
) {
    entry<FolderContents>(
        metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { NoDocumentOpenPane() })
    ) { key ->
        val viewModel: FolderContentsViewModel = koinViewModel {
            parametersOf(FolderRef(key.folderUuid))
        }

        FolderContentsScreen(
            viewModel = viewModel,
            scanLauncher = scanLauncher,
            selection =
                rememberDocumentSelection(
                    viewModel =
                        koinViewModel { parametersOf(SelectionPlace.Folder(key.folderUuid)) },
                    navigator = navigator,
                ),
            navigation =
                FolderContentsNavigation(
                    onBack = navigator::goBack,
                    onOpenDocument = { uuid ->
                        // Replaces the document beside the list, so back returns to the folder.
                        navigator.goBackWhile { it is PdfViewer }
                        navigator.goTo(PdfViewer(uuid))
                    },
                    onOpenDocumentActions = { uuid -> navigator.goTo(DocumentActions(uuid)) },
                    onOpenFolder = { uuid -> navigator.goTo(FolderContents(uuid)) },
                    onOpenFolderActions = { uuid -> navigator.goTo(FolderActions(uuid)) },
                    onCreateFolder = { navigator.goTo(FolderEditor(parentUuid = key.folderUuid)) },
                    onImport = { navigator.goTo(ImportDocuments(key.folderUuid)) },
                    onOpenBin = { navigator.goTo(Bin) },
                    onFolderGone = { navigator.removeDestination(key) },
                ),
            selectedDocumentId = selectedDocumentId,
        )
    }

    entry<FolderEditor>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel = folderViewModel(key, key.folderUuid, key.parentUuid, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()
        if (state.isLoading) return@entry
        val folder = state.folder

        // Held here because it is what has been typed, not what the folder is.
        // rememberSaveable keeps it across process death and a sheet becoming a dialog.
        val name = rememberTextFieldState(folder?.name.orEmpty())
        OnTextEdited(name) { viewModel.onSendIntent(FolderIntent.NameEdited) }
        var colorKey by rememberSaveable { mutableStateOf(folder?.color) }
        var iconKey by rememberSaveable { mutableStateOf(folder?.icon) }

        FolderEditorForm(
            isNew = state.isNew,
            name = name,
            color = LabelColor.of(colorKey),
            icon = FolderIcon.of(iconKey),
            nameError = state.nameError,
            onColorChange = { colorKey = it?.key },
            onIconChange = { iconKey = it.key },
            onDismiss = navigator::goBack,
            onConfirm = {
                viewModel.onSendIntent(
                    FolderIntent.Save(
                        name.text.toString(),
                        LabelColor.of(colorKey),
                        FolderIcon.of(iconKey),
                    )
                )
            },
        )
    }

    entry<FolderActions>(metadata = OverlaySceneStrategy.overlay(OverlayPreference.AlwaysSheet)) {
        key ->
        val viewModel = folderViewModel(key, key.folderUuid, parentUuid = null, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val folder = state.folder ?: return@entry

        FolderActionsContent(
            folder = folder,
            onEdit = { navigator.goTo(FolderEditor(folderUuid = folder.uuid)) },
            onSetPinned = { viewModel.onSendIntent(FolderIntent.SetPinned(it)) },
            onMove = { navigator.goTo(MoveToFolder(folderUuid = folder.uuid)) },
            onDelete = { navigator.goTo(DeleteFolder(folder.uuid)) },
            stacked = LocalOverlayContext.current.hasRoomToStack,
        )
    }

    entry<DeleteFolder>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel = folderViewModel(key, key.folderUuid, parentUuid = null, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val folder = state.folder ?: return@entry

        // A choice made each time and not a property of the folder, because it sends the
        // documents to the bin.
        var withContents by rememberSaveable { mutableStateOf(false) }

        DeleteFolderForm(
            folder = folder,
            withContents = withContents,
            onWithContentsChange = { withContents = it },
            onDismiss = navigator::goBack,
            onConfirm = { viewModel.onSendIntent(FolderIntent.ConfirmDelete(withContents)) },
        )
    }

    entry<MoveToFolder>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel: MoveToFolderViewModel = koinViewModel { parametersOf(key) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val currentNavigator by rememberUpdatedState(navigator)

        // The selection does not outlive the process, and this destination does.
        if (state.isNothingToMove) {
            LaunchedEffect(Unit) { navigator.removeDestination(key) }
            return@entry
        }

        ShowMessages(viewModel.defaultEvents)
        LaunchedEffect(viewModel) {
            viewModel.effects.collectLatest { effect ->
                when (effect) {
                    // The move is done, so the picker closes with the actions it came from.
                    MoveToFolderEffect.Close ->
                        currentNavigator.goBackWhile {
                            it == key || it is FolderActions || it is DocumentActions
                        }
                }
            }
        }

        MoveToFolderForm(
            state = state,
            onBrowse = { viewModel.onSendIntent(MoveToFolderIntent.Browse(it)) },
            onCreateFolder = {
                navigator.goTo(FolderEditor(parentUuid = state.location?.uuid))
            },
            onDismiss = navigator::goBack,
            onConfirm = { viewModel.onSendIntent(MoveToFolderIntent.MoveHere) },
        )
    }
}

/** One ViewModel per navigation entry, so each overlay is cleared when it is popped. */
@Composable
private fun folderViewModel(
    entry: NavKey,
    folderUuid: String?,
    parentUuid: String?,
    navigator: Navigator,
): FolderViewModel {
    val viewModel: FolderViewModel = koinViewModel {
        parametersOf(FolderRef(folderUuid), FolderRef(parentUuid))
    }
    val currentNavigator by rememberUpdatedState(navigator)

    ShowMessages(viewModel.defaultEvents)
    LaunchedEffect(viewModel) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                // Removes this overlay rather than whatever is on top of the stack.
                FolderEffect.Close -> currentNavigator.removeDestination(entry)

                // The folder is gone, so every overlay on it closes. Its own screen, if open
                // underneath, closes itself the same way.
                FolderEffect.CloseAll -> currentNavigator.goBackWhile { it.isFolderOverlay }
            }
        }
    }

    return viewModel
}

private val NavKey.isFolderOverlay: Boolean
    get() =
        this is FolderActions ||
            this is FolderEditor ||
            this is DeleteFolder ||
            this is MoveToFolder
