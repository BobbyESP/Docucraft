/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.di

import com.bobbyesp.docucraft.feature.backup.presentation.BackupSession
import com.bobbyesp.docucraft.feature.backup.presentation.BackupViewModel
import com.bobbyesp.docucraft.feature.backup.presentation.RestoreViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

val backupModule = module {
    single {
        BackupSession(
            scope = get(qualifier = named("AppMainSupervisedScope")),
            createBackup = get(),
            openBackup = get(),
            compareBackup = get(),
            restoreBackup = get(),
            notifyUser = get(),
            analytics = get(),
        )
    }
    viewModel {
        BackupViewModel(
            session = get(),
            store = get(),
            folders = get(),
            setAutomaticBackup = get(),
            analytics = get(),
        )
    }
    viewModel { (ownsBackup: Boolean) ->
        RestoreViewModel(ownsBackup = ownsBackup, session = get())
    }
}
