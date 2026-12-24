/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.requests

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.feature.home.navigation.Home
import com.bobbyesp.docucraft.feature.scan.domain.ScanRequestBus
import org.koin.compose.koinInject

/**
 * Puts the catalogue back on screen when something outside the UI asks for a scan.
 *
 * The scan itself is run beside this by the shell (`rememberScanLauncher`), which may take its half
 * of the request before or after.
 */
@Composable
fun ScanRequestNavigation(navigator: Navigator) {
    val scanRequests: ScanRequestBus = koinInject()
    val isCatalogueWanted by scanRequests.isCatalogueWanted.collectAsStateWithLifecycle()

    LaunchedEffect(isCatalogueWanted) {
        if (isCatalogueWanted && scanRequests.takeCatalogueWanted()) {
            navigator.goBackWhile { it != Home }
        }
    }
}
