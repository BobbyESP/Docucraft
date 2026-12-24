/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.importing.presentation

import android.os.Build
import android.text.format.Formatter.formatShortFileSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.ScreenPlaceholderCard
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsItemDefaults
import com.bobbyesp.docucraft.core.designsystem.components.settings.settingsContentWidth
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.feature.importing.R
import com.bobbyesp.docucraft.library.domain.importing.DeviceDocument
import com.bobbyesp.docucraft.library.domain.importing.ImportReport
import com.bobbyesp.docucraft.library.ui.work.FactsSection
import com.bobbyesp.docucraft.library.ui.work.FloatingAction
import com.bobbyesp.docucraft.library.ui.work.NoticeCard
import com.bobbyesp.docucraft.library.ui.work.ProgressCard
import com.bobbyesp.docucraft.library.ui.work.WorkScaffold
import com.bobbyesp.scanner.ContentRef

/** Choosing PDFs of the device, following how they are copied and what came of it. */
@Composable
fun ImportScreen(
    state: ImportUiState,
    onBack: () -> Unit,
    onChooseFiles: () -> Unit,
    onChooseFolder: () -> Unit,
    onIntent: (ImportIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stage = state.stage

    // Each step starts at its top, with the app bar as it is there.
    key(stage::class) {
        WorkScaffold(
            title = stringResource(DesignsystemR.string.import_pdfs),
            subtitle = state.folderName,
            onBack = onBack,
            modifier = modifier,
            // What a folder has is one long group of rows.
            itemSpacing =
                if (stage is ImportStage.Selecting) ListItemDefaults.SegmentedGap else 8.dp,
            bottomBar = { hazeState ->
                when {
                    stage is ImportStage.Selecting && stage.found.isNotEmpty() ->
                        FloatingAction(
                            text = stringResource(R.string.import_action, stage.selected.size),
                            icon = Icons.Rounded.FileDownload,
                            onClick = { onIntent(ImportIntent.ImportSelected) },
                            enabled = stage.selected.isNotEmpty(),
                            hazeState = hazeState,
                        )
                    stage is ImportStage.Finished ->
                        FloatingAction(
                            text = stringResource(DesignsystemR.string.done),
                            icon = Icons.Rounded.Check,
                            onClick = onBack,
                            hazeState = hazeState,
                        )
                }
            },
        ) {
            when (stage) {
                is ImportStage.Choosing ->
                    choosing(stage.isFolderUnreadable, onChooseFiles, onChooseFolder)
                is ImportStage.Selecting -> selecting(stage, onChooseFolder, onIntent)
                is ImportStage.Importing ->
                    item(key = "progress", contentType = "progress") {
                        ProgressCard(
                            title = stringResource(R.string.import_copying),
                            done = stage.done,
                            total = stage.total,
                            onCancel = { onIntent(ImportIntent.Cancel) },
                            modifier = groupModifier,
                        )
                    }
                is ImportStage.Finished -> finished(stage.report)
            }
        }
    }
}

private val groupModifier =
    Modifier.settingsContentWidth().padding(horizontal = SettingsItemDefaults.HorizontalMargin)

private fun LazyListScope.choosing(
    isFolderUnreadable: Boolean,
    onChooseFiles: () -> Unit,
    onChooseFolder: () -> Unit,
) {
    if (isFolderUnreadable) {
        item(key = "problem", contentType = "notice") {
            NoticeCard(
                text = stringResource(R.string.import_folder_unreadable),
                icon = Icons.Rounded.ErrorOutline,
                isError = true,
                modifier = groupModifier,
            )
        }
    }
    item(key = "sources", contentType = "settings_group") {
        Column(
            modifier = groupModifier,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            Source(
                title = stringResource(R.string.import_files),
                description = stringResource(R.string.import_files_desc),
                icon = Icons.Rounded.FileOpen,
                index = 0,
                onClick = onChooseFiles,
            )
            Source(
                title = stringResource(R.string.import_folder),
                description = stringResource(R.string.import_folder_desc),
                icon = Icons.Rounded.FolderOpen,
                index = 1,
                onClick = onChooseFolder,
            )
        }
    }
    item(key = "note", contentType = "settings_note") {
        Text(
            text =
                stringResource(R.string.import_note) +
                    // The picker refuses those two from Android 11.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        "\n\n" + stringResource(R.string.import_note_limits)
                    } else {
                        ""
                    },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = groupModifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Source(
    title: String,
    description: String,
    icon: ImageVector,
    index: Int,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = DocucraftShapeDefaults.segmentedListItemShapes(index = index, count = 2),
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = { Icon(imageVector = icon, contentDescription = null) },
        trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
        supportingContent = { Text(text = description) },
        colors = SettingsItemDefaults.colors(),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLargeEmphasized)
    }
}

private fun LazyListScope.selecting(
    stage: ImportStage.Selecting,
    onChooseFolder: () -> Unit,
    onIntent: (ImportIntent) -> Unit,
) {
    if (stage.found.isEmpty() && !stage.isSearching) {
        item(key = "none", contentType = "placeholder") {
            Box(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                ScreenPlaceholderCard(
                    title = stringResource(R.string.import_none_title),
                    description = stringResource(R.string.import_none_desc),
                    icon = Icons.Rounded.SearchOff,
                    actionText = stringResource(R.string.import_other_folder),
                    iconAction = Icons.Rounded.FolderOpen,
                    onAction = onChooseFolder,
                )
            }
        }
        return
    }

    item(key = "header", contentType = "header") { FoundHeader(stage, onIntent) }
    itemsIndexed(
        items = stage.found,
        key = { _, document -> document.location.value },
        contentType = { _, _ -> "document" },
    ) { index, document ->
        FoundDocument(
            document = document,
            isSelected = document.location in stage.selected,
            index = index,
            count = stage.found.size,
            onToggle = { onIntent(ImportIntent.Toggle(document.location)) },
        )
    }
}

/** How many PDFs there are, and what can be done with all of them or with the search. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FoundHeader(stage: ImportStage.Selecting, onIntent: (ImportIntent) -> Unit) {
    val isAllSelected = stage.selected.size == stage.found.size

    Row(
        modifier = groupModifier.heightIn(min = 56.dp).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (stage.isSearching) LoadingIndicator(modifier = Modifier.size(32.dp))
        Text(
            text = stringResource(R.string.import_found, stage.found.size),
            style = MaterialTheme.typography.titleMediumEmphasized,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = {
                onIntent(
                    if (stage.isSearching) ImportIntent.StopSearching
                    else ImportIntent.SelectAll(!isAllSelected)
                )
            },
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(
                text =
                    stringResource(
                        when {
                            stage.isSearching -> R.string.import_stop_searching
                            isAllSelected -> DesignsystemR.string.select_none
                            else -> DesignsystemR.string.select_all
                        }
                    )
            )
        }
    }
}

@Composable
private fun FoundDocument(
    document: DeviceDocument,
    isSelected: Boolean,
    index: Int,
    count: Int,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    val details =
        listOfNotNull(
                document.folder?.takeIf { it.isNotEmpty() },
                document.sizeBytes?.let { formatShortFileSize(context, it) },
            )
            .joinToString(separator = " · ")

    SegmentedListItem(
        checked = isSelected,
        onCheckedChange = { onToggle() },
        shapes = DocucraftShapeDefaults.segmentedListItemShapes(index = index, count = count),
        modifier = groupModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        // The item is the checkbox to accessibility services.
        leadingContent = { Checkbox(checked = isSelected, onCheckedChange = null) },
        supportingContent = {
            Text(text = details, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        colors = SettingsItemDefaults.colors(),
    ) {
        Text(
            text = document.name,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun LazyListScope.finished(report: ImportReport) {
    item(key = "result", contentType = "notice") {
        NoticeCard(
            text =
                stringResource(
                    when {
                        !report.isWhole -> R.string.import_incomplete
                        report.imported == 0 -> R.string.import_nothing_new
                        else -> R.string.import_done
                    }
                ),
            icon = if (report.isWhole) Icons.Rounded.Check else Icons.Rounded.Info,
            isError = !report.isWhole,
            modifier = groupModifier,
        )
    }
    item(key = "report", contentType = "settings_section") {
        FactsSection(
            title = stringResource(DesignsystemR.string.documents),
            facts =
                listOf(
                        R.string.import_report_imported to report.imported,
                        R.string.import_report_already_there to report.alreadyThere,
                    )
                    .filter { (_, count) -> count > 0 }
                    .map { (label, count) -> stringResource(label) to count.toString() },
        )
    }
    names(key = "unreadable", title = R.string.import_report_unreadable, report.unreadable)
    names(key = "without_space", title = R.string.import_report_without_space, report.withoutSpace)
}

/** Enough names to know which they are, and not a list of thousands in one item. */
private fun LazyListScope.names(key: String, title: Int, names: List<String>) {
    if (names.isEmpty()) return
    item(key = key, contentType = "settings_section") {
        val more = names.size - MaxNames
        FactsSection(
            title = stringResource(title),
            facts =
                names.take(MaxNames).map { it to "" } +
                    listOfNotNull(("+$more" to "").takeIf { more > 0 }),
        )
    }
}

private const val MaxNames = 20

private val previewDocuments =
    listOf("Lease 2026.pdf", "Electricity bill.pdf", "Manual.pdf").mapIndexed { index, name ->
        DeviceDocument(ContentRef("content://$index"), name, 120_000L * (index + 1), "Download")
    }

@PreviewLightDark
@Composable
private fun ImportScreenChoosingPreview() {
    DocucraftTheme { ImportScreen(ImportUiState(folderName = "Home"), {}, {}, {}, {}) }
}

@PreviewLightDark
@Composable
private fun ImportScreenSelectingPreview() {
    DocucraftTheme {
        ImportScreen(
            state =
                ImportUiState(
                    ImportStage.Selecting(
                        found = previewDocuments,
                        selected = setOf(previewDocuments.first().location),
                        isSearching = false,
                    )
                ),
            onBack = {},
            onChooseFiles = {},
            onChooseFolder = {},
            onIntent = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun ImportScreenFinishedPreview() {
    DocucraftTheme {
        ImportScreen(
            state =
                ImportUiState(
                    ImportStage.Finished(
                        ImportReport(
                            imported = 12,
                            alreadyThere = 2,
                            unreadable = listOf("Locked.pdf"),
                        )
                    )
                ),
            onBack = {},
            onChooseFiles = {},
            onChooseFolder = {},
            onIntent = {},
        )
    }
}
