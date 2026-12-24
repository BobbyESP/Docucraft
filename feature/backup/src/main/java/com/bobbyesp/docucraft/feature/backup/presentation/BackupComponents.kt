/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsItemDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.domain.util.DateTime
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.BackupProgress
import com.bobbyesp.docucraft.library.domain.backup.ConflictChoice

/** A choice between exclusive options, one row each. */
@Composable
internal fun <T> ChoiceGroup(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    description: @Composable (T) -> String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            val supporting = description(option)
            SegmentedListItem(
                selected = isSelected,
                onClick = { onSelect(option) },
                shapes =
                    DocucraftShapeDefaults.segmentedListItemShapes(
                        index = index,
                        count = options.size,
                    ),
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                // The item is the radio button to accessibility services.
                trailingContent = { RadioButton(selected = isSelected, onClick = null) },
                supportingContent = supporting?.let { { Text(text = it) } },
                colors = SettingsItemDefaults.colors(),
            ) {
                Text(text = label(option), style = MaterialTheme.typography.bodyLargeEmphasized)
            }
        }
    }
}

internal val ConflictChoice.label: Int
    get() =
        when (this) {
            ConflictChoice.NEWEST -> R.string.conflict_newest
            ConflictChoice.MINE -> R.string.conflict_mine
            ConflictChoice.BACKUP -> R.string.conflict_backup
            ConflictChoice.BOTH -> R.string.conflict_both
        }

internal val ConflictChoice.description: Int
    get() =
        when (this) {
            ConflictChoice.NEWEST -> R.string.conflict_newest_desc
            ConflictChoice.MINE -> R.string.conflict_mine_desc
            ConflictChoice.BACKUP -> R.string.conflict_backup_desc
            ConflictChoice.BOTH -> R.string.conflict_both_desc
        }

internal val BackupProgress.Step.label: Int
    get() =
        when (this) {
            BackupProgress.Step.PREPARING -> R.string.backup_preparing
            BackupProgress.Step.WRITING -> R.string.backup_writing
            BackupProgress.Step.VERIFYING -> R.string.backup_verifying
            BackupProgress.Step.RESTORING -> R.string.backup_restoring
        }

internal fun formattedDateTime(epochMillis: Long): String =
    DateTime.formatDate(epochMillis, DateTime.DateFormat.LOCALIZED_MEDIUM) +
        ", " +
        DateTime.formatTime(epochMillis)
