/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.backup.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bobbyesp.docucraft.core.domain.notifications.NotificationType
import com.bobbyesp.docucraft.core.domain.usecase.NotifyUserUseCase
import com.bobbyesp.docucraft.feature.backup.R
import com.bobbyesp.docucraft.library.domain.backup.AutomaticBackupStore
import org.koin.compose.koinInject

/**
 * Tells the user, the next time the app is on screen, that the automatic backup failed. It runs
 * while the app is closed and asks for no permission to notify, so nothing else would.
 */
@Composable
fun AutomaticBackupNotice() {
    val store: AutomaticBackupStore = koinInject()
    val notifyUser: NotifyUserUseCase = koinInject()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(store, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            store.automaticBackup.collect { automatic ->
                if (automatic.isEnabled && automatic.failure != null && !automatic.isFailureSeen) {
                    store.update { it.copy(isFailureSeen = true) }
                    notifyUser(R.string.automatic_backup_failed, type = NotificationType.Warning)
                }
            }
        }
    }
}
