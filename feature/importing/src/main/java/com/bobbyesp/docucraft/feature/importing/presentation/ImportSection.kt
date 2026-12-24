/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.importing.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.ImportDocuments
import com.bobbyesp.docucraft.feature.importing.di.ImportFolder
import com.bobbyesp.docucraft.library.ui.work.rememberPickerOpener
import com.bobbyesp.scanner.ContentRef
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Bringing PDFs of the device into the library, into a folder or into none. */
fun EntryProviderScope<NavKey>.importSection(navigator: Navigator) {
    entry<ImportDocuments> { key ->
        val viewModel: ImportViewModel = koinViewModel {
            parametersOf(ImportFolder(key.folderUuid))
        }
        val state by viewModel.state.collectAsStateWithLifecycle()

        val chooseFiles =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
                viewModel.onSendIntent(
                    ImportIntent.ImportFiles(it.map { uri -> ContentRef("$uri") })
                )
            }
        val chooseFolder =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) viewModel.onSendIntent(ImportIntent.SearchFolder("$uri"))
            }
        val open = rememberPickerOpener()

        ImportScreen(
            state = state,
            onBack = navigator::goBack,
            onChooseFiles = { open { chooseFiles.launch(arrayOf(PDF)) } },
            onChooseFolder = { open { chooseFolder.launch(null) } },
            onIntent = viewModel::onSendIntent,
        )
    }
}

private const val PDF = "application/pdf"
