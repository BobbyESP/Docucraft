/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.importing.di

import com.bobbyesp.docucraft.feature.importing.presentation.ImportSession
import com.bobbyesp.docucraft.feature.importing.presentation.ImportViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

/** @property uuid `null` for no folder, which Koin does not take as a parameter by itself. */
data class ImportFolder(val uuid: String?)

val importModule = module {
    single {
        ImportSession(
            scope = get(qualifier = named("AppMainSupervisedScope")),
            device = get(),
            importDocuments = get(),
            notifyUser = get(),
            analytics = get(),
        )
    }
    viewModel { (folder: ImportFolder) ->
        ImportViewModel(folderUuid = folder.uuid, session = get(), folders = get())
    }
}
