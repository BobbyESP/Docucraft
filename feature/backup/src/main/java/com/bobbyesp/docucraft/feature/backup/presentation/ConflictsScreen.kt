/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsItemDefaults
import com.bobbyesp.docucraft.core.designsystem.components.settings.settingsContentWidth
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftTheme
import com.bobbyesp.docucraft.core.navigation.overlay.OverlayForm
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.ConflictChoice
import com.bobbyesp.docucraft.library.domain.backup.DocumentDifference
import com.bobbyesp.docucraft.library.domain.backup.RestoreDecisions
import com.bobbyesp.docucraft.library.ui.work.WorkScaffold

/** Every document that differs, what it differs in and which version of it stays. */
@Composable
fun ConflictsScreen(
    conflicts: List<Conflict>,
    decisions: RestoreDecisions,
    onBack: () -> Unit,
    onOpenConflict: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    WorkScaffold(
        title = stringResource(R.string.conflicts_title),
        subtitle = stringResource(R.string.conflicts_desc),
        onBack = onBack,
        modifier = modifier,
    ) {
        itemsIndexed(
            items = conflicts,
            key = { _, conflict -> conflict.documentUuid },
            contentType = { _, _ -> "conflict" },
        ) { index, conflict ->
            val own = decisions.perDocument[conflict.documentUuid]
            SegmentedListItem(
                onClick = { onOpenConflict(conflict.documentUuid) },
                shapes =
                    DocucraftShapeDefaults.segmentedListItemShapes(
                        index = index,
                        count = conflicts.size,
                    ),
                modifier =
                    Modifier.settingsContentWidth()
                        .padding(horizontal = SettingsItemDefaults.HorizontalMargin),
                verticalAlignment = Alignment.CenterVertically,
                supportingContent = {
                    Text(
                        text = conflict.differences.map { stringResource(it.label) }.joinToString()
                    )
                },
                trailingContent = {
                    Text(
                        text = stringResource((own ?: decisions.default).label),
                        style = MaterialTheme.typography.labelLarge,
                        // One the user decided stands out from those that follow the rule.
                        color =
                            if (own != null) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                colors = SettingsItemDefaults.colors(),
            ) {
                Text(
                    text = conflict.name,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** What a document has here and in the backup, and which of the two stays. */
@Composable
fun ConflictForm(
    conflict: Conflict,
    decisions: RestoreDecisions,
    onChoose: (ConflictChoice) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val options =
        ConflictChoice.entries.filter { it != ConflictChoice.BOTH || conflict.canKeepBoth }

    OverlayForm(
        title = conflict.name,
        icon = Icons.Rounded.Compare,
        onDismiss = onDismiss,
        dismissText = stringResource(DesignsystemR.string.done),
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VersionCard(
                    title = stringResource(R.string.conflict_here),
                    version = conflict.mine,
                    differences = conflict.differences,
                    isNewest = conflict.mine.updatedAt >= conflict.theirs.updatedAt,
                    modifier = Modifier.weight(1f),
                )
                VersionCard(
                    title = stringResource(R.string.conflict_in_backup),
                    version = conflict.theirs,
                    differences = conflict.differences,
                    isNewest = conflict.theirs.updatedAt > conflict.mine.updatedAt,
                    modifier = Modifier.weight(1f),
                )
            }
            ChoiceGroup(
                options = options,
                selected =
                    decisions.perDocument[conflict.documentUuid]
                        ?: decisions.default.takeIf { it in options }
                        ?: ConflictChoice.NEWEST,
                onSelect = onChoose,
                label = { stringResource(it.label) },
                description = { null },
            )
        }
    }
}

@Composable
private fun VersionCard(
    title: String,
    version: DocumentVersion,
    differences: Set<DocumentDifference>,
    isNewest: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = if (isNewest) colors.secondaryContainer else colors.surfaceContainerHighest,
        contentColor = if (isNewest) colors.onSecondaryContainer else colors.onSurface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column {
                Text(text = title, style = MaterialTheme.typography.titleSmallEmphasized)
                Text(
                    text = formattedDateTime(version.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            differences.forEach { difference ->
                Column {
                    Text(
                        text = stringResource(difference.label),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = version.valueOf(difference),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentVersion.valueOf(difference: DocumentDifference): String {
    val text =
        when (difference) {
            DocumentDifference.TITLE -> title
            DocumentDifference.DESCRIPTION -> description
            DocumentDifference.FOLDER -> folder
            DocumentDifference.TAGS -> tags.joinToString()
            DocumentDifference.FAVORITE -> yesOrNo(isFavorite)
            DocumentDifference.TEXT_RECOGNITION -> yesOrNo(recognizesText)
        }
    return text?.ifBlank { null } ?: stringResource(R.string.none)
}

@Composable
private fun yesOrNo(value: Boolean): String =
    stringResource(if (value) R.string.yes else R.string.no)

private val DocumentDifference.label: Int
    get() =
        when (this) {
            DocumentDifference.TITLE -> DesignsystemR.string.title
            DocumentDifference.DESCRIPTION -> DesignsystemR.string.description
            DocumentDifference.FOLDER -> DesignsystemR.string.folder
            DocumentDifference.TAGS -> DesignsystemR.string.tags
            DocumentDifference.FAVORITE -> DesignsystemR.string.favorite
            DocumentDifference.TEXT_RECOGNITION -> DesignsystemR.string.text_recognition_turn_on
        }

private val previewConflict =
    Conflict(
        documentUuid = "one",
        name = "Invoice",
        differences = setOf(DocumentDifference.TITLE, DocumentDifference.FOLDER),
        mine =
            DocumentVersion("Invoice", null, null, emptyList(), false, false, 1_790_000_000_000L),
        theirs =
            DocumentVersion(
                "Invoice May",
                null,
                "Home / Bills",
                emptyList(),
                false,
                false,
                1_780_000_000_000L,
            ),
        canKeepBoth = true,
    )

@PreviewLightDark
@Composable
private fun ConflictsScreenPreview() {
    DocucraftTheme {
        ConflictsScreen(
            conflicts = listOf(previewConflict),
            decisions = RestoreDecisions(perDocument = mapOf("one" to ConflictChoice.MINE)),
            onBack = {},
            onOpenConflict = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun ConflictFormPreview() {
    DocucraftTheme {
        Surface {
            ConflictForm(
                conflict = previewConflict,
                decisions = RestoreDecisions(),
                onChoose = {},
                onDismiss = {},
            )
        }
    }
}
