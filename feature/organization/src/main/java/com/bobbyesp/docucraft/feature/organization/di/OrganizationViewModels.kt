/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.organization.di

import com.bobbyesp.docucraft.core.navigation.keys.MoveToFolder
import com.bobbyesp.docucraft.feature.organization.presentation.folders.FolderContentsViewModel
import com.bobbyesp.docucraft.feature.organization.presentation.folders.FolderViewModel
import com.bobbyesp.docucraft.feature.organization.presentation.folders.MoveToFolderViewModel
import com.bobbyesp.docucraft.feature.organization.presentation.tags.DocumentTagsViewModel
import com.bobbyesp.docucraft.feature.organization.presentation.tags.SelectionTagsViewModel
import com.bobbyesp.docucraft.feature.organization.presentation.tags.TagsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

// Written as `viewModel { }` lambdas, not `viewModelOf`, so a ViewModel's dispatcher keeps its
// Kotlin default instead of needing a binding.
val organizationViewModels = module {
    viewModel { (folder: FolderRef) ->
        FolderContentsViewModel(
            folderUuid = folder.uuid,
            folders = get(),
            processDocuments = get(),
            observeNotFoundDocuments = get(),
            selection = get(),
        )
    }

    viewModel { (folder: FolderRef, parent: FolderRef) ->
        FolderViewModel(
            folderUuid = folder.uuid,
            parentUuid = parent.uuid,
            folders = get(),
            saveFolder = get(),
            stringProvider = get(),
        )
    }

    viewModel { (key: MoveToFolder) ->
        MoveToFolderViewModel(
            documentUuid = key.documentUuid,
            movedFolderUuid = key.folderUuid,
            isSelection = key.isSelection,
            selection = get(),
            savedStateHandle = get(),
            folders = get(),
            stringProvider = get(),
            analytics = get(),
        )
    }

    viewModel { (documentUuid: String) ->
        DocumentTagsViewModel(documentUuid = documentUuid, tags = get(), tagByName = get())
    }

    viewModel {
        SelectionTagsViewModel(
            selection = get(),
            tags = get(),
            tagByName = get(),
            analytics = get(),
        )
    }

    viewModel { (tag: TagRef) ->
        TagsViewModel(
            tagUuid = tag.uuid,
            tags = get(),
            saveTag = get(),
            arrangeHomeSections = get(),
            stringProvider = get(),
        )
    }
}

/** A folder, or none for the root or a folder not yet created. Koin cannot pass a bare `null`. */
data class FolderRef(val uuid: String?)

/** A tag, or none for every tag or a tag not yet created. Koin cannot pass a bare `null`. */
data class TagRef(val uuid: String?)
