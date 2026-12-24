/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import android.text.format.Formatter.formatShortFileSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.ScreenPlaceholderCard
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingSwitch
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsCategory
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsItemDefaults
import com.bobbyesp.docucraft.core.designsystem.components.settings.settingsContentWidth
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.ConflictChoice
import com.bobbyesp.docucraft.library.domain.backup.RestoreReport
import com.bobbyesp.docucraft.library.ui.work.FactsSection
import com.bobbyesp.docucraft.library.ui.work.FloatingAction
import com.bobbyesp.docucraft.library.ui.work.NoticeCard
import com.bobbyesp.docucraft.library.ui.work.ProgressCard
import com.bobbyesp.docucraft.library.ui.work.WorkScaffold

/** Choosing a backup, what it would change, and how restoring it goes. */
@Composable
fun RestoreScreen(
    state: RestoreUiState,
    onBack: () -> Unit,
    onChooseBackup: () -> Unit,
    onReviewConflicts: () -> Unit,
    onIntent: (RestoreIntent) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stage = state.stage

    // Each step starts at its top, with the app bar as it is there.
    key(stage::class) {
        WorkScaffold(
            title = stringResource(DesignsystemR.string.restore_backup),
            subtitle =
                state.deciding?.let {
                    stringResource(
                        R.string.restore_from,
                        formattedDateTime(it.backup.manifest.createdAt),
                    )
                },
            onBack = onBack,
            modifier = modifier,
            bottomBar = { hazeState ->
                when (stage) {
                    is RestoreStage.Deciding ->
                        FloatingAction(
                            text = stringResource(R.string.restore),
                            icon = Icons.Rounded.SettingsBackupRestore,
                            onClick = { onIntent(RestoreIntent.Restore) },
                            enabled = state.hasChanges,
                            hazeState = hazeState,
                        )
                    is RestoreStage.Finished ->
                        FloatingAction(
                            text = stringResource(DesignsystemR.string.done),
                            icon = Icons.Rounded.Check,
                            onClick = onDone,
                            hazeState = hazeState,
                        )
                    else -> Unit
                }
            },
        ) {
            when (stage) {
                is RestoreStage.Choosing -> choosing(stage.problem, onChooseBackup)
                RestoreStage.Opening -> opening()
                is RestoreStage.Deciding -> deciding(state, stage, onReviewConflicts, onIntent)
                is RestoreStage.Restoring ->
                    item(key = "progress", contentType = "progress") {
                        ProgressCard(
                            title = stringResource(stage.progress.step.label),
                            done = stage.progress.done,
                            total = stage.progress.total,
                            onCancel = { onIntent(RestoreIntent.Cancel) },
                            modifier = groupModifier,
                        )
                    }
                is RestoreStage.Finished -> finished(stage.report)
            }
        }
    }
}

private val groupModifier =
    Modifier.settingsContentWidth().padding(horizontal = SettingsItemDefaults.HorizontalMargin)

private fun LazyListScope.choosing(problem: OpenProblem?, onChooseBackup: () -> Unit) {
    item(key = "choosing", contentType = "placeholder") {
        Box(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            ScreenPlaceholderCard(
                title = stringResource(problem.title),
                description = stringResource(problem.description),
                icon = if (problem == null) Icons.Rounded.FolderZip else Icons.Rounded.ErrorOutline,
                isError = problem != null,
                actionText = stringResource(R.string.restore_choose_file),
                iconAction = Icons.Rounded.FolderZip,
                onAction = onChooseBackup,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.opening() {
    item(key = "opening", contentType = "loading") {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 96.dp),
            contentAlignment = Alignment.Center,
        ) {
            LoadingIndicator()
        }
    }
}

private fun LazyListScope.deciding(
    state: RestoreUiState,
    stage: RestoreStage.Deciding,
    onReviewConflicts: () -> Unit,
    onIntent: (RestoreIntent) -> Unit,
) {
    val comparison = stage.comparison
    val decisions = stage.decisions

    stage.problem?.let { problem ->
        item(key = "problem", contentType = "notice") {
            NoticeCard(
                text = problem.message(),
                icon = Icons.Rounded.ErrorOutline,
                isError = true,
                modifier = groupModifier,
            )
        }
    }

    item(key = "summary", contentType = "settings_section") {
        val context = LocalContext.current
        val newFolders = comparison.folders.count { it.mine == null }
        val newTags = comparison.tags.count { it.mine == null }
        FactsSection(
            title = stringResource(R.string.restore_summary),
            facts =
                listOf(
                        R.string.restore_new to comparison.added.size,
                        R.string.restore_different to comparison.conflicts.size,
                        R.string.restore_same to comparison.unchanged,
                        R.string.restore_file_back to comparison.repairs.size,
                        R.string.restore_new_folders to newFolders,
                        R.string.restore_new_tags to newTags,
                        R.string.restore_without_file to comparison.withoutFile,
                    )
                    .filter { (_, count) -> count > 0 }
                    .map { (label, count) -> stringResource(label) to count.toString() } +
                    listOfNotNull(
                        state.bytesToAdd
                            .takeIf { it > 0 }
                            ?.let {
                                stringResource(R.string.restore_size) to
                                    formatShortFileSize(context, it)
                            }
                    ),
        )
    }

    if (!state.hasChanges && comparison.conflicts.isEmpty() && comparison.binnedHere.isEmpty()) {
        item(key = "nothing", contentType = "notice") {
            NoticeCard(
                text = stringResource(R.string.restore_nothing),
                icon = Icons.Rounded.Check,
                modifier = groupModifier,
            )
        }
    }

    if (comparison.conflicts.isNotEmpty()) {
        item(key = "conflicts", contentType = "settings_section") {
            SettingsCategory(
                title = stringResource(R.string.conflicts_rule),
                modifier = Modifier.settingsContentWidth(),
            ) {
                ChoiceGroup(
                    options = ConflictChoice.entries,
                    selected = decisions.default,
                    onSelect = { onIntent(RestoreIntent.ChooseForAll(it)) },
                    label = { stringResource(it.label) },
                    description = { stringResource(it.description) },
                )
            }
        }
        item(key = "review", contentType = "settings_group") {
            SegmentedListItem(
                onClick = onReviewConflicts,
                shapes = DocucraftShapeDefaults.segmentedListItemShapes(index = 0, count = 1),
                modifier = groupModifier,
                verticalAlignment = Alignment.CenterVertically,
                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                supportingContent = {
                    Text(
                        text =
                            stringResource(
                                R.string.conflicts_decided,
                                decisions.perDocument.size,
                                comparison.conflicts.size,
                            )
                    )
                },
                colors = SettingsItemDefaults.colors(),
            ) {
                Text(
                    text = stringResource(R.string.conflicts_review),
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                )
            }
        }
    }

    val hasSettings = stage.backup.settings != null
    val hasBinned = comparison.binnedHere.isNotEmpty()
    if (hasSettings || hasBinned) {
        item(key = "options", contentType = "settings_section") {
            val count = if (hasSettings && hasBinned) 2 else 1
            SettingsCategory(
                title = stringResource(R.string.restore_also),
                modifier = Modifier.settingsContentWidth(),
            ) {
                if (hasBinned) {
                    SettingSwitch(
                        title = stringResource(R.string.restore_recover),
                        supportingText =
                            stringResource(
                                R.string.restore_recover_desc,
                                comparison.binnedHere.size,
                            ),
                        icon = Icons.Rounded.RestoreFromTrash,
                        isChecked = decisions.recoverBinned,
                        onCheckedChange = { onIntent(RestoreIntent.SetRecoverBinned(it)) },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = DocucraftShapeDefaults.segmentedListItemShapes(0, count),
                    )
                }
                if (hasSettings) {
                    SettingSwitch(
                        title = stringResource(DesignsystemR.string.settings),
                        supportingText = stringResource(R.string.restore_settings_desc),
                        icon = Icons.Rounded.Tune,
                        isChecked = decisions.includeSettings,
                        onCheckedChange = { onIntent(RestoreIntent.SetIncludeSettings(it)) },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = DocucraftShapeDefaults.segmentedListItemShapes(count - 1, count),
                    )
                }
            }
        }
    }

    item(key = "note", contentType = "settings_note") {
        Text(
            text = stringResource(R.string.restore_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = groupModifier.padding(horizontal = 16.dp).padding(top = 8.dp),
        )
    }
}

private fun LazyListScope.finished(report: RestoreReport) {
    val facts =
        listOf(
                R.string.report_added to report.added,
                R.string.report_updated to report.updated,
                R.string.report_recovered to report.recovered,
                R.string.restore_file_back to report.repaired,
            )
            .filter { (_, count) -> count > 0 }

    item(key = "result", contentType = "notice") {
        val isWhole = report.notRestored.isEmpty()
        NoticeCard(
            text =
                stringResource(if (isWhole) R.string.restore_done else R.string.restore_incomplete),
            icon = if (isWhole) Icons.Rounded.Check else Icons.Rounded.Info,
            isError = !isWhole,
            modifier = groupModifier,
        )
    }
    if (facts.isNotEmpty()) {
        item(key = "report", contentType = "settings_section") {
            FactsSection(
                title = stringResource(DesignsystemR.string.documents),
                facts = facts.map { (label, count) -> stringResource(label) to count.toString() },
            )
        }
    }
    if (report.notRestored.isNotEmpty()) {
        item(key = "not_restored", contentType = "settings_section") {
            FactsSection(
                title = stringResource(R.string.report_not_restored),
                // Names enough to know which they are, and not a list of thousands in one item.
                facts =
                    report.notRestored.take(MaxNames).map { it to "" } +
                        listOfNotNull(
                            (report.notRestored.size - MaxNames)
                                .takeIf { it > 0 }
                                ?.let { "+$it" to "" }
                        ),
            )
        }
    }
}

private const val MaxNames = 20

@Composable
private fun RestoreProblem.message(): String =
    when (this) {
        is RestoreProblem.NotEnoughSpace -> {
            val context = LocalContext.current
            stringResource(
                R.string.restore_not_enough_space,
                formatShortFileSize(context, neededBytes),
                formatShortFileSize(context, usableBytes),
            )
        }
        RestoreProblem.Failed -> stringResource(R.string.restore_failed)
    }

private val OpenProblem?.title: Int
    get() =
        when (this) {
            null -> R.string.restore_choose_title
            OpenProblem.NOT_A_BACKUP -> R.string.restore_not_a_backup_title
            OpenProblem.NEEDS_NEWER_APP -> R.string.restore_newer_title
            OpenProblem.DAMAGED -> R.string.restore_damaged_title
        }

private val OpenProblem?.description: Int
    get() =
        when (this) {
            null -> R.string.restore_choose_desc
            OpenProblem.NOT_A_BACKUP -> R.string.restore_not_a_backup_desc
            OpenProblem.NEEDS_NEWER_APP -> R.string.restore_newer_desc
            OpenProblem.DAMAGED -> R.string.restore_damaged_desc
        }

@PreviewLightDark
@Composable
private fun RestoreScreenChoosingPreview() {
    DocucraftTheme {
        RestoreScreen(
            state = RestoreUiState(RestoreStage.Choosing()),
            onBack = {},
            onChooseBackup = {},
            onReviewConflicts = {},
            onIntent = {},
            onDone = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun RestoreScreenFinishedPreview() {
    DocucraftTheme {
        RestoreScreen(
            state =
                RestoreUiState(
                    RestoreStage.Finished(
                        RestoreReport(added = 12, updated = 2, notRestored = listOf("Invoice"))
                    )
                ),
            onBack = {},
            onChooseBackup = {},
            onReviewConflicts = {},
            onIntent = {},
            onDone = {},
        )
    }
}
