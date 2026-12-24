/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.documentactions.presentation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.domain.notifications.InAppNotification
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.DeleteDocument
import com.bobbyesp.docucraft.core.navigation.keys.DeleteSelection
import com.bobbyesp.docucraft.core.navigation.keys.DocumentActions
import com.bobbyesp.docucraft.core.navigation.keys.DocumentTags
import com.bobbyesp.docucraft.core.navigation.keys.EditDocument
import com.bobbyesp.docucraft.core.navigation.keys.MoveToFolder
import com.bobbyesp.docucraft.core.navigation.keys.ReviewScan
import com.bobbyesp.docucraft.core.navigation.overlay.LocalOverlayContext
import com.bobbyesp.docucraft.core.navigation.overlay.OverlayForm
import com.bobbyesp.docucraft.core.navigation.overlay.OverlayPreference
import com.bobbyesp.docucraft.core.navigation.overlay.OverlayPresentation
import com.bobbyesp.docucraft.core.navigation.overlay.OverlaySceneStrategy
import com.bobbyesp.docucraft.core.ui.common.LocalNotificationsService
import com.bobbyesp.docucraft.core.ui.events.UiEvent
import com.bobbyesp.docucraft.feature.documentactions.R
import com.bobbyesp.docucraft.feature.documentactions.presentation.dialogs.DeleteDocumentDialog
import com.bobbyesp.docucraft.feature.documentactions.presentation.dialogs.DeleteDocumentSheet
import com.bobbyesp.docucraft.feature.documentactions.presentation.dialogs.EditDocumentDetailsDialog
import com.bobbyesp.docucraft.feature.documentactions.presentation.dialogs.EditDocumentDetailsSheet
import com.bobbyesp.docucraft.library.domain.usecase.BinRetention
import com.bobbyesp.docucraft.library.ui.details.EditDocumentUiState
import com.bobbyesp.docucraft.library.ui.organization.ShowMessages
import com.bobbyesp.docucraft.library.ui.sheet.DocumentActionsContent
import com.bobbyesp.docucraft.library.ui.sheet.LinkedDocumentActionsContent
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The grid of actions on one document, and editing and deleting from it, as overlay destinations.
 *
 * [OverlaySceneStrategy] chooses between a sheet and a dialog. The actions grid always asks for a
 * sheet because a row of choices reads as a sheet at any size.
 */
fun EntryProviderScope<NavKey>.documentActionsSection(navigator: Navigator) {
    entry<DocumentActions>(
        metadata = OverlaySceneStrategy.overlay(OverlayPreference.AlwaysSheet)
    ) { key ->
        val viewModel = documentActionsViewModel(key, key.documentUuid, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()

        state.linked?.let { linked ->
            LinkedDocumentActionsContent(
                document = linked,
                onRemove = { viewModel.onSendIntent(DocumentActionsIntent.RemoveFromRecents) },
                stacked = LocalOverlayContext.current.hasRoomToStack,
            )
            return@entry
        }
        val document = state.document ?: return@entry

        DocumentActionsContent(
            scannedDocument = document,
            onSave = { viewModel.onSendIntent(DocumentActionsIntent.Export) },
            onShare = { viewModel.onSendIntent(DocumentActionsIntent.Share) },
            onDelete = { navigator.goTo(DeleteDocument(key.documentUuid)) },
            onModifyFields = { navigator.goTo(EditDocument(key.documentUuid)) },
            onTextRecognitionChange = { enabled ->
                viewModel.onSendIntent(DocumentActionsIntent.SetTextRecognition(enabled))
            },
            onFavoriteChange = { favorite ->
                viewModel.onSendIntent(DocumentActionsIntent.SetFavorite(favorite))
            },
            onMove = { navigator.goTo(MoveToFolder(documentUuid = key.documentUuid)) },
            onEditTags = { navigator.goTo(DocumentTags(key.documentUuid)) },
            stacked = LocalOverlayContext.current.hasRoomToStack,
        )
    }

    entry<EditDocument>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel = documentActionsViewModel(key, key.documentUuid, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val document = state.document ?: return@entry

        // Held here because it is what has been typed, not what the document is.
        // rememberSaveable keeps it across process death and a sheet becoming a dialog mid-edit.
        var title by rememberSaveable(key.documentUuid) { mutableStateOf(document.title.orEmpty()) }
        var description by
            rememberSaveable(key.documentUuid) { mutableStateOf(document.description.orEmpty()) }

        val form = EditDocumentUiState.of(title, description)
        val confirm = {
            viewModel.onSendIntent(DocumentActionsIntent.ConfirmEdit(title, description))
        }

        when (LocalOverlayContext.current.presentation) {
            OverlayPresentation.Sheet ->
                EditDocumentDetailsSheet(
                    state = form,
                    onTitleChange = { title = it },
                    onDescriptionChange = { description = it },
                    onPopDialog = navigator::goBack,
                    onConfirmEdit = confirm,
                )

            OverlayPresentation.Dialog ->
                EditDocumentDetailsDialog(
                    state = form,
                    onTitleChange = { title = it },
                    onDescriptionChange = { description = it },
                    onDismiss = navigator::goBack,
                    onConfirmEdit = confirm,
                    modifier = Modifier.widthIn(max = DialogMaxWidth),
                )
        }
    }

    entry<DeleteDocument>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel = documentActionsViewModel(key, key.documentUuid, navigator)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val document = state.document ?: return@entry

        val confirm = { viewModel.onSendIntent(DocumentActionsIntent.ConfirmDelete) }

        when (LocalOverlayContext.current.presentation) {
            OverlayPresentation.Sheet ->
                DeleteDocumentSheet(
                    document = document,
                    onDismiss = navigator::goBack,
                    onConfirm = confirm,
                )

            OverlayPresentation.Dialog ->
                DeleteDocumentDialog(
                    scannedDocument = document,
                    onDismiss = navigator::goBack,
                    onConfirm = confirm,
                    modifier = Modifier.widthIn(max = DialogMaxWidth),
                )
        }
    }
}

/** Confirming that the documents selected in a list go to the bin. */
fun EntryProviderScope<NavKey>.selectionActionsSection(navigator: Navigator) {
    entry<DeleteSelection>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel: DeleteSelectionViewModel = koinViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()

        ShowMessages(viewModel.defaultEvents)
        // The selection does not outlive the process, and this destination does.
        if (state.documentCount == 0) {
            LaunchedEffect(Unit) { navigator.removeDestination(key) }
            return@entry
        }
        val currentNavigator by rememberUpdatedState(navigator)
        LaunchedEffect(viewModel) {
            viewModel.effects.collectLatest { currentNavigator.removeDestination(key) }
        }

        OverlayForm(
            title = stringResource(R.string.move_to_bin),
            icon = Icons.Rounded.DeleteOutline,
            onDismiss = navigator::goBack,
            description = stringResource(R.string.doc_bin_note, BinRetention.DAYS),
            confirmText = stringResource(R.string.move_to_bin),
            onConfirm = { viewModel.onSendIntent(ConfirmDeleteSelection) },
            destructive = true,
        ) {
            Text(
                text = stringResource(R.string.selection_bin_confirmation, state.documentCount),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** One ViewModel per navigation entry, so each overlay is cleared when it is popped. */
@Composable
private fun documentActionsViewModel(
    entry: NavKey,
    documentUuid: String,
    navigator: Navigator,
): DocumentActionsViewModel {
    val viewModel: DocumentActionsViewModel =
        koinViewModel(key = documentUuid) { parametersOf(documentUuid) }

    HandleDocumentActionsEffects(viewModel, navigator, entry)

    return viewModel
}

@Composable
private fun HandleDocumentActionsEffects(
    viewModel: DocumentActionsViewModel,
    navigator: Navigator,
    entry: NavKey,
) {
    val currentNavigator by rememberUpdatedState(navigator)
    val notifications = LocalNotificationsService.current

    LaunchedEffect(viewModel) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                // Removes this overlay rather than the top of the stack, which `goBack` cannot tell
                // apart while another destination is opening.
                DocumentActionsEffect.Close -> currentNavigator.removeDestination(entry)

                // The document is gone, so the delete confirmation and the actions grid beneath it
                // close with it.
                DocumentActionsEffect.CloseAll ->
                    currentNavigator.goBackWhile { it.isDocumentOverlay }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.defaultEvents.collectLatest { event ->
            when (event) {
                is UiEvent.ShowMessage ->
                    notifications.show(
                        InAppNotification(message = event.message, type = event.type)
                    )
            }
        }
    }
}

private val NavKey.isDocumentOverlay: Boolean
    get() =
        this is DocumentActions ||
            this is EditDocument ||
            this is DeleteDocument ||
            this is DocumentTags ||
            this is ReviewScan ||
            (this is MoveToFolder && documentUuid != null)

private val DialogMaxWidth = 560.dp
