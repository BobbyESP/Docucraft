/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.scan.presentation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.DocumentTags
import com.bobbyesp.docucraft.core.navigation.keys.MoveToFolder
import com.bobbyesp.docucraft.core.navigation.keys.ReviewScan
import com.bobbyesp.docucraft.core.navigation.keys.Settings
import com.bobbyesp.docucraft.core.navigation.motion.RisingMotion
import com.bobbyesp.docucraft.library.ui.details.EditDocumentUiState
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The review of a scan just saved. It rises over Home ([RisingMotion]) rather than following from
 * it, and its folder and tags are chosen in the document actions' overlays.
 */
fun EntryProviderScope<NavKey>.scanReviewSection(navigator: Navigator) {
    entry<ReviewScan>(metadata = RisingMotion.metadata()) { key ->
        val viewModel: ScanReviewViewModel = koinViewModel { parametersOf(key.documentUuid) }
        val state by viewModel.state.collectAsStateWithLifecycle()
        val currentNavigator by rememberUpdatedState(navigator)

        LaunchedEffect(viewModel) {
            viewModel.effects.collectLatest { effect ->
                when (effect) {
                    // Removes this overlay rather than whatever is on top of the stack.
                    ScanReviewEffect.Close -> currentNavigator.removeDestination(key)
                }
            }
        }

        val document = state.document ?: return@entry

        // Held here because it is what has been typed, not what the document is.
        // rememberSaveable keeps it across rotation and process death.
        var title by rememberSaveable { mutableStateOf(document.title.orEmpty()) }
        var description by rememberSaveable { mutableStateOf(document.description.orEmpty()) }

        ScanReviewScreen(
            state = state,
            document = document,
            fields = EditDocumentUiState.of(title, description),
            onTitleChange = { title = it },
            onDescriptionChange = { description = it },
            onChooseFolder = { navigator.goTo(MoveToFolder(documentUuid = key.documentUuid)) },
            onChooseTags = { navigator.goTo(DocumentTags(key.documentUuid)) },
            onTextRecognitionChange = {
                viewModel.onSendIntent(ScanReviewIntent.SetTextRecognition(it))
            },
            onAddSuggestedTag = { viewModel.onSendIntent(ScanReviewIntent.AddSuggestedTag(it)) },
            onMoveToSuggestedFolder = {
                viewModel.onSendIntent(ScanReviewIntent.MoveToSuggestedFolder)
            },
            onOpenSettings = { navigator.goTo(Settings) },
            onSkip = navigator::goBack,
            onSave = { viewModel.onSendIntent(ScanReviewIntent.Save(title, description)) },
        )
    }
}
