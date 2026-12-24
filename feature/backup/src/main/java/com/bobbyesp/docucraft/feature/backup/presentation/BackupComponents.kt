/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.docucraft.core.designsystem.R as DesignsystemR
import com.bobbyesp.docucraft.core.designsystem.components.FrostedLargeTopAppBar
import com.bobbyesp.docucraft.core.designsystem.components.settings.SettingsItemDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftBlurDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.DocucraftShapeDefaults
import com.bobbyesp.docucraft.core.designsystem.theme.blurHalo
import com.bobbyesp.docucraft.core.domain.util.DateTime
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.BackupProgress
import com.bobbyesp.docucraft.library.domain.backup.ConflictChoice
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** The scaffold of every screen here, a list under the app bar settings have. */
@Composable
internal fun BackupScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showBackButton: Boolean = true,
    bottomBar: @Composable (HazeState) -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val hazeState = rememberHazeState()

    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            FrostedLargeTopAppBar(
                title = title,
                subtitle = subtitle,
                isContentScrolled = listState.canScrollBackward,
                scrollBehavior = scrollBehavior,
                hazeState = hazeState,
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(DesignsystemR.string.back),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = { bottomBar(hazeState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().hazeSource(hazeState),
            state = listState,
            contentPadding =
                PaddingValues(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding() + 8.dp,
                    end = padding.calculateEndPadding(layoutDirection),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** The one thing a screen leads to, floating over its list. */
@Composable
internal fun FloatingAction(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val height = ButtonDefaults.MediumContainerHeight

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Button(
            onClick = onClick,
            shapes = ButtonDefaults.shapes(),
            enabled = enabled,
            modifier =
                Modifier.widthIn(max = SettingsItemDefaults.ContentMaxWidth - 32.dp)
                    .fillMaxWidth()
                    .heightIn(min = height)
                    .blurHalo(state = hazeState, shape = CircleShape),
            // Material's disabled container is see-through, and the list scrolls beneath it.
            colors =
                ButtonDefaults.buttonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ),
            // Keeps the shadow where there is no halo to lift the button.
            elevation =
                if (DocucraftBlurDefaults.isHaloSupported) null
                else
                    ButtonDefaults.buttonElevation(
                        defaultElevation = 6.dp,
                        pressedElevation = 6.dp,
                    ),
            contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)),
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(height)))
            Text(text = text, style = ButtonDefaults.textStyleFor(height))
        }
    }
}

/** How far the work has got, and the way to stop it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ProgressCard(
    progress: BackupProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocucraftShapeDefaults.cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(progress.step.label),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            if (progress.total > 0) {
                LinearWavyProgressIndicator(
                    progress = { progress.done.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text =
                        if (progress.total > 0) {
                            stringResource(
                                R.string.progress_of,
                                (progress.done + 1).coerceAtMost(progress.total),
                                progress.total,
                            )
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) {
                    Text(text = stringResource(DesignsystemR.string.cancel))
                }
            }
        }
    }
}

/** Something that went wrong, or that the user should know before going on. */
@Composable
internal fun NoticeCard(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocucraftShapeDefaults.cardShape,
        color = if (isError) colors.errorContainer else colors.tertiaryContainer,
        contentColor = if (isError) colors.onErrorContainer else colors.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = text, style = MaterialTheme.typography.bodyMedium)
                if (action != null) {
                    TextButton(
                        onClick = onAction,
                        shapes = ButtonDefaults.shapes(),
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor =
                                    if (isError) colors.onErrorContainer
                                    else colors.onTertiaryContainer
                            ),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        Text(text = action)
                    }
                }
            }
        }
    }
}

/** A row that only says something, a name and what it amounts to. */
@Composable
internal fun Fact(name: String, value: String, index: Int, count: Int) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = DocucraftShapeDefaults.segmentedListItemShapes(index, count).shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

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

private val BackupProgress.Step.label: Int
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
