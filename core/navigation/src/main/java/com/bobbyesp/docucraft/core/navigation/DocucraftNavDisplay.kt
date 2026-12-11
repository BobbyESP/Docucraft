/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.ui.NavDisplay
import com.bobbyesp.docucraft.core.navigation.motion.LocalNavSharedTransitionScope
import com.bobbyesp.docucraft.core.navigation.motion.outOfFocusBehindOverlay
import com.bobbyesp.docucraft.core.navigation.motion.rememberNavigationMotion
import com.bobbyesp.docucraft.core.navigation.overlay.OverlaySceneStrategy

/**
 * Renders a back stack for every host that has one, `MainActivity`'s shell and
 * `PdfViewerActivity`'s own. Hosts differ in the destinations and scene strategies they register,
 * never in how an entry keeps its state or moves, so those live here. See docs/navigation.md.
 */
@Composable
fun DocucraftNavDisplay(
    backStack: NavBackStack<NavKey>,
    navigator: Navigator,
    sceneStrategies: List<SceneStrategy<NavKey>>,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier,
) {
    val motion = rememberNavigationMotion()

    // Asks the entry the way the overlay strategy does, since building it is cheap and its content
    // is not composed here.
    val top = backStack.lastOrNull()
    val topEntry = remember(top, entryProvider) { top?.let(entryProvider) }
    val overlayShowing =
        topEntry != null && OverlaySceneStrategy.isShownAsOverlay(topEntry, backStack.size)

    // Provided through a local rather than to `NavDisplay`, because the display would wrap every
    // entry in a shared element of its own and each destination would glide between panes. Only
    // the elements that ask should travel.
    SharedTransitionLayout(
        modifier = modifier.fillMaxSize().outOfFocusBehindOverlay(overlayShowing)
    ) {
        CompositionLocalProvider(LocalNavSharedTransitionScope provides this) {
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize(),
                onBack = navigator::goBack,
                // Saveable state goes before the `ViewModelStore` because a `SavedStateHandle`
                // works only in that order, and that is what lets ViewModels survive process death.
                entryDecorators =
                    listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                sceneStrategies = sceneStrategies,
                entryProvider = entryProvider,
                transitionSpec = { motion.forward() },
                popTransitionSpec = { motion.backward() },
                predictivePopTransitionSpec = { motion.predictiveBack() },
            )
        }
    }
}
