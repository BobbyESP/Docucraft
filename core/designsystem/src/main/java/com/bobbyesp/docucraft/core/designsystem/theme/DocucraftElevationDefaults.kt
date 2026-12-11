/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.designsystem.theme

import androidx.compose.ui.unit.dp

object DocucraftElevationDefaults {
    /** The app background, as the scaffold has it. */
    val Level0 = 0.dp

    /** The minimum elevation, for cards and search bars. */
    val Level1 = 1.dp

    /** The standard elevation, for an intermediate surface. */
    val Level2 = 3.dp

    /** The bold elevation, for modals and action sheets. */
    val Level3 = 6.dp

    /** The maximum elevation, for the FAB and floating menus. */
    val Level4 = 8.dp

    val Scaffold = Level0
    val Card = Level1
    val Default = Level2
    val Modal = Level3
    val FAB = Level4
}
