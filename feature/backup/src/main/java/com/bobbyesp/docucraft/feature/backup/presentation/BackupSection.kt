/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.domain.notifications.InAppNotification
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.BackupSettings
import com.bobbyesp.docucraft.core.navigation.keys.RestoreBackup
import com.bobbyesp.docucraft.core.navigation.keys.RestoreConflict
import com.bobbyesp.docucraft.core.navigation.keys.RestoreConflicts
import com.bobbyesp.docucraft.core.navigation.keys.SettingsScene
import com.bobbyesp.docucraft.core.navigation.overlay.OverlaySceneStrategy
import com.bobbyesp.docucraft.core.navigation.pane.LocalPaneContext
import com.bobbyesp.docucraft.core.ui.common.LocalNotificationsService
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.BackupFormat
import com.bobbyesp.docucraft.library.domain.backup.backupFileName
import com.bobbyesp.docucraft.library.ui.organization.ShowMessages
import com.bobbyesp.scanner.ContentRef
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Backups are a page of settings, and restoring one is a screen of its own because it is also
 * reached from an empty library.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.backupSection(navigator: Navigator) {
    entry<BackupSettings>(metadata = ListDetailSceneStrategy.detailPane(SettingsScene)) {
        BackupDestination(navigator)
    }

    entry<RestoreBackup> { RestoreDestination(navigator) }

    entry<RestoreConflicts> {
        val viewModel = restoreViewModel(ownsBackup = false)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val deciding = state.deciding

        if (deciding == null) {
            // The backup is gone with the process it was open in, so there is nothing to review.
            LaunchedEffect(Unit) { navigator.removeDestination(RestoreConflicts) }
        } else {
            ConflictsScreen(
                conflicts = state.conflicts,
                decisions = deciding.decisions,
                onBack = navigator::goBack,
                onOpenConflict = { navigator.goTo(RestoreConflict(it)) },
            )
        }
    }

    entry<RestoreConflict>(metadata = OverlaySceneStrategy.overlay()) { key ->
        val viewModel = restoreViewModel(ownsBackup = false)
        val state by viewModel.state.collectAsStateWithLifecycle()
        val deciding = state.deciding
        val conflict = state.conflicts.firstOrNull { it.documentUuid == key.documentUuid }

        if (deciding == null) {
            LaunchedEffect(key) { navigator.removeDestination(key) }
        } else if (conflict != null) {
            ConflictForm(
                conflict = conflict,
                decisions = deciding.decisions,
                onChoose = {
                    viewModel.onSendIntent(RestoreIntent.ChooseForDocument(key.documentUuid, it))
                },
                onDismiss = navigator::goBack,
            )
        }
    }
}

@Composable
private fun BackupDestination(navigator: Navigator) {
    val viewModel: BackupViewModel = koinViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()

    ShowMessages(viewModel.defaultEvents)

    val chooseDestination =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(BackupFormat.MIME_TYPE)
        ) { uri ->
            if (uri != null) viewModel.onSendIntent(BackupIntent.Create(ContentRef("$uri")))
        }
    val chooseFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) viewModel.onSendIntent(BackupIntent.ChooseFolder("$uri"))
        }
    val open = rememberPickerOpener()

    LaunchedEffect(viewModel) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                BackupEffect.AskForFolder -> open { chooseFolder.launch(null) }
            }
        }
    }

    BackupScreen(
        state = state,
        onBack = navigator::goBack,
        showBackButton = LocalPaneContext.current.providesOwnBackAffordance,
        onBackUp = {
            val name = backupFileName(System.currentTimeMillis())
            open { chooseDestination.launch("$name.${BackupFormat.EXTENSION}") }
        },
        onCancelBackup = { viewModel.onSendIntent(BackupIntent.CancelCreation) },
        onRestore = { navigator.goTo(RestoreBackup) },
        onAutomaticChange = { viewModel.onSendIntent(BackupIntent.SetAutomatic(it)) },
        onChooseFolder = { open { chooseFolder.launch(null) } },
        onFrequencyChange = { viewModel.onSendIntent(BackupIntent.SetFrequency(it)) },
        onKeepChange = { viewModel.onSendIntent(BackupIntent.SetKeep(it)) },
    )
}

@Composable
private fun RestoreDestination(navigator: Navigator) {
    val viewModel = restoreViewModel(ownsBackup = true)
    val state by viewModel.state.collectAsStateWithLifecycle()

    val chooseBackup =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.onSendIntent(RestoreIntent.Open(ContentRef("$uri")))
        }
    val open = rememberPickerOpener()
    val choose = { open { chooseBackup.launch(BackupTypes) } }

    // Coming here is asking for a backup to choose. It asks once, so that leaving the picker shows
    // the screen and a process that dies behind the picker does not open it twice.
    var hasAsked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasAsked && state.stage == RestoreStage.Choosing()) choose()
        hasAsked = true
    }

    RestoreScreen(
        state = state,
        onBack = navigator::goBack,
        onChooseBackup = choose,
        onReviewConflicts = { navigator.goTo(RestoreConflicts) },
        onIntent = viewModel::onSendIntent,
        onDone = {
            viewModel.onSendIntent(RestoreIntent.Close)
            navigator.goBack()
        },
    )
}

// Some file managers do not know a ZIP for one, and the backup says itself whether it is one.
private val BackupTypes =
    arrayOf(BackupFormat.MIME_TYPE, "application/x-zip-compressed", "application/octet-stream")

/** Opens one of the system's pickers, and says so where the device has none. */
@Composable
private fun rememberPickerOpener(): (() -> Unit) -> Unit {
    val notifications = LocalNotificationsService.current
    val resources = LocalResources.current

    return remember(notifications, resources) {
        { launchPicker ->
            try {
                launchPicker()
            } catch (_: ActivityNotFoundException) {
                notifications.show(
                    InAppNotification(
                        message = resources.getString(R.string.no_file_picker),
                        type = NotificationType.Error,
                    )
                )
            }
        }
    }
}

@Composable
private fun restoreViewModel(ownsBackup: Boolean): RestoreViewModel = koinViewModel {
    parametersOf(ownsBackup)
}
