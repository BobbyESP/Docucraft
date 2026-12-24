/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.presentation.folders

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.FrostedLargeTopAppBar
import com.bobbyesp.docucraft.core.designsystem.components.ScreenPlaceholderCard
import com.bobbyesp.docucraft.core.designsystem.components.SectionHeader
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.core.designsystem.theme.blurHalo
import com.bobbyesp.docucraft.core.designsystem.util.animateItemWith
import com.bobbyesp.docucraft.core.designsystem.util.contentRevealTransform
import com.bobbyesp.docucraft.feature.organization.R
import com.bobbyesp.docucraft.library.domain.model.Folder
import com.bobbyesp.docucraft.library.domain.model.LabelColor
import com.bobbyesp.docucraft.library.ui.R as LibraryR
import com.bobbyesp.docucraft.library.ui.card.ScannedDocumentListItem
import com.bobbyesp.docucraft.library.ui.list.HaloFabElevation
import com.bobbyesp.docucraft.library.ui.list.SortMenu
import com.bobbyesp.docucraft.library.ui.list.rememberFabExpansionState
import com.bobbyesp.docucraft.library.ui.list.showFloatingActions
import com.bobbyesp.docucraft.library.ui.organization.FolderListItem
import com.bobbyesp.docucraft.library.ui.organization.LabelColorTheme
import com.bobbyesp.docucraft.library.ui.preview.DocumentPreviewData
import com.bobbyesp.docucraft.library.ui.scan.ScanButton
import com.bobbyesp.docucraft.library.ui.scan.ScanLauncher
import com.bobbyesp.docucraft.library.ui.selection.DocumentSelectionUi
import com.bobbyesp.docucraft.library.ui.selection.SelectAllButton
import com.bobbyesp.docucraft.library.ui.selection.SelectionCloseButton
import com.bobbyesp.docucraft.library.ui.selection.SelectionIntent
import com.bobbyesp.docucraft.library.ui.selection.SelectionToolbar
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.flow.collectLatest

/** Where a folder's screen sends the user. It is navigation, so none of it is an intent. */
data class FolderContentsNavigation(
    val onBack: () -> Unit = {},
    val onOpenDocument: (String) -> Unit = {},
    val onOpenDocumentActions: (String) -> Unit = {},
    val onOpenFolder: (String) -> Unit = {},
    val onOpenFolderActions: (String) -> Unit = {},
    val onCreateFolder: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onOpenBin: () -> Unit = {},
    val onFolderGone: () -> Unit = {},
)

@Composable
fun FolderContentsScreen(
    viewModel: FolderContentsViewModel,
    navigation: FolderContentsNavigation,
    modifier: Modifier = Modifier,
    selection: DocumentSelectionUi = DocumentSelectionUi(),
    scanLauncher: ScanLauncher = ScanLauncher(),
    selectedDocumentId: String? = null,
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val onFolderGone by rememberUpdatedState(navigation.onFolderGone)

    LaunchedEffect(viewModel) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                FolderContentsEffect.Close -> onFolderGone()
            }
        }
    }

    // The root, a folder without a color and a folder still being read use the app's color.
    LabelColorTheme(color = LabelColor.of(uiState.folder?.color)) {
        FolderContentsContent(
            uiState = uiState,
            onAction = viewModel::onSendIntent,
            navigation = navigation,
            modifier = modifier,
            selection = selection,
            scanLauncher = scanLauncher,
            selectedDocumentId = selectedDocumentId,
        )
    }
}

private enum class FolderPage {
    Loading,
    Empty,
    Contents,
}

/** Room for the last item to scroll clear of the floating button. */
private val FabClearance = 88.dp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FolderContentsContent(
    uiState: FolderContentsUiState,
    onAction: (FolderContentsIntent) -> Unit,
    navigation: FolderContentsNavigation,
    modifier: Modifier = Modifier,
    selection: DocumentSelectionUi = DocumentSelectionUi(),
    scanLauncher: ScanLauncher = ScanLauncher(),
    selectedDocumentId: String? = null,
) {
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val motionScheme = MaterialTheme.motionScheme
    val layoutDirection = LocalLayoutDirection.current
    val hazeState = rememberHazeState()
    val folder = uiState.folder

    val page =
        when {
            uiState.isLoading -> FolderPage.Loading
            uiState.isEmpty -> FolderPage.Empty
            else -> FolderPage.Contents
        }

    val fabExpansion = rememberFabExpansionState(listState)
    val onScan = { scanLauncher.onScan(folder?.uuid) }

    Scaffold(
        modifier =
            modifier
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .nestedScroll(fabExpansion.nestedScrollConnection),
        topBar = {
            FrostedLargeTopAppBar(
                title =
                    if (selection.isActive)
                        stringResource(LibraryR.string.selected, selection.count)
                    else folder?.name ?: stringResource(DesignsystemR.string.folders),
                // Where the folder is, which its name alone does not say two levels down.
                subtitle =
                    uiState.path
                        .dropLast(1)
                        .takeIf { it.isNotEmpty() }
                        ?.joinToString(separator = PathSeparator) { it.name },
                isContentScrolled = listState.canScrollBackward,
                scrollBehavior = scrollBehavior,
                hazeState = hazeState,
                navigationIcon = {
                    if (selection.isActive) {
                        SelectionCloseButton(selection)
                        return@FrostedLargeTopAppBar
                    }
                    IconButton(onClick = navigation.onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(DesignsystemR.string.back),
                        )
                    }
                },
                actions = {
                    if (selection.isActive) {
                        SelectAllButton(
                            selection = selection,
                            documentUuids = { uiState.documents.map { it.uuid } },
                            total = uiState.documents.size,
                        )
                        return@FrostedLargeTopAppBar
                    }
                    // A folder's empty state offers both by name.
                    if (uiState.isRoot || page == FolderPage.Contents) {
                        IconButton(
                            onClick = navigation.onImport,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileOpen,
                                contentDescription =
                                    stringResource(DesignsystemR.string.import_pdfs),
                            )
                        }
                        // The root is where folders are made, so there it floats over the list.
                        if (!uiState.isRoot && uiState.canCreateFolder) {
                            IconButton(
                                onClick = navigation.onCreateFolder,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription =
                                        stringResource(DesignsystemR.string.folder_new),
                                )
                            }
                        }
                    }
                    // The bin belongs to the library, so it is reached from the root only.
                    if (uiState.isRoot) {
                        IconButton(
                            onClick = navigation.onOpenBin,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(DesignsystemR.string.bin),
                            )
                        }
                    }
                    if (folder != null) {
                        FilledTonalIconToggleButton(
                            checked = folder.isPinned,
                            onCheckedChange = { onAction(FolderContentsIntent.TogglePinned) },
                            shapes = IconButtonDefaults.toggleableShapes(),
                        ) {
                            Icon(
                                imageVector =
                                    if (folder.isPinned) Icons.Rounded.PushPin
                                    else Icons.Outlined.PushPin,
                                contentDescription =
                                    stringResource(
                                        if (folder.isPinned) R.string.folder_unpin
                                        else R.string.folder_pin
                                    ),
                            )
                        }
                        IconButton(
                            onClick = { navigation.onOpenFolderActions(folder.uuid) },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription =
                                    stringResource(DesignsystemR.string.more_options),
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            // The empty state carries its own button.
            val visible = page == FolderPage.Contents && !selection.isActive
            val floating = Modifier.floatOverList(visible = visible, hazeState = hazeState)
            if (uiState.isRoot) {
                NewFolderButton(
                    expanded = fabExpansion.isExpanded,
                    onClick = navigation.onCreateFolder,
                    modifier = floating,
                )
            } else {
                ScanButton(
                    isScanning = scanLauncher.isScanning,
                    expanded = fabExpansion.isExpanded,
                    onScan = onScan,
                    modifier = floating,
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                targetState = page,
                transitionSpec = { motionScheme.contentRevealTransform() },
                label = "FolderPage",
            ) { targetPage ->
                val centered = Modifier.fillMaxSize().padding(padding)
                when (targetPage) {
                    FolderPage.Loading ->
                        Box(modifier = centered, contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }

                    FolderPage.Empty ->
                        Box(
                            // Taller than a phone held sideways.
                            modifier =
                                Modifier.fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(padding),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (uiState.isRoot) {
                                NoFolders(onCreateFolder = navigation.onCreateFolder)
                            } else {
                                EmptyFolder(
                                    onScan = onScan,
                                    onImport = navigation.onImport,
                                    onCreateFolder =
                                        navigation.onCreateFolder.takeIf {
                                            uiState.canCreateFolder
                                        },
                                )
                            }
                        }

                    FolderPage.Contents ->
                        FolderContentsList(
                            uiState = uiState,
                            onAction = onAction,
                            navigation = navigation,
                            selection = selection,
                            listState = listState,
                            selectedDocumentId = selectedDocumentId,
                            contentPadding =
                                PaddingValues(
                                    start = padding.calculateStartPadding(layoutDirection),
                                    top = padding.calculateTopPadding() + 8.dp,
                                    end = padding.calculateEndPadding(layoutDirection),
                                    bottom = padding.calculateBottomPadding() + FabClearance,
                                ),
                            hazeState = hazeState,
                        )
                }
            }
            SelectionToolbar(
                selection = selection,
                hazeState = hazeState,
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .padding(
                            start = padding.calculateStartPadding(layoutDirection),
                            end = padding.calculateEndPadding(layoutDirection),
                            bottom = padding.calculateBottomPadding() + 16.dp,
                        ),
            )
        }
    }
}

private const val PathSeparator = "  ›  "

@Composable
private fun FolderContentsList(
    uiState: FolderContentsUiState,
    onAction: (FolderContentsIntent) -> Unit,
    navigation: FolderContentsNavigation,
    selection: DocumentSelectionUi,
    listState: LazyListState,
    selectedDocumentId: String?,
    contentPadding: PaddingValues,
    hazeState: HazeState,
) {
    val motionScheme = MaterialTheme.motionScheme
    val subfolders = uiState.subfolders
    val documents = uiState.documents

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        if (subfolders.isNotEmpty()) {
            // The root's own title already names its folders.
            if (!uiState.isRoot) {
                item(key = "folders-header", contentType = "section-header") {
                    SectionHeader(title = stringResource(DesignsystemR.string.folders))
                }
            }
            itemsIndexed(
                items = subfolders,
                key = { _, folder -> "folder-${folder.uuid}" },
                contentType = { _, _ -> "folder" },
            ) { index, folder ->
                FolderListItem(
                    folder = folder,
                    onClick = { navigation.onOpenFolder(folder.uuid) },
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .then(animateItemWith(motionScheme)),
                    shapes =
                        DocucraftShapeDefaults.segmentedListItemShapes(
                            index = index,
                            count = subfolders.size,
                        ),
                    onOpenActions = { navigation.onOpenFolderActions(folder.uuid) },
                )
            }
        }

        if (documents.isNotEmpty()) {
            item(key = "documents-header", contentType = "section-header") {
                SectionHeader(
                    title =
                        stringResource(
                            if (uiState.isRoot) R.string.documents_without_folder
                            else DesignsystemR.string.documents
                        ),
                    modifier = Modifier.padding(top = if (subfolders.isEmpty()) 0.dp else 16.dp),
                    trailing = {
                        SortMenu(
                            currentSortOption = uiState.sort,
                            onSortOptionChange = { onAction(FolderContentsIntent.ApplySort(it)) },
                            hazeState = hazeState,
                        )
                    },
                )
            }
            itemsIndexed(
                items = documents,
                key = { _, document -> document.uuid },
                contentType = { _, _ -> "document" },
            ) { index, document ->
                ScannedDocumentListItem(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .then(animateItemWith(motionScheme)),
                    pdf = document,
                    shapes =
                        DocucraftShapeDefaults.segmentedListItemShapes(
                            index = index,
                            count = documents.size,
                        ),
                    // Selecting takes over the mark of the document that is open beside the list.
                    selected =
                        if (selection.isActive) document.uuid in selection.state.selected
                        else document.uuid == selectedDocumentId,
                    isSelecting = selection.isActive,
                    onSelect = { selection.onIntent(SelectionIntent.Toggle(document.uuid)) },
                    fileMissing = document.uuid in uiState.notFoundUuids,
                    onItemClick = navigation.onOpenDocument,
                    onItemLongClick = { navigation.onOpenDocumentActions(document.uuid) },
                )
            }
        }
    }
}

/** The library's root with nothing in it, not even a document without a folder. */
@Composable
private fun NoFolders(onCreateFolder: () -> Unit) {
    ScreenPlaceholderCard(
        modifier = Modifier.padding(24.dp),
        title = stringResource(R.string.folders_none_title),
        description = stringResource(R.string.folders_none_desc),
        icon = Icons.Rounded.FolderOpen,
        actionText = stringResource(DesignsystemR.string.folder_new),
        iconAction = Icons.Rounded.CreateNewFolder,
        onAction = onCreateFolder,
    )
}

/** @param onCreateFolder makes a folder inside, or `null` where folders go no deeper */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyFolder(
    onScan: () -> Unit,
    onImport: () -> Unit,
    onCreateFolder: (() -> Unit)?,
) {
    ScreenPlaceholderCard(
        modifier = Modifier.padding(24.dp),
        title = stringResource(R.string.folder_empty_title),
        description = stringResource(R.string.folder_empty_desc),
        icon = Icons.Rounded.FolderOpen,
        actionText = stringResource(LibraryR.string.doc_scan_new),
        iconAction = Icons.Rounded.DocumentScanner,
        onAction = onScan,
        secondaryActions = {
            TextButton(onClick = onImport, shapes = ButtonDefaults.shapes()) {
                Text(text = stringResource(DesignsystemR.string.import_pdfs))
            }
            if (onCreateFolder != null) {
                TextButton(onClick = onCreateFolder, shapes = ButtonDefaults.shapes()) {
                    Text(text = stringResource(DesignsystemR.string.folder_new))
                }
            }
        },
    )
}

@Composable
private fun NewFolderButton(expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    SmallExtendedFloatingActionButton(
        text = { Text(text = stringResource(DesignsystemR.string.folder_new)) },
        icon = { Icon(imageVector = Icons.Rounded.CreateNewFolder, contentDescription = null) },
        onClick = onClick,
        expanded = expanded,
        modifier = modifier,
        elevation = HaloFabElevation,
    )
}

/** Lifts a floating button with a blur halo, which focuses in and out as the button shows. */
@Composable
private fun Modifier.floatOverList(visible: Boolean, hazeState: HazeState): Modifier {
    val haloStrength by
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "FolderButtonHalo",
        )
    return blurHalo(
            state = hazeState,
            shape = FloatingActionButtonDefaults.smallExtendedFabShape,
            strength = haloStrength,
        )
        .showFloatingActions(visible = visible)
}

@PreviewLightDark
@Composable
private fun FolderContentsPreview() {
    DocucraftTheme {
        val parent = previewFolder("a", "Home", parentUuid = null)
        val folder = previewFolder("b", "Taxes 2026", parentUuid = "a", pinned = true)
        FolderContentsContent(
            uiState =
                FolderContentsUiState(
                    isRoot = false,
                    folder = folder,
                    path = listOf(parent, folder),
                    subfolders =
                        listOf(
                            previewFolder(
                                "c",
                                "Receipts",
                                "b",
                                color = "amber",
                                icon = "receipt_long",
                            ),
                            previewFolder(
                                "d",
                                "Bank",
                                "b",
                                color = "teal",
                                icon = "account_balance",
                            ),
                        ),
                    documents = DocumentPreviewData.documents,
                    isLoading = false,
                    canCreateFolder = true,
                ),
            onAction = {},
            navigation = FolderContentsNavigation(),
        )
    }
}

@PreviewLightDark
@Composable
private fun FolderContentsEmptyPreview() {
    DocucraftTheme {
        FolderContentsContent(
            uiState =
                FolderContentsUiState(isRoot = true, isLoading = false, canCreateFolder = true),
            onAction = {},
            navigation = FolderContentsNavigation(),
        )
    }
}

internal fun previewFolder(
    uuid: String,
    name: String,
    parentUuid: String?,
    color: String? = null,
    icon: String? = null,
    pinned: Boolean = false,
) =
    Folder(
        uuid = uuid,
        name = name,
        parentUuid = parentUuid,
        color = color,
        icon = icon,
        pinnedAtEpochMillis = if (pinned) 1L else null,
        sort = null,
        createdAtEpochMillis = 0L,
        documentCount = 3,
        folderCount = 1,
    )
