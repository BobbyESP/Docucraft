/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.search.presentation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.ScreenPlaceholderCard
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.core.designsystem.theme.blurHalo
import com.bobbyesp.docucraft.core.designsystem.theme.frosted
import com.bobbyesp.docucraft.core.designsystem.util.animateItemWith
import com.bobbyesp.docucraft.core.navigation.motion.isDestinationSettled
import com.bobbyesp.docucraft.core.navigation.motion.sharedBoundsAcrossDestinations
import com.bobbyesp.docucraft.feature.search.R
import com.bobbyesp.docucraft.library.domain.usecase.SearchResult
import com.bobbyesp.docucraft.library.ui.card.ScannedDocumentListItem
import com.bobbyesp.docucraft.library.ui.preview.DocumentPreviewData
import com.bobbyesp.docucraft.library.ui.search.SearchBarElement
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.koin.androidx.compose.koinViewModel

@Composable
fun DocumentSearchScreen(
    onBack: () -> Unit,
    onOpenDocument: (uuid: String, query: String) -> Unit,
    onOpenDocumentActions: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectedDocumentId: String? = null,
    viewModel: DocumentSearchViewModel = koinViewModel(),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()

    DocumentSearchContent(
        uiState = uiState,
        onQueryChange = { viewModel.onSendIntent(DocumentSearchIntent.UpdateQuery(it)) },
        onClearQuery = { viewModel.onSendIntent(DocumentSearchIntent.ClearQuery) },
        onBack = onBack,
        onOpenDocument = onOpenDocument,
        onOpenDocumentActions = onOpenDocumentActions,
        modifier = modifier,
        selectedDocumentId = selectedDocumentId,
    )
}

/**
 * Results above and the field at the bottom, where Home's button was, so the thumb that opened
 * search types without reaching.
 *
 * The field floats frosted over the results, which scroll beneath it with its height as padding.
 */
@Composable
fun DocumentSearchContent(
    uiState: DocumentSearchUiState,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onBack: () -> Unit,
    onOpenDocument: (uuid: String, query: String) -> Unit,
    onOpenDocumentActions: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectedDocumentId: String? = null,
) {
    val motionScheme = MaterialTheme.motionScheme
    val density = LocalDensity.current
    val hazeState = rememberHazeState()

    // The field's height with the keyboard and margins, which the results must clear.
    var fieldHeight by remember { mutableStateOf(0.dp) }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    )
        ) {
            AnimatedContent(
                targetState =
                    when {
                        uiState.query.isBlank() -> SearchPage.Hint
                        uiState.hasNoMatches -> SearchPage.NoMatches
                        else -> SearchPage.Results
                    },
                modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                transitionSpec = {
                    fadeIn(motionScheme.defaultEffectsSpec()) togetherWith
                        fadeOut(motionScheme.fastEffectsSpec())
                },
                label = "SearchPage",
            ) { page ->
                when (page) {
                    SearchPage.Hint -> SearchHint(Modifier.padding(bottom = fieldHeight))
                    SearchPage.NoMatches ->
                        Box(
                            modifier = Modifier.fillMaxSize().padding(bottom = fieldHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            ScreenPlaceholderCard(
                                modifier = Modifier.padding(24.dp),
                                title = stringResource(R.string.doc_no_matches),
                                description =
                                    stringResource(R.string.doc_no_matches_desc, uiState.query),
                                icon = Icons.Rounded.SearchOff,
                            )
                        }

                    SearchPage.Results ->
                        SearchResults(
                            results = uiState.results,
                            notFoundUuids = uiState.notFoundUuids,
                            selectedDocumentId = selectedDocumentId,
                            onOpenDocument = { uuid -> onOpenDocument(uuid, uiState.query) },
                            onOpenDocumentActions = onOpenDocumentActions,
                            bottomClearance = fieldHeight,
                        )
                }
            }

            SearchField(
                initialQuery = uiState.query,
                onQueryChange = onQueryChange,
                onClearQuery = onClearQuery,
                onBack = onBack,
                hazeState = hazeState,
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .onSizeChanged { fieldHeight = with(density) { it.height.toDp() } }
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                        .padding(16.dp),
            )
        }
    }
}

private enum class SearchPage {
    Hint,
    NoMatches,
    Results,
}

/**
 * The field owns the text while it is typed and reports each change, because the query is searched
 * and saved by the ViewModel.
 *
 * @param initialQuery the query the field starts with, which the ViewModel restores
 */
@Composable
private fun SearchField(
    initialQuery: String,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onBack: () -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val motionScheme = MaterialTheme.motionScheme
    val field = rememberTextFieldState(initialQuery)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { currentOnQueryChange(it) }
    }
    // The frost is the container, so the field's own stays clear to avoid covering it.
    val containerColor = Color.Transparent

    // Focuses once the bar has landed, because both at once makes the field chase its target. It
    // does so only the first time, since coming back from a document is not asking to type.
    val settled = isDestinationSettled()
    var hasFocusedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settled) {
        if (settled && !hasFocusedOnce) {
            focusRequester.requestFocus()
            hasFocusedOnce = true
        }
    }

    TextField(
        state = field,
        modifier =
            modifier
                .fillMaxWidth()
                // Outside the shared bounds, so the halo stays with this screen while the field
                // flies back to Home instead of being cut to the field's shape.
                .blurHalo(state = hazeState, shape = SearchBarElement.Shape)
                .sharedBoundsAcrossDestinations(SearchBarElement.KEY, SearchBarElement.Shape)
                .frosted(
                    state = hazeState,
                    style = SearchBarElement.frostedStyle(),
                    shape = SearchBarElement.Shape,
                )
                .focusRequester(focusRequester),
        placeholder = {
            Text(
                text = stringResource(DesignsystemR.string.search_documents),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(DesignsystemR.string.back),
                )
            }
        },
        trailingIcon = {
            AnimatedVisibility(
                visible = field.text.isNotEmpty(),
                enter =
                    fadeIn(motionScheme.fastEffectsSpec()) +
                        scaleIn(motionScheme.fastSpatialSpec()),
                exit =
                    fadeOut(motionScheme.fastEffectsSpec()) +
                        scaleOut(motionScheme.fastSpatialSpec()),
            ) {
                IconButton(
                    onClick = {
                        field.clearText()
                        // Without waiting for the field's report, so the results go with the text.
                        onClearQuery()
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Clear,
                        contentDescription = stringResource(R.string.clear_search),
                    )
                }
            }
        },
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = KeyboardActionHandler { focusManager.clearFocus() },
        shape = SearchBarElement.Shape,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = containerColor,
                unfocusedContainerColor = containerColor,
                disabledContainerColor = containerColor,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
    )
}

@Composable
private fun SearchResults(
    results: List<SearchResult>,
    notFoundUuids: Set<String>,
    selectedDocumentId: String?,
    onOpenDocument: (String) -> Unit,
    onOpenDocumentActions: (String) -> Unit,
    bottomClearance: Dp,
) {
    val motionScheme = MaterialTheme.motionScheme
    val statusBar = WindowInsets.statusBars.asPaddingValues()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = 16.dp,
                top = statusBar.calculateTopPadding() + 16.dp,
                end = 16.dp,
                bottom = bottomClearance,
            ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(
            items = results,
            key = { _, result -> result.document.uuid },
            contentType = { _, _ -> "document" },
        ) { index, result ->
            val document = result.document
            ScannedDocumentListItem(
                modifier = Modifier.fillMaxWidth().then(animateItemWith(motionScheme)),
                pdf = document,
                passage = result.passage,
                shapes =
                    DocucraftShapeDefaults.segmentedListItemShapes(
                        index = index,
                        count = results.size,
                    ),
                selected = document.uuid == selectedDocumentId,
                fileMissing = document.uuid in notFoundUuids,
                onItemClick = onOpenDocument,
                onItemLongClick = { onOpenDocumentActions(document.uuid) },
            )
        }
    }
}

@Composable
private fun SearchHint(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.search_hint_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.search_hint_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@PreviewLightDark
@Composable
private fun DocumentSearchResultsPreview() {
    DocucraftTheme {
        DocumentSearchContent(
            uiState =
                DocumentSearchUiState(
                    query = "doc",
                    results =
                        DocumentPreviewData.documents.map { SearchResult(it, passage = null) },
                    resultsFor = "doc",
                ),
            onQueryChange = {},
            onClearQuery = {},
            onBack = {},
            onOpenDocument = { _, _ -> },
            onOpenDocumentActions = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun DocumentSearchHintPreview() {
    DocucraftTheme {
        DocumentSearchContent(
            uiState = DocumentSearchUiState(),
            onQueryChange = {},
            onClearQuery = {},
            onBack = {},
            onOpenDocument = { _, _ -> },
            onOpenDocumentActions = {},
        )
    }
}
