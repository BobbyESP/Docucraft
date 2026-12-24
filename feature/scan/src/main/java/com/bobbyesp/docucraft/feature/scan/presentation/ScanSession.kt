/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.scan.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.core.navigation.keys.ReviewScan
import com.bobbyesp.docucraft.library.ui.organization.ShowMessages
import com.bobbyesp.docucraft.library.ui.scan.ScanLauncher
import org.koin.androidx.compose.koinViewModel

/**
 * Keeps the app's one scan going, above every destination, and opens its review over whatever is in
 * front.
 */
@Composable
fun rememberScanLauncher(navigator: Navigator): ScanLauncher {
    val viewModel: ScanViewModel = koinViewModel()
    val viewModelState = viewModel.state.collectAsStateWithLifecycle()

    // Messages are buffered until read, so a scan that finished off screen still reports how it
    // went.
    ShowMessages(viewModel.defaultEvents)

    // A scan saved while the scanner covered the app is reviewed as soon as the app is back.
    // ReviewOpened clears it, so the review opens once.
    val toReview = viewModelState.value.toReview
    LaunchedEffect(toReview) {
        if (toReview != null) {
            navigator.goTo(ReviewScan(toReview))
            viewModel.onSendIntent(ScanIntent.ReviewOpened)
        }
    }

    val isScanning = remember(viewModel) { derivedStateOf { viewModelState.value.isScanning } }
    return remember(viewModel) {
        ScanLauncher(isScanning) { folderUuid ->
            viewModel.onSendIntent(ScanIntent.Start(folderUuid))
        }
    }
}
