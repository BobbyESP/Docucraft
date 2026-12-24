/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
@file:OptIn(ExperimentalMaterial3Api::class)

package com.bobbyesp.docucraft.library.ui.selection

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.FrostedFloatingToolbar
import com.bobbyesp.docucraft.core.designsystem.components.TooltipIconButton
import com.bobbyesp.docucraft.core.designsystem.components.WithTooltip
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.DeleteSelection
import com.bobbyesp.docucraft.core.navigation.keys.MoveToFolder
import com.bobbyesp.docucraft.core.navigation.keys.SelectionTags
import com.bobbyesp.docucraft.library.ui.R
import com.bobbyesp.docucraft.library.ui.organization.ShowMessages
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState

/**
 * The selection of a list, as the list's screen draws it.
 *
 * @property onMove Opens the choice of a folder for what is selected. [onEditTags] and [onDelete]
 *   open theirs the same way.
 */
@Immutable
data class DocumentSelectionUi(
    val state: SelectionUiState = SelectionUiState(),
    val onIntent: (SelectionIntent) -> Unit = {},
    val onMove: () -> Unit = {},
    val onEditTags: () -> Unit = {},
    val onDelete: () -> Unit = {},
) {
    val isActive: Boolean
        get() = state.selected.isNotEmpty()

    val count: Int
        get() = state.selected.size
}

/** Follows the selection of [viewModel]'s list. While there is one, going back ends it. */
@Composable
fun rememberDocumentSelection(
    viewModel: SelectionViewModel,
    navigator: Navigator,
): DocumentSelectionUi {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ShowMessages(viewModel.defaultEvents)
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = state.selected.isNotEmpty(),
        onBackCompleted = { viewModel.onSendIntent(SelectionIntent.Clear) },
    )

    return DocumentSelectionUi(
        state = state,
        onIntent = viewModel::onSendIntent,
        onMove = { navigator.goTo(MoveToFolder(isSelection = true)) },
        onEditTags = { navigator.goTo(SelectionTags) },
        onDelete = { navigator.goTo(DeleteSelection) },
    )
}

/** Ends the selection, in the app bar's place for going back. */
@Composable
fun SelectionCloseButton(selection: DocumentSelectionUi) {
    TooltipIconButton(
        icon = Icons.Rounded.Close,
        label = stringResource(R.string.selection_close),
        onClick = { selection.onIntent(SelectionIntent.Clear) },
    )
}

/** Selects every document of the list, or none once they all are. */
@Composable
fun SelectAllButton(selection: DocumentSelectionUi, documentUuids: () -> List<String>, total: Int) {
    val isAllSelected = selection.count >= total
    TooltipIconButton(
        icon = if (isAllSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
        label =
            stringResource(
                if (isAllSelected) DesignsystemR.string.select_none
                else DesignsystemR.string.select_all
            ),
        onClick = {
            selection.onIntent(
                if (isAllSelected) SelectionIntent.Clear
                else SelectionIntent.SelectAll(documentUuids())
            )
        },
    )
}

/** What can be done to the documents selected, over the list and only while there are some. */
@Composable
fun SelectionToolbar(
    selection: DocumentSelectionUi,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val motionScheme = MaterialTheme.motionScheme

    AnimatedVisibility(
        visible = selection.isActive,
        modifier = modifier,
        enter =
            fadeIn(motionScheme.defaultEffectsSpec()) +
                slideInVertically(motionScheme.defaultSpatialSpec()) { it / 2 },
        exit =
            fadeOut(motionScheme.fastEffectsSpec()) +
                slideOutVertically(motionScheme.fastSpatialSpec()) { it / 2 },
    ) {
        FrostedFloatingToolbar(hazeState = hazeState) {
            TooltipIconButton(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                label = stringResource(DesignsystemR.string.move),
                onClick = selection.onMove,
                tooltipPosition = TooltipAnchorPosition.Above,
            )
            TooltipIconButton(
                icon = Icons.AutoMirrored.Rounded.Label,
                label = stringResource(DesignsystemR.string.tags),
                onClick = selection.onEditTags,
                tooltipPosition = TooltipAnchorPosition.Above,
            )
            FavoriteButton(
                isFavorite = selection.state.areAllFavorites,
                onToggle = { selection.onIntent(SelectionIntent.ToggleFavorite) },
            )
            TooltipIconButton(
                icon = Icons.Rounded.Share,
                label = stringResource(DesignsystemR.string.share),
                onClick = { selection.onIntent(SelectionIntent.Share) },
                tooltipPosition = TooltipAnchorPosition.Above,
            )
            TooltipIconButton(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(DesignsystemR.string.delete),
                onClick = selection.onDelete,
                tooltipPosition = TooltipAnchorPosition.Above,
            )
        }
    }
}

@Composable
private fun FavoriteButton(isFavorite: Boolean, onToggle: () -> Unit) {
    val label = stringResource(DesignsystemR.string.favorite)
    WithTooltip(label = label, position = TooltipAnchorPosition.Above) {
        IconToggleButton(
            checked = isFavorite,
            onCheckedChange = { onToggle() },
            // The toolbar's own color, as the buttons beside it have.
            colors =
                IconButtonDefaults.iconToggleButtonColors(
                    contentColor = LocalContentColor.current,
                    checkedContentColor = LocalContentColor.current,
                ),
            shapes = IconButtonDefaults.toggleableShapes(),
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                contentDescription = label,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun SelectionToolbarPreview() {
    DocucraftTheme {
        SelectionToolbar(
            selection = DocumentSelectionUi(SelectionUiState(selected = setOf("a"))),
            hazeState = rememberHazeState(),
        )
    }
}
