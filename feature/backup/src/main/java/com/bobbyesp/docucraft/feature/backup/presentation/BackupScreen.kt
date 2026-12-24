/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingSwitch
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsCategory
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsItem
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsItemDefaults
import com.bobbyesp.docucraft.core.designsystem.components.settings.settingsContentWidth
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackup
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackupFailure
import com.bobbyesp.docucraft.library.domain.backup.BackupFrequency
import com.bobbyesp.docucraft.library.domain.backup.BackupProgress
import com.bobbyesp.docucraft.library.domain.backup.WrittenBackup
import com.bobbyesp.docucraft.library.ui.work.NoticeCard
import com.bobbyesp.docucraft.library.ui.work.ProgressCard
import com.bobbyesp.docucraft.library.ui.work.WorkScaffold

/** Making a backup, going to restore one, and how the automatic one works. */
@Composable
fun BackupScreen(
    state: BackupUiState,
    onBack: () -> Unit,
    onBackUp: () -> Unit,
    onCancelBackup: () -> Unit,
    onRestore: () -> Unit,
    onAutomaticChange: (Boolean) -> Unit,
    onChooseFolder: () -> Unit,
    onFrequencyChange: (BackupFrequency) -> Unit,
    onKeepChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
) {
    val automatic = state.automatic

    WorkScaffold(
        title = stringResource(DesignsystemR.string.backup),
        subtitle = stringResource(DesignsystemR.string.backup_desc),
        onBack = onBack,
        showBackButton = showBackButton,
        modifier = modifier,
    ) {
        if (state.creation != null) {
            item(key = "progress", contentType = "progress") {
                ProgressCard(
                    title = stringResource(state.creation.step.label),
                    done = state.creation.done,
                    total = state.creation.total,
                    onCancel = onCancelBackup,
                    modifier =
                        Modifier.settingsContentWidth()
                            .padding(horizontal = SettingsItemDefaults.HorizontalMargin),
                )
            }
        }

        item(key = "by_hand", contentType = "settings_section") {
            SettingsCategory(
                title = stringResource(R.string.backup_by_hand),
                modifier = Modifier.settingsContentWidth(),
            ) {
                SettingsItem(
                    item =
                        SettingsItem(
                            title = stringResource(R.string.backup_now),
                            supportingText = stringResource(R.string.backup_now_desc),
                            icon = Icons.Rounded.Save,
                            onClick = onBackUp,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                    shapes = DocucraftShapeDefaults.segmentedListItemShapes(index = 0, count = 2),
                )
                SettingsItem(
                    item =
                        SettingsItem(
                            title = stringResource(DesignsystemR.string.restore_backup),
                            supportingText = stringResource(R.string.restore_backup_desc),
                            icon = Icons.Rounded.SettingsBackupRestore,
                            onClick = onRestore,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                    shapes = DocucraftShapeDefaults.segmentedListItemShapes(index = 1, count = 2),
                )
            }
        }

        if (automatic != null) {
            item(key = "automatic", contentType = "settings_section") {
                AutomaticSection(
                    automatic = automatic,
                    folderName = state.folderName,
                    onAutomaticChange = onAutomaticChange,
                    onChooseFolder = onChooseFolder,
                    modifier = Modifier.settingsContentWidth(),
                )
            }
            val failure = automatic.failure
            if (automatic.isEnabled && failure != null) {
                item(key = "failure", contentType = "notice") {
                    val isFolderLost = failure == AutomaticBackupFailure.FOLDER_UNAVAILABLE
                    NoticeCard(
                        text = stringResource(failure.message),
                        icon = Icons.Rounded.ErrorOutline,
                        isError = true,
                        action =
                            if (isFolderLost) stringResource(R.string.backup_choose_folder)
                            else null,
                        onAction = onChooseFolder,
                        modifier =
                            Modifier.settingsContentWidth()
                                .padding(horizontal = SettingsItemDefaults.HorizontalMargin),
                    )
                }
            }
            if (automatic.isEnabled) {
                item(key = "frequency", contentType = "settings_section") {
                    ConnectedChoice(
                        title = stringResource(R.string.backup_frequency),
                        options = BackupFrequency.entries,
                        selected = automatic.frequency,
                        onSelect = onFrequencyChange,
                        label = { stringResource(it.label) },
                        modifier = Modifier.settingsContentWidth(),
                    )
                }
                item(key = "keep", contentType = "settings_section") {
                    ConnectedChoice(
                        title = stringResource(R.string.backup_keep),
                        options = AutomaticBackup.KeepChoices,
                        selected = automatic.keep,
                        onSelect = onKeepChange,
                        label = { it.toString() },
                        modifier = Modifier.settingsContentWidth(),
                    )
                }
            }
        }

        item(key = "note", contentType = "settings_note") {
            Text(
                text = stringResource(R.string.backup_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Aligns with the titles above, inside their containers.
                modifier =
                    Modifier.settingsContentWidth()
                        .padding(horizontal = SettingsItemDefaults.HorizontalMargin + 16.dp)
                        .padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun AutomaticSection(
    automatic: AutomaticBackup,
    folderName: String?,
    onAutomaticChange: (Boolean) -> Unit,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = if (automatic.isEnabled) 2 else 1
    val lastBackupAt = automatic.lastBackupAt

    SettingsCategory(title = stringResource(R.string.automatic_backup), modifier = modifier) {
        SettingSwitch(
            title = stringResource(R.string.automatic_backup_switch),
            supportingText =
                when {
                    !automatic.isEnabled -> stringResource(R.string.automatic_backup_off_desc)
                    lastBackupAt == null -> stringResource(R.string.backup_none_yet)
                    else -> stringResource(R.string.backup_last, formattedDateTime(lastBackupAt))
                },
            icon = Icons.Rounded.Autorenew,
            isChecked = automatic.isEnabled,
            onCheckedChange = onAutomaticChange,
            modifier = Modifier.fillMaxWidth(),
            shapes = DocucraftShapeDefaults.segmentedListItemShapes(index = 0, count = count),
        )
        if (automatic.isEnabled) {
            SettingsItem(
                item =
                    SettingsItem(
                        title = stringResource(DesignsystemR.string.folder),
                        supportingText =
                            folderName ?: stringResource(R.string.backup_folder_unavailable),
                        icon = Icons.Rounded.Folder,
                        onClick = onChooseFolder,
                    ),
                modifier = Modifier.fillMaxWidth(),
                shapes = DocucraftShapeDefaults.segmentedListItemShapes(index = 1, count = count),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> ConnectedChoice(
    title: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
) {
    // The group's content is not composable, so the labels are read before it.
    val labels = options.map { label(it) }

    SettingsCategory(title = title, modifier = modifier) {
        ButtonGroup(
            overflowIndicator = {},
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            modifier = Modifier.fillMaxWidth(),
        ) {
            options.forEachIndexed { index, option ->
                toggleableItem(
                    checked = option == selected,
                    onCheckedChange = { if (it) onSelect(option) },
                    label = labels[index],
                    weight = 1f,
                )
            }
        }
    }
}

private val BackupFrequency.label: Int
    get() =
        when (this) {
            BackupFrequency.DAILY -> R.string.backup_daily
            BackupFrequency.WEEKLY -> R.string.backup_weekly
            BackupFrequency.MONTHLY -> R.string.backup_monthly
        }

private val AutomaticBackupFailure.message: Int
    get() =
        when (this) {
            AutomaticBackupFailure.FOLDER_UNAVAILABLE -> R.string.backup_failure_folder
            AutomaticBackupFailure.INTERRUPTED -> R.string.backup_failure_interrupted
            AutomaticBackupFailure.OTHER -> R.string.backup_failure_other
        }

@PreviewLightDark
@Composable
private fun BackupScreenPreview() {
    DocucraftTheme {
        BackupScreen(
            state =
                BackupUiState(
                    automatic =
                        AutomaticBackup(
                            isEnabled = true,
                            folder = "content://folder",
                            written = listOf(WrittenBackup("content://file", 1_790_000_000_000L)),
                            failure = AutomaticBackupFailure.FOLDER_UNAVAILABLE,
                        ),
                    folderName = "Backups",
                    creation = BackupProgress(BackupProgress.Step.WRITING, done = 3, total = 12),
                ),
            onBack = {},
            onBackUp = {},
            onCancelBackup = {},
            onRestore = {},
            onAutomaticChange = {},
            onChooseFolder = {},
            onFrequencyChange = {},
            onKeepChange = {},
        )
    }
}
