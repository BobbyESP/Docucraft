/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.requests

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.docucraft.core.navigation.Navigator
import com.bobbyesp.docucraft.feature.home.domain.ScanRequestBus
import com.bobbyesp.docucraft.feature.home.navigation.Home
import org.koin.compose.koinInject

/**
 * Puts the catalogue back on screen when something outside the UI asks for a scan.
 *
 * The catalogue's state holder exists only while the catalogue is on screen, so the navigation is
 * answered here, where the back stack is visible. The scan itself is taken by the catalogue, which
 * may do so before or after this.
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
